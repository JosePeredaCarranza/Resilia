package com.resilia.app.p2p.transport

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
    fun encodeFrameToBytes(rawJson: String, maxBytes: Int = NearbyTransportConfig.MAX_FRAME_BYTES): Result<ByteArray> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return Result.failure(IllegalArgumentException("INVALID_FORMAT: El contenido no es un objeto JSON válido."))
        }
        val bytes = trimmed.toByteArray(NearbyTransportConfig.UTF8_CHARSET)
        if (bytes.size > maxBytes) {
            return Result.failure(IllegalArgumentException("PAYLOAD_TOO_LARGE: ${bytes.size} bytes supera el límite."))
        }
        return Result.success(bytes)
    }

    fun decodeBytesToFrame(bytes: ByteArray, maxBytes: Int = NearbyTransportConfig.MAX_FRAME_BYTES): Result<String> {
        if (bytes.isEmpty()) return Result.failure(IllegalArgumentException("INVALID_FORMAT: Payload de bytes vacío."))
        if (bytes.size > maxBytes) return Result.failure(IllegalArgumentException("PAYLOAD_TOO_LARGE: Excede límite."))

        val decoded = String(bytes, NearbyTransportConfig.UTF8_CHARSET).trim()
        if (!decoded.startsWith("{") || !decoded.endsWith("}")) {
            return Result.failure(IllegalArgumentException("INVALID_FORMAT: JSON corrupto."))
        }
        return Result.success(decoded)
    }
}