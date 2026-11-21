package com.resilia.app.ui.profile

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.checkin.PersonalStatus
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun ProfileHero(username: String, condition: String?) {
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().heightIn(min = 121.dp).clip(shape)
        .background(ResiliaColors.Card).border(1.dp, ResiliaColors.HeroOutline, shape)) {
        val statusColor = conditionColor(condition)
        Box(Modifier.size(5.dp, 104.dp).background(statusColor, RoundedCornerShape(3.dp)))
        SvgImage(R.raw.profile_mountains, Modifier.offset(249.dp, 41.dp).size(78.dp))
        Row(Modifier.padding(start = 15.dp, end = 15.dp, top = 20.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(21.dp)) {
            Box(Modifier.size(64.dp), Alignment.Center) {
                SvgImage(R.raw.profile_avatar_ring, Modifier.size(64.dp))
                SvgImage(R.raw.profile_avatar, Modifier.size(30.dp))
            }
            Column(Modifier.weight(1f).padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                AppText(username, 17f, weight = FontWeight.Medium, maxLines = 2)
                if (condition != null) ProfileConditionBadge(condition)
            }
        }
    }
}

@Composable
internal fun ProfileConditionBadge(condition: String, compact: Boolean = false) {
    val color = conditionColor(condition)
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.background(color.copy(alpha = 0.14f), shape).border(1.dp, color, shape)
        .widthIn(min = if (compact) 0.dp else 104.dp)
        .padding(horizontal = 10.dp, vertical = if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 8.dp)) {
        Box(Modifier.size(if (compact) 7.dp else 9.dp).background(color, RoundedCornerShape(50)))
        AppText(condition, if (compact) 11f else 12f, color = color, weight = FontWeight.Medium)
    }
}

private fun conditionColor(condition: String?) = when (condition) {
    PersonalStatus.SAFE.condition -> ResiliaColors.Success
    PersonalStatus.EVACUATING.condition -> ResiliaColors.Warning
    PersonalStatus.NEEDS_SUPPORT.condition -> ResiliaColors.Support
    PersonalStatus.URGENT.condition, "Necesito ayuda" -> ResiliaColors.Danger
    else -> ResiliaColors.Outline
}

@Composable
internal fun IdentifierCard(identifier: String?, onOpen: (() -> Unit)?, onCopy: (() -> Unit)?) {
    Row(profileCard().clickable(enabled = onOpen != null, role = Role.Button,
        onClickLabel = "Abrir Mi identificador") { onOpen?.invoke() },
        verticalAlignment = Alignment.CenterVertically) {
        SvgImage(R.raw.profile_identifier, Modifier.padding(start = 20.dp).size(25.dp, 27.dp))
        Column(Modifier.weight(1f).padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            AppText("Mi identificador", 13f, weight = FontWeight.Medium)
            AppText(identifier ?: "Identificador pendiente", 10f, color = ResiliaColors.Muted, maxLines = 2)
        }
        Box(Modifier.padding(end = 8.dp).size(48.dp).clickable(enabled = onCopy != null, role = Role.Button,
            onClickLabel = "Copiar identificador") { onCopy?.invoke() }, Alignment.Center) {
            SvgImage(R.raw.profile_copy, Modifier.size(20.dp, 21.dp))
        }
    }
}

@Composable
internal fun ProfileMenuRow(@RawRes icon: Int, title: String, subtitle: String, onClick: (() -> Unit)?) {
    Row(profileCard().clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() }
        .padding(start = 15.dp, end = 27.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SvgImage(icon, Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppText(title, 13f, weight = FontWeight.Medium)
            AppText(subtitle, 10f, color = ResiliaColors.Muted)
        }
        SvgImage(R.raw.profile_chevron, Modifier.size(5.85.dp, 10.35.dp))
    }
}

@Composable
private fun profileCard(): Modifier {
    val shape = RoundedCornerShape(14.dp)
    return Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(shape)
        .background(ResiliaColors.Card).border(1.dp, ResiliaColors.CardOutline, shape)
}
