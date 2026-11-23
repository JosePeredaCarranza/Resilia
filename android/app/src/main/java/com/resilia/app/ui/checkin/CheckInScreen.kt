package com.resilia.app.ui.checkin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.FeatureButton
import com.resilia.app.ui.components.FeatureHeader
import com.resilia.app.ui.components.FeatureMessage
import com.resilia.app.ui.theme.ResiliaColors

private val checkInFont = FontFamily(Font(R.font.inter))
private val safeColor = Color(0xFF00DB8B)
private val evacuationColor = Color(0xFFF5C518)
private val supportColor = Color(0xFF409DCA)
private val urgentColor = Color(0xFFD64655)

/** Las cinco variantes comparten estructura; solo cambia el estado seleccionado. */
@Composable
fun CheckInScreen(
    state: CheckInUiState,
    onBack: () -> Unit,
    onStatusSelected: (PersonalStatus) -> Unit,
    onSubmit: (CheckInRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(ResiliaColors.AppBackground)) {
        FeatureHeader("Check-in / Estado personal", onBack,
            modifier = Modifier.background(ResiliaColors.Card).statusBarsPadding().padding(top = 8.dp),
            fontFamily = checkInFont)
        Box(Modifier.weight(1f)) {
            CheckInLandscape(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(280.dp))
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .selectableGroup().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp)) {
                AppText("¿Cómo te encuentras?", 21f, modifier = Modifier.padding(horizontal = 4.dp),
                    weight = FontWeight.Bold, fontFamily = checkInFont)
                Spacer(Modifier.height(10.dp))
                AppText("Selecciona tu estado actual para informar\na la red RESILIA.", 13f,
                    modifier = Modifier.padding(horizontal = 4.dp), color = ResiliaColors.Muted,
                    fontFamily = checkInFont)
                Spacer(Modifier.height(26.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    listOf(PersonalStatus.SAFE, PersonalStatus.EVACUATING, PersonalStatus.NEEDS_SUPPORT).forEach { status ->
                        StatusCard(status, selected = state.selectedStatus == status,
                            enabled = !state.isSubmitting, modifier = Modifier.weight(1f)) {
                            onStatusSelected(status)
                        }
                    }
                }
                Spacer(Modifier.height(32.dp))
                val urgent = state.selectedStatus == PersonalStatus.URGENT
                val shape = RoundedCornerShape(18.dp)
                Row(Modifier.fillMaxWidth().clip(shape)
                    .background(Brush.horizontalGradient(listOf(
                        if (urgent) Color(0xFF851F2A) else Color(0xFF17232C),
                        ResiliaColors.AppBackground)))
                    .border(1.dp, urgentColor, shape)
                    .selectable(urgent, enabled = !state.isSubmitting, role = Role.RadioButton,
                        onClick = { onStatusSelected(PersonalStatus.URGENT) })
                    .semantics { contentDescription = PersonalStatus.URGENT.condition }
                    .heightIn(min = 76.dp).padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    AppText("⚠", 30f, color = urgentColor)
                    Box(Modifier.width(1.dp).height(34.dp).background(urgentColor.copy(alpha = 0.3f)))
                    AppText(PersonalStatus.URGENT.condition, 13f, weight = FontWeight.SemiBold,
                        fontFamily = checkInFont)
                }
                if (urgent) {
                    AppText("Para pedir ayuda inmediata, usa SOS.", 13f,
                        modifier = Modifier.padding(start = 4.dp, top = 10.dp),
                        color = ResiliaColors.Muted, fontFamily = checkInFont)
                }
                state.errorMessage?.let {
                    Spacer(Modifier.height(14.dp))
                    FeatureMessage(it, isError = true)
                }
            }
        }
        val actionLabel = when {
            state.isSubmitting -> "REGISTRANDO…"
            state.isSaved -> "ESTADO GUARDADO"
            else -> "REGISTRAR MI ESTADO"
        }
        FeatureButton(actionLabel,
            enabled = state.selectedStatus != null && !state.isSubmitting && !state.isSaved,
            color = ResiliaColors.Accent, contentColor = ResiliaColors.DarkBackground,
            disabledColor = Color(0xFF2B464B),
            modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp),
            onClick = {
                state.selectedStatus?.let { onSubmit(CheckInRequest(it, state.building, state.location)) }
            })
    }
}

@Composable
private fun StatusCard(status: PersonalStatus, selected: Boolean, enabled: Boolean,
    modifier: Modifier, onClick: () -> Unit) {
    val color = when (status) {
        PersonalStatus.SAFE -> safeColor
        PersonalStatus.EVACUATING -> evacuationColor
        else -> supportColor
    }
    val selectedColor = when (status) {
        PersonalStatus.SAFE -> Color(0xFF077E4B)
        PersonalStatus.EVACUATING -> Color(0xFF8A7106)
        else -> Color(0xFF1478AC)
    }
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.clip(shape)
        .background(Brush.verticalGradient(listOf(
            if (selected) selectedColor else Color(0xFF0B2029), ResiliaColors.AppBackground)))
        .border(1.dp, color, shape)
        .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        .semantics { contentDescription = status.condition }
        .heightIn(min = 190.dp).padding(horizontal = 10.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(34.dp).then(if (status == PersonalStatus.SAFE)
            Modifier.background(safeColor, CircleShape) else Modifier), Alignment.Center) {
            AppText(when (status) {
                PersonalStatus.SAFE -> "✓"
                PersonalStatus.EVACUATING -> "🏃"
                else -> "ⓘ"
            }, 27f, color = if (status == PersonalStatus.SAFE) ResiliaColors.AppBackground else color)
        }
        Spacer(Modifier.height(14.dp))
        val label = when (status) {
            PersonalStatus.SAFE -> "Estoy bien\ny en zona\nsegura"
            PersonalStatus.EVACUATING -> "Estoy\nevacuando /\nEn\nmovimiento"
            else -> "Necesito\napoyo no\nurgente"
        }
        Text(label, style = TextStyle(fontFamily = checkInFont, fontSize = 12.5.sp,
            lineHeight = 19.sp, color = ResiliaColors.BrandText, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, platformStyle = PlatformTextStyle(includeFontPadding = false)))
    }
}

/** Decoración temporal en Compose; sustituir por los vectores exportados de Figma cuando estén disponibles. */
@Composable
private fun CheckInLandscape(modifier: Modifier) {
    Canvas(modifier) {
        val ridge = Path().apply {
            moveTo(0f, size.height * 0.82f)
            lineTo(size.width * 0.24f, size.height * 0.27f)
            lineTo(size.width * 0.35f, size.height * 0.4f)
            lineTo(size.width * 0.6f, 0f)
            lineTo(size.width, size.height * 0.52f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(ridge, Brush.linearGradient(listOf(Color(0xFF0D636C), ResiliaColors.DarkBackground)))
        val shadow = Path().apply {
            moveTo(0f, size.height * 0.82f)
            lineTo(size.width * 0.66f, size.height * 0.49f)
            lineTo(size.width, size.height * 0.69f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(shadow, Brush.verticalGradient(listOf(Color(0xFF062A34), ResiliaColors.DarkBackground)))
    }
}
