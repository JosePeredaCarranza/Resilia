package com.resilia.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.resilia.app.data.repository.StoredMessage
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
}
