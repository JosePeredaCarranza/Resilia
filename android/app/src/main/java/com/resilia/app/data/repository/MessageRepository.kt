package com.resilia.app.data.repository

import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.local.model.LocalMessageStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class MessageRepository(
    private val messageDao: MessageDao
) {

    fun observeStoredMessages(): Flow<List<StoredMessage>> =
        decodeChanges(messageDao.observeAllMessages())

    /**
     * Sigue los mensajes que la cuenta puede ver. Los check-ins y comprobantes de otra cuenta
     * quedan fuera.
     *
     * @param owner Identificador de la cuenta que consulta sus mensajes propios.
     * @return Un flujo que entrega la lista de mensajes visibles cada vez que cambia.
     */
    fun observeVisibleMessages(owner: String): Flow<List<StoredMessage>> =
        decodeChanges(messageDao.observeVisibleMessages(owner))

    private fun decodeChanges(source: Flow<List<MessageEntity>>): Flow<List<StoredMessage>> = flow {
        var previous = emptyMap<String, Pair<MessageEntity, StoredMessage>>()
        source.distinctUntilChanged().collect { rows ->
            val current = HashMap<String, Pair<MessageEntity, StoredMessage>>(rows.size)
            val messages = rows.map { row ->
                val entry = previous[row.id]?.takeIf { it.first == row } ?: (row to row.toStoredMessage())
                current[row.id] = entry
                entry.second
            }
            previous = current
            emit(messages)
        }
    }.flowOn(Dispatchers.Default)

    fun observeStoredMessage(id: String): Flow<StoredMessage?> =
        messageDao.observeById(id).distinctUntilChanged().map { it?.toStoredMessage() }

    fun observeIncomingEmergencyIds(owner: String) = messageDao.observeIncomingEmergencyIds(owner).distinctUntilChanged()

    suspend fun getStoredMessages(ids: Collection<String>): List<StoredMessage> =
        ids.chunked(900).flatMap { messageDao.getMessagesByIdsOrdered(it) }.map { it.toStoredMessage() }

    suspend fun getStoredMessage(id: String): StoredMessage? =
        messageDao.getById(id)?.toStoredMessage()

    private fun MessageEntity.toStoredMessage() = StoredMessage(
        message = MessageMapper.toPacket(this).message,
        isLocalOrigin = receivedFrom == null,
        status = LocalMessageStatus.valueOf(localStatus),
        hopCount = minHopCount,
        peerAcknowledgements = ackPeerCount,
        acknowledgedByNode = ackNode,
        acknowledgedByCentral = ackCentral,
        verificationStatus = verificationStatus,
    )

    suspend fun storeLocalMessage(
        packet: ResiliaPacket,
        nowIso: String
    ): DeduplicationResult {
        if (packet.message.expiresAt <= nowIso) {
            return DeduplicationResult.EXPIRED
        }
        val entity = MessageMapper.toEntity(
            packet = packet,
            localStatus = LocalMessageStatus.PENDING,
            receivedAtIso = nowIso,
            receivedFromPeerId = null,
            isLocalOrigin = true
        )
        val event = ReceiptEventEntity(
            messageId = entity.id,
            ackScope = "LOCAL_SAVED",
            receiverId = entity.originId,
            receiptId = null,
            hopCount = 0,
            recordedAt = nowIso
        )
        return messageDao.persistIncomingMessage(entity, event)
    }

    suspend fun receivePeerPacket(
        packet: ResiliaPacket,
        fromPeerId: String,
        nowIso: String
    ): DeduplicationResult = receivePeerPacket(packet, fromPeerId, nowIso, null, "UNVERIFIED")

    /**
     * Registra que un mensaje llegó de otro teléfono. Al guardarlo suma el salto de esa recepción;
     * si ya venció o llegó al límite, lo rechaza.
     *
     * @param packet Mensaje y datos de tránsito recibidos.
     * @param fromPeerId Identificador del teléfono que entregó el paquete.
     * @param nowIso Fecha y hora de recepción, en UTC.
     * @param knownContentHash Huella del mensaje que ya se calculó. Si falta, se calcula al
     *     guardar.
     * @param verification Estado de verificación de la firma.
     * @return Si se guardó, ya existía, entró en conflicto, venció o alcanzó el límite de saltos.
     */
    internal suspend fun receivePeerPacket(
        packet: ResiliaPacket,
        fromPeerId: String,
        nowIso: String,
        knownContentHash: String?,
        verification: String,
    ): DeduplicationResult {
        if (packet.message.expiresAt <= nowIso) {
            return DeduplicationResult.EXPIRED
        }
        if (packet.transit.hopCount >= packet.message.maxHops) {
            return DeduplicationResult.HOP_LIMIT
        }
        val entity = MessageMapper.toEntity(
            packet = packet,
            localStatus = LocalMessageStatus.RECEIVED,
            receivedAtIso = nowIso,
            receivedFromPeerId = fromPeerId,
            isLocalOrigin = false,
            knownContentHash = knownContentHash,
        ).copy(verificationStatus = verification)
        val event = ReceiptEventEntity(
            messageId = entity.id,
            ackScope = "RECEIVED_PEER",
            receiverId = fromPeerId,
            receiptId = null,
            hopCount = entity.minHopCount,
            recordedAt = nowIso
        )
        return messageDao.persistIncomingMessage(entity, event)
    }

    suspend fun getPacketById(id: String): ResiliaPacket? {
        return messageDao.getById(id)?.let { MessageMapper.toPacket(it) }
    }

    suspend fun recordDeliveryAck(
        messageId: String,
        scope: AckScope,
        receiverId: String,
        receiptId: String?,
        recordedAtIso: String
    ) {
        val current = messageDao.getById(messageId) ?: return
        messageDao.recordAck(
            ReceiptEventEntity(
                messageId = messageId,
                ackScope = scope.name,
                receiverId = receiverId,
                receiptId = receiptId,
                hopCount = current.minHopCount,
                recordedAt = recordedAtIso
            )
        )
    }
}
