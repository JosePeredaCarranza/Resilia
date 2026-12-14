package com.resilia.app.ui.profile

import androidx.compose.runtime.*
import com.resilia.app.R
import com.resilia.app.ResiliaApplication

@Composable
internal fun LaptopSetting(app: ResiliaApplication) {
    val session by app.sessions.current.collectAsState()
    val owner = session?.user?.id ?: return
    var enabled by remember(owner) { mutableStateOf(app.laptop.enabled(owner)) }
    SettingsToggle(R.raw.login_p2p, "Envío automático al Nodo",
        "Usa Bluetooth para entregar reportes al Nodo cercano sin emparejar equipos.", enabled) {
        app.laptop.enable(owner, it)
        enabled = it
        if (it) app.scheduler.request(force = true)
    }
}
