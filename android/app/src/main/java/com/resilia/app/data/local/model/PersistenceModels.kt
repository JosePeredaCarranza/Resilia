package com.resilia.app.data.local.model

import com.resilia.app.core.protocol.model.MessagePriority

enum class LocalMessageStatus {
    PENDING,
    RECEIVED,
    EXPIRED,
    REJECTED
}

enum class DeduplicationResult {
    ACCEPTED,
    ALREADY_PRESENT,
    ID_CONFLICT,
    EXPIRED,
    HOP_LIMIT
}

enum class AckScope {
    ACK_PEER,
    ACK_NODE,
    ACK_CENTRAL
}

data class InventoryItemSummary(
    val id: String,
    val contentHash: String,
    val priority: MessagePriority
)
