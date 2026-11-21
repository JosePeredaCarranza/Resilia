package com.resilia.app

import android.os.Bundle
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import com.resilia.app.ui.checkin.CheckInViewModel
import com.resilia.app.ui.checkin.CheckInBinding
import com.resilia.app.ui.incident.IncidentScreen
import com.resilia.app.ui.incident.IncidentViewModel
import com.resilia.app.ui.offline.OfflineDataViewModel
import com.resilia.app.ui.offline.OfflineDataBinding
import com.resilia.app.p2p.MeshService
import com.resilia.app.p2p.transport.NearbyPermissionsHelper
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf

class MainActivity : ComponentActivity() {
    private val app get() = application as ResiliaApplication
    private val meshPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (app.sessions.current.value != null) MeshService.start(this)
    }
    private val loginViewModel: LoginViewModel by viewModels {
        LoginViewModel.Factory((application as ResiliaApplication).sessions)
    }
    private val homeViewModel: HomeViewModel by viewModels {
        HomeViewModel.Factory(application as ResiliaApplication)
    }
    private val sosViewModel: SosViewModel by viewModels {
        SosViewModel.Factory(app.creation, app.messages)
    }
    private val checkInViewModel: CheckInViewModel by viewModels { CheckInViewModel.Factory(app.creation) }
    private val incidentViewModel: IncidentViewModel by viewModels { IncidentViewModel.Factory(app.creation, app.reportPhotos) }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val offlineViewModel: OfflineDataViewModel by viewModels {
        val lastSync = app.sessions.current.flatMapLatest { session ->
            if (session == null) flowOf(null)
            else app.database.integrationDao().observeSyncState(app.synchronizer.stream(session.user.id))
                .map { it?.lastSuccess?.let(Instant::parse) }
        }
        OfflineDataViewModel.Factory(app.messages, app.preferences, { app.synchronizer.synchronize(force = true) }, lastSync)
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
            val settings by app.mobileSettings.state.collectAsState()
            RESILIATheme(darkTheme = settings.darkMode, dynamicColor = false) {
                val state by loginViewModel.state.collectAsState()
                var showSosFlow by rememberSaveable { mutableStateOf(false) }
                val navigation = rememberSaveableStateHolder()
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
                        !settings.darkMode && state.session != null && !showSosFlow
                }

                LaunchedEffect(loginViewModel) {
                    loginViewModel.messages.collect { message ->
                        Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                    }
                }
                val session = state.session
                LaunchedEffect(session?.user?.id) {
                    showSosFlow = false
                    if (session != null) requestMeshPermissions()
                }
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
                        onSalirAlInicio = { showSosFlow = false },
                        reportPhoto = app.reportPhotos::find,
                    )
                } else {
                    val homeState by homeViewModel.state.collectAsState()
                    val checkInState by checkInViewModel.state.collectAsState()
                    val offlineState by offlineViewModel.state.collectAsState()
                    val profileEdit by loginViewModel.profileEdit.collectAsState()
                    navigation.SaveableStateProvider(session.user.id) { MainScreens(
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
                            onMessageDetail = { id ->
                                sosViewModel.openMessage(id)
                                showSosFlow = true
                            },
                            onLogout = loginViewModel::logout
                        ),
                        checkIn = CheckInBinding(checkInState, checkInViewModel::onStatusSelected, checkInViewModel::submit),
                        offlineData = OfflineDataBinding(offlineState, offlineViewModel::onResourceEnabledChange,
                            offlineViewModel::synchronizeNow, {}),
                        mobileSettings = app.mobileSettings,
                        incident = { back -> IncidentScreen(incidentViewModel, back) },
                        onOpenIncident = incidentViewModel::reset,
                        profileEdit = profileEdit,
                        onSaveProfile = loginViewModel::saveProfile,
                        onOpenPersonalData = loginViewModel::resetProfileFeedback,
                        onRefreshProfile = loginViewModel::restoreProfileDetails,
                    ) }
                }
            }
        }
    }

    private fun requestMeshPermissions() {
        val permissions = NearbyPermissionsHelper.getRequiredPermissions().toMutableList()
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) MeshService.start(this)
        else meshPermissions.launch(missing.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        if (app.sessions.current.value != null) MeshService.start(this)
    }
}
