package com.resilia.app.data.repository

import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.local.model.InventoryItemSummary
import com.resilia.app.data.local.model.LocalMessageStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MessageRepository(
    private val messageDao: MessageDao
) {

    fun observeStoredMessages(): Flow<List<StoredMessage>> =
        messageDao.observeAllMessages().map { entities ->
            entities.map { entity ->
                StoredMessage(
                    message = MessageMapper.toPacket(entity).message,
                    isLocalOrigin = entity.receivedFrom == null,
                    status = LocalMessageStatus.valueOf(entity.localStatus),
                    hopCount = entity.minHopCount,
                    peerAcknowledgements = entity.ackPeerCount,
                    acknowledgedByNode = entity.ackNode,
                    acknowledgedByCentral = entity.ackCentral,
                )
            }
        }

    fun observeAllPackets(): Flow<List<ResiliaPacket>> {
        return messageDao.observeAllMessages().map { list ->
            list.map { MessageMapper.toPacket(it) }
        }
    }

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
            ackScope = AckScope.ACK_PEER.name,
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
            ackScope = AckScope.ACK_PEER.name,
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

    suspend fun getInventoryPage(
        nowIso: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<InventoryItemSummary> {
        val safeLimit = limit.coerceIn(1, 50)
        return messageDao.getRelayableInventoryPage(nowIso, safeLimit, offset)
            .map { MessageMapper.toInventorySummary(it) }
    }

    suspend fun getPacketsForTransfer(requestedIds: List<String>): List<ResiliaPacket> {
        if (requestedIds.isEmpty()) return emptyList()
        return messageDao.getMessagesByIdsOrdered(requestedIds)
            .map { MessageMapper.toPacket(it) }
    }

    suspend fun recordDeliveryAck(
        messageId: String,
        scope: AckScope,
        receiverId: String,
        receiptId: String?,
        recordedAtIso: String
    ) {
        val current = messageDao.getById(messageId) ?: return
        when (scope) {
            AckScope.ACK_PEER -> messageDao.incrementPeerAck(messageId)
            AckScope.ACK_NODE -> messageDao.markNodeAck(messageId)
            AckScope.ACK_CENTRAL -> messageDao.markCentralAck(messageId)
        }
        messageDao.insertReceiptEvent(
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
