package com.resilia.app.ui.offline

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.components.*
import com.resilia.app.ui.theme.ResiliaColors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val offlineOutline = Color(0xFF33414C)
private val offlineIconBackground = Color(0xFF11343D)
private val syncDateFormat = DateTimeFormatter.ofPattern("dd MMM. yyyy · HH:mm", Locale.forLanguageTag("es-PE"))

@Composable
fun OfflineDataScreen(
    state: OfflineDataUiState,
    onBack: () -> Unit,
    onResourceEnabledChange: (OfflineResourceKind, Boolean) -> Unit,
    onSynchronize: () -> Unit,
    onOpenMessages: () -> Unit,
    modifier: Modifier = Modifier,
    timeZone: ZoneId = ZoneId.systemDefault(),
    actionsEnabled: Boolean = true,
) {
    val busy = state.isLoading || state.syncStatus == OfflineSyncStatus.SYNCING
    val canInteract = actionsEnabled && !busy
    Column(modifier.fillMaxSize().background(ResiliaColors.AppBackground)) {
        FeatureHeader("Datos sin conexión", onBack) {
            SvgImage(R.raw.offline_brand, Modifier.size(27.dp, 26.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            AppText("Gestiona la información disponible sin Internet.", 11f, color = ResiliaColors.Secondary)
            if (state.isLoading) {
                CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally),
                    color = ResiliaColors.Accent)
                AppText("Cargando datos guardados…", 11f, color = ResiliaColors.Secondary)
            }
            state.errorMessage?.let { FeatureMessage(it, isError = true) }
            state.feedbackMessage?.let { FeatureMessage(it) }
            OfflineCard {
                ResourceIcon(R.raw.offline_storage, 27)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    AppText("Almacenamiento local", 12f, weight = FontWeight.SemiBold)
                    AppText(storageDescription(state), 10f, color = ResiliaColors.Secondary)
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        LinearProgressIndicator(progress = { state.usedFraction },
                            modifier = Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(10.dp)),
                            color = ResiliaColors.Accent, trackColor = Color(0xFF43515E),
                            gapSize = 0.dp, drawStopIndicator = {})
                        AppText("${(state.usedFraction * 100).roundToInt()}%", 11f,
                            color = ResiliaColors.Accent, weight = FontWeight.SemiBold)
                    }
                }
            }
            OfflineCard {
                ResourceIcon(R.raw.offline_sync, 23)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    AppText("Última sincronización", 12f, weight = FontWeight.SemiBold)
                    AppText(state.lastSyncedAt?.atZone(timeZone)?.format(syncDateFormat)
                        ?: "Aún no se ha sincronizado", 10f, color = ResiliaColors.Secondary)
                    AppText(when (state.syncStatus) {
                        OfflineSyncStatus.WAITING_FOR_CONNECTION -> "Pendiente de conexión a Internet"
                        OfflineSyncStatus.READY -> "Conexión disponible para sincronizar"
                        OfflineSyncStatus.SYNCING -> "Sincronizando…"
                        OfflineSyncStatus.UP_TO_DATE -> "Datos actualizados"
                    }, 9f, color = if (state.syncStatus == OfflineSyncStatus.WAITING_FOR_CONNECTION)
                        ResiliaColors.Warning else ResiliaColors.Accent)
                }
            }
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                AppText("CONTENIDO SIN CONEXIÓN", 11f, color = ResiliaColors.Secondary,
                    weight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                AppText("Recursos almacenados para consultarlos cuando no tengas Internet.", 10f,
                    color = ResiliaColors.Muted)
                OfflineResourceKind.entries.forEach { kind ->
                    val resource = state.resources.firstOrNull { it.kind == kind }
                    ResourceRow(resource ?: OfflineResource(kind), available = resource != null, enabled = canInteract,
                        onToggle = { onResourceEnabledChange(kind, it) }, onOpen = onOpenMessages)
                }
            }
            FeatureButton(if (state.syncStatus == OfflineSyncStatus.SYNCING) "Sincronizando…"
                else "Sincronizar ahora", onSynchronize, enabled = canInteract, icon = R.raw.offline_sync_action)
            Row(Modifier.fillMaxWidth().background(Color(0xFF112D35), RoundedCornerShape(13.dp))
                .border(1.dp, ResiliaColors.Accent, RoundedCornerShape(13.dp))
                .padding(horizontal = 12.dp, vertical = 15.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                AppText("ⓘ", 23f, color = ResiliaColors.Accent)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppText("Funciona sin conexión", 11f, weight = FontWeight.Bold)
                    AppText("Los datos guardados permanecen disponibles. La sincronización con Internet se realizará cuando vuelva la conexión.",
                        10f, color = ResiliaColors.Secondary)
                }
            }
        }
    }
}

