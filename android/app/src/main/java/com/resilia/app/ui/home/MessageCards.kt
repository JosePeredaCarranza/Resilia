package com.resilia.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun MessageCard(message: HomeMessage, onClick: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().heightIn(min = 104.dp)
        .background(ResiliaColors.Card, RoundedCornerShape(16.dp))
        .clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() }
        .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppText(message.title, 14f, weight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Badge(message.urgency.label, message.urgency.color())
            message.delivery.forEach { Badge(it) }
        }
        val details = listOf(message.time, message.description).filter { it.isNotBlank() }.joinToString(" · ")
        AppText(details, 10f, color = ResiliaColors.Muted)
    }
}

@Composable
private fun Badge(text: String, color: Color? = null) {
    val shape = RoundedCornerShape(12.dp)
    val modifier = Modifier.background(color ?: ResiliaColors.AppBackground, shape)
    AppText(text, 10f,
        modifier = (if (color == null) modifier.border(1.dp, ResiliaColors.Muted, shape) else modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        color = if (color == null) ResiliaColors.Secondary else ResiliaColors.DarkBackground,
        weight = if (color == null) FontWeight.Medium else FontWeight.Bold)
}

internal fun MessageUrgency.color(): Color = when (this) {
    MessageUrgency.HIGH -> ResiliaColors.Danger
    MessageUrgency.MEDIUM -> ResiliaColors.Warning
    MessageUrgency.LOW -> ResiliaColors.Success
}

@Composable
internal fun SavedNoticesBanner(isOnline: Boolean, verified: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .background(ResiliaColors.Card, RoundedCornerShape(12.dp)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SvgImage(R.raw.home_offline_info, Modifier.size(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppText(if (isOnline) "Avisos guardados" else "Avisos guardados · Sin conexión", 12f,
                weight = FontWeight.Bold)
            AppText(if (verified) "Verificado" else "No verificado", 9.2f, color = ResiliaColors.Muted)
        }
    }
}

@Composable
internal fun NoticeCard(message: HomeMessage, onClick: (() -> Unit)?) {
    Box(Modifier.fillMaxWidth().heightIn(min = 117.dp)
        .background(ResiliaColors.Card, RoundedCornerShape(16.dp))
        .clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() }) {
        Box(Modifier.padding(top = 14.dp).size(4.dp, 71.dp)
            .background(ResiliaColors.Accent, RoundedCornerShape(2.dp)))
        Column(Modifier.padding(start = 14.dp, end = 55.dp, top = 8.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(message.origin, 10f, color = ResiliaColors.Accent, weight = FontWeight.Bold, maxLines = 1)
            AppText(message.title, 13f, weight = FontWeight.Bold)
            AppText(message.description, 10.5f, color = ResiliaColors.Icon)
            AppText("${message.time} · ${if (message.isVerified) "Verificado" else "No verificado"}", 9.2f, color = ResiliaColors.Muted)
        }
        SvgImage(R.raw.home_notice_chevron, Modifier.align(Alignment.CenterEnd).padding(end = 59.dp).size(17.dp))
    }
}
