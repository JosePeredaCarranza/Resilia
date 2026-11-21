package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.fake.FakeP2pTransport
import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.*
import com.resilia.app.core.protocol.model.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class P2pEngineTest {

    @Test
    fun newMessagesAreExchangedWithoutDisconnectingThePeer() = runTest {
        val a = device("A")
        val b = device("B")
        connect(a, b)
        val packet = sos()
        a.store.acceptIncoming(packet, hasher.hash(packet.message), hasher.canonicalContent(packet.message),
            "local", SignatureVerification.UNVERIFIED)
        a.engine.refreshPeer("B")
        pump(a, b)
        assertEquals(packet.message, b.store.getPackets(listOf(packet.message.id)).single().message)
        a.engine.refreshPeer("B")
        b.engine.refreshPeer("A")
        pump(a, b)
        assertEquals(1, b.store.getInventory().size)
    }

    private val clock = Clock.fixed(
        Instant.parse("2026-10-31T12:00:00Z"),
        ZoneOffset.UTC
    )

    private val hasher = ContentHasher()

    private data class Device(
        val store: InMemoryMessageStore,
        val transport: FakeP2pTransport,
        val engine: P2pEngine
    )

    private fun device(
        id: String,
        resolvedIds: Set<String> = emptySet(),
        trustedReceiptIds: Set<String> = emptySet(),
        endpointId: String = id,
        store: InMemoryMessageStore = InMemoryMessageStore()
    ): Device {
        val transport = FakeP2pTransport(endpointId)

        val engine = P2pEngine(
            localSenderId = id,
            messageStore = store,
            transport = transport,
            inventoryPlanner = InventoryPlanner(),
            messagePrioritizer = MessagePrioritizer(),
            propagationPolicy = PropagationPolicy(clock) {
                it in resolvedIds
            },
            receiveMessageUseCase = ReceiveMessageUseCase(
                store,
                hasher,
                PacketValidator(clock)
            ) { message ->
                if (message.id in trustedReceiptIds) SignatureVerification.VERIFIED_AUTHORIZED
                else SignatureVerification.UNVERIFIED_KEY
            }
        )

        transport.bind(engine::onBytes)

        return Device(store, transport, engine)
    }

    private suspend fun connect(a: Device, b: Device) {
        a.transport.connect(b.transport)

        a.engine.onConnected(b.transport.endpointId)
        b.engine.onConnected(a.transport.endpointId)

        pump(a, b)
    }

    private suspend fun pump(vararg devices: Device) {
        repeat(20000) {
            val delivered = devices.count {
                it.transport.deliverOne()
            }

            if (delivered == 0) return
        }

        fail("El intercambio no terminó en 20000 iteraciones")
    }

    private fun uuid(index: Int): String =
        "550e8400-e29b-41d4-a716-%012x".format(index)

    private fun sos(
        id: String = uuid(1),
        priority: MessagePriority = MessagePriority.P1,
        hops: Int = 0
    ): ResiliaPacket = ResiliaPacket(
        message = ResiliaMessage(
            protocolVersion = 1,
            id = id,
            originId = "A",
            type = ResiliaMessageType.SOS,
            priority = priority,
            createdAt = "2026-10-31T11:00:00Z",
            expiresAt = "2026-10-31T13:00:00Z",
            maxHops = 5,
            payload = buildJsonObject {
                put("description", "Emergencia")
            },
            signature = null
        ),
        transit = TransitMetadata(
            hopCount = hops
        )
    )

    private fun receipt(
        id: String,
        sosId: String
    ): ResiliaPacket = ResiliaPacket(
        message = ResiliaMessage(
            protocolVersion = 1,
            id = id,
            originId = "resilia-unmsm-01",
            type = ResiliaMessageType.DELIVERY_RECEIPT,
            priority = MessagePriority.P3,
            createdAt = "2026-10-31T11:30:00Z",
            expiresAt = "2026-10-31T13:00:00Z",
            maxHops = 5,
            payload = buildJsonObject {
                put("message_id", sosId)
                put("receiver_id", "resilia-unmsm-01")
                put("scope", "ACK_NODE")
                put("accepted_at", "2026-10-31T11:30:00Z")
                put("receipt_id", uuid(800))
            },
            signature = MessageSignature(SignatureAlgorithm.ED25519, "test-key", "A".repeat(86))
        ),
        transit = TransitMetadata(hopCount = 0)
    )

    @Test
    fun messageTravelsFromAToBToC() = runTest {
        val a = device("A")
        val b = device("B")
        val c = device("C")

        val original = sos()
        a.store.seed(original, hasher)

        connect(a, b)

        assertEquals(
            1,
            b.store.packet(original.message.id)
                ?.transit?.hopCount
        )

        assertEquals(
            original.message,
            b.store.packet(original.message.id)
                ?.message
        )

        assertTrue(
            a.store.wasAcknowledged(
                original.message.id,
                "B"
            )
        )

        connect(b, c)

        assertEquals(
            2,
            c.store.packet(original.message.id)
                ?.transit?.hopCount
        )

        assertEquals(
            original.message,
            c.store.packet(original.message.id)
                ?.message
        )

        assertTrue(
            b.store.wasAcknowledged(
                original.message.id,
                "C"
            )
        )

        assertEquals(
            0,
            a.store.packet(original.message.id)
                ?.transit?.hopCount
        )
    }

    @Test
    fun missingAckKeepsMessagePendingAndRetriesWithoutDuplicate() = runTest {
        val a = device("A")
        val b = device("B")

        val packet = sos()
        a.store.seed(packet, hasher)

        b.transport.dropNextAck()

        connect(a, b)

        assertEquals(1, b.store.size())
        assertEquals(1, a.store.pendingCount("B"))

        assertFalse(
            a.store.wasAcknowledged(
                packet.message.id,
                "B"
            )
        )

        a.engine.retryPending("B")
        pump(a, b)

        assertEquals(1, b.store.size())
        assertEquals(0, a.store.pendingCount("B"))

        assertTrue(
            a.store.wasAcknowledged(
                packet.message.id,
                "B"
            )
        )
    }

    @Test
    fun reconnectWithNewEndpointsRetriesPendingAfterLostAck() = runTest {
        val a = device("A")
        val b = device("B")

        val packet = sos()
        a.store.seed(packet, hasher)

        b.transport.dropNextAck()
        connect(a, b)

        assertEquals(1, a.store.pendingCount("B"))

        a.transport.disconnect("B")
        a.engine.onDisconnected("B")
        b.engine.onDisconnected("A")

        val restartedA = device("A", endpointId = "endpoint-a2", store = a.store)
        val restartedB = device("B", endpointId = "endpoint-b2", store = b.store)
        connect(restartedA, restartedB)

        assertEquals(1, b.store.size())
        assertEquals(0, a.store.pendingCount("B"))

        assertTrue(
            a.store.wasAcknowledged(
                packet.message.id,
                "B"
            )
        )
    }

    @Test
    fun storageFailureDoesNotProduceSuccessfulAck() = runTest {
        val a = device("A")
        val b = device("B")

        val packet = sos()
        a.store.seed(packet, hasher)

        b.store.failNextWrite()

        connect(a, b)

        assertEquals(0, b.store.size())
        assertEquals(1, a.store.pendingCount("B"))

        assertTrue(
            b.transport.sentFrames().none {
                it.frame is AckFrame
            }
        )
    }

    @Test
    fun helloBeforeOnConnectedIsBufferedAndExchangeCompletes() = runTest {
        val a = device("A")
        val b = device("B")

        val packet = sos()
        a.store.seed(packet, hasher)

        a.transport.connect(b.transport)
        a.engine.onConnected("B")

        // HELLO llega a B antes de onConnected.
        assertTrue(b.transport.deliverOne())

        b.engine.onConnected("A")
        pump(a, b)

        assertEquals(1, b.store.size())

        assertTrue(
            a.store.wasAcknowledged(
                packet.message.id,
                "B"
            )
        )
    }

    @Test
    fun ackFromDifferentSessionCannotClearPending() = runTest {
        val a = device("A")
        val b = device("B")

        val packet = sos()
        a.store.seed(packet, hasher)

        b.transport.dropNextAck()
        connect(a, b)

        assertEquals(1, a.store.pendingCount("B"))

        a.engine.onFrame(
            "B",
            P2pEnvelope(
                protocolVersion = 1,
                sessionId = uuid(900),
                senderId = "B",
                frame = AckFrame(
                    packet.message.id,
                    AckStatus.ACCEPTED,
                    AckType.ACK_PEER
                )
            )
        )

        assertEquals(1, a.store.pendingCount("B"))

        assertFalse(
            a.store.wasAcknowledged(
                packet.message.id,
                "B"
            )
        )
    }

    @Test
    fun inventoryWithMultiplePagesRequestsP1BeforeP5() = runTest {
        val a = device("A")
        val b = device("B")

        repeat(50) { i ->
            a.store.seed(
                sos(
                    uuid(i + 1),
                    MessagePriority.P5
                ),
                hasher
            )
        }

        val urgent = sos(
            uuid(100),
            MessagePriority.P1
        )

        a.store.seed(urgent, hasher)

        connect(a, b)

        assertEquals(51, b.store.size())

        val transfers = a.transport.sentFrames()
            .map { it.frame }
            .filterIsInstance<TransferFrame>()

        assertEquals(51, transfers.size)

        assertEquals(
            urgent.message.id,
            transfers.first().packet.message.id
        )

        assertTrue(
            a.transport.sentFrames()
                .map { it.frame }
                .filterIsInstance<InventoryFrame>()
                .size >= 2
        )
    }

    @Test
    fun updateAnnouncesReceiptAndReceiverRequestsItByDiff() = runTest {
        val receiptId = uuid(700)

        val a = device("A")
        val b = device(
            "B",
            trustedReceiptIds = setOf(receiptId)
        )

        connect(a, b)

        // Inyectamos un comprobante simulado.
        // No estamos implementando el Nodo real.
        val receipt = receipt(
            receiptId,
            uuid(1)
        )

        a.store.seed(receipt, hasher)

        a.engine.announceReceipts("B")
        pump(a, b)

        assertEquals(
            receipt.message,
            b.store.packet(receiptId)?.message
        )

        assertTrue(
            a.store.wasAcknowledged(
                receiptId,
                "B"
            )
        )

        assertTrue(
            a.transport.sentFrames().any {
                (it.frame as? UpdateFrame)
                    ?.knownReceipts
                    ?.contains(receiptId) == true
            }
        )

        assertTrue(
            b.transport.sentFrames().any {
                (it.frame as? DiffFrame)
                    ?.requestedIds
                    ?.contains(receiptId) == true
            }
        )
    }

    @Test
    fun receiptIsRejectedWithoutAuthenticatedReceiptPolicy() = runTest {
        val a = device("A")
        val b = device("B")

        val receipt = receipt(
            uuid(701),
            uuid(1)
        )

        a.store.seed(receipt, hasher)

        connect(a, b)

        assertNull(
            b.store.packet(receipt.message.id)
        )

        assertFalse(
            a.store.wasAcknowledged(
                receipt.message.id,
                "B"
            )
        )
    }

    @Test
    fun resolvedMessageIsNotAdvertisedWhenPolicySaysResolved() = runTest {
        val packet = sos()

        val a = device(
            "A",
            resolvedIds = setOf(packet.message.id)
        )

        val b = device("B")

        a.store.seed(packet, hasher)
        connect(a, b)

        assertEquals(0, b.store.size())
    }
}
