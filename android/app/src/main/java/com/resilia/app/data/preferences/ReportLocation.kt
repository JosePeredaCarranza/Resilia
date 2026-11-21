package com.resilia.app.data.preferences

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.resilia.app.domain.creation.GeoCoordinates

class ReportLocation(private val context: Context, private val settings: MobileSettingsStore) {
    @SuppressLint("MissingPermission")
    fun read(): GeoCoordinates? {
        if (!settings.state.value.shareLocation || !context.hasLocationPermission()) return null
        val manager = context.getSystemService(LocationManager::class.java)
        val location = manager.getProviders(true).mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.filter { location ->
            SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos in 0..120_000_000_000L
        }.maxByOrNull(Location::getElapsedRealtimeNanos) ?: return null
        return GeoCoordinates(location.latitude, location.longitude,
            location.accuracy.toDouble().takeIf { location.hasAccuracy() })
    }
}

internal fun Context.hasLocationPermission(): Boolean = listOf(
    Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION
).any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
