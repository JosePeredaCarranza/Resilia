package com.resilia.app.data.preferences

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.resilia.app.domain.creation.GeoCoordinates
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

class ReportLocation(private val context: Context, private val settings: MobileSettingsStore) {
    @Volatile private var lastFix: Location? = null

    /**
     * Busca una ubicación reciente y precisa si el usuario autorizó compartirla. Si se pide
     * actualizar, espera una lectura nueva y usa la anterior si todavía sirve.
     *
     * @param waitMillis Tiempo máximo de espera para una lectura nueva, en milisegundos.
     * @param refresh Indica si se debe buscar una lectura nueva aunque ya haya una reciente.
     * @return Las coordenadas con su precisión, o `null` si el permiso, la configuración o la
     *     lectura no lo permiten.
     */
    @SuppressLint("MissingPermission")
    suspend fun read(waitMillis: Long = 2_000, refresh: Boolean = false): GeoCoordinates? {
        if (!canReadLocation()) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        if (!manager.isLocationEnabled) return null
        val providers = tryLocationAccess { manager.getProviders(true) }.orEmpty().filter { it in reportProviders }
        if (providers.isEmpty()) return null

        val previous = lastFix?.takeIf { it.provider in providers && isRecentAndPrecise(it) }
        val recent = previous?.takeUnless { refresh } ?: (providers.mapNotNull { provider ->
            tryLocationAccess { manager.getLastKnownLocation(provider) }?.takeIf(::isRecentAndPrecise)
        } + listOfNotNull(previous)).maxByOrNull { it.elapsedRealtimeNanos }
        val location = if (recent != null && !refresh) recent else {
            withTimeoutOrNull(waitMillis) {
                updates(manager, providers).firstOrNull {
                    isRecentAndPrecise(it) && (recent == null || it.elapsedRealtimeNanos > recent.elapsedRealtimeNanos)
                }
            } ?: recent?.takeIf(::isRecentAndPrecise)
        } ?: return null
        if (!canReadLocation() || !manager.isLocationEnabled) return null
        lastFix = location
        return GeoCoordinates(location.latitude, location.longitude, location.accuracy.toDouble())
    }

    private fun canReadLocation() =
        settings.state.value.shareLocation && context.hasPreciseLocationPermission()

    @SuppressLint("MissingPermission")
    private fun updates(manager: LocationManager, providers: List<String>) = callbackFlow<Location> {
        val request = LocationRequestCompat.Builder(1_000)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .build()
        val listener = LocationListenerCompat { location -> trySend(location) }
        var listening = false
        for (provider in providers) {
            tryLocationAccess {
                LocationManagerCompat.requestLocationUpdates(manager, provider, request, context.mainExecutor, listener)
                listening = true
            }
        }
        if (!listening) close()
        awaitClose { tryLocationAccess { LocationManagerCompat.removeUpdates(manager, listener) } }
    }

    private inline fun <T> tryLocationAccess(read: () -> T): T? = try {
        read()
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun isRecentAndPrecise(location: Location): Boolean {
        val ageNanos = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        return ageNanos in 0..60_000_000_000L && location.hasAccuracy() && location.accuracy in 0f..50f
    }

    private companion object {
        val reportProviders = buildSet {
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
        }
    }
}

internal val preciseLocationPermissions = arrayOf(
    Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION
)

internal fun Context.hasPreciseLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal fun Context.isReportLocationEnabled(): Boolean =
    getSystemService(LocationManager::class.java)?.isLocationEnabled == true
