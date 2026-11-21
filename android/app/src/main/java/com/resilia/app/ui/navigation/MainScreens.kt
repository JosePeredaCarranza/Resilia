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
import com.resilia.app.ui.home.HomeScreen
import com.resilia.app.ui.home.HomeTab
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.profile.ProfileScreen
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
) {
    var destination by rememberSaveable { mutableStateOf(MainDestination.HOME) }
    var homeTab by rememberSaveable { mutableStateOf(HomeTab.NOTICES) }
    val screenStates = rememberSaveableStateHolder()
    val connectedActions = actions.copy(
        onCheckIn = actions.onCheckIn ?: { destination = MainDestination.CHECK_IN },
        onOfflineData = actions.onOfflineData ?: { destination = MainDestination.OFFLINE_DATA },
        onReports = actions.onReports ?: { destination = MainDestination.HOME; homeTab = HomeTab.SENT },
    )
    val goBack = {
        destination = if (destination == MainDestination.OFFLINE_DATA) MainDestination.PROFILE
            else MainDestination.HOME
    }
    BackHandler(destination != MainDestination.HOME, onBack = goBack)

    Column(Modifier.fillMaxSize().background(ResiliaColors.AppBackground)) {
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val isAssignedScreen = destination == MainDestination.CHECK_IN || destination == MainDestination.OFFLINE_DATA
        Spacer(Modifier.height(if (isAssignedScreen) topInset else maxOf(36.dp, topInset)))
        Box(Modifier.weight(1f)) {
            screenStates.SaveableStateProvider(destination.name) {
                when (destination) {
                    MainDestination.HOME -> HomeScreen(state, homeTab, { homeTab = it }, onRetry, connectedActions)
                    MainDestination.PROFILE -> ProfileScreen(user, state.messages.condition, connectedActions)
                    MainDestination.CHECK_IN -> CheckInRoute(checkIn, goBack)
                    MainDestination.OFFLINE_DATA -> OfflineDataRoute(offlineData?.copy(onOpenMessages = {
                        destination = MainDestination.HOME; homeTab = HomeTab.SENT
                    }), goBack)
                }
            }
        }
        if (destination != MainDestination.CHECK_IN) {
            MainNavigationBar(if (destination == MainDestination.OFFLINE_DATA) MainDestination.PROFILE else destination,
                { destination = it }, actions.onSos)
        }
    }
}
