package com.resilia.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.ui.home.HomeScreen
import com.resilia.app.ui.home.HomeTab
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.profile.ProfileScreen
import com.resilia.app.ui.theme.ResiliaColors

@Composable
fun MainScreens(
    user: AuthUser,
    state: HomeUiState,
    onRetry: () -> Unit,
    actions: MainActions = MainActions(),
) {
    var destination by rememberSaveable { mutableStateOf(MainDestination.HOME) }
    var homeTab by rememberSaveable { mutableStateOf(HomeTab.NOTICES) }
    BackHandler(destination == MainDestination.PROFILE) { destination = MainDestination.HOME }

    Column(Modifier.fillMaxSize().background(ResiliaColors.AppBackground)) {
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Spacer(Modifier.height(maxOf(36.dp, topInset)))
        Box(Modifier.weight(1f)) {
            when (destination) {
                MainDestination.HOME -> HomeScreen(state, homeTab, { homeTab = it }, onRetry, actions)
                MainDestination.PROFILE -> ProfileScreen(user, state.messages.condition, actions)
            }
        }
        MainNavigationBar(destination, { destination = it }, actions.onSos)
    }
}
