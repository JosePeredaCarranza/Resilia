package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.InventoryComparison
import com.resilia.app.core.p2p.model.InventoryItem

class InventoryPlanner {
    fun compare(
        localInventory: Collection<InventoryItem>,
        remoteInventory: Collection<InventoryItem>
    ): InventoryComparison {

        val localById = localInventory.associateBy { item ->
            item.id
        }

        val missingMessageIds = mutableListOf<String>()
        val conflictingMessageIds = mutableListOf<String>()

        remoteInventory.forEach { remoteItem ->

            val localItem = localById[remoteItem.id]

            if (localItem == null) {
                missingMessageIds.add(remoteItem.id)
            } else if (localItem.contentHash != remoteItem.contentHash) {
                conflictingMessageIds.add(remoteItem.id)
            }
        }

        return InventoryComparison(
            missingMessageIds = missingMessageIds.distinct(),
            conflictingMessageIds = conflictingMessageIds.distinct()
        )
    }
}