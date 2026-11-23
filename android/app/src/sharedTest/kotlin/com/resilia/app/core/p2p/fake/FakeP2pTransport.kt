package com.resilia.app.core.p2p.fake

import com.resilia.app.core.p2p.domain.P2pFrameCodec
import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.p2p.model.P2pEnvelope
import com.resilia.app.core.p2p.port.P2pTransport

class FakeP2pTransport(
    val endpointId: String
) : P2pTransport {

    private val peers =
        mutableMapOf<String, FakeP2pTransport>()

    private val disconnected =
        mutableSetOf<String>()

    private val inbox =
        ArrayDeque<Pair<String, ByteArray>>()

    private val sent =
        mutableListOf<ByteArray>()

    private var receiver:
            (suspend (String, ByteArray) -> Unit)? = null

    private var dropNextAck = false

    private val codec = P2pFrameCodec()

    fun bind(
        receiver: suspend (String, ByteArray) -> Unit
    ) {
        this.receiver = receiver
    }

    fun connect(other: FakeP2pTransport) {
        peers[other.endpointId] = other
        other.peers[endpointId] = this

        disconnected.remove(other.endpointId)
        other.disconnected.remove(endpointId)
    }

    fun disconnect(peerId: String) {
        disconnected.add(peerId)

        peers[peerId]
            ?.disconnected
            ?.add(endpointId)
    }

    fun reconnect(peerId: String) {
        disconnected.remove(peerId)

        peers[peerId]
            ?.disconnected
            ?.remove(endpointId)
    }

    fun dropNextAck() {
        dropNextAck = true
    }

    override suspend fun send(
        peerId: String,
        payload: ByteArray
    ): Boolean {

        if (peerId in disconnected) return false

        val target = peers[peerId]
            ?: return false

        if (endpointId in target.disconnected) {
            return false
        }

        sent.add(payload.copyOf())

        if (
            dropNextAck &&
            codec.decodeOrNull(payload)?.frame is AckFrame
        ) {
            dropNextAck = false

            // Simula un ACK perdido durante la transmisión.
            return true
        }

        target.inbox.add(
            endpointId to payload.copyOf()
        )

        return true
    }

    suspend fun deliverOne(): Boolean {
        if (inbox.isEmpty()) return false

        val (from, payload) = inbox.removeFirst()

        if (from !in disconnected) {
            receiver?.invoke(from, payload)
        }

        return true
    }

    fun sentFrames(): List<P2pEnvelope> {
        return sent.mapNotNull(
            codec::decodeOrNull
        )
    }
}
