package com.resilia.app.core.p2p.fake

import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.StoreAcceptanceResult
import com.resilia.app.core.protocol.model.ResiliaPacket

class InMemoryMessageStore : MessageStore {

    private val records =
        mutableMapOf<
                String,
                Triple<ResiliaPacket, String, String>
                >()

    private val pendingByPeer =
        mutableMapOf<String, MutableSet<String>>()

    private val acknowledgedByPeer =
        mutableMapOf<String, MutableSet<String>>()

    private var shouldFailNextWrite = false

    override suspend fun acceptIncoming(
        packet: ResiliaPacket,
        contentHash: String,
        canonicalContent: String,
        receivedFrom: String,
        verification: SignatureVerification
    ): StoreAcceptanceResult = synchronized(this) {

        if (shouldFailNextWrite) {
            shouldFailNextWrite = false

            return@synchronized StoreAcceptanceResult.StorageFailure(
                IllegalStateException(
                    "Simulated storage failure"
                )
            )
        }

        val id = packet.message.id
        val existing = records[id]
        val receivedPacket = packet.copy(
            transit = packet.transit.copy(hopCount = packet.transit.hopCount + 1)
        )

        if (existing == null) {
            records[id] = Triple(
                receivedPacket,
                contentHash,
                canonicalContent
            )

            return@synchronized StoreAcceptanceResult.Inserted
        }

        val sameHash =
            existing.second == contentHash

        val sameCanonicalContent =
            existing.third == canonicalContent

        if (
            sameHash &&
            sameCanonicalContent
        ) {
            val existingPacket = existing.first

            if (
                receivedPacket.transit.hopCount <
                existingPacket.transit.hopCount
            ) {
                records[id] = Triple(
                    existingPacket.copy(transit = receivedPacket.transit),
                    contentHash,
                    canonicalContent
                )
            }

            return@synchronized StoreAcceptanceResult.AlreadyPresent
        }

        StoreAcceptanceResult.IdConflict
    }

    override suspend fun getInventory(): List<InventoryItem> = synchronized(this) {
        records.values.map { record ->
            InventoryItem(
                id = record.first.message.id,
                contentHash = record.second,
                priority =
                    record.first.message.priority
            )
        }
    }

    override suspend fun getPackets(
        messageIds: Collection<String>
    ): List<ResiliaPacket> = synchronized(this) {
        messageIds.mapNotNull { id ->
            records[id]?.first
        }
    }

    override suspend fun markPendingPeerAck(
        messageId: String,
        peerSenderId: String
    ): Unit = synchronized(this) {
        pendingByPeer
            .getOrPut(peerSenderId) {
                mutableSetOf()
            }
            .add(messageId)
    }

    override suspend fun getPendingForPeer(
        peerSenderId: String
    ): List<ResiliaPacket> = synchronized(this) {
        pendingByPeer[peerSenderId]
            .orEmpty()
            .mapNotNull { id ->
                records[id]?.first
            }
    }

    override suspend fun markPeerAcknowledged(
        messageId: String,
        peerSenderId: String
    ): Unit = synchronized(this) {
        pendingByPeer[peerSenderId]
            ?.remove(messageId)

        acknowledgedByPeer
            .getOrPut(peerSenderId) {
                mutableSetOf()
            }
            .add(messageId)
    }

    override suspend fun clearPendingPeerAck(
        messageId: String,
        peerSenderId: String
    ): Unit = synchronized(this) {
        pendingByPeer[peerSenderId]
            ?.remove(messageId)
    }

    @Synchronized
    fun seed(
        packet: ResiliaPacket,
        contentHasher: ContentHasher
    ) {
        val canonical =
            contentHasher.canonicalContent(
                packet.message
            )

        records[packet.message.id] = Triple(
            packet,
            contentHasher.hashCanonical(
                canonical
            ),
            canonical
        )
    }

    @Synchronized
    fun packet(
        messageId: String
    ): ResiliaPacket? {
        return records[messageId]?.first
    }

    @Synchronized
    fun size(): Int {
        return records.size
    }

    @Synchronized
    fun pendingCount(
        peerId: String
    ): Int {
        return pendingByPeer[peerId]
            ?.size ?: 0
    }

    @Synchronized
    fun wasAcknowledged(
        messageId: String,
        peerId: String
    ): Boolean {
        return acknowledgedByPeer[peerId]
            ?.contains(messageId) == true
    }

    @Synchronized
    fun failNextWrite() {
        shouldFailNextWrite = true
    }
}