@Composable
private fun OfflineCard(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().background(ResiliaColors.Card, RoundedCornerShape(14.dp))
        .border(1.dp, offlineOutline, RoundedCornerShape(14.dp))
        .padding(horizontal = 12.dp, vertical = 19.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp), content = content)
}

@Composable
private fun ResourceIcon(@RawRes icon: Int, iconSize: Int, compact: Boolean = false) {
    Box(Modifier.size(if (compact) 36.dp else 42.dp)
        .background(offlineIconBackground, RoundedCornerShape(if (compact) 10.dp else 11.dp)),
        Alignment.Center) { SvgImage(icon, Modifier.size(iconSize.dp)) }
}

@Composable
private fun ResourceRow(resource: OfflineResource, available: Boolean, enabled: Boolean,
    onToggle: (Boolean) -> Unit, onOpen: () -> Unit) {
    val kind = resource.kind
    val isMessages = kind == OfflineResourceKind.P2P_MESSAGES
    val shape = RoundedCornerShape(13.dp)
    val action = if (isMessages) Modifier.clickable(enabled = enabled && available, role = Role.Button,
        onClickLabel = "Ver mensajes P2P", onClick = onOpen)
    else Modifier.toggleable(resource.enabled, enabled = enabled && available, role = Role.Switch, onValueChange = onToggle)
    Row(Modifier.fillMaxWidth().clip(shape).background(ResiliaColors.Card)
        .border(1.dp, offlineOutline, shape).then(action)
        .heightIn(min = 86.dp).padding(horizontal = 10.dp, vertical = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ResourceIcon(when (kind) {
            OfflineResourceKind.NOTICES -> R.raw.offline_notices
            OfflineResourceKind.EMERGENCY -> R.raw.offline_emergency
            OfflineResourceKind.P2P_MESSAGES -> R.raw.offline_messages
        }, 25, compact = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            AppText(when (kind) {
                OfflineResourceKind.NOTICES -> "Avisos oficiales"
                OfflineResourceKind.EMERGENCY -> "Datos de emergencia"
                OfflineResourceKind.P2P_MESSAGES -> "Mensajes P2P"
            }, 11.5f, weight = FontWeight.SemiBold)
            AppText(when (kind) {
                OfflineResourceKind.NOTICES -> "Comunicados y recomendaciones guardados."
                OfflineResourceKind.EMERGENCY -> "Guías, contactos y puntos de ayuda."
                OfflineResourceKind.P2P_MESSAGES -> "Mensajes almacenados para retransmisión."
            }, 9.5f, color = ResiliaColors.Secondary)
            AppText(if (!available) "Sin datos disponibles" else when (kind) {
                OfflineResourceKind.NOTICES -> "${resource.savedCount.coerceAtLeast(0)} avisos almacenados"
                OfflineResourceKind.EMERGENCY -> if (resource.enabled) "Disponible sin Internet" else "Guardado desactivado"
                OfflineResourceKind.P2P_MESSAGES -> "${resource.pendingCount.coerceAtLeast(0)} pendientes de entrega"
            }, 9f, color = ResiliaColors.Accent, weight = FontWeight.Medium)
        }
        if (isMessages) AppText("›", 25f, modifier = Modifier.padding(horizontal = 6.dp), color = ResiliaColors.Icon)
        else Box(Modifier.size(37.dp, 21.dp).clearAndSetSemantics { }
            .background(if (resource.enabled) ResiliaColors.Accent else Color(0xFF43515E), RoundedCornerShape(20.dp))
            .padding(3.dp), contentAlignment = if (resource.enabled) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(15.dp).background(ResiliaColors.BrandText, RoundedCornerShape(7.5.dp)))
        }
    }
}

private fun storageDescription(state: OfflineDataUiState): String =
    if (state.allocatedBytes <= 0) "Sin cuota de almacenamiento asignada"
    else "${formatBytes(state.usedBytes)} utilizados de ${formatBytes(state.allocatedBytes)} asignados"

private fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0)
    val divisor = if (safe >= 1_000_000_000) 1_000_000_000.0 else 1_000_000.0
    val unit = if (safe >= 1_000_000_000) "GB" else "MB"
    return "${String.format(Locale.forLanguageTag("es-PE"), "%.1f", safe / divisor).removeSuffix(".0")} $unit"
}
