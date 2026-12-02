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
import com.resilia.app.data.auth.ProfileUpdate
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.ui.home.HomeScreen
import com.resilia.app.ui.home.HomeTab
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.profile.ProfileScreen
import com.resilia.app.ui.profile.IdentifierScreen
import com.resilia.app.ui.profile.PersonalDataScreen
import com.resilia.app.ui.login.ProfileEditState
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
    offlineData: (@Composable () -> OfflineDataBinding)? = null,
    mobileSettings: MobileSettingsStore? = null,
    incident: (@Composable (onBack: () -> Unit) -> Unit)? = null,
    onOpenIncident: () -> Unit = {},
    onOpenCheckIn: () -> Unit = {},
    profileEdit: ProfileEditState = ProfileEditState(),
    onSaveProfile: ((ProfileUpdate) -> Unit)? = null,
    onOpenPersonalData: () -> Unit = {},
    onRefreshProfile: (suspend () -> Boolean)? = null,
    communityAlertId: String? = null,
    onCommunityAlertOpened: () -> Unit = {},
) {
    var destination by rememberSaveable { mutableStateOf(MainDestination.HOME) }
    var homeTab by rememberSaveable { mutableStateOf(HomeTab.NOTICES) }
    LaunchedEffect(communityAlertId) {
        if (communityAlertId != null) {
            destination = MainDestination.HOME
            homeTab = HomeTab.ALERTS
            onCommunityAlertOpened()
        }
    }
    val screenStates = rememberSaveableStateHolder()
    val accountScreen = destination == MainDestination.IDENTIFIER || destination == MainDestination.PERSONAL_DATA
    val connectedActions = actions.copy(
        onCheckIn = actions.onCheckIn ?: {
            onOpenCheckIn()
            destination = MainDestination.CHECK_IN
        },
        onOfflineData = actions.onOfflineData ?: { destination = MainDestination.OFFLINE_DATA },
        onReportDanger = actions.onReportDanger ?: incident?.let { {
            onOpenIncident()
            destination = MainDestination.INCIDENT
        } },
        onReports = actions.onReports ?: { destination = MainDestination.REPORTS },
        onSettings = actions.onSettings ?: mobileSettings?.let { { destination = MainDestination.SETTINGS } },
        onNotifications = actions.onNotifications ?: mobileSettings?.let { { destination = MainDestination.SETTINGS } },
        onPersonalData = actions.onPersonalData ?: {
            onOpenPersonalData()
            destination = MainDestination.PERSONAL_DATA
        },
    )
    val goBack = {
        destination = when (destination) {
            MainDestination.OFFLINE_DATA, MainDestination.SETTINGS, MainDestination.REPORTS,
            MainDestination.IDENTIFIER, MainDestination.PERSONAL_DATA -> MainDestination.PROFILE
            else -> MainDestination.HOME
        }
    }
    BackHandler(destination != MainDestination.HOME, onBack = goBack)

    var profileRefreshAttempt by remember { mutableIntStateOf(0) }
    var isRefreshingProfile by remember { mutableStateOf(false) }
    LaunchedEffect(accountScreen, user.id, user.publicIdentifier, profileRefreshAttempt) {
        if (accountScreen && user.publicIdentifier == null && onRefreshProfile != null) {
            isRefreshingProfile = true
            try {
                onRefreshProfile()
            } finally {
                isRefreshingProfile = false
            }
        }
    }

    val hasFullScreenForm = destination == MainDestination.CHECK_IN || destination == MainDestination.INCIDENT
    Column(Modifier.fillMaxSize().background(if (accountScreen) ResiliaColors.AccountBackground
        else ResiliaColors.AppBackground).then(if (accountScreen) Modifier.imePadding() else Modifier)) {
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        if (!hasFullScreenForm) {
            Spacer(Modifier.height(when (destination) {
                MainDestination.OFFLINE_DATA, MainDestination.IDENTIFIER, MainDestination.PERSONAL_DATA -> topInset
                MainDestination.SETTINGS, MainDestination.REPORTS -> maxOf(40.dp, topInset + 8.dp)
                else -> maxOf(36.dp, topInset)
            }))
        }
        Box(Modifier.weight(1f)) {
            screenStates.SaveableStateProvider(destination.name) {
                when (destination) {
                    MainDestination.HOME -> HomeScreen(state, homeTab, { homeTab = it }, onRetry, connectedActions)
                    MainDestination.PROFILE -> ProfileScreen(user, state.messages.condition, connectedActions,
                        onOpenIdentifier = { destination = MainDestination.IDENTIFIER })
                    MainDestination.CHECK_IN -> CheckInRoute(checkIn, goBack)
                    MainDestination.OFFLINE_DATA ->
                        OfflineDataRoute(offlineData?.invoke()?.copy(onOpenMessage = actions.onMessageDetail), goBack)
                    MainDestination.INCIDENT -> incident?.invoke(goBack)
                    MainDestination.SETTINGS -> mobileSettings?.let { SettingsScreen(it, goBack) }
                    MainDestination.REPORTS -> ReportsScreen(state, goBack, onRetry, actions.onMessageDetail)
                    MainDestination.IDENTIFIER -> IdentifierScreen(user.publicIdentifier, goBack, isRefreshingProfile,
                        onRetry = onRefreshProfile?.let { { profileRefreshAttempt++ } })
                    MainDestination.PERSONAL_DATA -> PersonalDataScreen(user, state.messages.condition, profileEdit,
                        onSaveProfile, goBack)
                }
            }
        }
        val keyboardVisible = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
        if (!hasFullScreenForm && (!accountScreen || !keyboardVisible)) {
            MainNavigationBar(if (destination == MainDestination.HOME) MainDestination.HOME else MainDestination.PROFILE,
                { destination = it }, actions.onSos, accountStyle = accountScreen)
        }
    }
}
