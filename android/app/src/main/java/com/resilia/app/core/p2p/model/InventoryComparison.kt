package com.resilia.app.core.p2p.model

data class InventoryComparison(
    val missingMessageIds: List<String>,
    val conflictingMessageIds: List<String>
)
