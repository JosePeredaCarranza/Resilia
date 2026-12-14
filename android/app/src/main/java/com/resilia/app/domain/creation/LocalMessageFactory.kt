package com.resilia.app.domain.creation

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

class LocalMessageFactory(
    private val defaultMaxHops: Int = 8,
    private val sosTtl: Duration = Duration.ofHours(24),
    private val incidentTtl: Duration = Duration.ofHours(24),
    private val checkInTtl: Duration = Duration.ofHours(12)
) {

    /**
     * Crea el mensaje con prioridad y vigencia según su tipo. El contador de saltos empieza en cero
     * porque el reporte todavía se encuentra en el teléfono de origen.
     *
     * @param request Datos del reporte que se quiere convertir en un mensaje.
     * @param originId Identificador de la cuenta que creó el reporte.
     * @param now Fecha y hora de creación, usadas también para calcular el vencimiento.
     * @return El paquete listo para guardar y enviar.
     */
    fun createPacket(
        request: LocalCreationRequest,
        originId: String,
        now: Instant = Instant.now()
    ): ResiliaPacket {
        val truncatedNow = now.truncatedTo(ChronoUnit.SECONDS)
        val createdAtIso = DateTimeFormatter.ISO_INSTANT.format(truncatedNow)

        val (type, priority, ttl, payload) = when (request) {
            is LocalCreationRequest.Sos -> Quadruple(
                ResiliaMessageType.SOS,
                MessagePriority.P1,
                sosTtl,
                buildReportPayload(request.description, request.building, request.floor, request.location)
            )
            is LocalCreationRequest.Incident -> Quadruple(
                ResiliaMessageType.INCIDENT,
                MessagePriority.P2,
                incidentTtl,
                buildReportPayload(request.description, request.building, request.floor, request.location)
            )
            is LocalCreationRequest.CheckIn -> Quadruple(
                ResiliaMessageType.CHECK_IN,
                MessagePriority.P4,
                checkInTtl,
                buildCheckInPayload(request.condition, request.building, request.location)
            )
        }

        val expiresAtIso = DateTimeFormatter.ISO_INSTANT.format(truncatedNow.plus(ttl))

        val message = ResiliaMessage(
            protocolVersion = 1,
            id = UUID.randomUUID().toString().lowercase(),
            originId = originId.trim(),
            type = type,
            priority = priority,
            createdAt = createdAtIso,
            expiresAt = expiresAtIso,
            maxHops = defaultMaxHops,
            payload = payload,
            signature = null
        )

        return ResiliaPacket(
            message = message,
            transit = TransitMetadata(hopCount = 0)
        )
    }

    private fun buildReportPayload(
        description: String,
        building: String?,
        floor: Int?,
        location: GeoCoordinates?
    ): JsonObject = buildJsonObject {
        put("description", JsonPrimitive(description.trim()))
        put("building", building?.trim()?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull)
        put("floor", floor?.let(::JsonPrimitive) ?: JsonNull)
        put("location", buildLocationJson(location))
    }

    private fun buildCheckInPayload(
        condition: String,
        building: String?,
        location: GeoCoordinates?
    ): JsonObject = buildJsonObject {
        put("condition", JsonPrimitive(condition.trim()))
        put("building", building?.trim()?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull)
        put("location", buildLocationJson(location))
    }

    private fun buildLocationJson(location: GeoCoordinates?) =
        if (location == null) {
            JsonNull
        } else {
            buildJsonObject {
                put("lat", JsonPrimitive(location.lat))
                put("lon", JsonPrimitive(location.lon))
                put("accuracy_m", location.accuracyMeters?.let(::JsonPrimitive) ?: JsonNull)
            }
        }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}