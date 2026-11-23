package com.resilia.app.ui.sos

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.data.preferences.hasPreciseLocationPermission
import com.resilia.app.data.preferences.preciseLocationPermissions
import com.resilia.app.ui.theme.SosColors
import java.io.File

@Composable
fun SosFlowScreen(
    viewModel: SosViewModel,
    onClose: () -> Unit = {},
    reportPhoto: (String) -> File? = { null },
    mobileSettings: MobileSettingsStore? = null,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val settings = mobileSettings?.state?.collectAsState()?.value
    var permissionHint by remember { mutableStateOf(false) }
    var precise by remember { mutableStateOf(context.hasPreciseLocationPermission()) }
    val locationEnabled = settings?.shareLocation == true && precise
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        precise = context.hasPreciseLocationPermission()
        permissionHint = !precise
        mobileSettings?.update { it.copy(shareLocation = precise) }
    }
    LaunchedEffect(state.pantallaActual, locationEnabled) {
        if (state.pantallaActual == "FORMULARIO" && !state.isSubmitting) {
            viewModel.updateLocation(locationEnabled)
        }
    }
    val cerrarFlujo = {
        if (!state.isSubmitting) {
            viewModel.leaveFlow()
            onClose()
        }
    }
    BackHandler(onBack = cerrarFlujo)

    when (state.pantallaActual) {
        "FORMULARIO" -> PedirSosScreen(
            state = state,
            onReferenciaChange = viewModel::updateReferencia,
            onIncidenteClick = viewModel::selectIncidente,
            onHeridosClick = viewModel::selectHeridos,
            onCantidadClick = viewModel::selectCantidadPersonas,
            onVulnerableClick = viewModel::selectVulnerable,
            onEnviarSosClick = viewModel::enviarSos,
            onVolverClick = cerrarFlujo,
            locationEnabled = locationEnabled,
            permissionHint = permissionHint,
            onRefreshLocation = mobileSettings?.let { store ->
                {
                    precise = context.hasPreciseLocationPermission()
                    if (!precise) locationPermission.launch(preciseLocationPermissions)
                    else if (!store.state.value.shareLocation) store.update { it.copy(shareLocation = true) }
                    else viewModel.updateLocation(true)
                }
            },
        )
        "CONFIRMACION" -> Box(Modifier.fillMaxSize().background(SosColors.Background).statusBarsPadding().navigationBarsPadding()) {
            ConfirmacionSosScreen(state, cerrarFlujo)
        }
        "TRAZABILIDAD" -> DetalleTrazabilidadScreen(
            state = state,
            onVolverClick = cerrarFlujo,
            photo = state.selectedMessage?.takeIf { it.isLocalOrigin }?.message?.id?.let(reportPhoto),
        )
        "ACERCA_DE" -> Box(Modifier.fillMaxSize().background(SosColors.Background).statusBarsPadding().navigationBarsPadding()) {
            AcercaDeScreen(onVolverClick = cerrarFlujo)
        }
    }
}
