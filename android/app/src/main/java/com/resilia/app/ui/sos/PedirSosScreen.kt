package com.resilia.app.ui.sos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.FeatureMessage
import com.resilia.app.ui.components.FormKeyboard
import com.resilia.app.ui.components.rememberFormKeyboard
import com.resilia.app.ui.theme.ResiliaColors
import com.resilia.app.ui.theme.RESILIATheme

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
    locationServiceOff: Boolean = false,
    onRefreshLocation: (() -> Unit)? = null,
) {
    val keyboard = rememberFormKeyboard()
    BoxWithConstraints(
        Modifier.fillMaxSize().then(keyboard.outsideTaps()).background(ResiliaColors.AppBackground)
            .statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        val narrow = maxWidth <= 370.dp
        val horizontalInset = if (narrow) 14.dp else 18.dp
        Column {
            SosFormHeader(onVolverClick, narrow)
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = horizontalInset, end = horizontalInset, top = if (narrow) 16.dp else 14.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (narrow) 21.dp else 17.dp),
            ) {
                SosFormNotice(narrow)
                Column(verticalArrangement = Arrangement.spacedBy(if (narrow) 9.dp else 7.dp)) {
                    SosLocationCard(state, permissionHint, locationEnabled, onRefreshLocation, narrow, locationServiceOff)
                    SosReferenceField(state, onReferenciaChange, keyboard, narrow)
                }
                SosIncidents(state, onIncidenteClick, narrow)
                SosQuickInformation(state, onHeridosClick, onCantidadClick, onVulnerableClick, narrow)
            }
            HorizontalDivider(color = SosFormColors.Divider)
            Column(Modifier.padding(start = horizontalInset, end = horizontalInset, top = 11.dp, bottom = 11.dp)) {
                state.errorMessage?.let {
                    Box(Modifier.padding(bottom = 8.dp)) { FeatureMessage(it, isError = true) }
                }
                SosSubmitButton(state.isSubmitting) {
                    keyboard.dismiss()
                    onEnviarSosClick()
                }
            }
        }
    }
}

@Composable
private fun SosFormHeader(onBack: () -> Unit, narrow: Boolean) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 61.dp)
                .padding(start = if (narrow) 3.dp else 7.dp, end = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Volver" }) {
                SosFormIcon(R.raw.sos_form_arrow, 25)
            }
            AppText("Pedir SOS", 21f, weight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        }
        HorizontalDivider(color = SosFormColors.Divider)
    }
}

@Composable
private fun SosReferenceField(
    state: SosUiState,
    onReferenceChange: (String) -> Unit,
    keyboard: FormKeyboard,
    narrow: Boolean,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(11.dp)
    val hint = "Piso, aula o referencia (opcional)"
    BasicTextField(
        value = state.referencia,
        onValueChange = onReferenceChange,
        enabled = !state.isSubmitting,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard.dismiss() }),
        cursorBrush = SolidColor(SosFormColors.Yellow),
        textStyle = TextStyle(
            color = ResiliaColors.BrandText,
            fontSize = if (focused) 18.sp else 12.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        modifier = Modifier.fillMaxWidth().then(keyboard.field()).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = hint },
        decorationBox = { input ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = if (narrow) 45.dp else 42.dp)
                    .clip(shape).background(ResiliaColors.Card)
                    .border(1.dp, if (focused) SosFormColors.Yellow else SosFormColors.Divider, shape)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SosFormIcon(R.raw.sos_form_pencil, 18, ResiliaColors.Secondary)
                Box(Modifier.weight(1f)) {
                    if (state.referencia.isEmpty()) {
                        AppText(hint, if (focused) 15f else 12f, color = ResiliaColors.Muted, maxLines = 1)
                    }
                    input()
                }
            }
        },
    )
}

@Composable
private fun SosIncidents(state: SosUiState, onIncident: (String) -> Unit, narrow: Boolean) {
    val selected = state.incidenteSeleccionado.split(", ")
    Column(verticalArrangement = Arrangement.spacedBy(if (narrow) 11.dp else 9.dp)) {
        SosFormHeading("¿Qué está pasando?", "Elige una o más")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            incidentOptions.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (icon, label) ->
                        val incident = label.replace('\n', ' ')
                        SosIncidentCard(icon, label, incident in selected, !state.isSubmitting, narrow, Modifier.weight(1f)) {
                            onIncident(incident)
                        }
                    }
                }
            }
        }
    }
}

