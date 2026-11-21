package com.resilia.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.*
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.SyncState
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.p2p.RoomMessageStore
import com.resilia.app.data.repository.MessageRepository
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class MobilePersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun ackIsAtomicIdempotentAndPendingPeerSurvivesReopening() = runBlocking {
        val name = "integration-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, ResiliaDatabase::class.java, name).build()
        try {
            var repo = MessageRepository(db.messageDao())
            val now = Instant.now()
            val packet = sample(now)
            repo.storeLocalMessage(packet, now.toString())
            RoomMessageStore(db, repo).markPendingPeerAck(packet.message.id, "neighbor")
            db.integrationDao().saveSyncState(SyncState("feed", "opaque-cursor", now.toString()))
            db.close()
            db = Room.databaseBuilder(context, ResiliaDatabase::class.java, name).build()
            repo = MessageRepository(db.messageDao())
            val store = RoomMessageStore(db, repo)
            assertEquals(1, store.getPendingForPeer("neighbor").size)
            assertEquals("opaque-cursor", db.integrationDao().syncState("feed")?.cursor)
            store.markPeerAcknowledged(packet.message.id, "neighbor")
            store.markPeerAcknowledged(packet.message.id, "neighbor")
            assertEquals(1, db.messageDao().getById(packet.message.id)?.ackPeerCount)
            assertTrue(store.getPendingForPeer("neighbor").isEmpty())
            val sql = db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER fail_ack BEFORE UPDATE OF ack_node ON messages BEGIN SELECT RAISE(ABORT, 'test rollback'); END")
            var failed = false
            try { repo.recordDeliveryAck(packet.message.id, AckScope.ACK_NODE, "node", UUID.randomUUID().toString(), now.toString()) }
            catch (_: Exception) { failed = true }
            assertTrue(failed)
            assertFalse(db.messageDao().getById(packet.message.id)!!.ackNode)
            assertTrue(db.messageDao().getReceiptEventsForMessage(packet.message.id).none { it.ackScope == "ACK_NODE" })
            sql.execSQL("DROP TRIGGER fail_ack")
            repeat(2) { repo.recordDeliveryAck(packet.message.id, AckScope.ACK_NODE, "node", UUID.randomUUID().toString(), now.toString()) }
            assertTrue(db.messageDao().getById(packet.message.id)!!.ackNode)
            assertFalse(db.messageDao().getById(packet.message.id)!!.ackCentral)
            assertEquals(1, db.messageDao().getReceiptEventsForMessage(packet.message.id).count { it.ackScope == "ACK_NODE" })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test
    fun p2pPersistenceIncrementsOneHopAndNeverCountsReceptionAsAnAck() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        try {
            val repo = MessageRepository(db.messageDao())
            val store = RoomMessageStore(db, repo)
            val packet = sample(Instant.now())
            val hash = ContentHasher()
            repeat(2) { store.acceptIncoming(packet, hash.hash(packet.message), hash.canonicalContent(packet.message),
                "neighbor", SignatureVerification.UNVERIFIED) }
            val saved = db.messageDao().getById(packet.message.id)!!
            assertEquals(1, saved.minHopCount)
            assertEquals(0, saved.ackPeerCount)
            assertEquals(1, db.messageDao().getReceiptEventsForMessage(saved.id).size)
            assertEquals(packet.message, repo.getPacketById(saved.id)?.message)
        } finally { db.close() }
    }

    private fun sample(now: Instant) = ResiliaPacket(
        ResiliaMessage(1, UUID.randomUUID().toString(), "test-account", ResiliaMessageType.SOS,
            MessagePriority.P1, now.toString(), now.plusSeconds(3600).toString(), 8,
            buildJsonObject { put("description", "Fixture local") }, null), TransitMetadata(0))
}
