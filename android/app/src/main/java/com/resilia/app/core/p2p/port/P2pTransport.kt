package com.resilia.app.core.p2p.port

import com.resilia.app.core.p2p.model.P2pFrame

interface P2pTransport {

    fun send(peerId: String, frame: P2pFrame) : Boolean
}