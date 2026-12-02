package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.*
import com.resilia.app.core.protocol.model.ResiliaPacket
import kotlinx.serialization.json.*
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

class P2pFrameCodec {

    private val json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = true
        isLenient = false
        coerceInputValues = false
    }

    fun encode(envelope: P2pEnvelope): ByteArray {

        require(envelope.protocolVersion == 1)
        require(UUID_V4.matches(envelope.sessionId))
        require(
            envelope.senderId.isNotBlank() &&
                    envelope.senderId.length <= 128
        )

        val (type, body) = when (
            val frame = envelope.frame
        ) {

            is HelloFrame -> "HELLO" to buildJsonObject {
                put(
                    "supported_versions",
                    JsonArray(
                        frame.supportedVersions.map {
                            JsonPrimitive(it)
                        }
                    )
                )
            }

            is InventoryFrame -> "INVENTORY" to buildJsonObject {
                require(frame.items.size <= 50)

                put(
                    "items",
                    JsonArray(
                        frame.items.map {
                            json.encodeToJsonElement(
                                InventoryItem.serializer(),
                                it
                            )
                        }
                    )
                )

                put("has_more", frame.hasMore)

                frame.cursor?.let {
                    put("cursor", it)
                }
            }

            is DiffFrame -> "DIFF" to buildJsonObject {
                require(
                    frame.requestedIds.size <=
                            MAX_IDS_PER_FRAME
                )
                require(
                    frame.requestedIds.all(
                        UUID_V4::matches
                    )
                )

                put(
                    "requested_ids",
                    JsonArray(
                        frame.requestedIds.map {
                            JsonPrimitive(it)
                        }
                    )
                )
            }

            is TransferFrame -> "TRANSFER" to buildJsonObject {
                put(
                    "packet",
                    json.encodeToJsonElement(
                        ResiliaPacket.serializer(),
                        frame.packet
                    )
                )
            }

            is AckFrame -> "ACK" to buildJsonObject {
                put("message_id", frame.messageId)
                put("result", frame.result.name)
                put("scope", frame.scope.name)

                frame.reason?.let {
                    put("reason", it.name)
                }
            }

            is UpdateFrame -> "UPDATE" to buildJsonObject {
                require(
                    frame.knownReceipts.size <=
                            MAX_IDS_PER_FRAME
                )
                require(
                    frame.knownReceipts.all(
                        UUID_V4::matches
                    )
                )

                put(
                    "known_receipts",
                    JsonArray(
                        frame.knownReceipts.map {
                            JsonPrimitive(it)
                        }
                    )
                )
            }
        }

        val root = buildJsonObject {
            put(
                "protocol_version",
                envelope.protocolVersion
            )
            put("frame_type", type)
            put("session_id", envelope.sessionId)
            put("sender_id", envelope.senderId)
            put("body", body)
        }

        val bytes = root.toString()
            .toByteArray(StandardCharsets.UTF_8)

        require(bytes.size <= MAX_FRAME_BYTES)

        return bytes
    }

    fun decodeOrNull(
        bytes: ByteArray
    ): P2pEnvelope? {
        return try {
            decode(bytes)
        } catch (_: CharacterCodingException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    fun decode(bytes: ByteArray): P2pEnvelope {
        require(bytes.size <= MAX_FRAME_BYTES)

        val decoder = StandardCharsets.UTF_8
            .newDecoder()
            .onMalformedInput(
                CodingErrorAction.REPORT
            )
            .onUnmappableCharacter(
                CodingErrorAction.REPORT
            )

        val root = json.parseToJsonElement(
            decoder.decode(
                ByteBuffer.wrap(bytes)
            ).toString()
        ).jsonObject
        return decodeObject(root)
    }

    internal fun decodeObjectOrNull(root: JsonObject): P2pEnvelope? = try {
        decodeObject(root)
    } catch (_: RuntimeException) {
        null
    }

    private fun decodeObject(root: JsonObject): P2pEnvelope {
        onlyKeys(
            root,
            setOf(
                "protocol_version",
                "frame_type",
                "session_id",
                "sender_id",
                "body"
            )
        )

        require(
            int(root, "protocol_version") == 1
        ) {
            "UNSUPPORTED_VERSION"
        }

        val sessionId =
            str(root, "session_id")

        require(UUID_V4.matches(sessionId))

        val senderId =
            str(root, "sender_id")

        require(
            senderId.isNotBlank() &&
                    senderId.length <= 128
        )

        val body = root["body"] as? JsonObject
            ?: invalid("body")

        val frame: P2pFrame = when (
            str(root, "frame_type")
        ) {

            "HELLO" -> {
                onlyKeys(
                    body,
                    setOf("supported_versions")
                )

                HelloFrame(
                    array(
                        body,
                        "supported_versions"
                    ).map {
                        integer(it)
                    }
                )
            }

            "INVENTORY" -> {
                allowedKeys(
                    body,
                    setOf("items", "has_more"),
                    setOf("cursor")
                )

                val items = array(
                    body,
                    "items"
                )

                require(items.size <= 50)

                val decoded = items.map {
                    json.decodeFromJsonElement(
                        InventoryItem.serializer(),
                        it
                    )
                }

                require(
                    decoded.all {
                        UUID_V4.matches(it.id) &&
                                HASH.matches(it.contentHash)
                    }
                )

                InventoryFrame(
                    items = decoded,
                    hasMore = bool(
                        body,
                        "has_more"
                    ),
                    cursor = body["cursor"]?.let {
                        string(it)
                    }
                )
            }

            "DIFF" -> {
                onlyKeys(
                    body,
                    setOf("requested_ids")
                )

                val ids = array(
                    body,
                    "requested_ids"
                ).map(::string)

                require(
                    ids.size <= MAX_IDS_PER_FRAME
                )
                require(
                    ids.all(UUID_V4::matches)
                )

                DiffFrame(ids)
            }

            "TRANSFER" -> {
                onlyKeys(
                    body,
                    setOf("packet")
                )

                TransferFrame(
                    json.decodeFromJsonElement(
                        ResiliaPacket.serializer(),
                        body["packet"]
                            ?: invalid("packet")
                    )
                )
            }

            "ACK" -> {
                allowedKeys(
                    body,
                    setOf(
                        "message_id",
                        "result",
                        "scope"
                    ),
                    setOf("reason")
                )

                val id = str(
                    body,
                    "message_id"
                )

                require(UUID_V4.matches(id))

                val result = AckStatus.valueOf(
                    str(body, "result")
                )

                val scope = AckType.valueOf(
                    str(body, "scope")
                )

                val reason = body["reason"]?.let {
                    ProtocolRejectionReason.valueOf(
                        string(it)
                    )
                }

                AckFrame(
                    messageId = id,
                    result = result,
                    scope = scope,
                    reason = reason
                )
            }

            "UPDATE" -> {
                onlyKeys(
                    body,
                    setOf("known_receipts")
                )

                val ids = array(
                    body,
                    "known_receipts"
                ).map(::string)

                require(
                    ids.size <= MAX_IDS_PER_FRAME
                )
                require(
                    ids.all(UUID_V4::matches)
                )

                UpdateFrame(ids)
            }

            else -> invalid("frame_type")
        }

        return P2pEnvelope(
            protocolVersion = 1,
            sessionId = sessionId,
            senderId = senderId,
            frame = frame
        )
    }

    private fun invalid(
        field: String
    ): Nothing =
        throw IllegalArgumentException(
            "Invalid frame field: $field"
        )

    private fun onlyKeys(
        obj: JsonObject,
        keys: Set<String>
    ) {
        require(obj.keys == keys) {
            "Unexpected or missing fields: ${obj.keys}"
        }
    }

    private fun allowedKeys(
        obj: JsonObject,
        required: Set<String>,
        optional: Set<String>
    ) {
        require(
            obj.keys.containsAll(required) &&
                    (required + optional).containsAll(
                        obj.keys
                    )
        )
    }

    private fun str(
        obj: JsonObject,
        key: String
    ): String = string(
        obj[key] ?: invalid(key)
    )

    private fun string(
        element: JsonElement
    ): String =
        (element as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?: invalid("string")

    private fun int(
        obj: JsonObject,
        key: String
    ): Int = integer(
        obj[key] ?: invalid(key)
    )

    private fun integer(
        element: JsonElement
    ): Int {
        val p = element as? JsonPrimitive
            ?: invalid("integer")

        require(!p.isString)

        return p.intOrNull
            ?: invalid("integer")
    }

    private fun bool(
        obj: JsonObject,
        key: String
    ): Boolean {
        val p = obj[key] as? JsonPrimitive
            ?: invalid(key)

        require(!p.isString)

        return p.booleanOrNull
            ?: invalid(key)
    }

    private fun array(
        obj: JsonObject,
        key: String
    ): JsonArray =
        obj[key] as? JsonArray
            ?: invalid(key)

    internal companion object {
        const val MAX_IDS_PER_FRAME = 50
        private const val MAX_FRAME_BYTES = 32768

        private val UUID_V4 = Regex(
            "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-" +
                    "[89ab][0-9a-f]{3}-[0-9a-f]{12}$"
        )

        private val HASH = Regex(
            "^[0-9a-f]{64}$"
        )
    }
}
