package com.resilia.app.domain.creation

import com.resilia.app.core.protocol.model.ResiliaPacket

data class GeoCoordinates(
    val lat: Double,
    val lon: Double,
    val accuracyMeters: Double? = null
)

sealed interface LocalCreationRequest {
    val building: String?
    val location: GeoCoordinates?

    data class Sos(
        val description: String,
        override val building: String? = null,
        val floor: Int? = null,
        override val location: GeoCoordinates? = null
    ) : LocalCreationRequest

    data class Incident(
        val description: String,
        override val building: String? = null,
        val floor: Int? = null,
        override val location: GeoCoordinates? = null
    ) : LocalCreationRequest

    data class CheckIn(
        val condition: String,
        override val building: String? = null,
        override val location: GeoCoordinates? = null
    ) : LocalCreationRequest
}

sealed interface LocalCreationResult {
    data class Success(val packet: ResiliaPacket) : LocalCreationResult
    sealed interface Failure : LocalCreationResult {
        val reason: String
    }

    data class ValidationError(override val reason: String) : Failure
    data class StorageError(override val reason: String) : Failure
}