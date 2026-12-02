package com.resilia.app.core.p2p.port

import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.p2p.domain.PropagationDecision
import com.resilia.app.core.p2p.domain.PropagationPolicy
import com.resilia.app.core.p2p.domain.HashedPacket
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.ResiliaMessageType

interface MessageStore {
    /**
     * [packet] trae el contador del emisor. El adaptador registra un salto al recibir,
     * conserva el contador menor de las copias equivalentes y confirma después del commit.
     * [receivedFrom] identifica al emisor del HELLO. [verification] describe su mensaje.
     */
    suspend fun acceptIncoming(
        packet: ResiliaPacket,
        contentHash: String,
        canonicalContent: String,
        receivedFrom: String,
        verification: SignatureVerification
    ): StoreAcceptanceResult


    /** Identidades almacenadas, incluso si el mensaje ya no se puede retransmitir. */
    suspend fun getInventory(): List<InventoryItem>

    suspend fun getInventory(messageIds: List<String>): List<InventoryItem> {
        val requested = messageIds.toHashSet()
        return getInventory().filter { it.id in requested }
    }

    suspend fun getRelayInventory(policy: PropagationPolicy, type: ResiliaMessageType? = null): List<InventoryItem> {
        val items = getInventory()
        val relayable = getPackets(items.map { it.id }).filter {
            (type == null || it.message.type == type) && policy.evaluate(it) == PropagationDecision.ALLOWED
        }.mapTo(mutableSetOf()) { it.message.id }
        return items.filter { it.id in relayable }
    }

    suspend fun getPackets(
        messageIds: Collection<String>
    ): List<ResiliaPacket>

    /** Registra el intento de forma idempotente antes de entregar la trama al transporte. */
    suspend fun markPendingPeerAck(
        messageId: String,
        peerSenderId: String
    )

    suspend fun getPendingForPeer(
        peerSenderId: String
    ): List<ResiliaPacket>

    suspend fun hasPendingPeerAck(messageId: String, peerSenderId: String): Boolean =
        getPendingForPeer(peerSenderId).any { it.message.id == messageId }

    /** Confirma el par mensaje/emisor y elimina el pendiente en una misma transacción. */
    suspend fun markPeerAcknowledged(
        messageId: String,
        peerSenderId: String
    )

    suspend fun clearPendingPeerAck(
        messageId: String,
        peerSenderId: String
    )
}

interface HashedMessageStore : MessageStore {
    suspend fun acceptHashed(hashed: HashedPacket, receivedFrom: String, verification: SignatureVerification): StoreAcceptanceResult
}
