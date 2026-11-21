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
    private val factory: LocalMessageFactory = LocalMessageFactory()
) {

    suspend fun execute(
        request: LocalCreationRequest,
        now: Instant = Instant.now()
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

        val packet = factory.createPacket(request, originId, now)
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
