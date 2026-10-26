package com.resilia.app.core.protocol.model

import kotlinx.serialization.Serializable

@Serializable
enum class ResiliaMessageType {
    SOS,
    INCIDENT,
    NOTICE,
    REPORT_CONFIRMATION,
    DELIVERY_RECEIPT,
    CHECK_IN
}