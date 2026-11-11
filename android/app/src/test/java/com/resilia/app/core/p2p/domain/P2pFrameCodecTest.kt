package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.*
import com.resilia.app.core.protocol.model.MessagePriority
import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.StandardCharsets

class P2pFrameCodecTest {

    private val codec = P2pFrameCodec()

    private val session =
        "041d63f9-92e8-4230-9dd4-4497cd0e255e"

    private fun uuid(n: Int): String =
        "550e8400-e29b-41d4-a716-%012x".format(n)

    private fun envelope(
        frame: P2pFrame
    ) = P2pEnvelope(
        protocolVersion = 1,
        sessionId = session,
        senderId = "android-a",
        frame = frame
    )

    @Test
    fun helloRoundTripUsesContractFieldNames() {
        val original = envelope(
            HelloFrame(listOf(1))
        )

        val bytes = codec.encode(original)

        val raw = String(
            bytes,
            StandardCharsets.UTF_8
        )

        assertTrue(
            raw.contains("\"protocol_version\":1")
        )

        assertTrue(
            raw.contains("\"supported_versions\":[1]")
        )

        assertEquals(
            original,
            codec.decode(bytes)
        )
    }

    @Test
    fun inventoryRoundTripPreservesContentHashAndPriority() {
        val frame = InventoryFrame(
            items = listOf(
                InventoryItem(
                    uuid(1),
                    "a".repeat(64),
                    MessagePriority.P1
                )
            ),
            hasMore = false,
            cursor = null
        )

        assertEquals(
            frame,
            codec.decode(
                codec.encode(envelope(frame))
            ).frame
        )
    }

    @Test
    fun updateRoundTripAnnouncesReceiptMessageIds() {
        val frame = UpdateFrame(
            listOf(uuid(8), uuid(9))
        )

        assertEquals(
            frame,
            codec.decode(
                codec.encode(envelope(frame))
            ).frame
        )
    }

    @Test
    fun diffWithMoreThan50IdsCannotBeEncoded() {
        val frame = DiffFrame(
            (1..51).map(::uuid)
        )

        assertThrows(
            IllegalArgumentException::class.java
        ) {
            codec.encode(envelope(frame))
        }
    }

    @Test
    fun updateWithMoreThan50IdsCannotBeEncoded() {
        val frame = UpdateFrame(
            (1..51).map(::uuid)
        )

        assertThrows(
            IllegalArgumentException::class.java
        ) {
            codec.encode(envelope(frame))
        }
    }

    @Test
    fun invalidUtf8AndUnknownVersionAreRejected() {
        assertNull(
            codec.decodeOrNull(
                byteArrayOf(
                    0xC3.toByte(),
                    0x28
                )
            )
        )

        val valid = String(
            codec.encode(
                envelope(HelloFrame(listOf(1)))
            ),
            Charsets.UTF_8
        )

        val invalid = valid.replace(
            "\"protocol_version\":1",
            "\"protocol_version\":2"
        )

        assertNull(
            codec.decodeOrNull(
                invalid.toByteArray(Charsets.UTF_8)
            )
        )
    }
}