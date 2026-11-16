package com.resilia.app.p2p.transport

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

enum class PeerConnectionState {
    DISCOVERED, CONNECTING, CONNECTED, DISCONNECTED, FAILED
}

data class NearbyPeer(
    val endpointId: String,
    val peerSenderId: String,
    val authDigits: String? = null,
    val state: PeerConnectionState
)

data class IncomingRawFrame(
    val endpointId: String,
    val peerSenderId: String?,
    val rawJsonUtf8: String,
    val byteSize: Int,
    val receivedAtEpochMillis: Long = System.currentTimeMillis()
)

sealed class TransportSendResult {
    data class SentToChannel(val endpointId: String, val payloadId: Long) : TransportSendResult()
    data class RejectedByContract(val reason: String) : TransportSendResult()
    data class ChannelError(val endpointId: String, val errorMessage: String) : TransportSendResult()
}

object FrameCodecValidator {

    private val strictJson = Json {
        isLenient = false
        allowSpecialFloatingPointValues = false
    }

    fun encodeFrameToBytes(
        rawJson: String,
        maxBytes: Int = NearbyTransportConfig.MAX_FRAME_BYTES
    ): Result<ByteArray> {
        if (maxBytes <= 0) {
            return Result.failure(IllegalArgumentException("INVALID_LIMIT: El límite de bytes debe ser positivo."))
        }
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("INVALID_FORMAT: El contenido JSON está vacío."))
        }
        if (!isValidJsonObject(trimmed)) {
            return Result.failure(IllegalArgumentException("INVALID_FORMAT: El contenido no es un objeto JSON válido."))
        }

        val bytes = encodeStrictUtf8(trimmed).getOrElse { error ->
            return Result.failure(error)
        }
        if (bytes.size > maxBytes) {
            return Result.failure(
                IllegalArgumentException("PAYLOAD_TOO_LARGE: ${bytes.size} bytes supera el límite de $maxBytes bytes.")
            )
        }
        return Result.success(bytes)
    }

    fun decodeBytesToFrame(
        bytes: ByteArray,
        maxBytes: Int = NearbyTransportConfig.MAX_FRAME_BYTES
    ): Result<String> {
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("INVALID_FORMAT: Payload de bytes vacío."))
        }
        if (bytes.size > maxBytes) {
            return Result.failure(
                IllegalArgumentException("PAYLOAD_TOO_LARGE: ${bytes.size} bytes excede el límite de $maxBytes bytes.")
            )
        }

        val decoded = decodeStrictUtf8(bytes).getOrElse { error ->
            return Result.failure(error)
        }
        val trimmed = decoded.trim()
        if (trimmed.isEmpty() || !isValidJsonObject(trimmed)) {
            return Result.failure(IllegalArgumentException("INVALID_FORMAT: JSON corrupto o sintaxis inválida."))
        }
        return Result.success(trimmed)
    }

    private fun isValidJsonObject(candidate: String): Boolean {
        if (!candidate.startsWith("{") || !candidate.endsWith("}")) return false
        return try {
            strictJson.parseToJsonElement(candidate) is JsonObject
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeStrictUtf8(bytes: ByteArray): Result<String> {
        val decoder = NearbyTransportConfig.UTF8_CHARSET.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            Result.success(decoder.decode(ByteBuffer.wrap(bytes)).toString())
        } catch (e: CharacterCodingException) {
            Result.failure(IllegalArgumentException("INVALID_FORMAT: Secuencia UTF-8 inválida.", e))
        }
    }

    private fun encodeStrictUtf8(text: String): Result<ByteArray> {
        val encoder = NearbyTransportConfig.UTF8_CHARSET.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            val buffer = encoder.encode(CharBuffer.wrap(text))
            val result = ByteArray(buffer.remaining())
            buffer.get(result)
            Result.success(result)
        } catch (e: CharacterCodingException) {
            Result.failure(IllegalArgumentException("INVALID_FORMAT: Cadena con caracteres UTF-8 inválidos.", e))
        }
    }
}