private val incidentOptions = listOf(
    R.raw.sos_form_warning to "Persona\natrapada",
    R.raw.sos_form_plus to "Emergencia\nmédica",
    R.raw.sos_form_collapse to "Peligro de\ncolapso",
    R.raw.sos_form_flame to "Fuego o\nhumo",
)

@Composable
private fun SosQuickInformation(
    state: SosUiState,
    onInjuries: (String) -> Unit,
    onCount: (String) -> Unit,
    onVulnerable: (String) -> Unit,
    narrow: Boolean,
) {
    val enabled = !state.isSubmitting
    Column(verticalArrangement = Arrangement.spacedBy(if (narrow) 11.dp else 9.dp)) {
        SosFormHeading("Información rápida", "Opcional")
        Column(Modifier.fillMaxWidth().background(ResiliaColors.Card, RoundedCornerShape(13.dp)).padding(horizontal = 12.dp)) {
            SosFormQuestion("¿Hay heridos?", R.raw.sos_form_heart, narrow) {
                SosFormChoice("Sí", state.hayHeridos == "SÍ", enabled, narrow) { onInjuries("SÍ") }
                SosFormChoice("No", state.hayHeridos == "NO", enabled, narrow) { onInjuries("NO") }
            }
            HorizontalDivider(color = SosFormColors.Divider)
            SosFormQuestion("¿Cuántas personas?", R.raw.sos_form_people, narrow) {
                SosFormChoice("1", state.cantidadPersonas == "1", enabled, narrow) { onCount("1") }
                SosFormChoice("2 a 5", state.cantidadPersonas == "2 a 5", enabled, narrow) { onCount("2 a 5") }
                SosFormChoice("+5", state.cantidadPersonas == "Más de 5", enabled, narrow) { onCount("Más de 5") }
            }
            HorizontalDivider(color = SosFormColors.Divider)
            SosFormQuestion("¿Hay vulnerables?", R.raw.sos_form_user, narrow) {
                SosFormChoice("Niños", state.vulnerableSeleccionado.contains("Niños"), enabled, narrow) {
                    onVulnerable("Niños")
                }
                SosFormChoice("A. mayores", state.vulnerableSeleccionado.contains("A. Mayores"), enabled, narrow) {
                    onVulnerable("A. Mayores")
                }
            }
        }
    }
}

@Composable
private fun SosSubmitButton(submitting: Boolean, onSubmit: () -> Unit) {
    val foreground = if (submitting) ResiliaColors.Secondary else Color(0xFFF4F4F4)
    Button(
        onClick = onSubmit,
        enabled = !submitting,
        modifier = Modifier.fillMaxWidth().heightIn(min = 57.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = SosFormColors.Red, disabledContainerColor = ResiliaColors.Card),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
            SosFormIcon(R.raw.sos_form_sos, 23, foreground)
            AppText(
                if (submitting) "GUARDANDO SOS…" else "ENVIAR SOS AHORA",
                15f,
                color = foreground,
                weight = FontWeight.ExtraBold,
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SosFormIcon(R.raw.sos_form_info, 13, ResiliaColors.Secondary)
        AppText(
            "Se guardará y enviará cuando exista una ruta disponible.",
            10.5f,
            color = ResiliaColors.Muted,
            align = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
private fun PreviewPedirSos() {
    RESILIATheme {
        PedirSosScreen(
            state = SosUiState(incidenteSeleccionado = "Persona atrapada", hayHeridos = "SÍ", cantidadPersonas = "2 a 5"),
            onReferenciaChange = {},
            onIncidenteClick = {},
            onHeridosClick = {},
            onCantidadClick = {},
            onVulnerableClick = {},
            onEnviarSosClick = {},
            locationEnabled = true,
            onRefreshLocation = {},
        )
    }
}
