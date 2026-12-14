package com.resilia.app.data.local

import com.resilia.app.domain.creation.GeoCoordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class CampusLocationCatalog(raw: String) {
    private val features = ((Json.parseToJsonElement(raw) as? JsonObject)?.get("features") as? JsonArray)
        .orEmpty().mapNotNull { feature ->
            val entry = feature as? JsonObject ?: return@mapNotNull null
            val properties = entry["properties"] as? JsonObject ?: return@mapNotNull null
            val category = properties.text("categoria")
            val isLandmark = properties.text("zona") == "campus" && category in landmarkCategories
            if (category != "campus" && !isLandmark) return@mapNotNull null
            val name = (properties["alias"] as? JsonArray)?.firstOrNull()?.let { it as? JsonPrimitive }
                ?.content?.takeIf(String::isNotBlank) ?: properties.text("nombre") ?: return@mapNotNull null
            val geometry = entry["geometry"] as? JsonObject ?: return@mapNotNull null
            val coordinates = geometry["coordinates"] as? JsonArray ?: return@mapNotNull null
            val polygons = when ((geometry["type"] as? JsonPrimitive)?.content) {
                "Polygon" -> listOf(coordinates)
                "MultiPolygon" -> coordinates.filterIsInstance<JsonArray>()
                else -> emptyList()
            }.mapNotNull(::polygon)
            val referencePoint = point(properties["punto_referencia"])
            if (polygons.isEmpty() && referencePoint == null) return@mapNotNull null
            CampusFeature(name, polygons, referencePoint, isLandmark)
        }
    private val campus = features.filterNot { it.isLandmark }.flatMap { it.polygons }
    private val landmarks = features.filter { it.isLandmark }

    /**
     * Describe la posición del usuario con respecto al campus y sus lugares cercanos.
     *
     * @param fix Coordenadas y precisión estimada de la lectura.
     * @return Una referencia del campus, o `null` si la lectura es imprecisa o está a más de 2 km
     *     del campus.
     */
    fun findReference(fix: GeoCoordinates): String? {
        val accuracy = fix.accuracyMeters?.takeIf { it in 0.0..50.0 } ?: return null
        val metersPerLongitude = 111_320 * cos(Math.toRadians(fix.lat))
        val perimeter = campus.minOfOrNull { it.signedDistance(fix, metersPerLongitude) } ?: return null
        if (perimeter > 2_000) return null
        val area = when {
            perimeter < -accuracy -> "Dentro de la Ciudad Universitaria"
            perimeter > accuracy -> "Fuera de la Ciudad Universitaria"
            else -> "Junto al límite de la Ciudad Universitaria"
        }

        val distances = landmarks.mapNotNull { place ->
            place.distance(fix, metersPerLongitude)?.let { place.name to it }
        }
        val containing = distances.filter { it.second < -accuracy }.map { it.first }.distinct().singleOrNull()
        if (containing != null && perimeter < -accuracy) return "$area · $containing"

        val (name, signedDistance) = distances.minByOrNull { (_, distance) -> distance.coerceAtLeast(0.0) }
            ?: return area
        val distance = signedDistance.coerceAtLeast(0.0)
        val detail = if (distance <= maxOf(50.0, accuracy * 2)) {
            "Cerca de $name"
        } else {
            val step = if (distance >= 500 || accuracy > 25) 50 else 25
            "A unos ${(distance / step).roundToInt() * step} m de $name"
        }
        return "$area · $detail"
    }

    private fun JsonObject.text(key: String) =
        (this[key] as? JsonPrimitive)?.content?.takeIf(String::isNotBlank)

    private fun polygon(coordinates: JsonArray): Area? {
        val rings = coordinates.mapNotNull { ring ->
            val values = ring as? JsonArray ?: return@mapNotNull null
            val points = values.mapNotNull(::point)
            points.takeIf { it.size == values.size && it.size >= 4 && it.first() == it.last() }
        }
        return if (rings.isEmpty() || rings.size != coordinates.size) null else Area(rings)
    }

    private fun point(element: JsonElement?): Point? {
        val values = element as? JsonArray ?: return null
        val lon = (values.getOrNull(0) as? JsonPrimitive)?.doubleOrNull?.takeIf { it in -180.0..180.0 }
        val lat = (values.getOrNull(1) as? JsonPrimitive)?.doubleOrNull?.takeIf { it in -90.0..90.0 }
        return if (lon != null && lat != null) Point(lon, lat) else null
    }

    private class CampusFeature(
        val name: String,
        val polygons: List<Area>,
        private val point: Point?,
        val isLandmark: Boolean,
    ) {
        fun distance(fix: GeoCoordinates, metersPerLongitude: Double): Double? =
            polygons.minOfOrNull { it.signedDistance(fix, metersPerLongitude) }
                ?: point?.metersFrom(fix, metersPerLongitude)?.let { hypot(it.x, it.y) }
    }

    private data class Point(val x: Double, val y: Double) {
        fun metersFrom(fix: GeoCoordinates, metersPerLongitude: Double): Point =
            Point((x - fix.lon) * metersPerLongitude, (y - fix.lat) * 110_574)

        fun distanceToSegment(end: Point): Double {
            val dx = end.x - x
            val dy = end.y - y
            val lengthSquared = dx * dx + dy * dy
            if (lengthSquared == 0.0) return hypot(x, y)
            val t = (-(x * dx + y * dy) / lengthSquared).coerceIn(0.0, 1.0)
            return hypot(x + t * dx, y + t * dy)
        }
    }

    private class Area(private val rings: List<List<Point>>) {
        // Negative distances are inside the polygon. Ring crossings also account for holes.
        fun signedDistance(fix: GeoCoordinates, metersPerLongitude: Double): Double {
            var inside = false
            var nearest = Double.POSITIVE_INFINITY
            for (ring in rings) {
                var a = ring.first().metersFrom(fix, metersPerLongitude)
                for (index in 1 until ring.size) {
                    val b = ring[index].metersFrom(fix, metersPerLongitude)
                    if ((a.y > 0) != (b.y > 0) && a.x - a.y * (b.x - a.x) / (b.y - a.y) > 0) {
                        inside = !inside
                    }
                    nearest = minOf(nearest, a.distanceToSegment(b))
                    a = b
                }
            }
            return if (inside) -nearest else nearest
        }
    }

    private companion object {
        val landmarkCategories = setOf("acceso_campus", "edificio_campus", "facultad_escuela", "biblioteca")
    }
}
