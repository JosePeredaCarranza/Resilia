package com.resilia.app.data.preferences

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MobileSettings(
    val alerts: Boolean = true,
    val sound: Boolean = true,
    val vibration: Boolean = true,
    val shareLocation: Boolean = false,
    val darkMode: Boolean = true,
)

data class PersonalData(val name: String = "", val phone: String = "")

class MobileSettingsStore(context: Context) {
    private val settings = context.getSharedPreferences("resilia_mobile_settings", Context.MODE_PRIVATE)
    private val personal = context.getSharedPreferences("resilia_personal_data", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(MobileSettings(
        alerts = settings.getBoolean("alerts", true),
        sound = settings.getBoolean("sound", true),
        vibration = settings.getBoolean("vibration", true),
        shareLocation = settings.getBoolean("share_location", false),
        darkMode = settings.getBoolean("dark_mode", true),
    ))
    val state = current.asStateFlow()

    fun update(change: (MobileSettings) -> MobileSettings) {
        val next = change(current.value)
        settings.edit {
            putBoolean("alerts", next.alerts)
            putBoolean("sound", next.sound)
            putBoolean("vibration", next.vibration)
            putBoolean("share_location", next.shareLocation)
            putBoolean("dark_mode", next.darkMode)
        }
        current.value = next
    }

    fun personalData(accountId: String) = PersonalData(
        name = personal.getString("name:$accountId", "").orEmpty(),
        phone = personal.getString("phone:$accountId", "").orEmpty(),
    )

    fun savePersonalData(accountId: String, data: PersonalData) = personal.edit {
        putString("name:$accountId", data.name.trim())
        putString("phone:$accountId", data.phone.trim())
    }
}
