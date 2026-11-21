package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.p2p.model.AckStatus
import com.resilia.app.core.p2p.model.DiffFrame
import com.resilia.app.core.p2p.model.HelloFrame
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
