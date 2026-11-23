package com.resilia.app.domain.trust

import kotlinx.serialization.json.JsonElement
import org.erdtman.jcs.JsonCanonicalizer

object JcsCanonicalizer {
    fun canonicalize(element: JsonElement): String = JsonCanonicalizer(element.toString()).encodedString
}
