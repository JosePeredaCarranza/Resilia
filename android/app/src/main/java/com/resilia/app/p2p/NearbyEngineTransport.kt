package com.resilia.app.p2p

import com.resilia.app.core.p2p.port.P2pTransport
import com.resilia.app.p2p.transport.NearbyTransportContract
import com.resilia.app.p2p.transport.TransportSendResult

class NearbyEngineTransport(private val nearby: NearbyTransportContract) : P2pTransport {
    override suspend fun send(peerId: String, payload: ByteArray): Boolean =
        nearby.sendEncodedFrame(peerId, payload) is TransportSendResult.SentToChannel
}
