package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class PropagationPolicyTest {
    private val currentTime =
        Instant.parse("2026-10-31T15:00:00Z")

    private val clock =
        Clock.fixed(currentTime, ZoneOffset.UTC)

    private val policy =
        PropagationPolicy(clock)

    private fun createPacket(
        expiresAt: String,
        hopCount: Int,
        maxHops: Int
    ): ResiliaPacket {

        val message = ResiliaMessage(
            protocolVersion = 1,
            id = "550e8400-e29b-41d4-a716-446655440000",
            originId = "android-a-8f42",
            type = ResiliaMessageType.SOS,
            priority = MessagePriority.P1,
            createdAt = "2026-10-31T14:00:00Z",
            expiresAt = expiresAt,
            maxHops = maxHops,
            payload = buildJsonObject {
                put(
                    "description",
                    "Persona necesita asistencia"
                )
            },
            signature = null
        )

        return ResiliaPacket(
            message = message,
            transit = TransitMetadata(
                hopCount = hopCount
            )
        )
    }

    @Test
    fun `permite retransmitir mensaje vigente con saltos disponibles`() {
        val packet = createPacket(
            expiresAt = "2026-10-31T16:00:00Z",
            hopCount = 1,
            maxHops = 3
        )
        val result = policy.evaluate(packet)

        assertEquals(
            PropagationDecision.ALLOWED,
            result
        )
    }

    @Test
    fun `bloquea mensaje expirado`() {
        val packet = createPacket(
            expiresAt = "2026-10-31T14:00:00Z",
            hopCount = 1,
            maxHops = 3
        )

        val result = policy.evaluate(packet)

        assertEquals(
            PropagationDecision.EXPIRED,
            result
        )
    }

    @Test
    fun `considera expirado mensaje cuya expiracion coincide con hora actual`() {
        val packet = createPacket(
            expiresAt = "2026-10-31T15:00:00Z",
            hopCount = 1,
            maxHops = 3
        )

        val result = policy.evaluate(packet)

        assertEquals(
            PropagationDecision.EXPIRED,
            result
        )
    }

    @Test
    fun `bloquea mensaje que alcanzo limite de saltos`() {
        val packet = createPacket(
            expiresAt = "2026-10-31T16:00:00Z",
            hopCount = 3,
            maxHops = 3
        )

        val result = policy.evaluate(packet)

        assertEquals(
            PropagationDecision.HOP_LIMIT_REACHED,
            result
        )
    }

    @Test
    fun `preparar retransmision incrementa salto sin modificar paquete original`() {
        val original = createPacket(
            expiresAt = "2026-10-31T16:00:00Z",
            hopCount = 1,
            maxHops = 3
        )

        val forwarded = policy.prepareForForward(original)

        assertEquals(
            1,
            original.transit.hopCount
        )

        assertEquals(
            2,
            forwarded.transit.hopCount
        )

        assertEquals(
            original.message,
            forwarded.message
        )
    }
}