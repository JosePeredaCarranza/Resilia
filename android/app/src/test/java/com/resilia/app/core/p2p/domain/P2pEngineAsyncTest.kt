package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.p2p.model.AckStatus
import com.resilia.app.core.p2p.model.AckType
import com.resilia.app.core.p2p.model.DiffFrame
import com.resilia.app.core.p2p.model.HelloFrame
import com.resilia.app.core.p2p.model.InventoryFrame
import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.p2p.model.P2pEnvelope
import com.resilia.app.core.p2p.model.P2pFrame
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.p2p.model.TransferFrame
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.P2pTransport
import com.resilia.app.core.p2p.port.StoreAcceptanceResult
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import com.resilia.app.p2p.transport.NearbySendWindow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class P2pEngineAsyncTest {
    private val clock = Clock.fixed(Instant.parse("2026-10-31T12:00:00Z"), ZoneOffset.UTC)
    private val hasher = ContentHasher()
    private val codec = P2pFrameCodec()
    private val packet = ResiliaPacket(
        message = ResiliaMessage(
            protocolVersion = 1,
            id = "550e8400-e29b-41d4-a716-446655440000",
            originId = "phone-a",
            type = ResiliaMessageType.SOS,
            priority = MessagePriority.P1,
            createdAt = "2026-10-31T11:00:00Z",
            expiresAt = "2026-10-31T13:00:00Z",
            maxHops = 1,
            payload = buildJsonObject { put("description", "Emergencia") },
            signature = null
        ),
        transit = TransitMetadata(hopCount = 0)
    )

    @Test
    fun acknowledgementWaitsForStorageAndConcurrentFramesAreSerialized() = runTest {
        val records = InMemoryMessageStore()
        val writeStarted = CompletableDeferred<Unit>()
        val commit = CompletableDeferred<Unit>()
        var writeAttempts = 0
        val waitingStore = object : MessageStore by records {
            override suspend fun acceptIncoming(
                packet: ResiliaPacket,
                contentHash: String,
                canonicalContent: String,
                receivedFrom: String,
                verification: SignatureVerification
            ): StoreAcceptanceResult {
                writeAttempts++
                writeStarted.complete(Unit)
                commit.await()
                return records.acceptIncoming(
                    packet, contentHash, canonicalContent, receivedFrom, verification
                )
            }
        }
        val sent = mutableListOf<P2pFrame>()
        val engine = engine(waitingStore) { frame ->
            sent.add(frame)
            true
        }
        val incoming = remote(TransferFrame(packet))

        val firstTransfer = launch { engine.onFrame(ENDPOINT, incoming) }
        writeStarted.await()
        val secondTransfer = launch(start = CoroutineStart.UNDISPATCHED) {
            engine.onFrame(ENDPOINT, incoming)
        }

        assertEquals(1, writeAttempts)
        assertTrue(sent.none { it is AckFrame })

        commit.complete(Unit)
        firstTransfer.join()
        secondTransfer.join()

        assertEquals(
            listOf(AckStatus.ACCEPTED, AckStatus.ALREADY_PRESENT),
            sent.filterIsInstance<AckFrame>().map { it.result }
        )
        assertEquals(1, records.size())
        assertEquals(1, records.packet(packet.message.id)?.transit?.hopCount)
    }

    @Test
    fun failedChannelSendLeavesMessagePendingForTheStablePeer() = runTest {
        val records = InMemoryMessageStore().apply { seed(packet, hasher) }
        var outgoing: TransferFrame? = null
        val engine = engine(records) { frame ->
            if (frame is TransferFrame) {
                assertEquals(1, records.pendingCount(REMOTE_SENDER))
                outgoing = frame
                false
            } else {
                true
            }
        }

        engine.onFrame(ENDPOINT, remote(DiffFrame(listOf(packet.message.id))))

        assertEquals(packet, outgoing?.packet)
        assertEquals(1, records.pendingCount(REMOTE_SENDER))
        assertEquals(0, records.pendingCount(ENDPOINT))
        assertFalse(records.wasAcknowledged(packet.message.id, REMOTE_SENDER))
    }

    @Test
    fun aStalledLinkDoesNotBlockAnotherPeer() = runTest {
        val blocked = CompletableDeferred<Unit>()
        val released = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val store = InMemoryMessageStore()
        val transport = object : P2pTransport {
            override suspend fun send(peerId: String, payload: ByteArray): Boolean {
                if (peerId == "slow") {
                    blocked.complete(Unit)
                    released.await()
                }
                sent += peerId
                return true
            }
        }
        val engine = P2pEngine("device-local", store, transport, InventoryPlanner(),
            MessagePrioritizer(), PropagationPolicy(clock), ReceiveMessageUseCase(store, hasher, PacketValidator(clock)))

        val slow = launch { engine.onConnected("slow") }
        blocked.await()
        engine.onConnected("healthy")
        assertEquals(listOf("healthy"), sent)
        released.complete(Unit)
        slow.join()
    }

    @Test
    fun aPeerIsOnlyReofferedMessagesItHasNotConfirmed() = runTest {
        val second = packet.copy(message = packet.message.copy(id = "550e8400-e29b-41d4-a716-446655440001"))
        val records = InMemoryMessageStore().apply {
            seed(packet, hasher)
            seed(second, hasher)
        }
        val sent = mutableListOf<P2pFrame>()
        val engine = engine(records) { frame ->
            sent += frame
            true
        }
        engine.onFrame(ENDPOINT, remote(DiffFrame(listOf(packet.message.id))))
        engine.onFrame(ENDPOINT, remote(AckFrame(packet.message.id, AckStatus.ACCEPTED, AckType.ACK_PEER)))
        sent.clear()

        engine.refreshPeer(ENDPOINT)

        val offered = sent.filterIsInstance<InventoryFrame>().flatMap { it.items }.map { it.id }
        assertEquals(listOf(second.message.id), offered)
    }

    @Test
    fun fullWindowResumesAtTheNextPageAndOffersANewSosBeforeTheBacklog() = runTest {
        val store = InMemoryMessageStore()
        val backlog = (1..301).map { number ->
            val id = "550e8400-e29b-41d4-a716-" + number.toString().padStart(12, '0')
            packet.copy(message = packet.message.copy(id = id, priority = MessagePriority.P2))
        }
        backlog.forEach { store.seed(it, hasher) }
        val window = NearbySendWindow()
        val inFlight = mutableListOf<Long>()
        val offered = mutableListOf<InventoryFrame>()
        var nextId = 0L
        val engine = engine(store) { frame ->
            if (frame !is InventoryFrame) true else {
                val id = ++nextId
                val priority = frame.items.any { it.priority == MessagePriority.P1 }
                window.reserve(id, ENDPOINT, priority, Long.MAX_VALUE, null).also { accepted ->
                    if (accepted) {
                        inFlight += id
                        offered += frame
                    }
                }
            }
        }
        assertEquals(6, offered.size)
        assertEquals(300, offered.sumOf { it.items.size })
        assertTrue(offered.last().hasMore)
        val firstIds = offered.flatMap { page -> page.items.map { it.id } }.toSet()

        store.seed(packet, hasher)
        val completed = inFlight.map { window.finish(it, ENDPOINT, success = true) }
        assertTrue(completed.any { it != null })
        engine.recoverPeer(ENDPOINT, emptySet())

        val last = offered.last()
        assertFalse(last.hasMore)
        assertEquals(packet.message.id, last.items.first().id)
        assertEquals((backlog.map { it.message.id }.toSet() - firstIds) + packet.message.id,
            last.items.map { it.id }.toSet())
        assertEquals(7, offered.size)
    }

    @Test
    fun priorityPageIsRequestedWithoutWaitingForLastPage() = runTest {
        val sent = mutableListOf<P2pFrame>()
        val engine = engine(InMemoryMessageStore()) { sent.add(it); true }
        val alert = InventoryItem(packet.message.id, "a".repeat(64), MessagePriority.P1)

        engine.onFrame(ENDPOINT, remote(InventoryFrame(listOf(alert), hasMore = true, cursor = "1")))

        val request = sent.filterIsInstance<DiffFrame>().single()
        assertEquals(listOf(alert.id), request.requestedIds)
    }

    @Test
    fun deliveryFailureRetriesOnlyTheAffectedTransferWithoutWaitingForRefresh() = runTest {
        val second = packet.copy(message = packet.message.copy(id = "550e8400-e29b-41d4-a716-446655440002"))
        val store = InMemoryMessageStore().apply {
            seed(packet, hasher)
            seed(second, hasher)
        }
        val sent = mutableListOf<P2pFrame>()
        val engine = engine(store) { sent.add(it); true }
        engine.onFrame(ENDPOINT, remote(DiffFrame(listOf(packet.message.id, second.message.id))))
        assertEquals(2, sent.filterIsInstance<TransferFrame>().size)
        sent.clear()

        engine.recoverPeer(ENDPOINT, setOf(packet.message.id))

        assertEquals(listOf(packet.message.id), sent.filterIsInstance<TransferFrame>().map { it.packet.message.id })
        assertEquals(2, store.pendingCount(REMOTE_SENDER))
    }

    @Test
    fun newHelloFromSameDeviceRepairsSessionAndIgnoresTheOldHello() = runTest {
        val store = InMemoryMessageStore()
        val sent = mutableListOf<P2pFrame>()
        val engine = engine(store) { sent.add(it); true }
        val newHello = remote(HelloFrame(listOf(1))).copy(sessionId = "550e8400-e29b-41d4-a716-446655440003")
        engine.onFrame(ENDPOINT, newHello)
        engine.onFrame(ENDPOINT, remote(HelloFrame(listOf(1))))

        engine.onFrame(ENDPOINT, newHello.copy(frame = TransferFrame(packet)))

        assertEquals(1, store.size())
        assertEquals(AckStatus.ACCEPTED, sent.filterIsInstance<AckFrame>().single().result)
    }

    private suspend fun engine(
        store: MessageStore,
        send: (P2pFrame) -> Boolean
    ): P2pEngine {
        val transport = object : P2pTransport {
            override suspend fun send(peerId: String, payload: ByteArray): Boolean =
                send(codec.decode(payload).frame)
        }
        val engine = P2pEngine(
            localSenderId = "phone-b",
            messageStore = store,
            transport = transport,
            inventoryPlanner = InventoryPlanner(),
            messagePrioritizer = MessagePrioritizer(),
            propagationPolicy = PropagationPolicy(clock),
            receiveMessageUseCase = ReceiveMessageUseCase(store, hasher, PacketValidator(clock))
        )
        engine.onConnected(ENDPOINT)
        engine.onFrame(ENDPOINT, remote(HelloFrame(listOf(1))))
        return engine
    }

    private fun remote(frame: P2pFrame) = P2pEnvelope(
        protocolVersion = 1,
        sessionId = "550e8400-e29b-41d4-a716-446655440001",
        senderId = REMOTE_SENDER,
        frame = frame
    )

    private companion object {
        const val ENDPOINT = "nearby-a"
        const val REMOTE_SENDER = "phone-a"
    }
}
