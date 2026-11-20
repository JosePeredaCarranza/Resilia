package com.resilia.app.core.p2p.domain

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.DiffFrame
import com.resilia.app.core.p2p.model.HelloFrame
import com.resilia.app.core.p2p.model.P2pEnvelope
import com.resilia.app.core.p2p.model.TransferFrame
import com.resilia.app.core.p2p.port.P2pTransport
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.MessageMapper
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class P2pRoomHopTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val clock = Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC)

    @Test
    fun eachEngineTransferAddsOneHopOnlyWhenRoomStoresIt() = runBlocking {
        withDatabase { dbB ->
            withDatabase { dbC ->
                val repositoryB = MessageRepository(dbB.messageDao())
                val repositoryC = MessageRepository(dbC.messageDao())
                val original = packet(maxHops = 2)
                val id = original.message.id

                val fromA = checkNotNull(transferFrom(original))
                assertEquals(original, fromA)
                assertEquals(DeduplicationResult.ACCEPTED, repositoryB.receivePeerPacket(fromA, "A", NOW))

                val storedByB = checkNotNull(repositoryB.getPacketById(id))
                assertEquals(1, storedByB.transit.hopCount)
                assertEquals(original.message, storedByB.message)

                val fromB = checkNotNull(transferFrom(storedByB))
                assertEquals(storedByB, fromB)
                assertEquals(DeduplicationResult.ACCEPTED, repositoryC.receivePeerPacket(fromB, "B", NOW))

                val storedByC = checkNotNull(repositoryC.getPacketById(id))
                assertEquals(2, storedByC.transit.hopCount)
                assertEquals(original.message, storedByC.message)
                assertNull(transferFrom(storedByC))
                val pendingForNode = dbC.messageDao().getPendingForNodeBatch(NOW)
                assertEquals(storedByC, MessageMapper.toPacket(pendingForNode.single()))

                assertEquals(
                    DeduplicationResult.ALREADY_PRESENT,
                    repositoryC.receivePeerPacket(fromA, "A", NOW)
                )
                assertEquals(1, repositoryC.getPacketById(id)?.transit?.hopCount)
            }
        }
    }

    @Test
    fun roomAcceptsTheFirstHopWhenMaximumIsOne() = runBlocking {
        withDatabase { db ->
            val repository = MessageRepository(db.messageDao())
            val fromA = checkNotNull(transferFrom(packet(maxHops = 1)))

            assertEquals(DeduplicationResult.ACCEPTED, repository.receivePeerPacket(fromA, "A", NOW))

            val stored = checkNotNull(repository.getPacketById(fromA.message.id))
            assertEquals(1, stored.transit.hopCount)
            assertNull(transferFrom(stored))
        }
    }

    private suspend fun withDatabase(block: suspend (ResiliaDatabase) -> Unit) {
        val database = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        try {
            block(database)
        } finally {
            database.close()
        }
    }

    private suspend fun transferFrom(packet: ResiliaPacket): ResiliaPacket? {
        val hasher = ContentHasher()
        val store = InMemoryMessageStore().apply { seed(packet, hasher) }
        val codec = P2pFrameCodec()
        var outgoing: ResiliaPacket? = null
        val transport = object : P2pTransport {
            override suspend fun send(peerId: String, payload: ByteArray): Boolean {
                val frame = codec.decode(payload).frame
                if (frame is TransferFrame) outgoing = frame.packet
                return true
            }
        }
        val engine = P2pEngine(
            localSenderId = "sender",
            messageStore = store,
            transport = transport,
            inventoryPlanner = InventoryPlanner(),
            messagePrioritizer = MessagePrioritizer(),
            propagationPolicy = PropagationPolicy(clock),
            receiveMessageUseCase = ReceiveMessageUseCase(store, hasher, PacketValidator(clock))
        )
        val hello = P2pEnvelope(
            protocolVersion = 1,
            sessionId = "550e8400-e29b-41d4-a716-446655440001",
            senderId = "receiver",
            frame = HelloFrame(listOf(1))
        )
        engine.onConnected("endpoint")
        engine.onFrame("endpoint", hello)
        engine.onFrame("endpoint", hello.copy(frame = DiffFrame(listOf(packet.message.id))))
        return outgoing
    }

    private fun packet(maxHops: Int) = ResiliaPacket(
        message = ResiliaMessage(
            protocolVersion = 1,
            id = "550e8400-e29b-41d4-a716-446655440000",
            type = ResiliaMessageType.SOS,
            originId = "A",
            createdAt = "2026-10-31T11:00:00Z",
            expiresAt = "2026-10-31T13:00:00Z",
            priority = MessagePriority.P1,
            maxHops = maxHops,
            payload = buildJsonObject { put("description", "SOS") },
            signature = null
        ),
        transit = TransitMetadata(hopCount = 0)
    )

    private companion object {
        const val NOW = "2026-10-31T12:00:00Z"
    }
}
