package com.resilia.app.core.protocol.model

import com.resilia.app.core.protocol.serialization.ResiliaJson
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ResiliaPacketSerializationTest {

    private val exampleJson = """
        {
          "message": {
            "protocol_version": 1,
            "id": "550e8400-e29b-41d4-a716-446655440000",
            "origin_id": "android-a-8f42",
            "type": "SOS",
            "priority": "P1",
            "created_at": "2026-10-25T15:30:00Z",
            "expires_at": "2026-10-26T15:30:00Z",
            "max_hops": 8,
            "payload": {
              "description": "Persona necesita asistencia",
              "building": "Facultad X",
              "floor": 3,
              "location": null
            },
            "signature": null
          },
          "transit": {
            "hop_count": 0
          }
        }
    """.trimIndent()

    @Test
    fun `serializacion conserva el mensaje original`() {
        val packet = ResiliaJson.decodePacket(exampleJson)

        assertEquals(ResiliaMessageType.SOS, packet.message.type)
        assertEquals(MessagePriority.P1, packet.message.priority)
        assertEquals(0, packet.transit.hopCount)

        val encoded = ResiliaJson.encodePacket(packet)
        val decodedAgain = ResiliaJson.decodePacket(encoded)

        assertEquals(packet, decodedAgain)

        val encodedMessage = ResiliaJson.codec
            .parseToJsonElement(encoded)
            .jsonObject["message"]!!
            .jsonObject

        assertEquals(JsonNull, encodedMessage["signature"])
    }

    @Test
    fun `cambiar saltos no modifica el mensaje original`() {
        val original = ResiliaJson.decodePacket(exampleJson)

        val forwarded = original.copy(
            transit = TransitMetadata(hopCount = 1)
        )

        assertEquals(original.message, forwarded.message)
        assertEquals(1, forwarded.transit.hopCount)
    }
}