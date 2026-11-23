package com.resilia.app.data.repository

import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.local.model.LocalMessageStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MessageRepository(
    private val messageDao: MessageDao
) {

    fun observeStoredMessages(): Flow<List<StoredMessage>> =
        messageDao.observeAllMessages().map { entities -> entities.map { it.toStoredMessage() } }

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
            isLocalOrigin = false
        )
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
