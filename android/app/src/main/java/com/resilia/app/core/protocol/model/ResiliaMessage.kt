package com.resilia.app.core.protocol.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class ResiliaMessage(
    @SerialName("protocol_version")
    val protocolVersion: Int,

    val id: String,

    @SerialName("origin_id")
    val originId: String,

    val type: ResiliaMessageType,
    val priority: MessagePriority,

    @SerialName("created_at")
    val createdAt: String,

    @SerialName("expires_at")
    val expiresAt: String,

    @SerialName("max_hops")
    val maxHops: Int,

    val payload: JsonObject,
    val signature: MessageSignature?
)