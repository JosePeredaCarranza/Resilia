package com.resilia.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.ResiliaApplication
import com.resilia.app.data.repository.StoredMessage
import com.resilia.app.p2p.transport.PeerConnectionState
import java.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    observeMessages: Flow<List<StoredMessage>>,
    connection: Flow<ConnectionStatus>,
    clock: Clock = Clock.systemUTC(),
) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    private val now = flow {
        while (true) {
            emit(clock.instant())
            delay(60_000)
        }
    }
    val state = refresh.flatMapLatest {
        combine(observeMessages, connection, now) { messages, status, instant ->
            HomeUiState(messages = homeMessages(messages, instant), connection = status, isLoading = false)
        }.catch { emit(HomeUiState(isLoading = false, hasLoadError = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun retry() = refresh.update { it + 1 }

    class Factory(private val app: ResiliaApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val connection = combine(app.network.isOnline, app.transport.isMeshActive, app.transport.peers) {
                    online, meshActive, peers ->
                ConnectionStatus(online, meshActive, peers.values.count {
                    it.state in setOf(PeerConnectionState.DISCOVERED, PeerConnectionState.CONNECTING,
                        PeerConnectionState.CONNECTED)
                })
            }
            val messages = combine(app.messages.observeStoredMessages(), app.sessions.current, app.trustReady) { stored, session, trusted ->
                stored.filter { !it.isLocalOrigin || it.message.originId == session?.user?.id }
                    .map { it.copy(isLocalOrigin = it.message.originId == session?.user?.id,
                        verificationStatus = if (trusted) it.verificationStatus else "UNVERIFIED") }
            }
            return HomeViewModel(messages, connection) as T
        }
    }
}
