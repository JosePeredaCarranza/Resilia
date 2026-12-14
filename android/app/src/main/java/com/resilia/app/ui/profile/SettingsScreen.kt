package com.resilia.app.ui.profile

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.resilia.app.R
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.data.preferences.hasPreciseLocationPermission
import com.resilia.app.data.preferences.preciseLocationPermissions
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.FeatureHeader
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.LocalResiliaDark
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun SettingsScreen(store: MobileSettingsStore, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by store.state.collectAsState()
    val notifications = remember(context) { context.getSystemService(NotificationManager::class.java) }
    var notificationsAllowed by remember(notifications) { mutableStateOf(notifications.areNotificationsEnabled()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsAllowed = notifications.areNotificationsEnabled()
    }
    var showLanguage by rememberSaveable { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsAllowed = notifications.areNotificationsEnabled()
        if (!granted) context.openNotificationSettings()
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        store.update { it.copy(shareLocation = context.hasPreciseLocationPermission()) }
    }

    if (showLanguage) AlertDialog(onDismissRequest = { showLanguage = false },
        title = { Text("Idioma") }, text = { Text("Español (Perú)") },
        confirmButton = { TextButton(onClick = { showLanguage = false }) { Text("Cerrar") } })

    Column(Modifier.fillMaxSize()) {
        FeatureHeader("Configuración", onBack, trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SvgImage(R.raw.settings_brand, Modifier.size(29.dp, 18.dp))
                AppText("RESILIA", 17f, weight = FontWeight.Bold)
            }
        })
        HorizontalDivider(color = ResiliaColors.Divider)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSection("Notificaciones") {
                val alertDescription = if (notificationsAllowed) "Recibe alertas SOS, avisos oficiales y alertas cercanas"
                    else "Activa el permiso en los ajustes de Android"
                SettingsToggle(R.raw.settings_alerts, "Notificaciones de emergencia",
                    alertDescription, state.alerts && notificationsAllowed) { enabled ->
                    store.update { it.copy(alerts = enabled) }
                    if (enabled && !notificationsAllowed) {
                        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else context.openNotificationSettings()
                    }
                }
                SettingsDivider()
                SettingsToggle(R.raw.settings_sound, "Sonido de alertas", "Reproducir sonido en emergencias", state.sound) {
                    enabled -> store.update { it.copy(sound = enabled) }
                }
                SettingsDivider()
                SettingsToggle(R.raw.settings_vibration, "Vibración", "Vibrar al recibir una alerta", state.vibration) {
                    enabled -> store.update { it.copy(vibration = enabled) }
                }
            }
            SettingsSection("Ubicación") {
                SettingsToggle(R.raw.settings_location, "Ubicación precisa",
                    "Adjunta el GPS a tus envíos. Selecciona «Precisa» en el permiso de Android.",
                    state.shareLocation && context.hasPreciseLocationPermission()) { enabled ->
                    if (!enabled || context.hasPreciseLocationPermission()) store.update { it.copy(shareLocation = enabled) }
                    else locationPermission.launch(preciseLocationPermissions)
                }
            }
            val app = context.applicationContext as? com.resilia.app.ResiliaApplication
            if (app != null && app.laptop.configured) {
                SettingsSection("Conexión directa") { LaptopSetting(app) }
            }
            SettingsSection("Apariencia") {
                SettingsToggle(R.raw.settings_dark, "Modo oscuro", "Usar tema oscuro en la aplicación", state.darkMode) {
                    enabled -> store.update { it.copy(darkMode = enabled) }
                }
            }
            SettingsSection("Idioma") {
                SettingsLink(R.raw.settings_language, "Idioma", "Español (Perú)") { showLanguage = true }
            }
            SettingsSection("Privacidad y seguridad") {
                SettingsLink(R.raw.settings_privacy, "Privacidad", "Gestiona tus datos y permisos") {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        AppText(title, 15f, color = ResiliaColors.Secondary, weight = FontWeight.Bold)
        val shape = RoundedCornerShape(13.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(ResiliaColors.Card)
            .border(1.dp, ResiliaColors.CardOutline, shape), content = content)
    }
}

@Composable
internal fun SettingsToggle(@RawRes icon: Int, title: String, description: String, checked: Boolean,
    onChange: (Boolean) -> Unit) {
    SettingsRow(icon, title, description, Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange)) {
        Box(Modifier.height(34.dp).width(1.dp).background(ResiliaColors.CardOutline))
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.scale(0.82f),
            colors = SwitchDefaults.colors(checkedTrackColor = ResiliaColors.Accent,
                checkedThumbColor = ResiliaColors.TextPrimary))
    }
}

@Composable
internal fun SettingsLink(@RawRes icon: Int, title: String, description: String, onClick: () -> Unit) {
    SettingsRow(icon, title, description, Modifier.clickable(role = Role.Button, onClick = onClick)) {
        SvgImage(R.raw.settings_chevron, Modifier.size(6.89.dp, 12.43.dp), settingsIconTint())
    }
}

@Composable
private fun SettingsRow(@RawRes icon: Int, title: String, description: String, modifier: Modifier,
    trailing: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        SvgImage(icon, Modifier.size(27.dp), settingsIconTint())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppText(title, 13.5f, weight = FontWeight.Bold)
            AppText(description, 11f, color = ResiliaColors.Secondary)
        }
        trailing()
    }
}

@Composable
private fun SettingsDivider() = HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = ResiliaColors.CardOutline)

@Composable
private fun settingsIconTint() = if (LocalResiliaDark.current) null else ColorFilter.tint(ResiliaColors.Icon)

private fun Context.openNotificationSettings() {
    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
}
