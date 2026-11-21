package com.resilia.app.ui.sos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resilia.app.ui.components.FeatureHeader
import androidx.compose.runtime.CompositionLocalProvider
import com.resilia.app.ui.theme.LocalResiliaDark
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

@Composable
fun PedirSosScreen(
    state: SosUiState,
    onReferenciaChange: (String) -> Unit,
    onIncidenteClick: (String) -> Unit,
    onHeridosClick: (String) -> Unit,
    onCantidadClick: (String) -> Unit,
    onVulnerableClick: (String) -> Unit,
    onEnviarSosClick: () -> Unit,
    onVolverClick: () -> Unit = {}
) {
    var referenceFocused by remember { mutableStateOf(false) }
    val referenceStyle = LocalTextStyle.current
    Column(
        modifier = Modifier.fillMaxSize().background(SosBgDark)
            .imePadding().navigationBarsPadding()
    ) {
        CompositionLocalProvider(LocalResiliaDark provides true) {
            FeatureHeader("Pedir SOS", onVolverClick,
                modifier = Modifier.background(SosCardDark).statusBarsPadding().padding(top = 8.dp))
        }

        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = SosCardDark),
                border = BorderStroke(1.dp, SosBorderDark)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFC92A2A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "▲", color = SosTextWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(text = "Solicita ayuda urgente", color = SosTextWhite, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Se enviará sin internet de forma automática a rescatistas y teléfonos cercanos.",
                            color = SosTextGray,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = SosCardDark),
                border = BorderStroke(1.dp, SosBorderDark)
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF253240)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "📍", fontSize = 16.sp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(text = "Tu ubicación estimada", color = SosTextWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(text = state.ubicacionEstimada, color = SosTextGray, fontSize = 12.sp)
                    }
                }
            }

            OutlinedTextField(
                value = state.referencia,
                onValueChange = onReferenciaChange,
                modifier = Modifier.fillMaxWidth().onFocusChanged { referenceFocused = it.isFocused },
                textStyle = if (referenceFocused) referenceStyle.copy(fontSize = 18.sp) else referenceStyle,
                placeholder = {
                    Text("Piso, aula o referencia (opcional)", color = SosTextGray,
                        fontSize = if (referenceFocused) 15.sp else 13.sp)
                },
                leadingIcon = { Text(text = "✎", color = SosYellowFocus, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SosYellowFocus,
                    unfocusedBorderColor = SosBorderDark,
                    focusedTextColor = SosTextWhite,
                    unfocusedTextColor = SosTextWhite,
                    focusedContainerColor = Color(0xFF141C24),
                    unfocusedContainerColor = Color(0xFF141C24)
                )
            )

            Text(text = "¿Qué está pasando?", color = SosTextWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TarjetaIncidenteItem(
                    modifier = Modifier.weight(1f),
                    icono = "⚠️",
                    titulo = "Persona\natrapada",
                    seleccionado = state.incidenteSeleccionado.contains("Persona atrapada"),
                    onClick = { onIncidenteClick("Persona atrapada") }
                )
                TarjetaIncidenteItem(
                    modifier = Modifier.weight(1f),
                    icono = "➕",
                    titulo = "Emergencia\nmédica",
                    seleccionado = state.incidenteSeleccionado.contains("Emergencia médica"),
                    onClick = { onIncidenteClick("Emergencia médica") }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TarjetaIncidenteItem(
                    modifier = Modifier.weight(1f),
                    icono = "🏚️",
                    titulo = "Peligro de\ncolapso",
                    seleccionado = state.incidenteSeleccionado.contains("Peligro de colapso"),
                    onClick = { onIncidenteClick("Peligro de colapso") }
                )
                TarjetaIncidenteItem(
                    modifier = Modifier.weight(1f),
                    icono = "🔥",
                    titulo = "Fuego o\nhumo",
                    seleccionado = state.incidenteSeleccionado.contains("Fuego o humo"),
                    onClick = { onIncidenteClick("Fuego o humo") }
                )
            }

            Text(text = "Información rápida", color = SosTextWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "¿Hay heridos?", color = SosTextGray, fontSize = 13.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonOpcionRapida("SÍ", state.hayHeridos == "SÍ") { onHeridosClick("SÍ") }
                    BotonOpcionRapida("NO", state.hayHeridos == "NO") { onHeridosClick("NO") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "¿Cuántas personas?", color = SosTextGray, fontSize = 13.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BotonOpcionRapida("1", state.cantidadPersonas == "1") { onCantidadClick("1") }
                    BotonOpcionRapida("2 a 5", state.cantidadPersonas == "2 a 5") { onCantidadClick("2 a 5") }
                    BotonOpcionRapida("Más de 5", state.cantidadPersonas == "Más de 5") { onCantidadClick("Más de 5") }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "¿Hay vulnerables?", color = SosTextGray, fontSize = 13.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonOpcionRapida("Niños 👶", state.vulnerableSeleccionado.contains("Niños")) { onVulnerableClick("Niños") }
                    BotonOpcionRapida("A. Mayores 🧓", state.vulnerableSeleccionado.contains("A. Mayores")) { onVulnerableClick("A. Mayores") }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = onEnviarSosClick,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SosRedPrimary)
            ) {
                Text(text = "●   ENVIAR SOS AHORA", color = SosTextWhite, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }

            Text(
                text = state.errorMessage ?: "Se guardará en el teléfono y se enviará cuando haya conexión.",
                color = SosTextGray,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
fun PreviewPedirSosUnico() {
    val viewModel = androidx.compose.runtime.remember { SosViewModel() }
    SosFlowScreen(viewModel = viewModel)
}
