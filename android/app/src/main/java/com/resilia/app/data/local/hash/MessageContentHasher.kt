package com.resilia.app.data.local.hash

import com.resilia.app.core.protocol.model.ResiliaMessage
import java.security.MessageDigest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object MessageContentHasher {

    fun computeContentHash(message: ResiliaMessage): String {
        val canonicalJson = canonicalizeUnsignedMessage(message)
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(canonicalJson.toByteArray(Charsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }

    fun canonicalizeUnsignedMessage(message: ResiliaMessage): String {
        val root = buildJsonObject {
            put("created_at", message.createdAt)
            put("expires_at", message.expiresAt)
            put("id", message.id)
            put("max_hops", message.maxHops)
            put("origin_id", message.originId)
            put("payload", message.payload)
            put("priority", message.priority.name)
            put("protocol_version", message.protocolVersion)
            put("type", message.type.name)
        }
        return canonicalizeJsonElement(root)
    }

    private fun canonicalizeJsonElement(element: JsonElement): String {
        return when (element) {
            is JsonNull -> "null"
            is JsonPrimitive -> element.toString()
            is JsonArray -> element.joinToString(prefix = "[", postfix = "]", separator = ",") {
                canonicalizeJsonElement(it)
            }
            is JsonObject -> {
                element.entries
                    .sortedBy { it.key }
                    .joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
                        val escapedKey = JsonPrimitive(k).toString()
                        "$escapedKey:${canonicalizeJsonElement(v)}"
                    }
            }
        }
    }
}
