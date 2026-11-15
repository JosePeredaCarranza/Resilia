package com.resilia.app

import android.app.Application
import com.resilia.app.data.auth.AndroidSessionStore
import com.resilia.app.data.auth.AuthClient
import com.resilia.app.data.auth.SessionRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.network.NetworkMonitor
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.p2p.transport.GoogleNearbyTransportManager

class ResiliaApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val sessions by lazy {
        val client = AuthClient(BuildConfig.AUTH_BASE_URL)
        SessionRepository(AndroidSessionStore(this), client::login, client::logout)
    }
    val messages by lazy { MessageRepository(ResiliaDatabase.getInstance(this).messageDao()) }
    val transport by lazy { GoogleNearbyTransportManager(this) }
    val network by lazy { NetworkMonitor(this) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            retryRevocations()
            network.isOnline.collect { online -> if (online) retryRevocations() }
        }
    }

    private suspend fun retryRevocations() {
        try {
            sessions.flushPendingRevocations()
        } catch (_: IOException) {
            // Un fallo de almacenamiento o red no impide restaurar la sesión local.
        }
    }
}
