package com.resilia.app.core.p2p.port

import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.protocol.model.ResiliaPacket

interface MessageStore {
    fun acceptIncoming(
        packet: ResiliaPacket,
        contentHash: String,
        canonicalContent: String,
        receivedFrom: String
    ): StoreAcceptanceResult

    fun getInventory(): List<InventoryItem>

    fun getPackets(
        messageIds: Collection<String>
    ): List<ResiliaPacket>

    fun markPendingPeerAck(
        messageId: String,
        peerId: String
    )

    fun getPendingForPeer(
        peerId: String
    ): List<ResiliaPacket>

    fun markPeerAcknowledged(
        messageId: String,
        peerId: String
    )

    fun clearPendingPeerAck(
        messageId: String,
        peerId: String
    )
}