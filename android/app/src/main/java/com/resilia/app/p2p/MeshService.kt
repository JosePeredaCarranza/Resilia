package com.resilia.app.p2p

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.resilia.app.MainActivity
import com.resilia.app.R
import com.resilia.app.ResiliaApplication
import com.resilia.app.p2p.transport.NearbyPermissionsHelper
import com.resilia.app.p2p.transport.PeerConnectionState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

/** Mantiene Nearby y la consulta de alertas mientras el servicio está activo. */
class MeshService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = application as ResiliaApplication
    private var started = false

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Red P2P RESILIA", NotificationManager.IMPORTANCE_LOW))
        startForeground(NOTIFICATION, notification("Preparando la red P2P"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!started) {
            started = true
            scope.launch {
                val session = try { app.sessions.restore() } catch (_: java.io.IOException) { null }
                if (session == null || !NearbyPermissionsHelper.hasAllPermissions(this@MeshService)) {
                    stopSelf()
                    return@launch
                }
                launch { app.watchCommunityAlerts() }
                launch {
                    app.laptop.encounters().collect {
                        val current = app.sessions.current.value ?: return@collect
                        if (app.laptop.enabled(current.user.id)) {
                            app.synchronizer.onNodeEncounter(current)
                        }
                    }
                }
                try {
                    app.trustRefresh.await()
                }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { stopSelf(); return@launch }
                launch {
                    app.meshIdentity.collect { (id, _) ->
                        app.mesh.stop()
                        app.mesh.start(id) { app.trustRefresh.await() }
                    }
                }
                launch {
                    app.sessions.current.collect { if (it == null) stopSelf() }
                }
                combine(app.transport.isMeshActive, app.transport.peers, app.transport.lastStartupError) {
                        active, peers, error ->
                    when {
                        error != null -> "Red P2P en espera: revisa Bluetooth y Wi-Fi"
                        !active -> "Iniciando la red P2P"
                        else -> "Red P2P activa · ${peers.values.count { it.state == PeerConnectionState.CONNECTED }} dispositivos conectados"
                    }
                }.collect { text ->
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(text))
                }
            }
        }
        return START_STICKY
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.resilia_splash_logo).setContentTitle("RESILIA")
            .setContentText(text).setContentIntent(open).setOngoing(true)
            .setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_SERVICE).build()
    }

    override fun onDestroy() {
        app.mesh.stop()
        scope.cancel()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "resilia-mesh"
        private const val NOTIFICATION = 1001
        fun start(context: Context) {
            if (NearbyPermissionsHelper.hasAllPermissions(context)) {
                ContextCompat.startForegroundService(context, Intent(context, MeshService::class.java))
            }
        }
        fun stop(context: Context) { context.stopService(Intent(context, MeshService::class.java)) }
    }
}
