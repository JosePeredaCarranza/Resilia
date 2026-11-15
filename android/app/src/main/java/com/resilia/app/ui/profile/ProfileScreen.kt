package com.resilia.app.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.BuildConfig
import com.resilia.app.R
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.theme.ResiliaColors

@Composable
fun ProfileScreen(user: AuthUser, condition: String?, actions: MainActions) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            AppText("Perfil", 22f, weight = FontWeight.Medium)
            Box(Modifier.size(40.dp).clickable(enabled = actions.onSettings != null,
                role = Role.Button, onClickLabel = "Configuración") { actions.onSettings?.invoke() }, Alignment.Center) {
                SvgImage(R.raw.profile_settings, Modifier.size(26.dp, 29.dp))
            }
        }
        Box(Modifier.fillMaxWidth(360f / 412f).height(1.dp).background(ResiliaColors.Divider))
        Column(Modifier.padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(15.dp))
            ProfileHero(user.username, condition)
            Spacer(Modifier.height(21.dp))
            IdentifierCard(user.id) {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Mi identificador", user.id))
            }
            Spacer(Modifier.height(9.dp))
            ProfileMenuRow(R.raw.profile_person, "Mis datos", "Nombre, teléfono (opcional)", actions.onPersonalData)
            Spacer(Modifier.height(9.dp))
            ProfileMenuRow(R.raw.profile_reports, "Mis reportes", "SOS y actualizaciones enviadas", actions.onReports)
            Spacer(Modifier.height(13.dp))
            ProfileMenuRow(R.raw.profile_offline, "Datos sin conexión", "recursos guardados", actions.onOfflineData)
            Spacer(Modifier.height(5.dp))
            ProfileMenuRow(R.raw.profile_notifications, "Notificaciones", "Alertas y confirmaciones", actions.onNotifications)
            Spacer(Modifier.height(9.dp))
            ProfileMenuRow(R.raw.profile_info, "Acerca de RESILIA", "Versión, licencias y ayuda", actions.onAbout)
            actions.onLogout?.let { onLogout ->
                Spacer(Modifier.height(9.dp))
                TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    AppText("Cerrar sesión", 13f, color = ResiliaColors.Danger, weight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(17.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    SvgImage(R.raw.profile_logo, Modifier.size(20.dp, 26.dp))
                    AppText("RESILIA", 15f, weight = FontWeight.Medium)
                }
                Spacer(Modifier.height(4.dp))
                AppText("Versión ${BuildConfig.VERSION_NAME}", 10f, color = ResiliaColors.Muted)
            }
        }
    }
}
