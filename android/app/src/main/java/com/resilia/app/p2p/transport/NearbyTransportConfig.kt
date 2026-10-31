package com.resilia.app.p2p.transport

import java.nio.charset.Charset

object NearbyTransportConfig {
    const val SERVICE_ID = "pe.edu.unmsm.resilia.mesh.v1"
    const val PROTOCOL_VERSION = 1
    const val MAX_MESSAGE_BYTES = 4 * 1024          // 4 KiB
    const val MAX_FRAME_BYTES = 32 * 1024           // 32 KiB
    const val CONNECTION_TIMEOUT_MS = 5000L
    val UTF8_CHARSET: Charset = Charsets.UTF_8
}