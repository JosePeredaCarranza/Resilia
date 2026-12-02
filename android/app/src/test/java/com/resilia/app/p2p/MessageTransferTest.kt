package com.resilia.app.p2p

import android.Manifest
import android.os.Build
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.p2p.domain.InventoryPlanner
import com.resilia.app.core.p2p.domain.MessagePrioritizer
import com.resilia.app.core.p2p.domain.P2pEngine
import com.resilia.app.core.p2p.domain.P2pFrameCodec
import com.resilia.app.core.p2p.domain.PacketValidator
import com.resilia.app.core.p2p.domain.PropagationPolicy
import com.resilia.app.core.p2p.domain.ReceiveMessageUseCase
import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.HelloFrame
import com.resilia.app.core.p2p.model.InventoryFrame
import com.resilia.app.core.p2p.model.P2pEnvelope
import com.resilia.app.p2p.transport.FrameCodecValidator
import com.resilia.app.p2p.transport.GoogleNearbyTransportManager
import com.resilia.app.p2p.transport.NearbyOperationsDelegate
import com.resilia.app.p2p.transport.NearbyPermissionsHelper
import com.resilia.app.p2p.transport.NearbyTransportConfig
import com.resilia.app.p2p.transport.PeerConnectionState
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalMessageFactory
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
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
        assertFalse(Manifest.permission.ACCESS_LOCAL_NETWORK in NearbyPermissionsHelper.getRequiredPermissions(36))
        assertEquals(api33 + Manifest.permission.ACCESS_LOCAL_NETWORK,
            NearbyPermissionsHelper.getRequiredPermissions(37).toSet())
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

    @Test
    fun announcementLossPreservesActiveConnection() {
        val manager = GoogleNearbyTransportManager(permissionChecker = { true }, delegateFactory = { FakeNearbyDelegate() })
        assertTrue(manager.beginConnection("endpoint", "peer"))
        manager.updatePeerState("endpoint", state = PeerConnectionState.CONNECTED)
        manager.forgetDiscoveredEndpoint("endpoint")
        assertEquals(PeerConnectionState.CONNECTED, manager.peers.value["endpoint"]?.state)
        assertFalse(manager.beginConnection("endpoint", "peer"))
        manager.markConnectionFailed("endpoint", outgoingRequestOnly = true)
        assertEquals(PeerConnectionState.CONNECTED, manager.peers.value["endpoint"]?.state)

        manager.updatePeerState("endpoint", state = PeerConnectionState.DISCONNECTED)
        manager.forgetDiscoveredEndpoint("endpoint")
        assertFalse("endpoint" in manager.peers.value)
    }

    @Test
    fun outgoingFailurePreservesInitiatedConnection() {
        val manager = GoogleNearbyTransportManager(permissionChecker = { true }, delegateFactory = { FakeNearbyDelegate() })
        assertTrue(manager.beginConnection("endpoint", "peer"))
        assertFalse(manager.beginConnection("endpoint", "peer"))
        manager.updatePeerState("endpoint", authDigits = "1234", state = PeerConnectionState.CONNECTING)
        manager.markConnectionFailed("endpoint", outgoingRequestOnly = true)
        assertEquals(PeerConnectionState.CONNECTING, manager.peers.value["endpoint"]?.state)
        manager.markConnectionFailed("endpoint")
        assertEquals(PeerConnectionState.FAILED, manager.peers.value["endpoint"]?.state)
        assertTrue(manager.beginConnection("endpoint", "peer"))
    }

    @Test
    fun retriesVisibleEndpointAfterFailureAndStuckHandshake() {
        var now = 0L
        val delegate = FakeNearbyDelegate()
        val nearby = GoogleNearbyTransportManager(permissionChecker = { true },
            elapsedMillis = { now }, delegateFactory = { delegate })
        nearby.startMeshTransport("a")
        delegate.advertisingSuccess?.invoke()
        delegate.discoverySuccess?.invoke()

        nearby.rememberDiscoveredEndpoint("endpoint", "b")
        assertEquals(1, delegate.connectionCalls)
        delegate.connectionFailure?.invoke()
        now = 999
        nearby.retryConnections()
        assertEquals(1, delegate.connectionCalls)
        now = 1_000
        nearby.retryConnections()
        assertEquals(2, delegate.connectionCalls)

        now = 16_000
        nearby.retryConnections()
        assertEquals(1, delegate.disconnections)
        now = 18_000
        nearby.retryConnections()
        assertEquals(3, delegate.connectionCalls)
        nearby.updatePeerState("endpoint", state = PeerConnectionState.CONNECTED)
        now = 30_000
        nearby.retryConnections()
        assertEquals(3, delegate.connectionCalls)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun storedMessageIsAnnouncedWithoutWaitingForThePeriodicCycle() = runTest {
        val codec = P2pFrameCodec()
        val frames = mutableListOf<ByteArray>()
        val delegate = FakeNearbyDelegate { frames.add(it) }
        val nearby = GoogleNearbyTransportManager(
            externalScope = backgroundScope,
            permissionChecker = { true },
            delegateFactory = { delegate },
        )
        val messageIds = MutableStateFlow(emptyList<String>())
        val store = InMemoryMessageStore()
        val hasher = ContentHasher()
        val now = Instant.parse("2026-11-23T12:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val coordinator = MeshCoordinator(nearby, { senderId ->
            P2pEngine(senderId, store, NearbyEngineTransport(nearby), InventoryPlanner(),
                MessagePrioritizer(), PropagationPolicy(clock), ReceiveMessageUseCase(store, hasher, PacketValidator(clock)))
        }, backgroundScope, messageIds)

        coordinator.start("local")
        try {
            testScheduler.runCurrent()
            nearby.updatePeerState("endpoint", "remote", state = PeerConnectionState.CONNECTED)
            testScheduler.runCurrent()
            nearby.onRawPayloadBytesReceived("endpoint", codec.encode(
                P2pEnvelope(1, "a34db9a1-e415-4bd1-950b-0c65d36adeef", "remote", HelloFrame(listOf(1)))
            ))
            testScheduler.runCurrent()
            assertTrue(frames.map(codec::decode).any { it.frame is InventoryFrame })
            frames.clear()

            val packet = LocalMessageFactory().createPacket(LocalCreationRequest.Sos("Prueba SOS"), "account", now)
            store.seed(packet, hasher)
            messageIds.value = listOf(packet.message.id)
            testScheduler.runCurrent()

            assertEquals(0L, testScheduler.currentTime)
            val inventory = frames.map(codec::decode).single().frame as InventoryFrame
            assertEquals(listOf(packet.message.id), inventory.items.map { it.id })
        } finally {
            coordinator.stop()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun slowEndpointDoesNotHoldBackTheNextInventoryForOtherPeers() = runTest {
        val codec = P2pFrameCodec()
        val delegate = FakeNearbyDelegate()
        val nearby = GoogleNearbyTransportManager(
            externalScope = backgroundScope, permissionChecker = { true }, delegateFactory = { delegate },
        )
        val messageIds = MutableStateFlow(emptyList<String>())
        val store = InMemoryMessageStore()
        val hasher = ContentHasher()
        val now = Instant.parse("2026-11-23T12:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val coordinator = MeshCoordinator(nearby, { id ->
            P2pEngine(id, store, NearbyEngineTransport(nearby), InventoryPlanner(), MessagePrioritizer(),
                PropagationPolicy(clock), ReceiveMessageUseCase(store, hasher, PacketValidator(clock)))
        }, backgroundScope, messageIds)
        coordinator.start("local")
        try {
            listOf("slow", "fast").forEach { peer ->
                nearby.updatePeerState(peer, peer, state = PeerConnectionState.CONNECTED)
                testScheduler.runCurrent()
                nearby.onRawPayloadBytesReceived(peer, codec.encode(P2pEnvelope(
                    1, java.util.UUID.randomUUID().toString(), peer, HelloFrame(listOf(1)),
                )))
                testScheduler.runCurrent()
            }
            val fastInventories = mutableListOf<InventoryFrame>()
            delegate.confirm = { peer, bytes ->
                val frame = codec.decode(bytes).frame
                if (peer == "fast" && frame is InventoryFrame) fastInventories.add(frame)
                peer != "slow"
            }
            val ids = (1..2).map { number ->
                val packet = LocalMessageFactory().createPacket(LocalCreationRequest.Sos("SOS $number"), "account", now)
                store.seed(packet, hasher)
                messageIds.value = messageIds.value + packet.message.id
                testScheduler.runCurrent()
                packet.message.id
            }
            assertEquals(0L, testScheduler.currentTime)
            assertEquals(ids.toSet(), fastInventories.last().items.map { it.id }.toSet())
        } finally {
            coordinator.stop()
        }
    }

    private class FakeNearbyDelegate(
        private val onSent: (ByteArray) -> Unit = {},
    ) : NearbyOperationsDelegate {
        var advertisingCalls = 0
        var advertisingStopped = false
        var advertisingSuccess: (() -> Unit)? = null
        var advertisingFailure: ((Exception) -> Unit)? = null
        var discoverySuccess: (() -> Unit)? = null
        var discoveryFailure: ((Exception) -> Unit)? = null
        var connectionCalls = 0
        var disconnections = 0
        var connectionFailure: (() -> Unit)? = null
        var confirm: (String, ByteArray) -> Boolean = { _, _ -> true }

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
        override fun disconnectFromEndpoint(endpointId: String) { disconnections++ }
        override fun requestConnection(localSenderId: String, endpointId: String, onFailure: () -> Unit) {
            connectionCalls++
            connectionFailure = onFailure
        }
        override fun sendBytes(
            endpointId: String,
            bytes: ByteArray,
            priority: Boolean,
            messageId: String?,
            onSuccess: (Long) -> Unit,
            onFailure: (Exception) -> Unit
        ) {
            onSent(bytes)
            if (confirm(endpointId, bytes)) onSuccess(1L)
        }
    }
}
