package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ContentHasherTest {

    private val hasher = ContentHasher()

    @Test
    fun `mismo contenido con diferente orden de claves produce mismo hash`() {

        val first = createMessage(
            payloadFirst = true
        )

        val second = createMessage(
            payloadFirst = false
        )

        assertEquals(
            hasher.canonicalContent(first),
            hasher.canonicalContent(second)
        )

        assertEquals(
            hasher.hash(first),
            hasher.hash(second)
        )
    }

    @Test
    fun `contenido canonico no contiene signature`() {

        val message = createMessage(
            payloadFirst = true
        )

        val canonical = hasher.canonicalContent(message)

        assertFalse(
            canonical.contains("\"signature\"")
        )
    }

    private fun createMessage(
        payloadFirst: Boolean
    ): ResiliaMessage {

        val payload = if (payloadFirst) {
            buildJsonObject {
                put("b", 2)
                put("a", 1)
            }
        } else {
            buildJsonObject {
                put("a", 1)
                put("b", 2)
            }
        }

        return ResiliaMessage(
            protocolVersion = 1,
            id = "550e8400-e29b-41d4-a716-446655440000",
            originId = "android-a-8f42",
            type = ResiliaMessageType.SOS,
            priority = MessagePriority.P1,
            createdAt = "2026-10-31T14:00:00Z",
            expiresAt = "2026-10-31T18:00:00Z",
            maxHops = 5,
            payload = payload,
            signature = null
        )
    }
}