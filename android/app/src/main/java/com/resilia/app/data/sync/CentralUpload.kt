package com.resilia.app.data.sync

import androidx.room.withTransaction
import com.resilia.app.data.auth.CentralAccess
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.entity.SyncAttempt
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.repository.MessageRepository
import java.io.IOException
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class CentralUpload(
    private val database: ResiliaDatabase,
    private val messages: MessageRepository,
    private val senderId: String,
    private val clock: Clock,
    private val apiFactory: (String) -> NodeSyncApi = { NodeSyncApi(it) },
) {
    /**
     * Envía reportes propios a la central por HTTPS con un permiso vigente. Guarda su acuse y
     * mantiene pendiente la entrega al Nodo.
     *
     * @param owner Cuenta propietaria de los reportes que se pueden enviar.
     * @param grant Permiso temporal con la dirección de la central y el acceso para subir reportes.
     */
    suspend fun send(owner: String, grant: CentralAccess) {
        val now = clock.instant()
        if (grant.expires_at <= now.epochSecond) return
        val url = grant.url.toHttpUrlOrNull()
        if (url == null || !url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            url.query != null || url.fragment != null) throw IOException("Dirección de la central inválida")
        val destination = "central:" + grant.receiver_id
        val dao = database.integrationDao()
        val pending = dao.pendingForCentral(owner, now.truncatedTo(ChronoUnit.SECONDS).toString(), destination)
        if (pending.isEmpty()) return
        val batch = UploadBatch(batch_id = UUID.randomUUID().toString(), sender_id = senderId,
            messages = pending.map(MessageMapper::toPacket))
        val response = apiFactory(grant.url).upload(grant.token, batch, AckScope.ACK_CENTRAL.name, grant.receiver_id)
        database.withTransaction {
            for ((result, row) in response.results.zip(pending)) {
                if (result.result == "REJECTED") {
                    dao.saveAttempt(SyncAttempt(row.id, destination, 1, now.toEpochMilli(), true,
                        result.reason, now.toEpochMilli()))
                } else {
                    messages.recordDeliveryAck(row.id, AckScope.ACK_CENTRAL, response.receiver_id,
                        result.receipt_id, result.accepted_at!!)
                }
            }
        }
    }
}
