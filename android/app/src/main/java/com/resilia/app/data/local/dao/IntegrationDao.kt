package com.resilia.app.data.local.dao

import androidx.room.Dao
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
    @Query("SELECT * FROM messages ORDER BY priority_rank, created_at, id")
    suspend fun allMessages(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE origin_id = :owner AND ack_node = 1 AND ack_central = 0 AND id > :after ORDER BY id LIMIT 50")
    suspend fun pendingReceipts(owner: String, after: String): List<MessageEntity>

    @Query("SELECT id FROM messages ORDER BY id")
    fun observeIds(): Flow<List<String>>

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

    @Query("SELECT * FROM messages WHERE type = 'DELIVERY_RECEIPT' AND payload_json LIKE '%' || :id || '%'")
    suspend fun receiptsFor(id: String): List<MessageEntity>

    @Query("SELECT m.* FROM messages m LEFT JOIN sync_attempts s ON s.message_id = m.id AND s.destination = :destination WHERE m.ack_node = 0 AND (m.received_from IS NULL OR m.received_from != :destination) AND m.expires_at > :nowIso AND m.local_status != 'REJECTED' AND (s.message_id IS NULL OR (s.rejected = 0 AND s.retry_at <= :nowMillis)) ORDER BY m.priority_rank, m.created_at, m.id LIMIT 50")
    suspend fun pendingForNode(destination: String, nowIso: String, nowMillis: Long): List<MessageEntity>

    @Query("SELECT * FROM sync_attempts WHERE message_id = :id AND destination = :destination")
    suspend fun attempt(id: String, destination: String): SyncAttempt?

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
