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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.resilia.app.ui.home.HomeViewModel
import com.resilia.app.ui.login.LoginScreen
import com.resilia.app.ui.login.LoginViewModel
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.navigation.MainScreens
import com.resilia.app.ui.sos.SosFlowScreen
import com.resilia.app.ui.sos.SosViewModel
import com.resilia.app.ui.theme.RESILIATheme

class MainActivity : ComponentActivity() {
    private val loginViewModel: LoginViewModel by viewModels {
        LoginViewModel.Factory((application as ResiliaApplication).sessions)
    }
    private val homeViewModel: HomeViewModel by viewModels {
        HomeViewModel.Factory(application as ResiliaApplication)
    }
    private val sosViewModel: SosViewModel by viewModels {
        SosViewModel.Factory()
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
                var showSosFlow by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(loginViewModel) {
                    loginViewModel.messages.collect { message ->
                        Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                    }
                }
                val session = state.session
                if (session == null) {
                    LoginScreen(
                        state = state,
                        onUsernameChange = loginViewModel::updateUsername,
                        onPasswordChange = loginViewModel::updatePassword,
                        onPasswordVisibilityChange = loginViewModel::togglePasswordVisibility,
                        onLogin = loginViewModel::login,
                    )
                } else if (showSosFlow) {
                    SosFlowScreen(
                        viewModel = sosViewModel,
                        onSalirAlInicio = { showSosFlow = false }
                    )
                } else {
                    val homeState by homeViewModel.state.collectAsState()
                    MainScreens(
                        user = session.user,
                        state = homeState,
                        onRetry = homeViewModel::retry,
                        actions = MainActions(
                            onSos = {
                                sosViewModel.irAFormulario()
                                showSosFlow = true
                            },
                            onAbout = {
                                sosViewModel.irAAcercaDe()
                                showSosFlow = true
                            },
                            onMessageDetail = {
                                sosViewModel.irATrazabilidad()
                                showSosFlow = true
                            },
                            onLogout = loginViewModel::logout
                        )
                    )
                }
            }
        }
    }
}