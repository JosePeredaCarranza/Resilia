package com.resilia.app.core.p2p.fake

import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.p2p.model.InventoryItem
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

    @Synchronized
    override fun acceptIncoming(
        packet: ResiliaPacket,
        contentHash: String,
        canonicalContent: String,
        receivedFrom: String
    ): StoreAcceptanceResult {

        if (shouldFailNextWrite) {
            shouldFailNextWrite = false

            return StoreAcceptanceResult.StorageFailure(
                IllegalStateException(
                    "Simulated storage failure"
                )
            )
        }

        val id = packet.message.id
        val existing = records[id]

        if (existing == null) {
            records[id] = Triple(
                packet,
                contentHash,
                canonicalContent
            )

            return StoreAcceptanceResult.Inserted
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
                packet.transit.hopCount <
                existingPacket.transit.hopCount
            ) {
                records[id] = Triple(
                    packet,
                    contentHash,
                    canonicalContent
                )
            }

            return StoreAcceptanceResult.AlreadyPresent
        }

        return StoreAcceptanceResult.IdConflict
    }

    @Synchronized
    override fun getInventory(): List<InventoryItem> {
        return records.values.map { record ->
            InventoryItem(
                id = record.first.message.id,
                contentHash = record.second,
                priority =
                    record.first.message.priority
            )
        }
    }

    @Synchronized
    override fun getPackets(
        messageIds: Collection<String>
    ): List<ResiliaPacket> {
        return messageIds.mapNotNull { id ->
            records[id]?.first
        }
    }

    @Synchronized
    override fun markPendingPeerAck(
        messageId: String,
        peerId: String
    ) {
        pendingByPeer
            .getOrPut(peerId) {
                mutableSetOf()
            }
            .add(messageId)
    }

    @Synchronized
    override fun getPendingForPeer(
        peerId: String
    ): List<ResiliaPacket> {
        return pendingByPeer[peerId]
            .orEmpty()
            .mapNotNull { id ->
                records[id]?.first
            }
    }

    @Synchronized
    override fun markPeerAcknowledged(
        messageId: String,
        peerId: String
    ) {
        pendingByPeer[peerId]
            ?.remove(messageId)

        acknowledgedByPeer
            .getOrPut(peerId) {
                mutableSetOf()
            }
            .add(messageId)
    }

    @Synchronized
    override fun clearPendingPeerAck(
        messageId: String,
        peerId: String
    ) {
        pendingByPeer[peerId]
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