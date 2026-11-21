package com.resilia.app.p2p

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.resilia.app.ResiliaApplication
import kotlinx.coroutines.*

class MeshBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if ((context.applicationContext as ResiliaApplication).sessions.restore() != null) MeshService.start(context)
            } catch (_: java.io.IOException) {
                // La actividad informa del error de sesión cuando el usuario abre la app.
            } finally { pending.finish() }
        }
    }
}
