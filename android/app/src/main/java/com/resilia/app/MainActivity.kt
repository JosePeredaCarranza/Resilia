package com.resilia.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.resilia.app.ui.login.LoginScreen
import com.resilia.app.ui.login.LoginViewModel
import com.resilia.app.ui.home.HomeViewModel
import com.resilia.app.ui.navigation.MainScreens
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.theme.RESILIATheme

class MainActivity : ComponentActivity() {
    private val loginViewModel: LoginViewModel by viewModels {
        LoginViewModel.Factory((application as ResiliaApplication).sessions)
    }
    private val homeViewModel: HomeViewModel by viewModels {
        HomeViewModel.Factory(application as ResiliaApplication)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { loginViewModel.state.value.isRestoringSession }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent {
            RESILIATheme {
                val state by loginViewModel.state.collectAsState()
                LaunchedEffect(loginViewModel) {
                    loginViewModel.messages.collect { message ->
                        Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                    }
                }
                val session = state.session
                if (session == null) LoginScreen(
                    state = state,
                    onUsernameChange = loginViewModel::updateUsername,
                    onPasswordChange = loginViewModel::updatePassword,
                    onPasswordVisibilityChange = loginViewModel::togglePasswordVisibility,
                    onLogin = loginViewModel::login,
                )
                else {
                    val homeState by homeViewModel.state.collectAsState()
                    MainScreens(session.user, homeState, homeViewModel::retry,
                        MainActions(onLogout = loginViewModel::logout))
                }
            }
        }
    }
}
