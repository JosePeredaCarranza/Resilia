package com.resilia.app.core.protocol.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SignatureAlgorithm {
    @SerialName("Ed25519")
    ED25519
}

@Serializable
data class MessageSignature(
    val algorithm: SignatureAlgorithm,

    @SerialName("key_id")
    val keyId: String,

    val value: String
)