package com.resilia.app.core.p2p.model

enum class ProtocolRejectionReason {
    INVALID_FORMAT,
    INVALID_SIGNATURE,
    UNSUPPORTED_VERSION,
    EXPIRED,
    HOP_LIMIT,
    ID_CONFLICT,
    PAYLOAD_TOO_LARGE,
    UNAUTHORIZED
}