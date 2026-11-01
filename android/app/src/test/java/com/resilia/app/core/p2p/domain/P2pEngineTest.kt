package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.fake.FakeP2pTransport
import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class P2pEngineTest {

    private val clock = Clock.fixed(
        Instant.parse("2026-10-31T12:00:00Z"),
        ZoneOffset.UTC
    )

    private val hasher = ContentHasher()

    @Test
    fun messageTravelsFromAToBToC() {

        val storeA = InMemoryMessageStore()
        val storeB = InMemoryMessageStore()
        val storeC = InMemoryMessageStore()

        val transportA =
            FakeP2pTransport("A")

        val transportB =
            FakeP2pTransport("B")

        val transportC =
            FakeP2pTransport("C")

        val engineA =
            createEngine(
                storeA,
                transportA
            )

        val engineB =
            createEngine(
                storeB,
                transportB
            )

        val engineC =
            createEngine(
                storeC,
                transportC
            )

        transportA.connect("B") { from, frame ->
            engineB.onFrame(from, frame)
        }

        transportB.connect("A") { from, frame ->
            engineA.onFrame(from, frame)
        }

        transportB.connect("C") { from, frame ->
            engineC.onFrame(from, frame)
        }

        transportC.connect("B") { from, frame ->
            engineB.onFrame(from, frame)
        }

        val original = packet()

        storeA.seed(
            original,
            hasher
        )

        // B encuentra a A.
        engineB.onConnected("A")

        val packetAtB =
            storeB.packet(
                original.message.id
            )

        assertEquals(
            1,
            packetAtB?.transit?.hopCount
        )

        assertEquals(
            original.message,
            packetAtB?.message
        )

        assertTrue(
            storeA.wasAcknowledged(
                original.message.id,
                "B"
            )
        )

        // C encuentra a B.
        engineC.onConnected("B")

        val packetAtC =
            storeC.packet(
                original.message.id
            )

        assertEquals(
            2,
            packetAtC?.transit?.hopCount
        )

        assertEquals(
            original.message,
            packetAtC?.message
        )

        assertEquals(
            0,
            storeA.packet(
                original.message.id
            )?.transit?.hopCount
        )

        assertTrue(
            storeB.wasAcknowledged(
                original.message.id,
                "C"
            )
        )
    }

    @Test
    fun missingAckKeepsMessagePendingAndRetriesWithoutDuplicate() {

        val storeA = InMemoryMessageStore()
        val storeB = InMemoryMessageStore()

        val transportA =
            FakeP2pTransport("A")

        val transportB =
            FakeP2pTransport("B")

        val engineA =
            createEngine(
                storeA,
                transportA
            )

        val engineB =
            createEngine(
                storeB,
                transportB
            )

        transportA.connect("B") { from, frame ->
            engineB.onFrame(from, frame)
        }

        transportB.connect("A") { from, frame ->
            engineA.onFrame(from, frame)
        }

        val original = packet()

        storeA.seed(
            original,
            hasher
        )

        transportB.failNextAckTo("A")

        engineB.onConnected("A")

        assertEquals(
            1,
            storeB.size()
        )

        assertEquals(
            1,
            storeA.pendingCount("B")
        )

        assertFalse(
            storeA.wasAcknowledged(
                original.message.id,
                "B"
            )
        )

        engineA.retryPending("B")

        assertEquals(
            1,
            storeB.size()
        )

        assertEquals(
            0,
            storeA.pendingCount("B")
        )

        assertTrue(
            storeA.wasAcknowledged(
                original.message.id,
                "B"
            )
        )
    }

    @Test
    fun storageFailureDoesNotProduceSuccessfulAck() {

        val storeA = InMemoryMessageStore()
        val storeB = InMemoryMessageStore()

        val transportA =
            FakeP2pTransport("A")

        val transportB =
            FakeP2pTransport("B")

        val engineA =
            createEngine(
                storeA,
                transportA
            )

        val engineB =
            createEngine(
                storeB,
                transportB
            )

        transportA.connect("B") { from, frame ->
            engineB.onFrame(from, frame)
        }

        transportB.connect("A") { from, frame ->
            engineA.onFrame(from, frame)
        }

        val original = packet()

        storeA.seed(
            original,
            hasher
        )

        storeB.failNextWrite()

        engineB.onConnected("A")

        assertEquals(
            0,
            storeB.size()
        )

        assertEquals(
            1,
            storeA.pendingCount("B")
        )

        val acks =
            transportB
                .framesSentTo("A")
                .filterIsInstance<AckFrame>()

        assertTrue(
            acks.isEmpty()
        )
    }

    private fun createEngine(
        store: InMemoryMessageStore,
        transport: FakeP2pTransport
    ): P2pEngine {

        val validator =
            PacketValidator(clock)

        val receiver =
            ReceiveMessageUseCase(
                messageStore = store,
                contentHasher = hasher,
                packetValidator = validator
            )

        return P2pEngine(
            messageStore = store,
            transport = transport,
            inventoryPlanner =
                InventoryPlanner(),
            messagePrioritizer =
                MessagePrioritizer(),
            propagationPolicy =
                PropagationPolicy(clock),
            receiveMessageUseCase =
                receiver
        )
    }

    private fun packet(): ResiliaPacket {
        return ResiliaPacket(
            message = ResiliaMessage(
                protocolVersion = 1,
                id =
                    "550e8400-e29b-41d4-a716-446655440000",
                originId = "A",
                type =
                    ResiliaMessageType.SOS,
                priority =
                    MessagePriority.P1,
                createdAt =
                    "2026-10-31T11:00:00Z",
                expiresAt =
                    "2026-10-31T13:00:00Z",
                maxHops = 5,
                payload = buildJsonObject {
                    put(
                        "message",
                        "Emergency"
                    )
                },
                signature = null
            ),
            transit =
                TransitMetadata(
                    hopCount = 0
                )
        )
    }
}