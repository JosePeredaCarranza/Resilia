package com.resilia.app.ui.sos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import java.io.File

@Composable
fun SosFlowScreen(
    viewModel: SosViewModel,
    onSalirAlInicio: () -> Unit = {},
    reportPhoto: (String) -> File? = { null },
) {
    val state by viewModel.state.collectAsState()
    val cerrarFlujo = {
        viewModel.irAFormulario()
        onSalirAlInicio()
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
            onVolverClick = cerrarFlujo
        )
        "CONFIRMACION" -> Box(Modifier.fillMaxSize().background(SosBgDark).statusBarsPadding().navigationBarsPadding()) {
            ConfirmacionSosScreen(state, cerrarFlujo, viewModel::irATrazabilidad)
        }
        "TRAZABILIDAD" -> DetalleTrazabilidadScreen(
            state = state,
            onVolverClick = cerrarFlujo,
            photo = state.selectedMessage?.takeIf { it.isLocalOrigin }?.message?.id?.let(reportPhoto),
        )
        "ACERCA_DE" -> Box(Modifier.fillMaxSize().background(SosBgDark).statusBarsPadding().navigationBarsPadding()) {
            AcercaDeScreen(onVolverClick = cerrarFlujo)
        }
    }
}
