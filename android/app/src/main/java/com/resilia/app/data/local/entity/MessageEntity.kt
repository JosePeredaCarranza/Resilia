package com.resilia.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["id"], unique = true),
        Index(value = ["local_status", "priority_rank", "created_at"]),
        Index(value = ["expires_at"]),
        Index(value = ["ack_node", "ack_central"]),
        Index(value = ["ack_node", "priority_rank", "created_at", "id"]),
        Index(value = ["origin_id", "ack_node", "ack_central", "id"]),
        Index(value = ["receipt_target_id"]),
    ]
)
data class MessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "protocol_version")
    val protocolVersion: Int,

    @ColumnInfo(name = "origin_id")
    val originId: String,

    @ColumnInfo(name = "type")
    val type: String,

    @ColumnInfo(name = "priority")
    val priority: String,

    @ColumnInfo(name = "priority_rank")
    val priorityRank: Int,

    @ColumnInfo(name = "created_at")
    val createdAt: String,

    @ColumnInfo(name = "expires_at")
    val expiresAt: String,

    @ColumnInfo(name = "max_hops")
    val maxHops: Int,

    @ColumnInfo(name = "payload_json")
    val payloadJson: String,

    @ColumnInfo(name = "signature_json")
    val signatureJson: String?,

    @ColumnInfo(name = "content_hash")
    val contentHash: String,

    @ColumnInfo(name = "min_hop_count")
    val minHopCount: Int,

    @ColumnInfo(name = "local_status")
    val localStatus: String,

    @ColumnInfo(name = "received_at")
    val receivedAt: String,

    @ColumnInfo(name = "received_from")
    val receivedFrom: String?,

    @ColumnInfo(name = "ack_peer_count")
    val ackPeerCount: Int = 0,

    @ColumnInfo(name = "ack_node")
    val ackNode: Boolean = false,

    @ColumnInfo(name = "ack_central")
    val ackCentral: Boolean = false,

    @ColumnInfo(name = "verification_status", defaultValue = "'UNVERIFIED'")
    val verificationStatus: String = "UNVERIFIED",
    @ColumnInfo(name = "receipt_target_id")
    val receiptTargetId: String? = null,
)
