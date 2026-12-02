package com.resilia.app.p2p.transport

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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
    val json: JsonObject,
    val byteSize: Int,
    val receivedAtEpochMillis: Long = System.currentTimeMillis()
)

internal fun JsonObject.isPriorityFrame(): Boolean {
    fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    return when (text("frame_type")) {
        "ACK", "HELLO", "DIFF" -> true
        "INVENTORY" -> {
            val items = (this["body"] as? JsonObject)?.get("items") as? JsonArray
            items?.any { (it as? JsonObject)?.text("priority") == "P1" } == true
        }
        "TRANSFER" -> {
            transferMessage()?.text("priority") == "P1"
        }
        else -> false
    }
}

internal fun JsonObject.transferMessage(): JsonObject? {
    val packet = (this["body"] as? JsonObject)?.get("packet") as? JsonObject
    return packet?.get("message") as? JsonObject
}

data class NearbyRecovery(val endpointId: String, val failedMessageId: String? = null)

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
    ): Result<String> = decodeFrame(bytes, maxBytes).map { it.first }

    internal fun decodeObject(bytes: ByteArray): Result<JsonObject> =
        decodeFrame(bytes, NearbyTransportConfig.MAX_FRAME_BYTES).map { it.second }

    private fun decodeFrame(bytes: ByteArray, maxBytes: Int): Result<Pair<String, JsonObject>> {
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
        val json = parseObject(trimmed)
        if (json == null) {
            return Result.failure(IllegalArgumentException("INVALID_FORMAT: JSON corrupto o sintaxis inválida."))
        }
        return Result.success(trimmed to json)
    }

    private fun isValidJsonObject(candidate: String): Boolean = parseObject(candidate) != null

    private fun parseObject(candidate: String): JsonObject? {
        if (!candidate.startsWith("{") || !candidate.endsWith("}")) return null
        return try {
            strictJson.parseToJsonElement(candidate) as? JsonObject
        } catch (_: Exception) {
            null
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
