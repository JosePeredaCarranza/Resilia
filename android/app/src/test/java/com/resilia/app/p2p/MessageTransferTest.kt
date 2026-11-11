package com.resilia.app.p2p

import com.resilia.app.p2p.transport.FrameCodecValidator
import com.resilia.app.p2p.transport.NearbyTransportConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageTransferTest {

    @Test
    fun `cuando se codifica y decodifica conserva JSON UTF-8 exacto`() {
        val json = """{"protocol_version": 1, "frame_type": "HELLO"}"""
        val encoded = FrameCodecValidator.encodeFrameToBytes(json).getOrThrow()
        val decoded = FrameCodecValidator.decodeBytesToFrame(encoded).getOrThrow()
        assertEquals(json, decoded)
    }

    @Test
    fun `conserva caracteres Unicode intactos segun contrato`() {
        val json = """{"payload":"Pabellón FISI - Niños ¡Urgente!"}"""
        val encoded = FrameCodecValidator.encodeFrameToBytes(json).getOrThrow()
        val decoded = FrameCodecValidator.decodeBytesToFrame(encoded).getOrThrow()
        assertEquals(json, decoded)
    }

    @Test
    fun `rechaza mensaje que supera el limite de 4 KiB con PAYLOAD_TOO_LARGE`() {
        val oversizedJson = """{"data":"${"A".repeat(5000)}"}"""
        val result = FrameCodecValidator.encodeFrameToBytes(oversizedJson, NearbyTransportConfig.MAX_MESSAGE_BYTES)
        assertTrue(result.isFailure && result.exceptionOrNull()?.message?.contains("PAYLOAD_TOO_LARGE") == true)
    }

    @Test
    fun `rechaza cadena sin formato JSON con INVALID_FORMAT`() {
        val result = FrameCodecValidator.encodeFrameToBytes("texto_basura")
        assertTrue(result.isFailure && result.exceptionOrNull()?.message?.contains("INVALID_FORMAT") == true)
    }
}
