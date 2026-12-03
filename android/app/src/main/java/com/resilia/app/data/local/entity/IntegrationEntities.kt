package com.resilia.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(tableName = "pending_peer_deliveries", primaryKeys = ["message_id", "peer_id"],
    indices = [Index(value = ["peer_id", "message_id"])], foreignKeys = [
    ForeignKey(entity = MessageEntity::class, parentColumns = ["id"], childColumns = ["message_id"], onDelete = ForeignKey.CASCADE),
])
data class PendingPeerDelivery(
    @ColumnInfo(name = "message_id") val messageId: String,
    @ColumnInfo(name = "peer_id") val peerId: String,
)

@Entity(tableName = "sync_attempts", primaryKeys = ["message_id", "destination"], foreignKeys = [
    ForeignKey(entity = MessageEntity::class, parentColumns = ["id"], childColumns = ["message_id"], onDelete = ForeignKey.CASCADE),
])
data class SyncAttempt(
    @ColumnInfo(name = "message_id") val messageId: String,
    val destination: String,
    val attempts: Int,
    @ColumnInfo(name = "retry_at") val retryAt: Long,
    val rejected: Boolean,
    val reason: String?,
    @ColumnInfo(name = "attempted_at") val attemptedAt: Long? = null,
)

@Entity(tableName = "sync_state", primaryKeys = ["stream"])
data class SyncState(
    val stream: String,
    val cursor: String?,
    @ColumnInfo(name = "last_success") val lastSuccess: String?,
)

@Entity(tableName = "message_revision")
data class MessageRevision(
    @androidx.room.PrimaryKey val id: Int,
    val value: Long,
    @ColumnInfo(name = "receipt_value") val receiptValue: Long,
)
