package com.resilia.app.core.p2p.port

interface P2pTransport {
    /**
     * Espera el resultado del canal para este endpoint. Corresponde al envío local.
     * Los eventos de recepción se entregan al motor por separado.
     */
    suspend fun send(
        peerId: String,
        payload: ByteArray
    ): Boolean
}
