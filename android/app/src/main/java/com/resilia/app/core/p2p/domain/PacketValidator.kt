package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.protocol.model.MessageSignature
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.SignatureAlgorithm
import kotlinx.serialization.json.*
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Base64

class PacketValidator(
    private val clock: Clock,
    private val maxMessageBytes: Int = 4096
) {
    init {
        require(maxMessageBytes > 0)
    }

    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
    }

    /**
     * Comprueba la versión, el contenido, el tamaño, la vigencia y el número de saltos del paquete.
     *
     * @param packet Mensaje y datos de tránsito que se quieren validar.
     * @param receivingPeer Indica que el mensaje llega por Nearby y necesita espacio para un salto
     *     más.
     * @param allowExpired Permite leer mensajes vencidos al recuperar el historial.
     * @return El motivo de rechazo, o `null` si el paquete cumple las reglas.
     */
    fun validate(
        packet: ResiliaPacket,
        receivingPeer: Boolean = true,
        allowExpired: Boolean = false,
    ): ProtocolRejectionReason? {

        val message = packet.message

        if (message.protocolVersion != 1) {
            return ProtocolRejectionReason.UNSUPPORTED_VERSION
        }

        if (
            !isUuid(message.id) ||
            message.originId.isBlank() ||
            message.originId.codePointCount(
                0,
                message.originId.length
            ) > 128
        ) {
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (message.maxHops !in 1..64) {
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        val lastHop = message.maxHops - if (receivingPeer) 1 else 0
        if (packet.transit.hopCount !in 0..lastHop) {
            return ProtocolRejectionReason.HOP_LIMIT
        }

        val created = parseUtc(message.createdAt)
            ?: return ProtocolRejectionReason.INVALID_FORMAT

        val expires = parseUtc(message.expiresAt)
            ?: return ProtocolRejectionReason.INVALID_FORMAT

        if (!expires.isAfter(created)) {
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (!allowExpired && !expires.isAfter(clock.instant())) {
            return ProtocolRejectionReason.EXPIRED
        }

        if (!validPayload(message)) {
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        val encodedMessage = try {
            json.encodeToString(
                ResiliaMessage.serializer(),
                message
            )
        } catch (_: IllegalArgumentException) {
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        val messageBytes = encodedMessage.toByteArray(
            StandardCharsets.UTF_8
        )

        if (messageBytes.size > maxMessageBytes) {
            return ProtocolRejectionReason.PAYLOAD_TOO_LARGE
        }

        if (message.signature != null && !hasValidSignatureEncoding(message.signature)) {
            return ProtocolRejectionReason.INVALID_SIGNATURE
        }

        return null
    }

    private fun validPayload(
        message: ResiliaMessage
    ): Boolean {

        val p = message.payload

        if (p.isEmpty()) {
            return false
        }

        return when (message.type) {

            ResiliaMessageType.SOS,
            ResiliaMessageType.INCIDENT ->
                nonEmptyString(p["description"]) &&
                        optionalString(p["building"]) &&
                        optionalInteger(p["floor"]) &&
                        validLocation(p["location"])

            ResiliaMessageType.NOTICE ->
                nonEmptyString(p["title"]) &&
                        nonEmptyString(p["description"]) &&
                        optionalUuid(p["related_message_id"])

            ResiliaMessageType.REPORT_CONFIRMATION ->
                string(p["report_id"])?.let(::isUuid) == true &&
                        string(p["assessment"]) in setOf(
                    "CONFIRM",
                    "DISPUTE"
                ) && (p["comment"] == null || string(p["comment"]) != null)

            ResiliaMessageType.DELIVERY_RECEIPT ->
                string(p["message_id"])?.let(::isUuid) == true &&
                        nonEmptyString(p["receiver_id"]) &&
                        string(p["scope"]) in setOf(
                    "ACK_NODE",
                    "ACK_CENTRAL"
                ) &&
                        string(p["accepted_at"])?.let(::parseUtc) != null &&
                        string(p["receipt_id"])?.let(::isUuid) == true

            ResiliaMessageType.CHECK_IN ->
                nonEmptyString(p["condition"]) &&
                        optionalString(p["building"]) &&
                        validLocation(p["location"])
        }
    }

    private fun hasValidSignatureEncoding(signature: MessageSignature): Boolean {
        if (signature.algorithm != SignatureAlgorithm.ED25519 ||
            signature.keyId.codePointCount(0, signature.keyId.length) !in 1..128 ||
            !BASE64_URL.matches(signature.value)
        ) {
            return false
        }

        val decoded = try {
            Base64.getUrlDecoder().decode(signature.value)
        } catch (_: IllegalArgumentException) {
            return false
        }

        return decoded.size == ED25519_SIGNATURE_BYTES &&
            Base64.getUrlEncoder().withoutPadding().encodeToString(decoded) == signature.value
    }

    private fun validLocation(
        value: JsonElement?
    ): Boolean {

        if (value == null || value == JsonNull) {
            return true
        }

        val obj = value as? JsonObject
            ?: return false

        if (
            !obj.keys.containsAll(setOf("lat", "lon")) ||
            !setOf(
                "lat",
                "lon",
                "accuracy_m"
            ).containsAll(obj.keys)
        ) {
            return false
        }

        val lat = number(obj["lat"])
            ?: return false

        val lon = number(obj["lon"])
            ?: return false

        if (
            lat !in -90.0..90.0 ||
            lon !in -180.0..180.0
        ) {
            return false
        }

        val accuracy = obj["accuracy_m"]

        return accuracy == null ||
                accuracy == JsonNull ||
                (
                        number(accuracy)?.let {
                            it >= 0.0
                        } == true
                        )
    }

    private fun number(
        element: JsonElement?
    ): Double? {
        val p = element as? JsonPrimitive
            ?: return null

        if (p.isString || p.booleanOrNull != null) {
            return null
        }

        return p.doubleOrNull?.takeIf {
            it.isFinite()
        }
    }

    private fun string(
        element: JsonElement?
    ): String? =
        (element as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content

    private fun nonEmptyString(
        element: JsonElement?
    ): Boolean =
        string(element)?.isNotEmpty() == true

    private fun optionalString(
        element: JsonElement?
    ): Boolean =
        element == null ||
                element == JsonNull ||
                string(element) != null

    private fun optionalInteger(
        element: JsonElement?
    ): Boolean {
        if (element == null || element == JsonNull) {
            return true
        }

        val p = element as? JsonPrimitive
            ?: return false

        return !p.isString && p.intOrNull != null
    }

    private fun optionalUuid(
        element: JsonElement?
    ): Boolean =
        element == null ||
                element == JsonNull ||
                string(element)?.let(::isUuid) == true

    private fun isUuid(value: String): Boolean =
        UUID_V4.matches(value)

    private fun parseUtc(value: String): Instant? {
        if (!UTC_SECONDS.matches(value)) {
            return null
        }

        return try {
            Instant.parse(value)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private companion object {
        const val ED25519_SIGNATURE_BYTES = 64
        val BASE64_URL = Regex("^[A-Za-z0-9_-]+$")

        val UUID_V4 = Regex(
            "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-" +
                    "[89ab][0-9a-f]{3}-[0-9a-f]{12}$"
        )

        val UTC_SECONDS = Regex(
            "^\\d{4}-\\d{2}-\\d{2}T" +
                    "\\d{2}:\\d{2}:\\d{2}Z$"
        )
    }
}
