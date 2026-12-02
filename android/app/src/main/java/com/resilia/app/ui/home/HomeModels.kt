package com.resilia.app.ui.home

import com.resilia.app.core.protocol.model.ResiliaMessageType
import java.time.Instant

enum class HomeTab(val title: String, val heading: String) {
    NOTICES("Avisos oficiales", "AVISOS OFICIALES"),
    SENT("Mis envíos", "MENSAJES RECIENTES"),
    ALERTS("Alertas cercanas", "ALERTAS CERCANAS"),
}

enum class MessageUrgency(val label: String) {
    HIGH("ALTA"), MEDIUM("MEDIA"), LOW("BAJA"),
}

data class HomeMessage(
    val id: String,
    val title: String,
    val description: String,
    val urgency: MessageUrgency,
    val delivery: List<String>,
    val time: String,
    val origin: String,
    val isVerified: Boolean = false,
    val type: ResiliaMessageType? = null,
    val summary: String = "",
    val createdAt: Instant? = null,
    val canOpenDetails: Boolean = true,
)

data class HomeMessages(
    val notices: List<HomeMessage> = emptyList(),
    val sent: List<HomeMessage> = emptyList(),
    val alerts: List<HomeMessage> = emptyList(),
    val condition: String? = null,
) {
    fun forTab(tab: HomeTab): List<HomeMessage> = when (tab) {
        HomeTab.NOTICES -> notices
        HomeTab.SENT -> sent
        HomeTab.ALERTS -> alerts
    }
}

data class ConnectionStatus(
    val isOnline: Boolean = false,
    val isMeshActive: Boolean = false,
    val nearbyDevices: Int = 0,
)

data class HomeUiState(
    val messages: HomeMessages = HomeMessages(),
    val connection: ConnectionStatus = ConnectionStatus(),
    val isLoading: Boolean = true,
    val hasLoadError: Boolean = false,
)
