package com.resilia.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.data.preferences.PersonalData
import com.resilia.app.ui.home.HomeScreen
import com.resilia.app.ui.home.HomeTab
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.profile.ProfileScreen
import com.resilia.app.ui.profile.PersonalDataDialog
import com.resilia.app.ui.profile.SettingsScreen
import com.resilia.app.ui.profile.ReportsScreen
import com.resilia.app.ui.checkin.CheckInBinding
import com.resilia.app.ui.checkin.CheckInRoute
import com.resilia.app.ui.offline.OfflineDataBinding
import com.resilia.app.ui.offline.OfflineDataRoute
import com.resilia.app.ui.theme.ResiliaColors

@Composable
fun MainScreens(
    user: AuthUser,
    state: HomeUiState,
    onRetry: () -> Unit,
    actions: MainActions = MainActions(),
    checkIn: CheckInBinding? = null,
    offlineData: OfflineDataBinding? = null,
    mobileSettings: MobileSettingsStore? = null,
    incident: (@Composable (onBack: () -> Unit) -> Unit)? = null,
    onOpenIncident: () -> Unit = {},
) {
    var destination by rememberSaveable { mutableStateOf(MainDestination.HOME) }
    var homeTab by rememberSaveable { mutableStateOf(HomeTab.NOTICES) }
    val screenStates = rememberSaveableStateHolder()
    var showPersonalData by rememberSaveable(user.id) { mutableStateOf(false) }
    var personalData by remember(user.id, mobileSettings) { mutableStateOf(mobileSettings?.personalData(user.id) ?: PersonalData()) }
    val connectedActions = actions.copy(
        onCheckIn = actions.onCheckIn ?: { destination = MainDestination.CHECK_IN },
        onOfflineData = actions.onOfflineData ?: { destination = MainDestination.OFFLINE_DATA },
        onReportDanger = actions.onReportDanger ?: incident?.let { {
            onOpenIncident()
            destination = MainDestination.INCIDENT
        } },
        onReports = actions.onReports ?: { destination = MainDestination.REPORTS },
        onSettings = actions.onSettings ?: mobileSettings?.let { { destination = MainDestination.SETTINGS } },
        onNotifications = actions.onNotifications ?: mobileSettings?.let { { destination = MainDestination.SETTINGS } },
        onPersonalData = actions.onPersonalData ?: mobileSettings?.let { { showPersonalData = true } },
    )
    val goBack = {
        destination = when (destination) {
            MainDestination.OFFLINE_DATA, MainDestination.SETTINGS, MainDestination.REPORTS -> MainDestination.PROFILE
            else -> MainDestination.HOME
        }
    }
    BackHandler(destination != MainDestination.HOME, onBack = goBack)

    if (showPersonalData && mobileSettings != null) {
        PersonalDataDialog(personalData, onSave = {
            mobileSettings.savePersonalData(user.id, it)
            personalData = mobileSettings.personalData(user.id)
            showPersonalData = false
        }, onClose = { showPersonalData = false })
    }

    val hasFullScreenForm = destination == MainDestination.CHECK_IN || destination == MainDestination.INCIDENT
    Column(Modifier.fillMaxSize().background(ResiliaColors.AppBackground)) {
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        if (!hasFullScreenForm) {
            Spacer(Modifier.height(when (destination) {
                MainDestination.OFFLINE_DATA -> topInset
                MainDestination.SETTINGS, MainDestination.REPORTS -> maxOf(40.dp, topInset + 8.dp)
                else -> maxOf(36.dp, topInset)
            }))
        }
        Box(Modifier.weight(1f)) {
            screenStates.SaveableStateProvider(destination.name) {
                when (destination) {
                    MainDestination.HOME -> HomeScreen(state, homeTab, { homeTab = it }, onRetry, connectedActions)
                    MainDestination.PROFILE -> ProfileScreen(user, state.messages.condition, connectedActions,
                        displayName = personalData.name.ifBlank { user.username })
                    MainDestination.CHECK_IN -> CheckInRoute(checkIn, goBack)
                    MainDestination.OFFLINE_DATA -> OfflineDataRoute(offlineData?.copy(onOpenMessages = {
                        destination = MainDestination.HOME; homeTab = HomeTab.SENT
                    }), goBack)
                    MainDestination.INCIDENT -> incident?.invoke(goBack)
                    MainDestination.SETTINGS -> mobileSettings?.let { SettingsScreen(it, goBack) }
                    MainDestination.REPORTS -> ReportsScreen(state, goBack, onRetry, actions.onMessageDetail)
                }
            }
        }
        if (!hasFullScreenForm) {
            MainNavigationBar(if (destination == MainDestination.HOME) MainDestination.HOME else MainDestination.PROFILE,
                { destination = it }, actions.onSos)
        }
    }
}
