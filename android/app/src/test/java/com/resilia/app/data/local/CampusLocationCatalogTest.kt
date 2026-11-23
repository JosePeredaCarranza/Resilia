package com.resilia.app.data.local

import com.resilia.app.domain.creation.GeoCoordinates
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampusLocationCatalogTest {
    private val catalog = CampusLocationCatalog(File("src/main/assets/resilia-catalogo-unmsm-2km.geojson").readText())

    @Test
    fun preciseFixResolvesNamedAreaFromBundledCatalog() {
        assertEquals("Dentro de la Ciudad Universitaria · Biblioteca Central Pedro Zulen",
            catalog.findReference(GeoCoordinates(lat = -12.0557652, lon = -77.0856745, accuracyMeters = 5.0)))
    }

    @Test
    fun aReadingOverlappingTheBuildingSuggestsProximity() {
        assertEquals("Dentro de la Ciudad Universitaria · Cerca de Biblioteca Central Pedro Zulen",
            catalog.findReference(GeoCoordinates(lat = -12.0557652, lon = -77.0856745, accuracyMeters = 50.0)))
    }

    @Test
    fun outsideTheCampusUsesAnApproximateDistanceToAKnownGate() {
        assertEquals("Fuera de la Ciudad Universitaria · A unos 200 m de Puerta 2",
            catalog.findReference(GeoCoordinates(lat = -12.0594961, lon = -77.07757, accuracyMeters = 5.0)))
    }

    @Test
    fun aReadingCrossingTheCampusBoundaryReportsTheBoundary() {
        assertEquals("Junto al límite de la Ciudad Universitaria · Cerca de Puerta 2",
            catalog.findReference(GeoCoordinates(lat = -12.0594961, lon = -77.0793656, accuracyMeters = 8.0)))
    }

    @Test
    fun noLandmarkIsAssignedBeyondCoverageOrWithInsufficientPrecision() {
        assertNull(catalog.findReference(GeoCoordinates(lat = -12.2, lon = -77.2, accuracyMeters = 5.0)))
        assertNull(catalog.findReference(GeoCoordinates(lat = -12.0557652, lon = -77.0856745, accuracyMeters = 65.0)))
    }
}
