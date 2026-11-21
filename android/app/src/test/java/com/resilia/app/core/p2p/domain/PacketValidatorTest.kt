package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class PacketValidatorTest {

    private val clock = Clock.fixed(
        Instant.parse("2026-10-31T12:00:00Z"),
        ZoneOffset.UTC
    )

    private val validator =
        PacketValidator(clock)

    @Test
    fun validPacketReturnsNull() {
        assertNull(
            validator.validate(
                packet()
            )
        )
    }

    @Test
    fun unsupportedVersionIsRejected() {
        val packet = packet(
            protocolVersion = 2
        )

        assertEquals(
            ProtocolRejectionReason.UNSUPPORTED_VERSION,
            validator.validate(packet)
        )
    }

    @Test
    fun expiredPacketIsRejected() {
        val packet = packet(
            expiresAt = "2026-10-31T11:59:59Z"
        )

        assertEquals(
            ProtocolRejectionReason.EXPIRED,
            validator.validate(packet)
        )
    }

    @Test
    fun hopGreaterThanMaximumIsRejected() {
        val packet = packet(
            hopCount = 6,
            maxHops = 5
        )

        assertEquals(
            ProtocolRejectionReason.HOP_LIMIT,
            validator.validate(packet)
        )
    }

    @Test
    fun incomingHopEqualToMaximumWouldExceedTheLimit() {
        val packet = packet(
            hopCount = 5,
            maxHops = 5
        )

        assertEquals(
            ProtocolRejectionReason.HOP_LIMIT,
            validator.validate(packet)
        )
    }

    @Test
    fun firstHopIsAllowedWhenMaximumIsOne() {
        assertNull(validator.validate(packet(hopCount = 0, maxHops = 1)))
    }

    @Test
    fun invalidUuidIsRejected() {
        val packet = packet(
            id = "not-a-uuid"
        )

        assertEquals(
            ProtocolRejectionReason.INVALID_FORMAT,
            validator.validate(packet)
        )
    }

    private fun packet(
        id: String =
            "550e8400-e29b-41d4-a716-446655440000",
        protocolVersion: Int = 1,
        expiresAt: String =
            "2026-10-31T13:00:00Z",
        hopCount: Int = 1,
        maxHops: Int = 5
    ): ResiliaPacket {

        return ResiliaPacket(
            message = ResiliaMessage(
                protocolVersion = protocolVersion,
                id = id,
                originId = "phone-a",
                type = ResiliaMessageType.SOS,
                priority = MessagePriority.P1,
                createdAt =
                    "2026-10-31T11:00:00Z",
                expiresAt = expiresAt,
                maxHops = maxHops,
                payload = buildJsonObject {
                    put("description", "SOS")
                },
                signature = null
            ),
            transit = TransitMetadata(
                hopCount = hopCount
            )
        )
    }
}
