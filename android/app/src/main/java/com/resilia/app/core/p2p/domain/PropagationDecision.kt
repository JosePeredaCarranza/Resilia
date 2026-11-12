package com.resilia.app.core.p2p.domain

enum class PropagationDecision {
    ALLOWED,
    EXPIRED,
    HOP_LIMIT_REACHED,
    RESOLVED
}