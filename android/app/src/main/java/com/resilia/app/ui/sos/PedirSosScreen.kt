package com.resilia.app.ui.sos

import com.resilia.app.ui.theme.SosColors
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resilia.app.ui.components.FeatureHeader
import com.resilia.app.ui.components.FeatureMessage
import com.resilia.app.ui.components.rememberFormKeyboard

@Composable
fun PedirSosScreen(
    state: SosUiState,
    onReferenciaChange: (String) -> Unit,
    onIncidenteClick: (String) -> Unit,
    onHeridosClick: (String) -> Unit,
    onCantidadClick: (String) -> Unit,
    onVulnerableClick: (String) -> Unit,
    onEnviarSosClick: () -> Unit,
    onVolverClick: () -> Unit = {},
    locationEnabled: Boolean = false,
    permissionHint: Boolean = false,
    onRefreshLocation: (() -> Unit)? = null,
) {
    var referenceFocused by remember { mutableStateOf(false) }
    val referenceStyle = LocalTextStyle.current
    val keyboard = rememberFormKeyboard()
    Column(
        modifier = Modifier.fillMaxSize().then(keyboard.outsideTaps()).background(SosColors.Background)
            .imePadding().navigationBarsPadding()
    ) {
        FeatureHeader("Pedir SOS", onVolverClick,
            modifier = Modifier.background(SosColors.Panel).statusBarsPadding().padding(top = 8.dp))

        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(SosColors.Primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▲", color = SosColors.OnPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Solicita ayuda urgente", color = SosColors.Text, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Tu alerta se guarda en el teléfono y se envía cuando hay una ruta disponible.",
                        color = SosColors.Secondary,
                        fontSize = 12.sp,
                    )
                }
            }

            SosLocationCard(state, permissionHint, locationEnabled, onRefreshLocation)

            OutlinedTextField(
                value = state.referencia,
                onValueChange = onReferenciaChange,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth().then(keyboard.field()).onFocusChanged { referenceFocused = it.isFocused },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard.dismiss() }),
                textStyle = if (referenceFocused) referenceStyle.copy(fontSize = 18.sp) else referenceStyle,
                placeholder = {
                    Text("Piso, aula o referencia (opcional)", color = SosColors.Secondary,
                        fontSize = if (referenceFocused) 15.sp else 13.sp)
                },
                leadingIcon = { Text("✎", color = SosColors.Focus, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SosColors.Focus,
                    unfocusedBorderColor = SosColors.Border,
                    focusedTextColor = SosColors.Text,
                    unfocusedTextColor = SosColors.Text,
                    focusedContainerColor = SosColors.Field,
                    unfocusedContainerColor = SosColors.Field
                )
            )

            Text("¿Qué está pasando?", color = SosColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)

            val selectedIncidents = state.incidenteSeleccionado.split(", ")
            incidentOptions.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (icon, label) ->
                        val incident = label.replace('\n', ' ')
                        TarjetaIncidenteItem(
                            icono = icon,
                            titulo = label,
                            seleccionado = incident in selectedIncidents,
                            enabled = !state.isSubmitting,
                            modifier = Modifier.weight(1f),
                            onClick = { onIncidenteClick(incident) },
                        )
                    }
                }
            }

            Text("Información rápida", color = SosColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)

            PreguntaRapida("¿Hay heridos?") {
                BotonOpcionRapida("SÍ", state.hayHeridos == "SÍ", !state.isSubmitting) { onHeridosClick("SÍ") }
                BotonOpcionRapida("NO", state.hayHeridos == "NO", !state.isSubmitting) { onHeridosClick("NO") }
            }
            PreguntaRapida("¿Cuántas personas?", optionSpacing = 6.dp) {
                listOf("1", "2 a 5", "Más de 5").forEach { option ->
                    BotonOpcionRapida(option, state.cantidadPersonas == option, !state.isSubmitting) { onCantidadClick(option) }
                }
            }
            PreguntaRapida("¿Hay vulnerables?") {
                BotonOpcionRapida("Niños 👶", state.vulnerableSeleccionado.contains("Niños"), !state.isSubmitting) {
                    onVulnerableClick("Niños")
                }
                BotonOpcionRapida("A. Mayores 🧓", state.vulnerableSeleccionado.contains("A. Mayores"), !state.isSubmitting) {
                    onVulnerableClick("A. Mayores")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            state.errorMessage?.let { FeatureMessage(it, isError = true) }
            Button(
                onClick = {
                    keyboard.dismiss()
                    onEnviarSosClick()
                },
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SosColors.Primary)
            ) {
                Text(
                    text = if (state.isSubmitting) "GUARDANDO SOS…" else "●   ENVIAR SOS AHORA",
                    color = if (state.isSubmitting) SosColors.Secondary else SosColors.OnPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Text(
                text = "Se guardará en el teléfono y se enviará cuando haya conexión.",
                color = SosColors.Secondary,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

private val incidentOptions = listOf(
    "⚠️" to "Persona\natrapada",
    "➕" to "Emergencia\nmédica",
    "🏚️" to "Peligro de\ncolapso",
    "🔥" to "Fuego o\nhumo",
)

@Composable
private fun PreguntaRapida(title: String, optionSpacing: Dp = 8.dp, options: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = SosColors.Secondary, fontSize = 13.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(optionSpacing)) { options() }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
fun PreviewPedirSosUnico() {
    val viewModel = androidx.compose.runtime.remember { SosViewModel() }
    SosFlowScreen(viewModel = viewModel)
}
