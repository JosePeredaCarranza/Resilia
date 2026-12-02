package com.resilia.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun ConnectionBanner(status: ConnectionStatus) {
    Row(Modifier.fillMaxWidth().background(ResiliaColors.Warning)
        .heightIn(min = 42.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(25.dp), Alignment.Center) {
            SvgImage(R.raw.home_connection, Modifier.size(25.dp))
            AppText("↗", 14f, color = ResiliaColors.Warning, weight = FontWeight.Bold)
        }
        Column {
            val mode = if (status.isOnline) "Con conexión" else "Modo sin conexión"
            val mesh = if (status.isMeshActive) "P2P Activo" else "P2P Inactivo"
            AppText("$mode · $mesh", 12f, color = ResiliaColors.DarkBackground, weight = FontWeight.Medium)
            val label = if (status.nearbyDevices == 1) "dispositivo conectado" else "dispositivos conectados"
            AppText("${status.nearbyDevices} $label", 10f, color = ResiliaColors.DarkBackground)
        }
    }
}

@Composable
internal fun HomeActions(actions: MainActions) {
    Column {
        AppText("RESILIA", 24f, weight = FontWeight.Bold)
        Spacer(Modifier.height(17.dp))
        ActionButton("PEDIR AUXILIO SOS", "!", ResiliaColors.Danger, 14f,
            Modifier.fillMaxWidth().heightIn(min = 79.dp), actions.onSos)
        Spacer(Modifier.height(23.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionButton("REPORTAR MI ESTADO", "✓", ResiliaColors.Success, 9f,
                Modifier.weight(1.03f).heightIn(min = 48.dp), actions.onCheckIn)
            ActionButton("REPORTAR PELIGRO", "!", ResiliaColors.Warning, 10f,
                Modifier.weight(1f).heightIn(min = 48.dp), actions.onReportDanger)
        }
    }
}

@Composable
private fun ActionButton(
    title: String, symbol: String, color: Color, textSize: Float,
    modifier: Modifier, onClick: (() -> Unit)?,
) {
    Row(modifier.background(color, RoundedCornerShape(24.dp))
        .clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() }
        .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
        Box(Modifier.size(24.dp).background(ResiliaColors.DarkBackground, CircleShape), Alignment.Center) {
            AppText(symbol, 13f, color = color, weight = FontWeight.Bold)
        }
        AppText(title, textSize, color = ResiliaColors.DarkBackground, weight = FontWeight.Bold)
    }
}

@Composable
internal fun HomeTabs(selected: HomeTab, onSelect: (HomeTab) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        HomeTab.entries.forEach { tab ->
            val active = tab == selected
            Column(Modifier.weight(1f).heightIn(min = 44.dp)
                .background(if (active) ResiliaColors.Card else Color.Transparent, RoundedCornerShape(14.dp))
                .selectable(selected = active, role = Role.Tab, onClick = { onSelect(tab) })
                .padding(vertical = 11.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                AppText(tab.title, 11f, weight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                if (active) Box(Modifier.size(40.dp, 2.dp)
                    .background(ResiliaColors.Accent, RoundedCornerShape(1.dp)))
            }
        }
    }
}
