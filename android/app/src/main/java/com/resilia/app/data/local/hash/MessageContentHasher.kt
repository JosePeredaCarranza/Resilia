package com.resilia.app.data.local.hash

import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.protocol.model.ResiliaMessage

/** Room y el motor utilizan exactamente los mismos bytes JCS y SHA-256. */
object MessageContentHasher {
    private val hasher = ContentHasher()
    fun computeContentHash(message: ResiliaMessage): String = hasher.hash(message)
    fun canonicalizeUnsignedMessage(message: ResiliaMessage): String = hasher.canonicalContent(message)
}
