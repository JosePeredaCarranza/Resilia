package com.resilia.app.data.local.model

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
