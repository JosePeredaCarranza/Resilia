package com.resilia.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.DeduplicationResult
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessageIfAbsent(message: MessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertReceiptEvent(event: ReceiptEventEntity): Long

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MessageEntity?

    @Query("SELECT * FROM messages ORDER BY priority_rank ASC, created_at DESC, rowid DESC")
    fun observeAllMessages(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :id")
    fun observeById(id: String): Flow<MessageEntity?>

    @Query("""
        SELECT * FROM messages
        WHERE origin_id = :owner OR
              (received_from IS NOT NULL AND type NOT IN ('CHECK_IN', 'DELIVERY_RECEIPT'))
        ORDER BY priority_rank, created_at, id
    """)
    fun observeVisibleMessages(owner: String): Flow<List<MessageEntity>>

    @Query("SELECT id FROM messages WHERE received_from IS NOT NULL AND origin_id != :owner AND type IN ('SOS', 'INCIDENT', 'NOTICE') ORDER BY priority_rank, created_at, id")
    fun observeIncomingEmergencyIds(owner: String): Flow<List<String>>

    @Query("""
        SELECT * FROM messages
        WHERE expires_at > :nowIso
          AND min_hop_count < max_hops
          AND local_status IN ('PENDING', 'RECEIVED')
        ORDER BY priority_rank ASC, created_at ASC
        LIMIT :limit OFFSET :offset
    """)
    suspend fun getRelayableInventoryPage(
        nowIso: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<MessageEntity>

    @Query("""
        SELECT * FROM messages
        WHERE id IN (:requestedIds)
        ORDER BY priority_rank ASC, created_at ASC
    """)
    suspend fun getMessagesByIdsOrdered(requestedIds: List<String>): List<MessageEntity>

    @Query("""
        SELECT * FROM messages
        WHERE ack_node = 0 AND expires_at > :nowIso
        ORDER BY priority_rank ASC, created_at ASC
        LIMIT :limit
    """)
    suspend fun getPendingForNodeBatch(nowIso: String, limit: Int = 50): List<MessageEntity>

    @Query("""
        SELECT * FROM messages
        WHERE ack_central = 0 AND expires_at > :nowIso
        ORDER BY priority_rank ASC, created_at ASC
        LIMIT :limit
    """)
    suspend fun getPendingForCentralBatch(nowIso: String, limit: Int = 50): List<MessageEntity>

    @Query("UPDATE messages SET min_hop_count = :newHopCount WHERE id = :id AND :newHopCount < min_hop_count")
    suspend fun updateMinHopCountIfLower(id: String, newHopCount: Int): Int

    @Query("UPDATE messages SET ack_peer_count = ack_peer_count + 1 WHERE id = :id")
    suspend fun incrementPeerAck(id: String): Int

    @Query("UPDATE messages SET ack_node = 1 WHERE id = :id")
    suspend fun markNodeAck(id: String): Int

    @Query("UPDATE messages SET ack_central = 1 WHERE id = :id")
    suspend fun markCentralAck(id: String): Int

    @Query("UPDATE messages SET local_status = 'EXPIRED' WHERE expires_at <= :nowIso AND local_status != 'EXPIRED'")
    suspend fun markExpiredMessages(nowIso: String): Int

    @Query("SELECT * FROM receipt_events WHERE message_id = :messageId ORDER BY recorded_at ASC")
    suspend fun getReceiptEventsForMessage(messageId: String): List<ReceiptEventEntity>

    /**
     * Guarda el acuse y actualiza el estado de entrega en la misma operación. Si ese acuse ya
     * existe, no lo vuelve a contar.
     *
     * @param event Confirmación de recepción con el mensaje, su destino y la fecha.
     */
    @Transaction
    suspend fun recordAck(event: ReceiptEventEntity) {
        if (getById(event.messageId) == null || insertReceiptEvent(event) == -1L) return
        when (event.ackScope) {
            "ACK_PEER" -> incrementPeerAck(event.messageId)
            "ACK_NODE" -> markNodeAck(event.messageId)
            "ACK_CENTRAL" -> markCentralAck(event.messageId)
        }
    }

    /**
     * Guarda el mensaje y su registro de recepción juntos. Si el identificador ya existe, comprueba
     * el contenido antes de tratarlo como una copia.
     *
     * @param entity Mensaje que se quiere guardar en la base local.
     * @param receiptEvent Registro de cómo y cuándo llegó el mensaje.
     * @return Si se guardó, ya existía una copia igual o se encontró el mismo identificador con
     *     otro contenido.
     */
    @Transaction
    suspend fun persistIncomingMessage(
        entity: MessageEntity,
        receiptEvent: ReceiptEventEntity
    ): DeduplicationResult {
        val existing = getById(entity.id)
        if (existing == null) {
            val rowId = insertMessageIfAbsent(entity)
            if (rowId != -1L) {
                insertReceiptEvent(receiptEvent)
                return DeduplicationResult.ACCEPTED
            }
            val concurrentExisting = getById(entity.id) ?: return DeduplicationResult.ID_CONFLICT
            return handleExistingMessage(concurrentExisting, entity, receiptEvent)
        }
        return handleExistingMessage(existing, entity, receiptEvent)
    }

    private suspend fun handleExistingMessage(
        existing: MessageEntity,
        incoming: MessageEntity,
        receiptEvent: ReceiptEventEntity
    ): DeduplicationResult {
        return if (existing.contentHash == incoming.contentHash) {
            updateMinHopCountIfLower(existing.id, incoming.minHopCount)
            insertReceiptEvent(receiptEvent)
            DeduplicationResult.ALREADY_PRESENT
        } else {
            DeduplicationResult.ID_CONFLICT
        }
    }
}
