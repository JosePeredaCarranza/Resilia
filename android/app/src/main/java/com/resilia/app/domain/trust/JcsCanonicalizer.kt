package com.resilia.app.domain.trust

import kotlinx.serialization.json.JsonElement
import org.erdtman.jcs.JsonCanonicalizer
import java.security.MessageDigest

object JcsCanonicalizer {
    fun canonicalize(element: JsonElement): String = JsonCanonicalizer(element.toString()).encodedString
    fun sha256Hex(canonicalJson: String): String = MessageDigest.getInstance("SHA-256")
        .digest(canonicalJson.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
