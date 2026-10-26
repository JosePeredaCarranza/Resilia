package com.resilia.app.core.protocol.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TransitMetadata(
    @SerialName("hop_count")
    val hopCount: Int
)