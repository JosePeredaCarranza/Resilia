package com.resilia.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.resilia.app.core.p2p.domain.*
import com.resilia.app.core.p2p.fake.FakeP2pTransport
import com.resilia.app.core.protocol.model.*
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.p2p.RoomMessageStore
import com.resilia.app.data.repository.MessageRepository
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class RoomMeshIntegrationTest {
    private data class Device(val db: ResiliaDatabase, val repo: MessageRepository,
        val wire: FakeP2pTransport, val engine: P2pEngine)

    private fun device(id: String): Device {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        val repo = MessageRepository(db.messageDao())
        val store = RoomMessageStore(db, repo)
        val wire = FakeP2pTransport(id)
        val clock = Clock.systemUTC()
        val engine = P2pEngine(id, store, wire, InventoryPlanner(), MessagePrioritizer(),
            PropagationPolicy(clock), ReceiveMessageUseCase(store, ContentHasher(), PacketValidator(clock)))
        wire.bind(engine::onBytes)
        return Device(db, repo, wire, engine)
    }

    @Test
    fun threeRoomStoresRelayNewMessagesAndRetryLostAcks() = runBlocking {
        val a = device("A"); val b = device("B"); val c = device("C")
        try {
            suspend fun pump() {
                repeat(1000) {
                    if (listOf(a, b, c).count { it.wire.deliverOne() } == 0) return
                }
                error("El intercambio no terminó")
            }
            a.wire.connect(b.wire)
            b.wire.connect(c.wire)
            a.engine.onConnected("B"); b.engine.onConnected("A")
            b.engine.onConnected("C"); c.engine.onConnected("B")
            pump()
            val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
            val packet = ResiliaPacket(ResiliaMessage(1, UUID.randomUUID().toString(), "account",
                ResiliaMessageType.SOS, MessagePriority.P1, now.toString(), now.plusSeconds(3600).toString(),
                8, buildJsonObject { put("description", "Prueba A-B-C") }, null), TransitMetadata(0))
            a.repo.storeLocalMessage(packet, now.toString())
            b.wire.dropNextAck()
            a.engine.announceInventory("B")
            pump()
            assertEquals(1, b.repo.getPacketById(packet.message.id)?.transit?.hopCount)
            assertEquals(0, a.db.messageDao().getById(packet.message.id)?.ackPeerCount)
            a.engine.refreshPeer("B")
            pump()
            assertEquals(1, a.db.messageDao().getById(packet.message.id)?.ackPeerCount)
            b.engine.announceInventory("C")
            pump()
            assertEquals(2, c.repo.getPacketById(packet.message.id)?.transit?.hopCount)
            assertEquals(packet.message, c.repo.getPacketById(packet.message.id)?.message)
            b.engine.refreshPeer("C"); pump()
            assertEquals(1, c.db.integrationDao().allMessages().size)
            assertFalse(a.db.messageDao().getById(packet.message.id)!!.ackNode)
        } finally { a.db.close(); b.db.close(); c.db.close() }
    }
}
