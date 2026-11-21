package com.resilia.app.ui.navigation

/** Cada integrante conecta aquí su pantalla cuando esté lista. */
data class MainActions(
    val onSos: (() -> Unit)? = null,
    val onCheckIn: (() -> Unit)? = null,
    val onReportDanger: (() -> Unit)? = null,
    val onSettings: (() -> Unit)? = null,
    val onPersonalData: (() -> Unit)? = null,
    val onReports: (() -> Unit)? = null,
    val onOfflineData: (() -> Unit)? = null,
    val onNotifications: (() -> Unit)? = null,
    val onAbout: (() -> Unit)? = null,
    val onMessageDetail: ((String) -> Unit)? = null,
    val onLogout: (() -> Unit)? = null,
)

enum class MainDestination { HOME, PROFILE, CHECK_IN, OFFLINE_DATA, INCIDENT, SETTINGS, REPORTS, IDENTIFIER, PERSONAL_DATA }
