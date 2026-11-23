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
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.repository.StoredMessage
import java.time.Instant

class EmergencyNotifications(private val context: Context, private val settings: MobileSettingsStore) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun show(newMessages: List<StoredMessage>) {
        val preferences = settings.state.value
        if (!preferences.alerts || !manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val now = Instant.now()
        val incoming = newMessages.filter { stored ->
            stored.message.type in ALERT_TYPES && Instant.parse(stored.message.expiresAt) > now
        }
        if (incoming.isEmpty()) return

        val channelId = "emergency-${preferences.sound}-${preferences.vibration}"
        val channel = NotificationChannel(channelId, "Alertas de RESILIA", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(preferences.vibration)
            setSound(if (preferences.sound) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else null,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
        manager.createNotificationChannel(channel)
        val target = incoming.minBy { it.message.priority.ordinal }.message.id
        val openMessage = Intent(context, MainActivity::class.java).apply {
            data = Uri.Builder().scheme("resilia").authority("mensaje").appendPath(target).build()
            putExtra(EXTRA_MESSAGE_ID, target)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openApp = PendingIntent.getActivity(context, 1, openMessage,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val message = when (incoming.singleOrNull()?.message?.type) {
            ResiliaMessageType.SOS -> "Se recibió una alerta SOS"
            ResiliaMessageType.INCIDENT -> "Se recibió un reporte de peligro"
            ResiliaMessageType.NOTICE -> "Se recibió un aviso"
            else -> "${incoming.size} alertas y avisos recibidos"
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.resilia_splash_logo).setContentTitle("RESILIA")
            .setContentText(message).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openApp).setAutoCancel(true).build()
        try { manager.notify(incoming.first().message.id, 1002, notification) }
        catch (_: SecurityException) { /* Android puede retirar el permiso mientras llega el mensaje. */ }
    }

    companion object {
        internal const val EXTRA_MESSAGE_ID = "com.resilia.app.extra.MESSAGE_ID"
        private val ALERT_TYPES = setOf(ResiliaMessageType.NOTICE, ResiliaMessageType.SOS, ResiliaMessageType.INCIDENT)
    }
}
