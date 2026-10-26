package com.resilia.app.core.protocol.serialization

import com.resilia.app.core.protocol.model.ResiliaPacket
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

object ResiliaJson {

    val codec = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = true
        isLenient = false
        coerceInputValues = false
    }

    fun encodePacket(packet: ResiliaPacket): String {
        return codec.encodeToString(packet)
    }

    fun decodePacket(json: String): ResiliaPacket {
        return codec.decodeFromString(json)
    }
}