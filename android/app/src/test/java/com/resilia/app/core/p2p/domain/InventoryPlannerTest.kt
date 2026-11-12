package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.protocol.model.MessagePriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryPlannerTest {
    private val planner = InventoryPlanner()

    @Test
    fun `solicita mensaje que no existe localmente`() {
        val local = listOf(
            item("A", "hash-a")
        )

        val remote = listOf(
            item("A", "hash-a"),
            item("B", "hash-b")
        )

        val result = planner.compare(
            localInventory = local,
            remoteInventory = remote
        )

        assertEquals(
            listOf("B"),
            result.missingMessageIds
        )

        assertTrue(
            result.conflictingMessageIds.isEmpty()
        )
    }

    @Test
    fun `no solicita mensaje con mismo id y mismo hash`() {
        val local = listOf(
            item("A", "hash-a")
        )

        val remote = listOf(
            item("A", "hash-a")
        )

        val result = planner.compare(
            localInventory = local,
            remoteInventory = remote
        )

        assertTrue(
            result.missingMessageIds.isEmpty()
        )

        assertTrue(
            result.conflictingMessageIds.isEmpty()
        )
    }

    @Test
    fun `detecta conflicto cuando mismo id tiene diferente hash`() {
        val local = listOf(
            item("A", "hash-original")
        )

        val remote = listOf(
            item("A", "hash-diferente")
        )

        val result = planner.compare(
            localInventory = local,
            remoteInventory = remote
        )

        assertTrue(
            result.missingMessageIds.isEmpty()
        )

        assertEquals(
            listOf("A"),
            result.conflictingMessageIds
        )
    }

    @Test
    fun `distingue mensajes faltantes conocidos y conflictivos`() {
        val local = listOf(
            item("A", "hash-a"),
            item("B", "hash-b"),
            item("D", "hash-d")
        )

        val remote = listOf(
            item("A", "hash-a"),
            item("B", "otro-hash-b"),
            item("C", "hash-c"),
            item("D", "hash-d"),
            item("E", "hash-e")
        )

        val result = planner.compare(
            localInventory = local,
            remoteInventory = remote
        )

        assertEquals(
            listOf("C", "E"),
            result.missingMessageIds
        )

        assertEquals(
            listOf("B"),
            result.conflictingMessageIds
        )
    }

    private fun item(
        id: String,
        contentHash: String
    ): InventoryItem {
        return InventoryItem(
            id = id,
            contentHash = contentHash,
            priority = MessagePriority.P1
        )
    }
}