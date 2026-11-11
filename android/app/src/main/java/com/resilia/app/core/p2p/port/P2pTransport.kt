package com.resilia.app.core.p2p.port

interface P2pTransport {
    fun send(
        peerId: String,
        payload: ByteArray
    ) : Boolean
}