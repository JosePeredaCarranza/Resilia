package com.resilia.app.domain.trust

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.math.BigDecimal
import java.security.MessageDigest

object JcsCanonicalizer {

    fun canonicalize(element: JsonElement): String = when (element) {
        is JsonNull -> "null"
        is JsonPrimitive -> canonicalizePrimitive(element)
        is JsonArray -> element.joinToString(prefix = "[", postfix = "]", separator = ",") {
            canonicalize(it)
        }
        is JsonObject -> element.entries
            .sortedWith(compareBy { it.key })
            .joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
                "${escapeJsonString(k)}:${canonicalize(v)}"
            }
    }

    fun sha256Hex(canonicalJson: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalJson.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun canonicalizePrimitive(primitive: JsonPrimitive): String {
        if (primitive.isString) return escapeJsonString(primitive.content)
        primitive.booleanOrNull?.let { return it.toString() }
        primitive.longOrNull?.let { return if (it == 0L) "0" else it.toString() }
        primitive.doubleOrNull?.let { d ->
            if (d == 0.0) return "0"
            return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
        }
        return primitive.content
    }

    private fun escapeJsonString(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }
}