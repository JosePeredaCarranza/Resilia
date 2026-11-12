package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.ResiliaMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.erdtman.jcs.JsonCanonicalizer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class ContentHasher {

    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
    }

    fun canonicalContent (message: ResiliaMessage): String {
        val messageJson = json.encodeToJsonElement(
            ResiliaMessage.serializer(),
            message
        ).jsonObject

        val withoutSignature = JsonObject(
            messageJson.filterKeys { key ->
                key != "signature"
            }
        )

        return JsonCanonicalizer(
            withoutSignature.toString()
        ).getEncodedString()
    }

    fun hashCanonical( canonicalContent: String ): String {
        val digest = MessageDigest
            .getInstance("SHA-256")
            .digest(
                canonicalContent.toByteArray(
                    StandardCharsets.UTF_8
                )
            )
        return digest.joinToString("") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
    }

    fun hash( message: ResiliaMessage): String {
        return hashCanonical(
            canonicalContent(message)
        )
    }
}