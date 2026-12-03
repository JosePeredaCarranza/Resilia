package com.resilia.app.data.repository

import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.model.LocalMessageStatus
import java.time.Instant

data class StoredMessage(
    val message: ResiliaMessage,
    val isLocalOrigin: Boolean,
    val status: LocalMessageStatus,
    val hopCount: Int,
    val peerAcknowledgements: Int,
    val acknowledgedByNode: Boolean,
    val acknowledgedByCentral: Boolean,
    val verificationStatus: String = "UNVERIFIED",
) {
    internal val createdAt by lazy(LazyThreadSafetyMode.PUBLICATION) { Instant.parse(message.createdAt) }
    internal val expiresAt by lazy(LazyThreadSafetyMode.PUBLICATION) { Instant.parse(message.expiresAt) }

    internal fun isVisibleTo(accountId: String?): Boolean =
        message.originId == accountId ||
            (!isLocalOrigin && message.type !in setOf(ResiliaMessageType.CHECK_IN, ResiliaMessageType.DELIVERY_RECEIPT))
}
