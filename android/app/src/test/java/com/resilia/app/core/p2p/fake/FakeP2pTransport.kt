package com.resilia.app.core.p2p.fake

import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.p2p.model.P2pFrame
import com.resilia.app.core.p2p.port.P2pTransport

class FakeP2pTransport(
    private val localPeerId: String
) : P2pTransport {

    private val receivers =
        mutableMapOf<
                String,
                    (String, P2pFrame) -> Unit
                >()

    private val failNextAckPeers =
        mutableSetOf<String>()

    private val sentFrames =
        mutableListOf<Pair<String, P2pFrame>>()

    fun connect(
        peerId: String,
        receiver: (String, P2pFrame) -> Unit
    ) {
        receivers[peerId] = receiver
    }

    fun failNextAckTo(
        peerId: String
    ) {
        failNextAckPeers.add(peerId)
    }

    override fun send(
        peerId: String,
        frame: P2pFrame
    ): Boolean {

        sentFrames.add(
            peerId to frame
        )

        if (
            frame is AckFrame &&
            failNextAckPeers.remove(peerId)
        ) {
            return false
        }

        val receiver =
            receivers[peerId]
                ?: return false

        receiver(
            localPeerId,
            frame
        )

        return true
    }

    fun framesSentTo(
        peerId: String
    ): List<P2pFrame> {
        return sentFrames
            .filter { it.first == peerId }
            .map { it.second }
    }
}