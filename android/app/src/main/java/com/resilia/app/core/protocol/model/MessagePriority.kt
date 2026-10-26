package com.resilia.app.core.protocol.model

import kotlinx.serialization.Serializable

@Serializable
enum class MessagePriority {
    P1,
    P2,
    P3,
    P4,
    P5
}