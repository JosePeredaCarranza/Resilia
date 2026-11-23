package com.resilia.app.ui.incident

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.FeatureHeader
import com.resilia.app.ui.components.FeatureMessage
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.components.rememberFormKeyboard
import com.resilia.app.ui.theme.ResiliaColors as Colors

@Composable
internal fun IncidentScreen(model: IncidentViewModel, onBack: () -> Unit) {
    val state by model.state.collectAsState()
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.edit { it.copy(photo = uri) }
    }
    var writing by remember { mutableStateOf(false) }
    val keyboard = rememberFormKeyboard()
    val scroll = rememberScrollState()
    LaunchedEffect(state.saved) {
        if (state.saved) scroll.animateScrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxSize().then(keyboard.outsideTaps())
        .background(Colors.IncidentBackground).imePadding().navigationBarsPadding()) {
        FeatureHeader("Reporte de peligro", onBack,
            Modifier.background(Colors.IncidentHeader).statusBarsPadding().padding(top = 8.dp),
            backIcon = R.raw.danger_back, backIconSize = DpSize(15.73.dp, 16.11.dp))
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle("TIPO DE INCIDENTE")
            Column(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                IncidentKind.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                        pair.forEach { kind ->
                            IncidentCard(kind, state.kind == kind, !state.submitting, Modifier.weight(1f)) {
                                model.edit { it.copy(kind = kind) }
                            }
                        }
                    }
                }
            }
            SectionTitle("PREGUNTAS RAPIDAS")
            YesNoRow("¿Impide el paso?", state.blocksPassage, !state.submitting) { yes ->
                model.edit { it.copy(blocksPassage = yes) }
            }
            YesNoRow("¿Peligro expandiéndose?", state.isSpreading, !state.submitting) { yes ->
                model.edit { it.copy(isSpreading = yes) }
            }
            SectionTitle("DETALLES Y FOTO")
            OutlinedTextField(
                value = state.details,
                onValueChange = { value -> if (value.length <= 450) model.edit { it.copy(details = value) } },
                enabled = !state.submitting,
                modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp).then(keyboard.field())
                    .onFocusChanged { writing = it.isFocused },
                textStyle = LocalTextStyle.current.copy(fontSize = if (writing) 16.sp else 14.sp),
                maxLines = 3,
                placeholder = { AppText("Ubicación específica / Detalles", if (writing) 15f else 13f, color = Colors.IncidentMuted) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Colors.Warning, unfocusedBorderColor = Colors.IncidentOutline,
                    focusedTextColor = Colors.BrandText, unfocusedTextColor = Colors.BrandText,
                    focusedContainerColor = Colors.IncidentCard, unfocusedContainerColor = Colors.IncidentCard,
                    cursorColor = Colors.Warning,
                ),
            )
            val photoShape = RoundedCornerShape(16.dp)
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(photoShape)
                .background(Colors.IncidentCard).border(1.dp, Colors.IncidentOutline, photoShape)
                .clickable(enabled = !state.submitting, role = Role.Button) {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }.padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SvgImage(R.raw.danger_photo, Modifier.size(22.4.dp, 18.26.dp))
                AppText(if (state.photo == null) "Adjuntar Foto" else "Cambiar foto", 13f, color = Colors.BrandText)
                state.photo?.let { AsyncImage(it, "Foto adjunta", Modifier.size(36.dp)) }
            }
            if (state.photo != null) {
                TextButton(enabled = !state.submitting && !state.saved,
                    onClick = { model.edit { it.copy(photo = null) } }) { Text("Quitar foto") }
                AppText("La foto se guarda en este dispositivo.", 12f, color = Colors.IncidentMuted)
            }
            state.feedback?.let { FeatureMessage(it, isError = !state.saved) }
        }
        val enabled = state.kind != null && !state.submitting && !state.saved
        Box(Modifier.padding(horizontal = 10.dp, vertical = 10.dp).fillMaxWidth().heightIn(min = 60.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(Brush.horizontalGradient(listOf(
                Colors.IncidentGoldStart.copy(alpha = if (enabled) 1f else 0.6f),
                Colors.IncidentGoldEnd.copy(alpha = if (enabled) 1f else 0.6f))))
            .clickable(enabled = enabled, role = Role.Button) {
                keyboard.dismiss()
                model.publish()
            }
            .padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            AppText(if (state.submitting) "GUARDANDO…" else "PUBLICAR REPORTE", 20f,
                color = Color.White, weight = FontWeight.Bold)
        }
    }
}

@Composable
private fun IncidentCard(kind: IncidentKind, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(modifier.heightIn(min = 156.dp).clip(shape)
        .background(if (selected) Colors.IncidentSelected else Colors.IncidentCard)
        .border(if (selected) 2.dp else 1.dp, if (selected) Colors.Warning else Colors.IncidentOutline, shape)
        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        SvgImage(kind.icon, Modifier.size(kind.width.dp, kind.height.dp))
        AppText(kind.title, 13f, color = if (selected) Color.White else Colors.IncidentMuted, align = TextAlign.Center)
    }
}

@Composable
private fun YesNoRow(question: String, yes: Boolean?, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val pill = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        AppText(question, 13f, modifier = Modifier.weight(1f))
        Row(Modifier.selectableGroup().clip(pill).background(Colors.IncidentCard)
            .border(1.dp, Colors.IncidentOutline, pill).padding(horizontal = 2.dp)) {
            listOf(true, false).forEach { choice ->
                Box(Modifier.width(48.dp).height(48.dp).clip(pill)
                    .background(if (yes == choice) Colors.IncidentSelected else Color.Transparent)
                    .selectable(yes == choice, enabled = enabled, role = Role.RadioButton,
                        onClick = { onChange(choice) }), contentAlignment = Alignment.Center) {
                    AppText(if (choice) "SÍ" else "NO", 11f, weight = FontWeight.Bold,
                        color = if (yes == choice) Color.White else Colors.IncidentMuted)
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(label: String) = AppText(label, 16f, weight = FontWeight.Bold)
