package com.resilia.app.core.p2p.port

sealed interface StoreAcceptanceResult {
    data object Inserted : StoreAcceptanceResult

    data object AlreadyPresent : StoreAcceptanceResult

    data object IdConflict : StoreAcceptanceResult

    data class StorageFailure(
        val cause: Throwable? = null
    ) : StoreAcceptanceResult
}