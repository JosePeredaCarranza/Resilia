package com.resilia.app.core.p2p.model

data class P2pEnvelope (
    val protocolVersion: Int,
    val sessionId: String,
    val senderId: String,
    val frame: P2pFrame
)