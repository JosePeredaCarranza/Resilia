package com.resilia.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(tableName = "community_alerts", primaryKeys = ["stream", "report_id"],
    indices = [Index(value = ["stream", "expires_at"])])
data class CommunityAlertEntity(
    val stream: String,
    @ColumnInfo(name = "report_id") val reportId: String,
    val type: String,
    val priority: String,
    @ColumnInfo(name = "published_at") val publishedAt: String,
    @ColumnInfo(name = "expires_at") val expiresAt: String,
)
