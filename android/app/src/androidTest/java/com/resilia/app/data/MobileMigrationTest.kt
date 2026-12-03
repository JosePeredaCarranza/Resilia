package com.resilia.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.data.local.DatabaseMigrations
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.MessageMapper
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MobileMigrationTest {
    @Test
    fun versionOneMigratesWithoutLosingMessagesOrReceiptHistory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name).also { it.parentFile!!.mkdirs() }
        val id = UUID.randomUUID().toString()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("""CREATE TABLE messages (id TEXT NOT NULL PRIMARY KEY, protocol_version INTEGER NOT NULL,
                origin_id TEXT NOT NULL, type TEXT NOT NULL, priority TEXT NOT NULL, priority_rank INTEGER NOT NULL,
                created_at TEXT NOT NULL, expires_at TEXT NOT NULL, max_hops INTEGER NOT NULL, payload_json TEXT NOT NULL,
                signature_json TEXT, content_hash TEXT NOT NULL, min_hop_count INTEGER NOT NULL, local_status TEXT NOT NULL,
                received_at TEXT NOT NULL, received_from TEXT, ack_peer_count INTEGER NOT NULL, ack_node INTEGER NOT NULL,
                ack_central INTEGER NOT NULL)""")
            db.execSQL("CREATE UNIQUE INDEX index_messages_id ON messages(id)")
            db.execSQL("CREATE INDEX index_messages_local_status_priority_rank_created_at ON messages(local_status,priority_rank,created_at)")
            db.execSQL("CREATE INDEX index_messages_expires_at ON messages(expires_at)")
            db.execSQL("CREATE INDEX index_messages_ack_node_ack_central ON messages(ack_node,ack_central)")
            db.execSQL("""CREATE TABLE receipt_events (event_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                message_id TEXT NOT NULL, ack_scope TEXT NOT NULL, receiver_id TEXT NOT NULL, receipt_id TEXT,
                hop_count INTEGER NOT NULL, recorded_at TEXT NOT NULL,
                FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
            db.execSQL("CREATE INDEX index_receipt_events_message_id ON receipt_events(message_id)")
            db.execSQL("CREATE INDEX index_receipt_events_ack_scope_receiver_id ON receipt_events(ack_scope,receiver_id)")
            db.execSQL("""INSERT INTO messages VALUES (?,1,'account','SOS','P1',1,'2026-11-20T10:00:00Z',
                '2026-11-21T10:00:00Z',8,'{"description":"Persistir","location":{"lat":-0.0,"lon":1.0}}',
                NULL,'old-hash',0,'PENDING','2026-11-20T10:00:00Z',NULL,2,1,0)""", arrayOf(id))
            repeat(2) { db.execSQL("""INSERT INTO receipt_events(message_id,ack_scope,receiver_id,receipt_id,hop_count,recorded_at)
                VALUES (?,'ACK_PEER','account',NULL,0,'2026-11-20T10:00:00Z')""", arrayOf(id)) }
            db.version = 1
        }
        val db = Room.databaseBuilder(context, ResiliaDatabase::class.java, name)
            .addMigrations(DatabaseMigrations.FROM_1_TO_2, DatabaseMigrations.FROM_2_TO_3,
                DatabaseMigrations.FROM_3_TO_4, DatabaseMigrations.FROM_4_TO_5, DatabaseMigrations.FROM_5_TO_6).build()
        try {
            val entity = db.messageDao().getById(id)!!
            assertEquals(ContentHasher().hash(MessageMapper.toPacket(entity).message), entity.contentHash)
            assertEquals(0, entity.ackPeerCount)
            assertTrue(entity.ackNode)
            assertFalse(entity.ackCentral)
            assertEquals(2, db.messageDao().getReceiptEventsForMessage(id).size)
            assertTrue(db.messageDao().getReceiptEventsForMessage(id).all { it.ackScope == "LEGACY_ACK_PEER" })
            assertEquals("UNVERIFIED", entity.verificationStatus)
            assertEquals(0L, db.integrationDao().messageRevision())
            val newId = UUID.randomUUID().toString()
            db.messageDao().insertMessageIfAbsent(entity.copy(id = newId, ackNode = false))
            assertEquals(1L, db.integrationDao().messageRevision())
            db.messageDao().markNodeAck(newId)
            assertEquals(1L, db.integrationDao().receiptRevision())
            assertEquals(1L, db.integrationDao().messageRevision())
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
