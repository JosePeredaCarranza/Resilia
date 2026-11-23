package com.resilia.app.ui.sos

import com.resilia.app.domain.creation.GeoCoordinates
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.ceil

data class SosPosition(val coordinates: GeoCoordinates, val reference: String?)

internal fun GeoCoordinates.displayText(): String {
    val pair = String.format(Locale.ROOT, "%.5f, %.5f", lat, lon)
    return accuracyMeters?.let { "$pair · ±${ceil(it).toInt()} m" } ?: pair
}

internal fun JsonObject.reportCoordinates(): GeoCoordinates? {
    val location = this["location"] as? JsonObject ?: return null
    val lat = (location["lat"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it in -90.0..90.0 } ?: return null
    val lon = (location["lon"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it in -180.0..180.0 } ?: return null
    val accuracy = (location["accuracy_m"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 }
    return GeoCoordinates(lat, lon, accuracy)
}
