package com.resilia.app.ui.home

import androidx.lifecycle.ViewModelStore
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private val clock = Clock.fixed(Instant.parse("2026-11-12T12:00:00Z"), ZoneOffset.UTC)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun loadFailureIsVisibleAndRetryResubscribesToRoom() = runTest(dispatcher) {
        var attempts = 0
        val messages = flow {
            attempts++
            if (attempts == 1) throw IOException("Lectura interrumpida")
            emit(emptyList<com.resilia.app.data.repository.StoredMessage>())
        }
        val viewModel = HomeViewModel(messages, flowOf(ConnectionStatus()), clock, computation = dispatcher)
        store.put("home", viewModel)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        runCurrent()
        assertTrue(viewModel.state.value.hasLoadError)
        assertFalse(viewModel.state.value.isLoading)

        viewModel.retry()
        runCurrent()
        assertFalse(viewModel.state.value.hasLoadError)
        assertEquals(2, attempts)
        assertTrue(viewModel.state.value.messages.sent.isEmpty())
    }

    @Test
    fun connectionBannerUsesActualTransportAndNetworkUpdates() = runTest(dispatcher) {
        val connection = MutableStateFlow(ConnectionStatus())
        val viewModel = HomeViewModel(flowOf(emptyList()), connection, clock, computation = dispatcher)
        store.put("home", viewModel)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        runCurrent()
        assertEquals(ConnectionStatus(), viewModel.state.value.connection)

        connection.value = ConnectionStatus(isOnline = true, isMeshActive = true, nearbyDevices = 2)
        runCurrent()
        assertEquals(connection.value, viewModel.state.value.connection)
    }
}
