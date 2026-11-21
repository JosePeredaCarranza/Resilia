package com.resilia.app.data.p2p

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.StoreAcceptanceResult
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.entity.PendingPeerDelivery
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import java.time.Clock
import java.time.temporal.ChronoUnit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RoomMessageStore(
    private val database: ResiliaDatabase,
    private val messages: MessageRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val mayRelay: (com.resilia.app.core.protocol.model.ResiliaMessageType) -> Boolean = { true },
) : MessageStore {
    private val dao = database.integrationDao()
    private val receipts = ReceiptProcessor(database, messages)

    override suspend fun acceptIncoming(packet: ResiliaPacket, contentHash: String, canonicalContent: String,
        receivedFrom: String, verification: SignatureVerification): StoreAcceptanceResult = database.withTransaction {
        val hasher = ContentHasher()
        require(hasher.canonicalContent(packet.message) == canonicalContent && hasher.hashCanonical(canonicalContent) == contentHash)
        val result = messages.receivePeerPacket(packet, receivedFrom, now())
        if (result == DeduplicationResult.ACCEPTED) dao.setVerification(packet.message.id, verification.name)
        if (result == DeduplicationResult.ALREADY_PRESENT && verification in setOf(
                SignatureVerification.VERIFIED, SignatureVerification.VERIFIED_AUTHORIZED)) {
            dao.setVerifiedSignature(packet.message.id, Json.encodeToString(packet.message.signature!!), verification.name)
        }
        if (result in setOf(DeduplicationResult.ACCEPTED, DeduplicationResult.ALREADY_PRESENT) &&
            verification == SignatureVerification.VERIFIED_AUTHORIZED) {
            receipts.applyAuthorized(packet.message)
        }
        if (result == DeduplicationResult.ACCEPTED) receipts.applyPreviouslyReceived(packet.message.id)
        when (result) {
            DeduplicationResult.ACCEPTED -> StoreAcceptanceResult.Inserted
            DeduplicationResult.ALREADY_PRESENT -> StoreAcceptanceResult.AlreadyPresent
            DeduplicationResult.ID_CONFLICT -> StoreAcceptanceResult.IdConflict
            else -> StoreAcceptanceResult.StorageFailure(IllegalArgumentException(result.name))
        }
    }

    override suspend fun getInventory(): List<InventoryItem> = dao.allMessages().filter {
        it.verificationStatus != SignatureVerification.INVALID_SIGNATURE.name &&
            (it.receivedFrom == null || mayRelay(com.resilia.app.core.protocol.model.ResiliaMessageType.valueOf(it.type)))
    }.map {
        InventoryItem(it.id, it.contentHash, com.resilia.app.core.protocol.model.MessagePriority.valueOf(it.priority))
    }

    override suspend fun getPackets(messageIds: Collection<String>): List<ResiliaPacket> =
        messageIds.chunked(900).flatMap { database.messageDao().getMessagesByIdsOrdered(it) }
            .filter { it.verificationStatus != SignatureVerification.INVALID_SIGNATURE.name &&
                (it.receivedFrom == null || mayRelay(com.resilia.app.core.protocol.model.ResiliaMessageType.valueOf(it.type))) }
            .sortedWith(compareBy({ it.priorityRank }, { it.createdAt }, { it.id })).map(MessageMapper::toPacket)

    override suspend fun markPendingPeerAck(messageId: String, peerSenderId: String) = database.withTransaction {
        val acknowledged = database.messageDao().getReceiptEventsForMessage(messageId).any {
            it.ackScope == AckScope.ACK_PEER.name && it.receiverId == peerSenderId
        }
        if (!acknowledged) dao.insertPending(PendingPeerDelivery(messageId, peerSenderId))
        Unit
    }

    override suspend fun getPendingForPeer(peerSenderId: String): List<ResiliaPacket> =
        getPackets(dao.pendingForPeer(peerSenderId).map { it.id })

    override suspend fun markPeerAcknowledged(messageId: String, peerSenderId: String) = database.withTransaction {
        if (dao.isPending(messageId, peerSenderId) > 0) {
            messages.recordDeliveryAck(messageId, AckScope.ACK_PEER, peerSenderId, null, now())
            dao.removePending(messageId, peerSenderId)
        }
    }

    override suspend fun clearPendingPeerAck(messageId: String, peerSenderId: String) {
        dao.removePending(messageId, peerSenderId)
    }

    private fun now(): String = clock.instant().truncatedTo(ChronoUnit.SECONDS).toString()
}
