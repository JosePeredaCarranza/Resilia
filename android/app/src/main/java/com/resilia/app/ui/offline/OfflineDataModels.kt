package com.resilia.app.ui.offline

import com.resilia.app.ui.home.HomeMessage
import java.time.Instant

enum class OfflineResourceKind { NOTICES, EMERGENCY, P2P_MESSAGES }

data class OfflineResource(
    val kind: OfflineResourceKind,
    val enabled: Boolean = false,
    val savedCount: Int = 0,
    val pendingCount: Int = 0,
)

enum class OfflineSyncStatus { WAITING_FOR_CONNECTION, READY, SYNCING, UP_TO_DATE }

data class OfflineDataUiState(
    val usedBytes: Long = 0,
    val allocatedBytes: Long = 0,
    val lastSyncedAt: Instant? = null,
    val syncStatus: OfflineSyncStatus = OfflineSyncStatus.WAITING_FOR_CONNECTION,
    val resources: List<OfflineResource> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
    val p2pMessages: List<HomeMessage> = emptyList(),
) {
    val usedFraction: Float
        get() = if (allocatedBytes > 0) {
            (usedBytes.coerceAtLeast(0).toDouble() / allocatedBytes).coerceIn(0.0, 1.0).toFloat()
        } else 0f
}

data class OfflineDataBinding(
    val state: OfflineDataUiState,
    val onResourceEnabledChange: (OfflineResourceKind, Boolean) -> Unit,
    val onSynchronize: () -> Unit,
    val onOpenMessage: ((String) -> Unit)? = null,
)

