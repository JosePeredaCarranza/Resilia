package com.resilia.app.core.protocol.model

import com.resilia.app.core.protocol.serialization.ResiliaJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Test

class ResiliaEnumsTest {

    @Test
    fun `los tipos conservan los valores del contrato`() {
        val encoded = ResiliaJson.codec.encodeToString(
            ResiliaMessageType.REPORT_CONFIRMATION
        )

        assertEquals("\"REPORT_CONFIRMATION\"", encoded)
    }

    @Test(expected = SerializationException::class)
    fun `se rechazan tipos desconocidos`() {
        ResiliaJson.codec.decodeFromString<ResiliaMessageType>(
            "\"UNKNOWN\""
        )
    }
}