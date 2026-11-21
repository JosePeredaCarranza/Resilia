package com.resilia.app.p2p

import android.Manifest
import android.os.Build
import com.resilia.app.core.p2p.domain.P2pFrameCodec
import com.resilia.app.core.p2p.model.HelloFrame
import com.resilia.app.core.p2p.model.P2pEnvelope
import com.resilia.app.p2p.transport.FrameCodecValidator
import com.resilia.app.p2p.transport.GoogleNearbyTransportManager
import com.resilia.app.p2p.transport.NearbyOperationsDelegate
import com.resilia.app.p2p.transport.NearbyPermissionsHelper
import com.resilia.app.p2p.transport.NearbyTransportConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun `conserva caracteres Unicode tildes y emojis intactos segun contrato`() {
        val json = """{"payload":"Pabellón FISI - Niños ¡Urgente! 🚨🆘"}"""
        val encoded = FrameCodecValidator.encodeFrameToBytes(json).getOrThrow()
        val decoded = FrameCodecValidator.decodeBytesToFrame(encoded).getOrThrow()
        assertEquals(json, decoded)
    }

    @Test
    fun `ARN-01 rechaza secuencia UTF-8 invalida dentro de JSON sin reemplazar caracteres`() {
        val prefix = """{"payload":"""".toByteArray(Charsets.UTF_8)
        val invalidUtf8 = byteArrayOf(0xC3.toByte(), 0x28.toByte())
        val suffix = """"}""".toByteArray(Charsets.UTF_8)
        val corruptedBytes = prefix + invalidUtf8 + suffix

        val result = FrameCodecValidator.decodeBytesToFrame(corruptedBytes)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("INVALID_FORMAT") == true)
    }

    @Test
    fun `ARN-02 rechaza llaves exteriores con sintaxis JSON invalida o truncada`() {
        val invalidPayloads = listOf(
            "{not-json}",
            """{"protocol_version": 1""",
            """{"a": }""",
            """[1, 2, 3]""",
            ""
        )

        for (invalid in invalidPayloads) {
            val encodeResult = FrameCodecValidator.encodeFrameToBytes(invalid)
            assertTrue("Debió fallar encode para: $invalid", encodeResult.isFailure)

            val bytes = invalid.toByteArray(Charsets.UTF_8)
            val decodeResult = FrameCodecValidator.decodeBytesToFrame(bytes)
            assertTrue("Debió fallar decode para: $invalid", decodeResult.isFailure)
        }
    }

    @Test
    fun `ARN-02 interoperabilidad con P2pFrameCodec del motor y limites de 4 KiB y 32 KiB`() {
        val engineCodec = P2pFrameCodec()
        val envelope = P2pEnvelope(
            protocolVersion = 1,
            sessionId = "041d63f9-92e8-4230-9dd4-4497cd0e255e",
            senderId = "android-fisi-01",
            frame = HelloFrame(supportedVersions = listOf(1))
        )

        val engineBytes = engineCodec.encode(envelope)
        val transportDecoded = FrameCodecValidator.decodeBytesToFrame(
            engineBytes,
            NearbyTransportConfig.MAX_FRAME_BYTES
        ).getOrThrow()
        val transportEncoded = FrameCodecValidator.encodeFrameToBytes(
            transportDecoded,
            NearbyTransportConfig.MAX_FRAME_BYTES
        ).getOrThrow()

        assertEquals(envelope, engineCodec.decode(transportEncoded))

        val over4KiB = """{"data":"${"A".repeat(5000)}"}"""
        val msgResult = FrameCodecValidator.encodeFrameToBytes(
            over4KiB,
            NearbyTransportConfig.MAX_MESSAGE_BYTES
        )
        assertTrue(msgResult.isFailure && msgResult.exceptionOrNull()?.message?.contains("PAYLOAD_TOO_LARGE") == true)

        val over32KiB = """{"data":"${"B".repeat(34000)}"}"""
        val frameResult = FrameCodecValidator.encodeFrameToBytes(
            over32KiB,
            NearbyTransportConfig.MAX_FRAME_BYTES
        )
        assertTrue(frameResult.isFailure && frameResult.exceptionOrNull()?.message?.contains("PAYLOAD_TOO_LARGE") == true)
    }

    @Test
    fun `ARN-03 permisos requeridos coinciden con limites maxSdkVersion del AndroidManifest`() {
        val api28 = NearbyPermissionsHelper.getRequiredPermissions(Build.VERSION_CODES.P).toSet()
        assertTrue(Manifest.permission.ACCESS_FINE_LOCATION in api28)
        assertTrue(Manifest.permission.ACCESS_COARSE_LOCATION in api28)

        val api29 = NearbyPermissionsHelper.getRequiredPermissions(Build.VERSION_CODES.Q).toSet()
        assertTrue(Manifest.permission.ACCESS_FINE_LOCATION in api29)
        assertFalse(Manifest.permission.ACCESS_COARSE_LOCATION in api29)

        val api30 = NearbyPermissionsHelper.getRequiredPermissions(Build.VERSION_CODES.R).toSet()
        assertTrue(Manifest.permission.ACCESS_FINE_LOCATION in api30)
        assertFalse(Manifest.permission.ACCESS_COARSE_LOCATION in api30)

        val api31 = NearbyPermissionsHelper.getRequiredPermissions(Build.VERSION_CODES.S).toSet()
        assertTrue(Manifest.permission.BLUETOOTH_SCAN in api31)
        assertTrue(Manifest.permission.ACCESS_FINE_LOCATION in api31)
        assertTrue(Manifest.permission.ACCESS_COARSE_LOCATION in api31)

        val api33 = NearbyPermissionsHelper.getRequiredPermissions(Build.VERSION_CODES.TIRAMISU).toSet()
        assertTrue(Manifest.permission.NEARBY_WIFI_DEVICES in api33)
        assertFalse(Manifest.permission.ACCESS_FINE_LOCATION in api33)
    }

    @Test
    fun `ARN-03 malla no se declara activa sin permisos o ante fallo de inicio y permite reintentar`() {
        var permissionsGranted = false
        val fakeDelegate = FakeNearbyDelegate()
        val manager = GoogleNearbyTransportManager(
            permissionChecker = { permissionsGranted },
            delegateFactory = { fakeDelegate }
        )

        // 1. Sin permisos: no inicia ni marca activa la malla
        manager.startMeshTransport("nodo-a")
        assertFalse(manager.isMeshActive.value)
        assertNotNull(manager.lastStartupError.value)
        assertEquals(0, fakeDelegate.advertisingCalls)

        // 2. Con permisos pero aún esperando callbacks asíncronos: sigue en false
        permissionsGranted = true
        manager.startMeshTransport("nodo-a")
        assertFalse(manager.isMeshActive.value)

        // 3. Si falla discovery: malla sigue inactiva y detiene advertising parcial
        fakeDelegate.advertisingSuccess?.invoke()
        assertFalse(manager.isMeshActive.value)
        fakeDelegate.discoveryFailure?.invoke(IllegalStateException("Error de radio BLE"))
        assertFalse(manager.isMeshActive.value)
        assertTrue(manager.lastStartupError.value?.contains("DISCOVERY_ERROR") == true)
        assertTrue(fakeDelegate.advertisingStopped)

        // 4. Reintento exitoso: ambos confirman y la malla pasa a activa
        manager.startMeshTransport("nodo-a")
        fakeDelegate.advertisingSuccess?.invoke()
        fakeDelegate.discoverySuccess?.invoke()
        assertTrue(manager.isMeshActive.value)
        assertNull(manager.lastStartupError.value)
    }

    private class FakeNearbyDelegate : NearbyOperationsDelegate {
        var advertisingCalls = 0
        var advertisingStopped = false
        var advertisingSuccess: (() -> Unit)? = null
        var advertisingFailure: ((Exception) -> Unit)? = null
        var discoverySuccess: (() -> Unit)? = null
        var discoveryFailure: ((Exception) -> Unit)? = null

        override fun startAdvertising(
            localSenderId: String,
            serviceId: String,
            onSuccess: () -> Unit,
            onFailure: (Exception) -> Unit
        ) {
            advertisingCalls++
            advertisingStopped = false
            advertisingSuccess = onSuccess
            advertisingFailure = onFailure
        }

        override fun startDiscovery(
            serviceId: String,
            onSuccess: () -> Unit,
            onFailure: (Exception) -> Unit
        ) {
            discoverySuccess = onSuccess
            discoveryFailure = onFailure
        }

        override fun stopAdvertising() {
            advertisingStopped = true
        }

        override fun stopDiscovery() {}
        override fun stopAllEndpoints() {}
        override fun disconnectFromEndpoint(endpointId: String) {}
        override fun sendBytes(
            endpointId: String,
            bytes: ByteArray,
            onSuccess: (Long) -> Unit,
            onFailure: (Exception) -> Unit
        ) {
            onSuccess(1L)
        }
    }
}
