package com.resilia.app.data.p2p

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.p2p.domain.HashedPacket
import com.resilia.app.core.p2p.domain.PropagationDecision
import com.resilia.app.core.p2p.domain.PropagationPolicy
import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.p2p.port.HashedMessageStore
import com.resilia.app.core.p2p.port.StoreAcceptanceResult
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.dao.RelayCandidate
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.entity.PendingPeerDelivery
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import java.time.Clock
import java.time.temporal.ChronoUnit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RoomMessageStore(
    private val database: ResiliaDatabase,
    private val messages: MessageRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val mayRelay: (ResiliaMessageType) -> Boolean = { true },
) : HashedMessageStore {
    private val dao = database.integrationDao()
    private val receipts = ReceiptProcessor(database, messages)
    private val relayLock = Mutex()
    private var relayRevision: Long? = null
    private var relayRows = emptyList<RelayCandidate>()

    private suspend fun relayCandidates(): List<RelayCandidate> = relayLock.withLock {
        val revision = dao.messageRevision()
        if (revision == null || revision != relayRevision) {
            relayRows = dao.relayCandidates()
            relayRevision = revision
        }
        relayRows
    }

    override suspend fun acceptIncoming(packet: ResiliaPacket, contentHash: String, canonicalContent: String,
        receivedFrom: String, verification: SignatureVerification): StoreAcceptanceResult {
        val hashed = HashedPacket.create(packet, ContentHasher())
        require(hashed.canonicalContent == canonicalContent && hashed.contentHash == contentHash)
        return acceptHashed(hashed, receivedFrom, verification)
    }

    override suspend fun acceptHashed(hashed: HashedPacket, receivedFrom: String,
        verification: SignatureVerification): StoreAcceptanceResult = database.withTransaction {
        val packet = hashed.packet
        val result = messages.receivePeerPacket(packet, receivedFrom, now(), hashed.contentHash, verification.name)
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

    override suspend fun getInventory(): List<InventoryItem> = dao.allMessages().filter(::isRelayable).map {
        InventoryItem(it.id, it.contentHash, MessagePriority.valueOf(it.priority))
    }

    override suspend fun getRelayInventory(policy: PropagationPolicy, type: ResiliaMessageType?): List<InventoryItem> =
        relayCandidates().mapNotNull {
            val kind = ResiliaMessageType.valueOf(it.type)
            if ((type == null || type == kind) && (it.receivedFrom == null || mayRelay(kind)) &&
                policy.evaluate(it.id, it.expiresAt, it.hopCount, it.maxHops) == PropagationDecision.ALLOWED) {
                InventoryItem(it.id, it.contentHash, MessagePriority.valueOf(it.priority))
            } else null
        }

    override suspend fun getInventory(messageIds: List<String>): List<InventoryItem> =
        database.messageDao().getMessagesByIdsOrdered(messageIds).filter(::isRelayable).map {
            InventoryItem(it.id, it.contentHash, MessagePriority.valueOf(it.priority))
        }

    override suspend fun getPackets(messageIds: Collection<String>): List<ResiliaPacket> =
        messageIds.chunked(900).flatMap { database.messageDao().getMessagesByIdsOrdered(it) }
            .filter(::isRelayable)
            .sortedWith(compareBy({ it.priorityRank }, { it.createdAt }, { it.id })).map(MessageMapper::toPacket)

    override suspend fun markPendingPeerAck(messageId: String, peerSenderId: String) = database.withTransaction {
        if (!dao.hasPeerAck(messageId, peerSenderId)) dao.insertPending(PendingPeerDelivery(messageId, peerSenderId))
        Unit
    }

    override suspend fun getPendingForPeer(peerSenderId: String): List<ResiliaPacket> =
        dao.pendingForPeer(peerSenderId).filter(::isRelayable).map(MessageMapper::toPacket)

    override suspend fun hasPendingPeerAck(messageId: String, peerSenderId: String): Boolean =
        dao.isPending(messageId, peerSenderId) > 0

    override suspend fun markPeerAcknowledged(messageId: String, peerSenderId: String) = database.withTransaction {
        if (dao.isPending(messageId, peerSenderId) > 0) {
            messages.recordDeliveryAck(messageId, AckScope.ACK_PEER, peerSenderId, null, now())
            dao.removePending(messageId, peerSenderId)
        }
    }

    override suspend fun clearPendingPeerAck(messageId: String, peerSenderId: String) {
        dao.removePending(messageId, peerSenderId)
    }

    private fun isRelayable(message: MessageEntity): Boolean =
        message.verificationStatus != SignatureVerification.INVALID_SIGNATURE.name &&
            (message.receivedFrom == null || mayRelay(ResiliaMessageType.valueOf(message.type)))

    private fun now(): String = clock.instant().truncatedTo(ChronoUnit.SECONDS).toString()
}
