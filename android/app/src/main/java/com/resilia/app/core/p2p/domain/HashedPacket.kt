package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.ResiliaPacket

class HashedPacket private constructor(
    val packet: ResiliaPacket,
    val canonicalContent: String,
    val contentHash: String,
) {
    companion object {
        fun create(packet: ResiliaPacket, hasher: ContentHasher): HashedPacket {
            val content = hasher.canonicalContent(packet.message)
            return HashedPacket(packet, content, hasher.hashCanonical(content))
        }
    }
}
