package com.resilia.app.domain.creation

import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException

class CreateLocalMessageUseCase(
    private val messageRepository: MessageRepository,
    private val originIdProvider: suspend () -> String,
    private val factory: LocalMessageFactory = LocalMessageFactory(),
    private val locationProvider: suspend () -> GeoCoordinates? = { null },
) {

    /**
     * Valida el reporte y lo guarda en el teléfono para enviarlo después. Si el reporte ya trae una
     * ubicación, conserva esa en lugar de buscar otra.
     *
     * @param request Datos del SOS, reporte de peligro o check-in que se quiere guardar.
     * @param now Fecha y hora para crear el mensaje y calcular su vencimiento.
     * @param useDeviceLocation Permite buscar la ubicación del teléfono si el reporte llega sin
     *     coordenadas.
     * @return El paquete guardado o el motivo por el que no se pudo guardar.
     */
    suspend fun execute(
        request: LocalCreationRequest,
        now: Instant = Instant.now(),
        useDeviceLocation: Boolean = true,
    ): LocalCreationResult {
        val validationError = validate(request)
        if (validationError != null) {
            return LocalCreationResult.ValidationError(validationError)
        }

        val originId = try { originIdProvider().trim() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return LocalCreationResult.StorageError("No se pudo leer la cuenta local") }
        if (originId.isEmpty() || originId.length > 128) {
            return LocalCreationResult.ValidationError("Identificador de emisor inválido")
        }

        val location = if (request.location == null && useDeviceLocation) locationProvider() else null
        val located = if (location == null) request else when (request) {
            is LocalCreationRequest.Sos -> request.copy(location = location)
            is LocalCreationRequest.Incident -> request.copy(location = location)
            is LocalCreationRequest.CheckIn -> request.copy(location = location)
        }
        if (location != null) {
            validate(located)?.let { return LocalCreationResult.ValidationError(it) }
        }
        val packet = factory.createPacket(located, originId, now)
        val serializedBytes = Json.encodeToString(packet.message).toByteArray(Charsets.UTF_8)
        if (serializedBytes.size > MAX_MESSAGE_BYTES) {
            return LocalCreationResult.ValidationError("El mensaje supera el límite de 4096 bytes")
        }

        val nowIso = DateTimeFormatter.ISO_INSTANT.format(now.truncatedTo(ChronoUnit.SECONDS))
        val storageResult = try {
            messageRepository.storeLocalMessage(packet, nowIso)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return LocalCreationResult.StorageError("No se pudo guardar el mensaje en el dispositivo")
        }

        return if (storageResult == DeduplicationResult.ACCEPTED) {
            LocalCreationResult.Success(packet)
        } else {
            LocalCreationResult.StorageError("No se pudo guardar localmente: $storageResult")
        }
    }

    private fun validate(request: LocalCreationRequest): String? {
        val text = when (request) {
            is LocalCreationRequest.Sos -> request.description
            is LocalCreationRequest.Incident -> request.description
            is LocalCreationRequest.CheckIn -> request.condition
        }
        if (text.isBlank()) {
            return "El contenido principal del mensaje no puede estar vacío"
        }

        val loc = request.location
        if (loc != null) {
            if (loc.lat !in -90.0..90.0) return "Latitud fuera de rango [-90, 90]"
            if (loc.lon !in -180.0..180.0) return "Longitud fuera de rango [-180, 180]"
            if (loc.accuracyMeters != null && (!loc.accuracyMeters.isFinite() || loc.accuracyMeters < 0.0)) {
                return "La precisión GPS no puede ser negativa"
            }
        }
        return null
    }

    companion object {
        private const val MAX_MESSAGE_BYTES = 4096
    }
}
