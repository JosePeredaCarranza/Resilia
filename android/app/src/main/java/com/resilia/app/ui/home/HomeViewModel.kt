package com.resilia.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.resilia.app.data.repository.StoredMessage
import com.resilia.app.data.local.entity.CommunityAlertEntity
import java.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.flowOn

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    observeMessages: Flow<List<StoredMessage>>,
    connection: Flow<ConnectionStatus>,
    clock: Clock = Clock.systemUTC(),
    observeCommunityAlerts: Flow<List<CommunityAlertEntity>> = flowOf(emptyList()),
    computation: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    private val now = flow {
        while (true) {
            emit(clock.instant())
            delay(60_000)
        }
    }
    val state = refresh.flatMapLatest {
        val content = combine(observeMessages, now, observeCommunityAlerts) { messages, instant, alerts ->
            homeMessages(messages, instant, alerts)
        }.flowOn(computation)
        combine(content, connection) { messages, status ->
            HomeUiState(messages = messages, connection = status, isLoading = false)
        }.catch { emit(HomeUiState(isLoading = false, hasLoadError = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun retry() = refresh.update { it + 1 }
}
