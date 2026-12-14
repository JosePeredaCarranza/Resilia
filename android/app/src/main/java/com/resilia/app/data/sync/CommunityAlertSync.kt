package com.resilia.app.data.sync

import androidx.room.withTransaction
import com.resilia.app.data.auth.LoginResponse
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.CommunityAlertEntity
import com.resilia.app.data.local.entity.SyncState
import java.io.IOException
import java.time.Clock
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/** El resumen HTTP nunca participa en los inventarios de Nearby ni reemplaza el mensaje original. */
class CommunityAlertSync(
    private val database: ResiliaDatabase,
    private val api: NodeSyncApi,
    private val destination: String,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val mutex = Mutex()
    private val state = database.integrationDao()
    private val alerts = database.communityAlertDao()

    fun observe(accountId: String) = alerts.observe(stream(accountId))

    fun observeEmergencyNotices(accountId: String) = alerts.observeEmergencyNotices(accountId, stream(accountId))

    /**
     * Consulta alertas hasta que se cancela la tarea. Aumenta la espera entre consultas si la
     * conexión falla.
     *
     * @param session Sesión autorizada para consultar las alertas de la comunidad.
     */
    suspend fun watch(session: LoginResponse) {
        var interval = POLL_INTERVAL
        delay(Random.nextLong(0, 500))
        while (true) {
            val start = System.nanoTime()
            val remaining = try {
                val updated = synchronize(session, waitMillis = POLL_INTERVAL.toInt())
                interval = POLL_INTERVAL
                if (updated) 0L else (POLL_INTERVAL - (System.nanoTime() - start) / 1_000_000L).coerceAtLeast(0L)
            } catch (_: IOException) {
                interval = (interval * 2).coerceAtMost(MAX_POLL_INTERVAL)
                interval
            }
            delay(remaining + Random.nextLong(100, if (remaining == 0L) 500 else interval / 5 + 101))
        }
    }

    /**
     * Guarda en el teléfono los resúmenes vigentes y el punto desde el que debe continuar.
     *
     * @param session Sesión de la cuenta que consulta y guarda las alertas.
     * @param waitMillis Tiempo máximo que el Nodo puede esperar en la primera consulta si ya hay
     *     una posición guardada.
     * @return `true` si descargó algún resumen vigente durante la consulta.
     */
    suspend fun synchronize(session: LoginResponse, waitMillis: Int = 0): Boolean = mutex.withLock {
        val stream = stream(session.user.id)
        var cursor = state.syncState(stream)?.cursor
        var reset = false
        var updated = false
        repeat(10) { pageIndex ->
            val page = try {
                val wait = if (pageIndex == 0 && cursor != null) waitMillis else 0
                api.communityAlerts(session.access_token, cursor, wait)
            } catch (error: SyncHttpException) {
                if (error.code != 400 || cursor == null || reset) throw error
                cursor = null
                reset = true
                return@repeat
            }
            val now = clock.instant().truncatedTo(ChronoUnit.SECONDS).toString()
            currentCoroutineContext().ensureActive()
            val entries = page.items.filter { it.expires_at > now }.map {
                CommunityAlertEntity(stream, it.report_id, it.type, it.priority, it.published_at, it.expires_at)
            }
            updated = updated || entries.isNotEmpty()
            val hasExpired = alerts.hasExpired(stream, now)
            if (entries.isNotEmpty() || hasExpired || page.next_cursor != cursor) {
                database.withTransaction {
                    if (entries.isNotEmpty()) alerts.save(entries)
                    if (hasExpired) alerts.deleteExpired(stream, now)
                    if (page.next_cursor != cursor) state.saveSyncState(SyncState(stream, page.next_cursor, null))
                }
            }
            cursor = page.next_cursor
            if (!page.has_more) return@withLock updated
        }
        updated
    }

    private fun stream(accountId: String) = "$destination|$accountId|community-alerts"

    private companion object {
        const val POLL_INTERVAL = 5_000L
        const val MAX_POLL_INTERVAL = 60_000L
    }
}
