package com.resilia.app.ui.components

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.theme.ResiliaColors
import com.resilia.app.ui.theme.LocalResiliaDark

@Composable
internal fun FeatureHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    fontFamily: FontFamily? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 55.dp).padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        FeatureBackButton(onBack)
        AppText(title, 17f, modifier = Modifier.weight(1f).semantics { heading() },
            weight = FontWeight.SemiBold, fontFamily = fontFamily)
        trailing?.invoke()
    }
}

@Composable
internal fun FeatureBackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onBack, modifier = modifier.semantics { contentDescription = "Volver" }) {
        SvgImage(
            R.raw.danger_back,
            Modifier.size(width = 15.73.dp, height = 16.11.dp),
            colorFilter = if (LocalResiliaDark.current) null else ColorFilter.tint(ResiliaColors.Icon),
        )
    }
}

@Composable
internal fun EmergencyHeader(
    title: String,
    onBack: () -> Unit,
    containerColor: Color,
    fontFamily: FontFamily? = null,
) {
    FeatureHeader(
        title = title,
        onBack = onBack,
        modifier = Modifier.background(containerColor).statusBarsPadding().padding(top = 8.dp),
        fontFamily = fontFamily,
    )
}

@Composable
internal fun FeatureMessage(message: String, isError: Boolean = false) {
    val color = if (isError) ResiliaColors.Danger else ResiliaColors.Accent
    Box(Modifier.fillMaxWidth().background(ResiliaColors.Card, RoundedCornerShape(12.dp))
        .border(1.dp, color, RoundedCornerShape(12.dp)).padding(12.dp)
        .semantics { liveRegion = LiveRegionMode.Polite }) {
        AppText(message, 11f, color = color)
    }
}

@Composable
internal fun FeatureButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @RawRes icon: Int? = null,
    color: Color = ResiliaColors.Accent,
    contentColor: Color = ResiliaColors.DarkBackground,
    disabledColor: Color = color.copy(alpha = 0.35f),
) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 46.dp),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color,
            contentColor = contentColor,
            disabledContainerColor = disabledColor,
            disabledContentColor = ResiliaColors.BrandText)) {
        if (icon != null) {
            SvgImage(icon, Modifier.size(21.dp))
            Spacer(Modifier.width(10.dp))
        }
        AppText(label, 13f, color = if (enabled) contentColor else ResiliaColors.BrandText,
            weight = FontWeight.Bold)
    }
}
