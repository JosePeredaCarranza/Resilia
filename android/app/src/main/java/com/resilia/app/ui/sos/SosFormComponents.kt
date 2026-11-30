package com.resilia.app.ui.sos

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.LocalResiliaDark
import com.resilia.app.ui.theme.ResiliaColors
import com.resilia.app.ui.theme.SosColors

internal object SosFormColors {
    val Red = Color(0xFFF52D2B)
    val Yellow: Color
        @Composable get() = SosColors.Focus
    val Selection: Color
        @Composable get() = if (LocalResiliaDark.current) ResiliaColors.Accent else Color(0xFF0B6667)
    val OnSelection: Color
        @Composable get() = if (LocalResiliaDark.current) ResiliaColors.DarkBackground else Color.White
    val Divider: Color
        @Composable get() = if (LocalResiliaDark.current) ResiliaColors.Icon.copy(alpha = .11f) else ResiliaColors.CardOutline
}

@Composable
internal fun SosFormIcon(@RawRes icon: Int, size: Int, color: Color = ResiliaColors.Icon) {
    SvgImage(icon, Modifier.size(size.dp), ColorFilter.tint(color))
}

@Composable
internal fun SosFormHeading(title: String, caption: String? = null, action: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppText(title, 17f, Modifier.weight(1f).semantics { heading() }, weight = FontWeight.Bold)
        if (caption != null) AppText(caption, 11f, color = ResiliaColors.Muted, weight = FontWeight.Medium)
        action()
    }
}

@Composable
internal fun SosFormNotice(narrow: Boolean) {
    val red = if (LocalResiliaDark.current) SosFormColors.Red else SosColors.DangerText
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(ResiliaColors.Card)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(SosFormColors.Red))
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (narrow) 92.dp else 83.dp)
                .padding(start = 18.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).background(red.copy(alpha = .13f), RoundedCornerShape(12.dp)), Alignment.Center) {
                SosFormIcon(R.raw.sos_form_sos, 25, red)
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                AppText("Solicita ayuda urgente", 15f, weight = FontWeight.Bold)
                AppText(
                    "Tu alerta se guarda en el dispositivo hasta encontrar una ruta disponible.",
                    12f,
                    color = ResiliaColors.Secondary,
                )
            }
        }
    }
}

@Composable
internal fun SosIncidentCard(
    @RawRes icon: Int,
    title: String,
    selected: Boolean,
    enabled: Boolean,
    narrow: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(13.dp)
    val accent = SosFormColors.Selection
    val iconColor = when (icon) {
        R.raw.sos_form_warning -> SosFormColors.Yellow
        R.raw.sos_form_flame -> if (LocalResiliaDark.current) SosFormColors.Red else SosColors.DangerText
        else -> ResiliaColors.Icon
    }
    val outline = when {
        selected -> accent
        LocalResiliaDark.current -> Color.Transparent
        else -> SosFormColors.Divider
    }
    Box(
        modifier.clip(shape).background(ResiliaColors.Card).border(1.dp, outline, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.matchParentSize()) {
            val bar = if (selected) accent else ResiliaColors.Secondary.copy(alpha = .48f)
            Box(
                Modifier.padding(vertical = 14.dp).width(3.dp).fillMaxHeight()
                    .background(bar, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)),
            )
            if (selected) {
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 8.dp)
                        .size(19.dp).background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    SosFormIcon(R.raw.sos_form_check, 13, SosFormColors.OnSelection)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (narrow) 87.dp else 80.dp)
                .padding(start = if (narrow) 10.dp else 13.dp, end = 8.dp, top = 13.dp, bottom = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(if (narrow) 7.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SosFormIcon(icon, 28, iconColor)
            AppText(title, if (narrow) 12f else 13f, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun SosFormQuestion(
    title: String,
    @RawRes icon: Int,
    narrow: Boolean,
    choices: @Composable () -> Unit,
) {
    val label: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            SosFormIcon(icon, 17, ResiliaColors.Secondary)
            AppText(title, if (narrow) 10.5f else 11.7f, weight = FontWeight.SemiBold)
        }
    }
    if (LocalDensity.current.fontScale >= 1.4f) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            label()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) { choices() }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (narrow) 51.dp else 48.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { label() }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { choices() }
        }
    }
}

@Composable
internal fun SosFormChoice(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    narrow: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(7.dp)
    val background = if (selected) SosFormColors.Selection else ResiliaColors.AppBackground.copy(alpha = .40f)
    val outline = if (selected) SosFormColors.Selection else SosFormColors.Divider
    Box(
        modifier = Modifier.heightIn(min = 48.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.widthIn(min = 34.dp).heightIn(min = 29.dp).background(background, shape)
                .border(1.dp, outline, shape).padding(horizontal = if (narrow) 6.dp else 8.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            AppText(
                text,
                11f,
                color = if (selected) SosFormColors.OnSelection else ResiliaColors.Icon,
                weight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            )
        }
    }
}
