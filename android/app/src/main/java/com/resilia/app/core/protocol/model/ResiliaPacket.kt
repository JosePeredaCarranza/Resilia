package com.resilia.app.core.protocol.model

import kotlinx.serialization.Serializable

@Serializable
data class ResiliaPacket(
    val message: ResiliaMessage,
    val transit: TransitMetadata
)