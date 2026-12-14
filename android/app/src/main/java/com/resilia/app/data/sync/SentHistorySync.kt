package com.resilia.app.data.sync

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.PacketValidator
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.entity.SyncState
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.local.model.LocalMessageStatus
import com.resilia.app.data.repository.MessageRepository
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class SentHistorySync(
    private val database: ResiliaDatabase,
    private val messages: MessageRepository,
    private val api: NodeSyncApi,
    private val clock: Clock,
) {
    private val integrationDao = database.integrationDao()
    private val messageDao = database.messageDao()
    private val validator = PacketValidator(clock)

    /**
     * Recupera los reportes propios confirmados por el Nodo, incluso si vencieron. Guarda cada
     * parte del historial junto con el punto desde el que continuará.
     *
     * @param token Acceso a la consulta privada del historial.
     * @param owner Cuenta a la que deben pertenecer los reportes descargados.
     * @param stream Identificador que permite recordar dónde continuar la descarga.
     * @return La última página consultada, o `null` si el Nodo no ofrece la consulta de historial.
     */
    suspend fun download(token: String, owner: String, stream: String): SentResponse? {
        var cursor = integrationDao.syncState(stream)?.cursor
        var latest: SentResponse? = null
        repeat(20) {
            val page = try {
                api.sent(token, cursor)
            } catch (error: SyncHttpException) {
                // Los nodos anteriores a este endpoint todavía pueden recibir envíos.
                if (error.code == 404 || error.code == 405) return null
                if (error.code != 400 || cursor == null) throw error
                cursor = null
                return@repeat
            }
            currentCoroutineContext().ensureActive()
            if (page.items.isNotEmpty() || cursor != page.next_cursor) {
                database.withTransaction {
                    page.items.forEach { item -> restore(item, owner) }
                    integrationDao.saveSyncState(SyncState(stream, page.next_cursor, null))
                }
            }
            latest = page
            cursor = page.next_cursor
            if (!page.has_more) return latest
        }
        return latest
    }

    private suspend fun restore(item: SentItem, owner: String) {
        val packet = item.packet
        val message = packet.message
        check(message.originId == owner && message.type in sentTypes && packet.transit.hopCount == 0)
        check(validator.validate(packet, receivingPeer = false, allowExpired = true) == null)

        val status = if (Instant.parse(message.expiresAt) <= clock.instant()) LocalMessageStatus.EXPIRED
            else LocalMessageStatus.RECEIVED
        val entity = MessageMapper.toEntity(packet, status, item.node.accepted_at,
            receivedFromPeerId = null, isLocalOrigin = true)
        if (messageDao.insertMessageIfAbsent(entity) == -1L) {
            if (messageDao.getById(entity.id)?.contentHash != entity.contentHash) return
            integrationDao.markOwnMessage(entity.id)
        }
        messages.recordDeliveryAck(entity.id, AckScope.ACK_NODE,
            item.node.receiver_id, item.node.receipt_id, item.node.accepted_at)
    }

    private companion object {
        val sentTypes = setOf(ResiliaMessageType.SOS, ResiliaMessageType.CHECK_IN, ResiliaMessageType.INCIDENT)
    }
}
