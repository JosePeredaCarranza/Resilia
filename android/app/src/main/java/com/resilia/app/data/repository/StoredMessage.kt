package com.resilia.app.data.repository

import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.data.local.model.LocalMessageStatus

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
    internal fun isVisibleTo(accountId: String?): Boolean =
        !isLocalOrigin || message.originId == accountId
}
