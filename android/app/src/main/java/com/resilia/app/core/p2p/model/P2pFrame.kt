package com.resilia.app.core.p2p.model

import com.resilia.app.core.protocol.model.ResiliaPacket

sealed interface P2pFrame

data class HelloFrame(
    val supportedVersions: List<Int>
) : P2pFrame

data class InventoryFrame(
    val items : List<InventoryItem>,
    val hasMore: Boolean,
    val cursor: String?
): P2pFrame

data class DiffFrame(
    val requestedIds: List<String>
) : P2pFrame

data class TransferFrame(
    val packet: ResiliaPacket
) : P2pFrame

enum class AckType{
    ACK_PEER
}

enum class AckStatus {
    ACCEPTED,
    ALREADY_PRESENT,
    REJECTED
}

data class AckFrame(
    val messageId: String,
    val result: AckStatus,
    val scope: AckType,
    val reason: ProtocolRejectionReason? = null
) : P2pFrame

data class UpdateFrame(
    val knownReceipts : List<String>
): P2pFrame