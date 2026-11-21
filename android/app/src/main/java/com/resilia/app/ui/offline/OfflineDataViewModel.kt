package com.resilia.app.ui.offline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.model.LocalMessageStatus
import com.resilia.app.data.preferences.OfflinePreferencesStore
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.data.repository.StoredMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

class OfflineDataViewModel(
    private val messageRepository: MessageRepository,
    private val preferencesStore: OfflinePreferencesStore,
    private val onRequestManualSync: (suspend () -> Result<Instant>)? = null,
    private val allocatedBytes: Long = DEFAULT_ALLOCATED_BYTES,
    lastSync: Flow<Instant?> = flowOf(null),
) : ViewModel() {

    private val _state = MutableStateFlow(
        OfflineDataUiState(allocatedBytes = allocatedBytes, isLoading = true)
    )
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            lastSync.collect { instant -> _state.update {
                it.copy(lastSyncedAt = instant, syncStatus = when {
                    it.syncStatus == OfflineSyncStatus.SYNCING -> it.syncStatus
                    it.resources.any { resource -> resource.pendingCount > 0 } -> OfflineSyncStatus.READY
                    instant != null -> OfflineSyncStatus.UP_TO_DATE
                    else -> OfflineSyncStatus.WAITING_FOR_CONNECTION
                })
            } }
        }
        viewModelScope.launch {
            combine(
                messageRepository.observeStoredMessages(),
                preferencesStore.enabledResources
            ) { messages, enabledSet ->
                buildUiState(messages, enabledSet)
            }.collect { computed ->
                _state.update { current ->
                    computed.copy(
                        lastSyncedAt = current.lastSyncedAt,
                        syncStatus = if (current.syncStatus == OfflineSyncStatus.SYNCING) {
                            OfflineSyncStatus.SYNCING
                        } else {
                            computed.syncStatus
                        },
                        feedbackMessage = current.feedbackMessage,
                        errorMessage = current.errorMessage
                    )
                }
            }
        }
    }

    fun onResourceEnabledChange(kind: OfflineResourceKind, enabled: Boolean) {
        preferencesStore.setResourceEnabled(kind, enabled)
        _state.update { it.copy(errorMessage = null) }
    }

    fun synchronizeNow() {
        if (_state.value.syncStatus == OfflineSyncStatus.SYNCING) return
        val syncAction = onRequestManualSync
        if (syncAction == null) {
            _state.update {
                it.copy(
                    syncStatus = OfflineSyncStatus.WAITING_FOR_CONNECTION,
                    feedbackMessage = "En espera de nodo cercano o conectividad para sincronizar."
                )
            }
            return
        }

        viewModelScope.launch {
            _state.update {
                it.copy(syncStatus = OfflineSyncStatus.SYNCING, errorMessage = null, feedbackMessage = null)
            }
            syncAction().fold(
                onSuccess = { syncedAt ->
                    _state.update {
                        it.copy(
                            lastSyncedAt = syncedAt,
                            syncStatus = if (it.resources.any { resource -> resource.pendingCount > 0 })
                                OfflineSyncStatus.READY else OfflineSyncStatus.UP_TO_DATE,
                            feedbackMessage = "Consulta del nodo completada. Los acuses indican qué mensajes fueron recibidos."
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            syncStatus = OfflineSyncStatus.WAITING_FOR_CONNECTION,
                            errorMessage = err.message ?: "No se pudo sincronizar en este momento."
                        )
                    }
                }
            )
        }
    }

    private fun buildUiState(
        messages: List<StoredMessage>,
        enabledSet: Set<OfflineResourceKind>
    ): OfflineDataUiState {
        val notices = messages.filter { it.message.type == ResiliaMessageType.NOTICE }
        val emergencies = messages.filter {
            it.message.type == ResiliaMessageType.SOS || it.message.type == ResiliaMessageType.INCIDENT
        }
        val p2pMessages = messages.filter {
            it.message.type == ResiliaMessageType.CHECK_IN ||
                    it.message.type == ResiliaMessageType.REPORT_CONFIRMATION ||
                    it.message.type == ResiliaMessageType.DELIVERY_RECEIPT
        }

        val resources = listOf(
            OfflineResource(
                kind = OfflineResourceKind.NOTICES,
                enabled = OfflineResourceKind.NOTICES in enabledSet,
                savedCount = notices.size,
                pendingCount = notices.count { !it.acknowledgedByNode && it.isLocalOrigin }
            ),
            OfflineResource(
                kind = OfflineResourceKind.EMERGENCY,
                enabled = OfflineResourceKind.EMERGENCY in enabledSet,
                savedCount = emergencies.size,
                pendingCount = emergencies.count { !it.acknowledgedByNode && it.isLocalOrigin }
            ),
            OfflineResource(
                kind = OfflineResourceKind.P2P_MESSAGES,
                enabled = OfflineResourceKind.P2P_MESSAGES in enabledSet,
                savedCount = p2pMessages.size,
                pendingCount = p2pMessages.count { !it.acknowledgedByNode && it.isLocalOrigin }
            )
        )

        val usedBytes = messages.sumOf { stored ->
            Json.encodeToString(stored.message).toByteArray(Charsets.UTF_8).size.toLong()
        }

        val hasPending = messages.any { !it.acknowledgedByNode && it.isLocalOrigin }
        val status = when {
            hasPending -> OfflineSyncStatus.READY
            _state.value.lastSyncedAt != null -> OfflineSyncStatus.UP_TO_DATE
            else -> OfflineSyncStatus.WAITING_FOR_CONNECTION
        }

        return OfflineDataUiState(
            usedBytes = usedBytes,
            allocatedBytes = allocatedBytes,
            syncStatus = status,
            resources = resources,
            isLoading = false
        )
    }

    class Factory(
        private val messageRepository: MessageRepository,
        private val preferencesStore: OfflinePreferencesStore,
        private val onRequestManualSync: (suspend () -> Result<Instant>)? = null,
        private val lastSync: Flow<Instant?> = flowOf(null),
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OfflineDataViewModel(messageRepository, preferencesStore, onRequestManualSync, lastSync = lastSync) as T
        }
    }

    companion object {
        // 20 000 mensajes * 4 KiB según RNF-02 (~80 MB)
        private const val DEFAULT_ALLOCATED_BYTES = 20_000L * 4096L
    }
}
