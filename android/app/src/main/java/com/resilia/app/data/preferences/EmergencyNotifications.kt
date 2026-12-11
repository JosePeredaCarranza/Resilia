package com.resilia.app.data.preferences

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.resilia.app.MainActivity
import com.resilia.app.R
import com.resilia.app.data.local.dao.EmergencyNotice
import java.time.Instant
import kotlinx.coroutines.flow.Flow

class EmergencyNotifications(private val context: Context, private val settings: MobileSettingsStore) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private val history = context.getSharedPreferences("emergency-notifications", Context.MODE_PRIVATE)

    /**
     * Usa la primera lectura como punto de partida. Después solo notifica las alertas nuevas que
     * siguen vigentes, una vez por identificador.
     *
     * @param accountId Cuenta a la que pertenece el historial de notificaciones.
     * @param notices Flujo con los avisos y las alertas que llegan a esa cuenta.
     */
    suspend fun observe(accountId: String, notices: Flow<List<EmergencyNotice>>) {
        var known = history.getStringSet(accountId, null)
        notices.collect { rows ->
            val now = Instant.now()
            val active = rows.filter { Instant.parse(it.expiresAt) > now }.distinctBy { it.id }
            val ids = active.mapTo(mutableSetOf()) { it.id }
            known?.let { previous -> show(active.filter { it.id !in previous }) }
            if (known != ids) history.edit().putStringSet(accountId, ids).apply()
            known = ids
        }
    }

    private fun show(incoming: List<EmergencyNotice>) {
        if (incoming.isEmpty()) return
        val preferences = settings.state.value
        if (!preferences.alerts || !manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val channelId = "emergency-${preferences.sound}-${preferences.vibration}"
        val channel = NotificationChannel(channelId, "Alertas de RESILIA", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(preferences.vibration)
            setSound(if (preferences.sound) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else null,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
        manager.createNotificationChannel(channel)
        val target = incoming.minBy { it.priority }
        val openMessage = Intent(context, MainActivity::class.java).apply {
            data = Uri.Builder().scheme("resilia").authority(if (target.isSummary) "alerta" else "mensaje")
                .appendPath(target.id).build()
            putExtra(if (target.isSummary) EXTRA_COMMUNITY_ALERT_ID else EXTRA_MESSAGE_ID, target.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openApp = PendingIntent.getActivity(context, 1, openMessage,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val message = when (incoming.singleOrNull()?.type) {
            "SOS" -> "Se recibió una alerta SOS"
            "INCIDENT" -> "Se recibió un reporte de peligro"
            "NOTICE" -> "Se recibió un aviso"
            else -> "${incoming.size} alertas y avisos recibidos"
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.resilia_splash_logo).setContentTitle("RESILIA")
            .setContentText(message).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openApp).setAutoCancel(true).setOnlyAlertOnce(true).build()
        try { manager.notify(target.id, 1002, notification) }
        catch (_: SecurityException) { /* Android puede retirar el permiso mientras llega el mensaje. */ }
    }

    companion object {
        internal const val EXTRA_MESSAGE_ID = "com.resilia.app.extra.MESSAGE_ID"
        internal const val EXTRA_COMMUNITY_ALERT_ID = "com.resilia.app.extra.COMMUNITY_ALERT_ID"
    }
}
