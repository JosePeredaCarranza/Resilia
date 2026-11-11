package com.resilia.app.core.p2p.model

import com.resilia.app.core.protocol.model.MessagePriority
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class InventoryItem(
    val id: String,

    @SerialName("content_hash")
    val contentHash: String,

    val priority: MessagePriority
)
