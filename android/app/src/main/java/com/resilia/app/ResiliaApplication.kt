package com.resilia.app

import android.app.Application
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.network.NetworkMonitor
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.p2p.transport.GoogleNearbyTransportManager

class ResiliaApplication : Application() {
    val messages by lazy { MessageRepository(ResiliaDatabase.getInstance(this).messageDao()) }
    val transport by lazy { GoogleNearbyTransportManager(this) }
    val network by lazy { NetworkMonitor(this) }
}
