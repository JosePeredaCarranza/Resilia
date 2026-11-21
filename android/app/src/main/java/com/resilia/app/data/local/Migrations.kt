package com.resilia.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

object DatabaseMigrations {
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
