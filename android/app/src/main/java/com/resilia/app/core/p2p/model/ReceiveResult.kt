package com.resilia.app.core.p2p.model

sealed interface ReceiveResult {
    data object Accepted : ReceiveResult

    data object AlreadyPresent : ReceiveResult

    data class Rejected(
        val reason: ProtocolRejectionReason
    ) : ReceiveResult

    data class StorageFailure(
        val cause: Throwable? = null
    ) : ReceiveResult
}