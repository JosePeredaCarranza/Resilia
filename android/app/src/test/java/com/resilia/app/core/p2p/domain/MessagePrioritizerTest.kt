package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test


class MessagePrioritizerTest {
    private val prioritizer = MessagePrioritizer()

    @Test
    fun `ordena mensajes de P1 a P5`() {
        val packets = listOf(
            createPacket("5", MessagePriority.P5),
            createPacket("2", MessagePriority.P2),
            createPacket("1", MessagePriority.P1),
            createPacket("4", MessagePriority.P4),
            createPacket("3", MessagePriority.P3)
        )

        val result = prioritizer.sort(packets)

        assertEquals(
            listOf(
                MessagePriority.P1,
                MessagePriority.P2,
                MessagePriority.P3,
                MessagePriority.P4,
                MessagePriority.P5
            ),
            result.map { it.message.priority }
        )
    }

    @Test
    fun `lista vacia devuelve lista vacia`() {
        val result = prioritizer.sort(emptyList())

        assertEquals(emptyList<ResiliaPacket>(), result)
    }

    @Test
    fun `mensajes con misma prioridad permanecen antes que prioridades menores`() {
        val packets = listOf(
            createPacket("1", MessagePriority.P2),
            createPacket("2", MessagePriority.P1),
            createPacket("3", MessagePriority.P1)
        )

        val result = prioritizer.sort(packets)

        assertEquals(
            listOf(
                MessagePriority.P1,
                MessagePriority.P1,
                MessagePriority.P2
            ),
            result.map { it.message.priority }
        )
    }

    private fun createPacket(
        id: String,
        priority: MessagePriority
    ): ResiliaPacket {
        val message = ResiliaMessage(
            protocolVersion = 1,
            id = id,
            originId = "android-a-8f42",
            type = ResiliaMessageType.SOS,
            priority = priority,
            createdAt = "2026-10-31T14:00:00Z",
            expiresAt = "2026-10-31T18:00:00Z",
            maxHops = 5,
            payload = buildJsonObject {},
            signature = null
        )

        return ResiliaPacket(
            message = message,
            transit = TransitMetadata(
                hopCount = 0
            )
        )
    }
}