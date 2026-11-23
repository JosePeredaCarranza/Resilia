package com.resilia.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.components.rememberFormKeyboard
import com.resilia.app.ui.home.HomeMessage
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.theme.LocalResiliaDark
import com.resilia.app.ui.theme.ResiliaColors as Colors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val reportDate = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.forLanguageTag("es-PE"))

private enum class ReportFilter(val label: String, val type: ResiliaMessageType? = null) {
    ALL("Todos"), SOS("SOS", ResiliaMessageType.SOS),
    INCIDENT("Peligros", ResiliaMessageType.INCIDENT), CHECK_IN("Check-in", ResiliaMessageType.CHECK_IN),
}

@Composable
internal fun ReportsScreen(state: HomeUiState, onBack: () -> Unit, onRetry: () -> Unit, onOpen: ((String) -> Unit)?) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ReportFilter.ALL) }
    var showFilters by remember { mutableStateOf(false) }
    val keyboard = rememberFormKeyboard()
    val reports = remember(state.messages.sent, filter, query) {
        val search = query.trim()
        if (filter.type == null && search.isEmpty()) return@remember state.messages.sent
        state.messages.sent.filter { report ->
            (filter.type == null || filter.type == report.type) &&
                (search.isEmpty() ||
                    report.title.contains(search, ignoreCase = true) ||
                    report.summary.contains(search, ignoreCase = true) ||
                    report.description.contains(search, ignoreCase = true))
        }
    }
    Column(Modifier.fillMaxSize().then(keyboard.outsideTaps()).imePadding()) {
        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)
                .semantics { contentDescription = "Volver" }) {
                SvgImage(R.raw.reports_back, Modifier.size(25.dp, 27.dp), reportIcon())
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvgImage(R.raw.reports_brand, Modifier.size(39.dp, 28.dp))
                    AppText("RESILIA", 20f, weight = FontWeight.Bold)
                }
                AppText("Comunicación en emergencias", 12f, color = Colors.Secondary)
            }
        }
        HorizontalDivider(color = Colors.Divider)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppText("Mis reportes", 22f, weight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                AppText("Historial de reportes que has realizado", 12f, color = Colors.Secondary)
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(query, { query = it }, Modifier.weight(1f).then(keyboard.field()),
                        singleLine = true,
                        placeholder = { AppText("Buscar reporte...", 12f, color = Colors.Secondary, maxLines = 1) },
                        leadingIcon = { SvgImage(R.raw.reports_search, Modifier.size(18.dp), reportIcon()) },
                        shape = RoundedCornerShape(11.dp),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Colors.Card,
                            focusedContainerColor = Colors.Card, unfocusedBorderColor = Colors.CardOutline,
                            focusedBorderColor = Colors.Accent))
                    Box {
                        val shape = RoundedCornerShape(11.dp)
                        Row(Modifier.heightIn(min = 48.dp).clip(shape).border(1.dp, Colors.Accent, shape)
                            .clickable(role = Role.Button) { showFilters = true }.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            SvgImage(R.raw.reports_filter, Modifier.size(21.dp), reportIcon())
                            AppText(if (filter == ReportFilter.ALL) "Filtrar" else filter.label, 12f, weight = FontWeight.Bold)
                        }
                        DropdownMenu(expanded = showFilters, onDismissRequest = { showFilters = false }) {
                            ReportFilter.entries.forEach { option ->
                                DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                    filter = option
                                    showFilters = false
                                })
                            }
                        }
                    }
                }
            }
            if (state.isLoading) item { CircularProgressIndicator(color = Colors.Accent) }
            else if (state.hasLoadError) item {
                AppText("No se pudieron cargar los reportes", 13f)
                TextButton(onClick = onRetry) { Text("Reintentar") }
            }
            else if (reports.isEmpty()) item {
                AppText(if (state.messages.sent.isEmpty()) "Todavía no tienes reportes." else "No hay reportes que coincidan.",
                    13f, color = Colors.Secondary)
            }
            items(reports, key = { it.id }) { report ->
                ReportCard(report, onOpen?.let { action -> { action(report.id) } })
            }
        }
    }
}

@Composable
private fun ReportCard(report: HomeMessage, onOpen: (() -> Unit)?) {
    val shape = RoundedCornerShape(14.dp)
    val icon = when {
        report.type == ResiliaMessageType.SOS -> R.raw.reports_danger
        report.type == ResiliaMessageType.CHECK_IN -> R.raw.reports_people
        report.summary.startsWith("Ruta bloqueada") || report.summary.startsWith("Derrumbe") -> R.raw.reports_obstacle
        else -> R.raw.reports_risk
    }
    val title = when (report.type) {
        ResiliaMessageType.SOS -> "SOS"
        ResiliaMessageType.CHECK_IN -> "Check-in"
        else -> report.summary.substringBefore(" · ").ifBlank { report.title }
    }
    Row(Modifier.fillMaxWidth().clip(shape).background(Colors.Card).border(1.dp, Colors.CardOutline, shape)
        .clickable(enabled = onOpen != null, role = Role.Button) { onOpen?.invoke() }
        .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(44.dp).background(Colors.IncidentSelected, RoundedCornerShape(10.dp)), Alignment.Center) {
            if (icon == R.raw.reports_people) SvgImage(icon, Modifier.size(32.dp, 27.dp))
            else SvgImage(icon, Modifier.size(30.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            AppText(title, 14f, weight = FontWeight.Bold)
            AppText(report.summary, 12f, color = Colors.Secondary, maxLines = 2)
            if (report.description.isNotBlank()) ReportMetadata(R.raw.reports_location, report.description, 17)
            report.createdAt?.let {
                ReportMetadata(R.raw.reports_calendar, reportDate.withZone(ZoneId.systemDefault()).format(it), 15)
            }
            val delivery = report.delivery.firstOrNull()
            if (delivery != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (delivery == "Pendiente") SvgImage(R.raw.reports_pending, Modifier.size(16.dp))
                    AppText(delivery, 11f, color = Colors.Secondary, weight = FontWeight.Medium)
                }
            }
        }
        SvgImage(R.raw.reports_chevron, Modifier.size(14.dp, 20.dp), reportIcon())
    }
}

@Composable
private fun ReportMetadata(icon: Int, text: String, height: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SvgImage(icon, Modifier.size(14.dp, height.dp), reportIcon())
        AppText(text, 11f, color = Colors.Secondary)
    }
}

@Composable
private fun reportIcon() = if (LocalResiliaDark.current) null else ColorFilter.tint(Colors.Icon)
