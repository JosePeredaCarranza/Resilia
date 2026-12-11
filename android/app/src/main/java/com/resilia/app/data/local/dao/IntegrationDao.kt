package com.resilia.app.data.local.dao

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.PendingPeerDelivery
import com.resilia.app.data.local.entity.SyncAttempt
import com.resilia.app.data.local.entity.SyncState
import kotlinx.coroutines.flow.Flow

@Dao
interface IntegrationDao {
    /**
     * Recorta la copia local de mensajes ajenos que ya vencieron según su edad y cantidad.
     *
     * @param owner Cuenta cuyos mensajes se conservan.
     * @param now Fecha y hora para distinguir los mensajes vigentes de los vencidos, en UTC.
     * @param cutoff Fecha y hora límite. Los mensajes ajenos que vencieron hasta ese momento se
     *     eliminan.
     * @param keep Máximo de mensajes ajenos vencidos que conserva la caché.
     * @return Cantidad de mensajes eliminados.
     */
    @Query("""
        DELETE FROM messages WHERE id IN (
          SELECT id FROM messages
          WHERE received_from IS NOT NULL AND origin_id != :owner AND expires_at <= :now
          ORDER BY expires_at DESC, id DESC LIMIT -1 OFFSET :keep
        ) OR (received_from IS NOT NULL AND origin_id != :owner AND expires_at <= :cutoff)
    """)
    suspend fun trimRelayHistory(owner: String, now: String, cutoff: String, keep: Int = 200): Int

