package com.resilia.app.core.p2p.model

enum class ProtocolRejectionReason {
    INVALID_FORMAT,
    UNSUPPORTED_VERSION,
    EXPIRED,
    HOP_LIMIT,
    ID_CONFLICT
}