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
        val statusColor = when (condition) {
            PersonalStatus.SAFE.condition -> ResiliaColors.Success
            PersonalStatus.EVACUATING.condition -> ResiliaColors.Warning
            PersonalStatus.NEEDS_SUPPORT.condition -> ResiliaColors.Support
            PersonalStatus.URGENT.condition, "Necesito ayuda" -> ResiliaColors.Danger
            else -> ResiliaColors.Outline
        }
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
                if (condition != null) {
                    val pillShape = RoundedCornerShape(14.dp)
                    Row(Modifier.background(statusColor.copy(alpha = 0.14f), pillShape)
                        .border(1.dp, statusColor, pillShape)
                        .widthIn(min = 104.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).background(statusColor, RoundedCornerShape(50)))
                        AppText(condition, 12f, color = statusColor, weight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun IdentifierCard(identifier: String, onOpen: () -> Unit, onCopy: () -> Unit) {
    Row(profileCard().clickable(role = Role.Button, onClickLabel = "Mostrar código QR", onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically) {
        SvgImage(R.raw.profile_identifier, Modifier.padding(start = 20.dp).size(25.dp, 27.dp))
        Column(Modifier.weight(1f).padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            AppText("Mi identificador", 13f, weight = FontWeight.Medium)
            AppText(identifier, 10f, color = ResiliaColors.Muted, maxLines = 2)
        }
        Box(Modifier.padding(end = 8.dp).size(48.dp).clickable(role = Role.Button,
            onClickLabel = "Copiar identificador", onClick = onCopy), Alignment.Center) {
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
