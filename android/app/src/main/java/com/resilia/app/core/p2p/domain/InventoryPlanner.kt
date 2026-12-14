package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.InventoryComparison
import com.resilia.app.core.p2p.model.InventoryItem

class InventoryPlanner {
    /**
     * Compara la lista de mensajes del otro teléfono con la lista local. Separa los que faltan de
     * los que tienen el mismo identificador pero distinto contenido.
     *
     * @param localInventory Identificadores y huellas de los mensajes guardados en este teléfono.
     * @param remoteInventory Lista de mensajes anunciados por el otro teléfono.
     * @return Los identificadores que faltan y los que tienen contenido distinto.
     */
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