    @Query("SELECT * FROM messages ORDER BY priority_rank, created_at, id")
    suspend fun allMessages(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE signature_json IS NOT NULL AND id > :after ORDER BY id LIMIT 100")
    suspend fun signedMessages(after: String): List<MessageEntity>

    @Query("""
        SELECT id, type, priority, content_hash, expires_at, min_hop_count, max_hops, received_from
        FROM messages WHERE verification_status != 'INVALID_SIGNATURE' AND min_hop_count < max_hops
        ORDER BY created_at DESC, id
    """)
    suspend fun relayCandidates(): List<RelayCandidate>

    @Query("SELECT id FROM messages WHERE origin_id = :owner AND ack_node = 1 AND ack_central = 0 AND id > :after ORDER BY id LIMIT 50")
    suspend fun pendingReceipts(owner: String, after: String): List<String>

    @Query("SELECT value FROM message_revision WHERE id = 1")
    fun observeMessageRevision(): Flow<Long?>

    @Query("SELECT value FROM message_revision WHERE id = 1")
    suspend fun messageRevision(): Long?

    @Query("SELECT receipt_value FROM message_revision WHERE id = 1")
    suspend fun receiptRevision(): Long?

    @Query("UPDATE messages SET received_from = NULL WHERE id = :id AND received_from IS NOT NULL")
    suspend fun markOwnMessage(id: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPending(value: PendingPeerDelivery): Long

    @Query("""
        SELECT EXISTS(SELECT 1 FROM receipt_events
        WHERE message_id = :messageId AND receiver_id = :peerSenderId AND ack_scope = 'ACK_PEER')
    """)
    suspend fun hasPeerAck(messageId: String, peerSenderId: String): Boolean

    @Query("SELECT COUNT(*) FROM pending_peer_deliveries WHERE message_id = :id AND peer_id = :peer")
    suspend fun isPending(id: String, peer: String): Int

    @Query("DELETE FROM pending_peer_deliveries WHERE message_id = :id AND peer_id = :peer")
    suspend fun removePending(id: String, peer: String)

    @Query("SELECT m.* FROM messages m JOIN pending_peer_deliveries p ON p.message_id = m.id WHERE p.peer_id = :peer ORDER BY m.priority_rank, m.created_at, m.id")
    suspend fun pendingForPeer(peer: String): List<MessageEntity>

    @Query("UPDATE messages SET verification_status = :status WHERE id = :id")
    suspend fun setVerification(id: String, status: String)

    @Query("UPDATE messages SET signature_json = :signature, verification_status = :status WHERE id = :id")
    suspend fun setVerifiedSignature(id: String, signature: String, status: String)

    @Query("SELECT * FROM messages WHERE receipt_target_id = :id AND type = 'DELIVERY_RECEIPT'")
    suspend fun receiptsFor(id: String): List<MessageEntity>

    @Query("SELECT m.* FROM messages m LEFT JOIN sync_attempts s ON s.message_id = m.id AND s.destination = :destination WHERE m.ack_node = 0 AND (m.received_from IS NULL OR m.received_from != :destination) AND m.expires_at > :nowIso AND m.local_status != 'REJECTED' AND (s.message_id IS NULL OR (s.rejected = 0 AND s.retry_at <= :nowMillis)) ORDER BY m.priority_rank, m.created_at, m.id LIMIT 50")
    suspend fun pendingForNode(destination: String, nowIso: String, nowMillis: Long): List<MessageEntity>

    @Query("""
        SELECT m.* FROM messages m
        LEFT JOIN sync_attempts s ON s.message_id = m.id AND s.destination = :destination
        WHERE m.origin_id = :owner AND m.received_from IS NULL AND m.min_hop_count = 0
          AND m.ack_central = 0 AND m.ack_node = 0 AND m.expires_at > :now
          AND m.type IN ('SOS', 'INCIDENT', 'CHECK_IN') AND m.local_status != 'REJECTED'
          AND s.message_id IS NULL
        ORDER BY m.priority_rank, m.created_at, m.id LIMIT 50
    """)
    suspend fun pendingForCentral(owner: String, now: String, destination: String): List<MessageEntity>

    @Query("""
        SELECT MIN(s.retry_at) FROM sync_attempts s JOIN messages m ON m.id = s.message_id
        WHERE s.destination = :destination AND s.rejected = 0 AND m.ack_node = 0
        AND (m.received_from IS NULL OR m.received_from != :destination)
        AND m.expires_at > :nowIso AND m.local_status != 'REJECTED'
    """)
    suspend fun nextNodeRetryAt(destination: String, nowIso: String): Long?

    @Query("SELECT * FROM sync_attempts WHERE message_id = :id AND destination = :destination")
    suspend fun attempt(id: String, destination: String): SyncAttempt?

    @Query("SELECT * FROM sync_attempts WHERE message_id = :id AND destination = :destination")
    fun observeAttempt(id: String, destination: String): Flow<SyncAttempt?>

    @Query("UPDATE sync_attempts SET retry_at = 0 WHERE message_id = :id AND destination = :destination AND rejected = 0 AND EXISTS (SELECT 1 FROM messages WHERE id = :id AND origin_id = :owner AND ack_node = 0 AND expires_at > :now)")
    suspend fun releaseRetry(id: String, destination: String, owner: String, now: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveAttempt(value: SyncAttempt)

    @Query("UPDATE sync_attempts SET retry_at = 0 WHERE destination = :destination AND rejected = 0")
    suspend fun retryTransientNow(destination: String)

    @Query("SELECT * FROM sync_state WHERE stream = :stream")
    suspend fun syncState(stream: String): SyncState?

    @Query("SELECT * FROM sync_state WHERE stream = :stream")
    fun observeSyncState(stream: String): Flow<SyncState?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSyncState(value: SyncState)
}

data class RelayCandidate(
    val id: String,
    val type: String,
    val priority: String,
    @ColumnInfo(name = "content_hash") val contentHash: String,
    @ColumnInfo(name = "expires_at") val expiresAt: String,
    @ColumnInfo(name = "min_hop_count") val hopCount: Int,
    @ColumnInfo(name = "max_hops") val maxHops: Int,
    @ColumnInfo(name = "received_from") val receivedFrom: String?,
)
