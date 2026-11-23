package com.resilia.app.ui.navigation

import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.resilia.app.ResiliaApplication
import com.resilia.app.p2p.transport.PeerConnectionState
import com.resilia.app.ui.checkin.CheckInViewModel
import com.resilia.app.ui.home.ConnectionStatus
import com.resilia.app.ui.home.HomeViewModel
import com.resilia.app.ui.incident.IncidentViewModel
import com.resilia.app.ui.login.LoginViewModel
import com.resilia.app.ui.offline.OfflineDataViewModel
import com.resilia.app.ui.sos.SosViewModel
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal fun ResiliaApplication.mainViewModelFactory() = viewModelFactory {
    initializer { LoginViewModel(sessions) }
    initializer { createHomeViewModel() }
    initializer { SosViewModel(creation, messages, ::findSosPosition) }
    initializer { CheckInViewModel(creation) }
    initializer { IncidentViewModel(creation, reportPhotos) }
    initializer { createOfflineDataViewModel() }
}

private fun ResiliaApplication.createHomeViewModel(): HomeViewModel {
    val connection = combine(network.isOnline, transport.isMeshActive, transport.peers) { online, meshActive, peers ->
        val activePeers = peers.values.count {
            it.state == PeerConnectionState.DISCOVERED ||
                it.state == PeerConnectionState.CONNECTING ||
                it.state == PeerConnectionState.CONNECTED
        }
        ConnectionStatus(online, meshActive, activePeers)
    }
    val storedMessages = combine(messages.observeStoredMessages(), sessions.current, trustReady) { stored, session, trusted ->
        val accountId = session?.user?.id
        stored.filter { it.isVisibleTo(accountId) }.map { entry ->
            entry.copy(
                isLocalOrigin = entry.message.originId == accountId,
                verificationStatus = if (trusted) entry.verificationStatus else "UNVERIFIED",
            )
        }
    }
    return HomeViewModel(storedMessages, connection)
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun ResiliaApplication.createOfflineDataViewModel(): OfflineDataViewModel {
    val lastSync = sessions.current.flatMapLatest { session ->
        if (session == null) flowOf(null)
        else database.integrationDao().observeSyncState(synchronizer.stream(session.user.id))
            .map { it?.lastSuccess?.let(Instant::parse) }
    }
    return OfflineDataViewModel(
        messages, preferences, { synchronizer.synchronize(force = true) },
        lastSync = lastSync, ownerId = sessions.current.map { it?.user?.id },
    )
}
