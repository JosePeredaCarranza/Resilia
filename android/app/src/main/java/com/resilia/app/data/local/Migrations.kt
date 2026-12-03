package com.resilia.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

object DatabaseMigrations {
    val FROM_5_TO_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE sync_attempts ADD COLUMN attempted_at INTEGER")
        }
    }

    val FROM_4_TO_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX index_pending_peer_deliveries_peer_id_message_id ON pending_peer_deliveries(peer_id, message_id)")
            db.execSQL("CREATE INDEX index_messages_origin_id_ack_node_ack_central_id ON messages(origin_id, ack_node, ack_central, id)")
            db.execSQL("ALTER TABLE messages ADD COLUMN receipt_target_id TEXT")
            db.query("SELECT id, payload_json FROM messages WHERE type = 'DELIVERY_RECEIPT'").use { rows ->
                while (rows.moveToNext()) {
                    val target = runCatching {
                        (Json.parseToJsonElement(rows.getString(1)).jsonObject["message_id"] as? JsonPrimitive)?.contentOrNull
                    }.getOrNull()
                    if (target != null) db.execSQL("UPDATE messages SET receipt_target_id = ? WHERE id = ?", arrayOf(target, rows.getString(0)))
                }
            }
            db.execSQL("CREATE INDEX index_messages_receipt_target_id ON messages(receipt_target_id)")
            db.execSQL("CREATE INDEX index_community_alerts_stream_expires_at ON community_alerts(stream, expires_at)")
            db.execSQL("CREATE TABLE message_revision (id INTEGER NOT NULL PRIMARY KEY, value INTEGER NOT NULL, receipt_value INTEGER NOT NULL)")
            installMessageRevision(db)
        }
    }

    fun installMessageRevision(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO message_revision (id, value, receipt_value) VALUES (1, 0, 0)")
        val increment = "UPDATE message_revision SET value = value + 1 WHERE id = 1"
        db.execSQL("CREATE TRIGGER IF NOT EXISTS messages_revision_insert AFTER INSERT ON messages BEGIN $increment; END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS messages_revision_delete AFTER DELETE ON messages BEGIN $increment; END")
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS messages_revision_receipt AFTER UPDATE OF ack_node ON messages
            WHEN NEW.ack_node != OLD.ack_node
            BEGIN UPDATE message_revision SET receipt_value = receipt_value + 1 WHERE id = 1; END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS messages_revision_update AFTER UPDATE ON messages
            WHEN NEW.min_hop_count != OLD.min_hop_count OR NEW.verification_status != OLD.verification_status
                OR NEW.signature_json IS NOT OLD.signature_json OR NEW.received_from IS NOT OLD.received_from
            BEGIN $increment; END
        """.trimIndent())
    }

    val FROM_3_TO_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE INDEX index_messages_ack_node_priority_rank_created_at_id ON messages(ack_node, priority_rank, created_at, id)")
        }
    }

    val FROM_2_TO_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE community_alerts (
                    stream TEXT NOT NULL,
                    report_id TEXT NOT NULL,
                    type TEXT NOT NULL,
                    priority TEXT NOT NULL,
                    published_at TEXT NOT NULL,
                    expires_at TEXT NOT NULL,
                    PRIMARY KEY(stream, report_id)
                )
            """.trimIndent())
        }
    }

    val FROM_1_TO_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE messages ADD COLUMN verification_status TEXT NOT NULL DEFAULT 'UNVERIFIED'")
            db.execSQL("ALTER TABLE receipt_events ADD COLUMN event_key TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE receipt_events SET event_key = 'legacy:' || event_id")
            // Los eventos antiguos mezclaban creación, recepción y acuse. Se conserva su historial,
            // pero solo un acuse confirmado por la nueva ruta incrementará el contador de pares.
            db.execSQL("UPDATE receipt_events SET ack_scope = 'LEGACY_ACK_PEER' WHERE ack_scope = 'ACK_PEER'")
            db.execSQL("UPDATE messages SET ack_peer_count = 0")
            db.execSQL("CREATE UNIQUE INDEX index_receipt_events_event_key ON receipt_events(event_key)")
            db.execSQL("CREATE TABLE pending_peer_deliveries (message_id TEXT NOT NULL, peer_id TEXT NOT NULL, PRIMARY KEY(message_id, peer_id), FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE TABLE sync_attempts (message_id TEXT NOT NULL, destination TEXT NOT NULL, attempts INTEGER NOT NULL, retry_at INTEGER NOT NULL, rejected INTEGER NOT NULL, reason TEXT, PRIMARY KEY(message_id, destination), FOREIGN KEY(message_id) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            db.execSQL("CREATE TABLE sync_state (stream TEXT NOT NULL, cursor TEXT, last_success TEXT, PRIMARY KEY(stream))")
            recalculateHashes(db)
        }
    }

    private fun recalculateHashes(db: SupportSQLiteDatabase) {
        val hasher = ContentHasher()
        db.query("SELECT id, protocol_version, origin_id, type, priority, created_at, expires_at, max_hops, payload_json FROM messages").use { rows ->
            while (rows.moveToNext()) {
                val message = ResiliaMessage(rows.getInt(1), rows.getString(0), rows.getString(2),
                    ResiliaMessageType.valueOf(rows.getString(3)), MessagePriority.valueOf(rows.getString(4)),
                    rows.getString(5), rows.getString(6), rows.getInt(7), Json.parseToJsonElement(rows.getString(8)).jsonObject, null)
                db.execSQL("UPDATE messages SET content_hash = ? WHERE id = ?", arrayOf(hasher.hash(message), message.id))
            }
        }
    }
}
