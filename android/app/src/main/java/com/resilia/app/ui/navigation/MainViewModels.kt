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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal fun ResiliaApplication.mainViewModelFactory() = viewModelFactory {
    initializer { LoginViewModel(sessions) }
    initializer { createHomeViewModel() }
    initializer {
        SosViewModel(creation, messages, ::findSosPosition, synchronizer::observeAttempt,
            synchronizer::retryReport, synchronizer::observeAttention)
    }
    initializer { CheckInViewModel(creation) }
    initializer { IncidentViewModel(creation, reportPhotos, scheduler::requestPhotos) }
    initializer { createOfflineDataViewModel() }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun ResiliaApplication.createHomeViewModel(): HomeViewModel {
    val connection = combine(network.isOnline, transport.isMeshActive, transport.peers) { online, meshActive, peers ->
        val activePeers = peers.values.count { it.state == PeerConnectionState.CONNECTED }
        ConnectionStatus(online, meshActive, activePeers)
    }
    val account = sessions.current.map { it?.user?.id }.distinctUntilChanged()
    val storedMessages = account.flatMapLatest { accountId ->
        if (accountId == null) flowOf(emptyList())
        else combine(messages.observeVisibleMessages(accountId), trustReady) { stored, trusted ->
            stored.map { entry ->
                entry.copy(
                    isLocalOrigin = entry.message.originId == accountId,
                    verificationStatus = if (trusted) entry.verificationStatus else "UNVERIFIED",
                )
            }
        }
    }
    val alerts = account.flatMapLatest { accountId ->
        if (accountId == null) flowOf(emptyList()) else communityAlerts.observe(accountId)
    }
    return HomeViewModel(storedMessages, connection, observeCommunityAlerts = alerts)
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
