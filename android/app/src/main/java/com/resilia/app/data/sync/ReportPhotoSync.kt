package com.resilia.app.data.sync

import com.resilia.app.data.auth.LoginResponse
import com.resilia.app.data.local.ReportPhotos
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.SyncState
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit

internal class ReportPhotoSync(
    private val photos: ReportPhotos,
    private val database: ResiliaDatabase,
    private val api: NodeSyncApi,
    private val destination: String,
    private val activeSession: () -> LoginResponse?,
) {
    private val dao = database.integrationDao()

    private fun capability(owner: String) = "$destination|$owner|photos"

    suspend fun advertise(owner: String, enabled: Boolean) {
        val key = capability(owner)
        val value = enabled.toString()
        if (dao.syncState(key)?.cursor != value) dao.saveSyncState(SyncState(key, value, null))
    }

    /**
     * Sube por HTTPS las fotos elegibles de incidentes propios confirmados por el Nodo.
     *
     * @param session Sesión de la cuenta cuyos adjuntos se quieren sincronizar.
     * @return `false` si alcanzó el límite de la ronda y quedan fotos por procesar. En los demás
     *     casos devuelve `true`.
     */
    suspend fun sync(session: LoginResponse): Boolean {
        if (!api.encryptedTransport || dao.syncState(capability(session.user.id))?.cursor != "true") return true
        var sent = 0
        for (file in photos.list()) {
            if (activeSession()?.access_token != session.access_token) return true
            val row = database.messageDao().getById(file.name) ?: continue
            if (!row.ackNode || row.originId != session.user.id || row.type != "INCIDENT") continue
            if (Instant.parse(row.createdAt).plus(30, ChronoUnit.DAYS) <= Instant.now()) continue
            val key = "${capability(session.user.id)}|${row.id}"
            val version = file.lastModified().toString()
            if (dao.syncState(key)?.cursor == version) continue
            if (sent == 3) return false
            val jpeg = try { photos.forUpload(file) } catch (_: IOException) { continue }
            try {
                api.uploadPhoto(session.access_token, row.id, jpeg)
            } catch (error: SyncHttpException) {
                if (error.code == 401 || error.code == 403) return true
                if (error.code == 404) continue
                if (error.code !in setOf(410, 413, 415, 422)) throw error
            }
            dao.saveSyncState(SyncState(key, version, Instant.now().toString()))
            sent++
        }
        return true
    }
}
