package com.resilia.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.resilia.app.data.local.entity.CommunityAlertEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CommunityAlertDao {
    @Query("SELECT * FROM community_alerts WHERE stream = :stream")
    fun observe(stream: String): Flow<List<CommunityAlertEntity>>

    @Query("""
        SELECT id, type, priority, expires_at AS expiresAt, 0 AS isSummary FROM messages
        WHERE received_from IS NOT NULL AND origin_id != :owner AND type IN ('SOS', 'INCIDENT', 'NOTICE')
        UNION ALL
        SELECT report_id AS id, type, priority, expires_at AS expiresAt, 1 AS isSummary
        FROM community_alerts WHERE stream = :stream
        ORDER BY isSummary
    """)
    fun observeEmergencyNotices(owner: String, stream: String): Flow<List<EmergencyNotice>>

    @Upsert
    suspend fun save(alerts: List<CommunityAlertEntity>)

    @Query("SELECT EXISTS(SELECT 1 FROM community_alerts WHERE stream = :stream AND expires_at <= :now)")
    suspend fun hasExpired(stream: String, now: String): Boolean

    @Query("DELETE FROM community_alerts WHERE stream = :stream AND expires_at <= :now")
    suspend fun deleteExpired(stream: String, now: String)
}

data class EmergencyNotice(
    val id: String,
    val type: String,
    val priority: String,
    val expiresAt: String,
    val isSummary: Boolean,
)
