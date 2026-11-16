package com.resilia.app.p2p.transport

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class GoogleNearbyTransportManager internal constructor(
    private val externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val permissionChecker: () -> Boolean,
    delegateFactory: (GoogleNearbyTransportManager) -> NearbyOperationsDelegate
) : NearbyTransportContract {

    constructor(
        context: Context,
        externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    ) : this(
        externalScope = externalScope,
        permissionChecker = { NearbyPermissionsHelper.hasAllPermissions(context.applicationContext) },
        delegateFactory = { it.createGoogleDelegate(Nearby.getConnectionsClient(context.applicationContext)) }
    )

    private val strategy = Strategy.P2P_CLUSTER
    private var currentLocalSenderId = "android-unmsm-node"
    private val startupLock = Any()
    private var advertisingActive = false
    private var discoveryActive = false
    private var startupGeneration = 0

    private val _peers = MutableStateFlow<kotlin.collections.Map<String, NearbyPeer>>(emptyMap())
    override val peers = _peers.asStateFlow()

    private val _isMeshActive = MutableStateFlow(false)
    override val isMeshActive = _isMeshActive.asStateFlow()

    private val _lastStartupError = MutableStateFlow<String?>(null)
    override val lastStartupError = _lastStartupError.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<IncomingRawFrame>(extraBufferCapacity = 64)
    override val incomingFrames = _incomingFrames.asSharedFlow()

    private val delegate: NearbyOperationsDelegate = delegateFactory(this)

    internal fun onRawPayloadBytesReceived(endpointId: String, rawBytes: ByteArray) {
        FrameCodecValidator.decodeBytesToFrame(rawBytes).onSuccess { jsonUtf8 ->
            val senderId = _peers.value[endpointId]?.peerSenderId
            externalScope.launch {
                _incomingFrames.emit(IncomingRawFrame(endpointId, senderId, jsonUtf8, rawBytes.size))
            }
        }
    }

    private fun createGoogleDelegate(client: ConnectionsClient): NearbyOperationsDelegate {
        val payloadCallback = object : PayloadCallback() {
            override fun onPayloadReceived(endpointId: String, payload: Payload) {
                if (payload.type == Payload.Type.BYTES) {
                    payload.asBytes()?.let { onRawPayloadBytesReceived(endpointId, it) }
                }
            }
            override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
        }

        val lifecycleCallback = object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
                updatePeerState(endpointId, info.endpointName, info.authenticationDigits, PeerConnectionState.CONNECTING)
                client.acceptConnection(endpointId, payloadCallback).addOnFailureListener {
                    updatePeerState(endpointId, state = PeerConnectionState.FAILED)
                }
            }
            override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
                val ok = result.status.statusCode == ConnectionsStatusCodes.STATUS_OK
                updatePeerState(endpointId, state = if (ok) PeerConnectionState.CONNECTED else PeerConnectionState.FAILED)
            }
            override fun onDisconnected(endpointId: String) {
                updatePeerState(endpointId, state = PeerConnectionState.DISCONNECTED)
            }
        }

        val discoveryCallback = object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                if (info.serviceId != NearbyTransportConfig.SERVICE_ID) return
                updatePeerState(endpointId, info.endpointName, state = PeerConnectionState.DISCOVERED)
                if (_peers.value[endpointId]?.state == PeerConnectionState.DISCOVERED) {
                    client.requestConnection(currentLocalSenderId, endpointId, lifecycleCallback)
                        .addOnFailureListener { updatePeerState(endpointId, state = PeerConnectionState.FAILED) }
                }
            }
            override fun onEndpointLost(endpointId: String) {
                _peers.update { current -> current.minus(endpointId) }
            }
        }

        return object : NearbyOperationsDelegate {
            override fun startAdvertising(
                localSenderId: String,
                serviceId: String,
                onSuccess: () -> Unit,
                onFailure: (Exception) -> Unit
            ) {
                val opts = AdvertisingOptions.Builder().setStrategy(strategy).build()
                client.startAdvertising(localSenderId, serviceId, lifecycleCallback, opts)
                    .addOnSuccessListener { onSuccess() }
                    .addOnFailureListener { onFailure(it) }
            }
            override fun startDiscovery(
                serviceId: String,
                onSuccess: () -> Unit,
                onFailure: (Exception) -> Unit
            ) {
                val opts = DiscoveryOptions.Builder().setStrategy(strategy).build()
                client.startDiscovery(serviceId, discoveryCallback, opts)
                    .addOnSuccessListener { onSuccess() }
                    .addOnFailureListener { onFailure(it) }
            }
            override fun stopAdvertising() = client.stopAdvertising()
            override fun stopDiscovery() = client.stopDiscovery()
            override fun stopAllEndpoints() = client.stopAllEndpoints()
            override fun disconnectFromEndpoint(endpointId: String) = client.disconnectFromEndpoint(endpointId)
            override fun sendBytes(
                endpointId: String,
                bytes: ByteArray,
                onSuccess: (Long) -> Unit,
                onFailure: (Exception) -> Unit
            ) {
                val payload = Payload.fromBytes(bytes)
                client.sendPayload(endpointId, payload)
                    .addOnSuccessListener { onSuccess(payload.id) }
                    .addOnFailureListener { onFailure(it) }
            }
        }
    }

    override fun startMeshTransport(localSenderId: String) {
        currentLocalSenderId = localSenderId
        if (!permissionChecker()) {
            synchronized(startupLock) {
                startupGeneration++
                advertisingActive = false
                discoveryActive = false
                _isMeshActive.value = false
                _lastStartupError.value = "MISSING_PERMISSIONS: Faltan permisos para iniciar Nearby Connections."
            }
            return
        }

        val generation = synchronized(startupLock) {
            startupGeneration++
            advertisingActive = false
            discoveryActive = false
            _isMeshActive.value = false
            _lastStartupError.value = null
            startupGeneration
        }

        delegate.stopAdvertising()
        delegate.stopDiscovery()

        delegate.startAdvertising(
            localSenderId = currentLocalSenderId,
            serviceId = NearbyTransportConfig.SERVICE_ID,
            onSuccess = { onStartupComponentSucceeded(generation, isAdvertising = true) },
            onFailure = { onStartupComponentFailed(generation, "ADVERTISING_ERROR: ${it.message ?: "Fallo"}") }
        )
        delegate.startDiscovery(
            serviceId = NearbyTransportConfig.SERVICE_ID,
            onSuccess = { onStartupComponentSucceeded(generation, isAdvertising = false) },
            onFailure = { onStartupComponentFailed(generation, "DISCOVERY_ERROR: ${it.message ?: "Fallo"}") }
        )
    }

    private fun onStartupComponentSucceeded(generation: Int, isAdvertising: Boolean) {
        synchronized(startupLock) {
            if (generation != startupGeneration) return
            if (isAdvertising) advertisingActive = true else discoveryActive = true
            if (advertisingActive && discoveryActive) {
                _isMeshActive.value = true
                _lastStartupError.value = null
            }
        }
    }

    private fun onStartupComponentFailed(generation: Int, reason: String) {
        synchronized(startupLock) {
            if (generation != startupGeneration) return
            startupGeneration++
            advertisingActive = false
            discoveryActive = false
            _isMeshActive.value = false
            _lastStartupError.value = reason
        }
        delegate.stopAdvertising()
        delegate.stopDiscovery()
    }

    override fun stopMeshTransport() {
        synchronized(startupLock) {
            startupGeneration++
            advertisingActive = false
            discoveryActive = false
            _isMeshActive.value = false
        }
        delegate.stopAdvertising()
        delegate.stopDiscovery()
        delegate.stopAllEndpoints()
        _peers.value = emptyMap()
    }

    override suspend fun sendFrame(endpointId: String, rawJsonUtf8: String): TransportSendResult {
        if (_peers.value[endpointId]?.state != PeerConnectionState.CONNECTED) {
            return TransportSendResult.ChannelError(endpointId, "No conectado")
        }
        val encoded = FrameCodecValidator.encodeFrameToBytes(rawJsonUtf8)
        if (encoded.isFailure) {
            return TransportSendResult.RejectedByContract(encoded.exceptionOrNull()?.message ?: "INVALID_FORMAT")
        }
        return suspendCoroutine { continuation ->
            delegate.sendBytes(
                endpointId = endpointId,
                bytes = encoded.getOrThrow(),
                onSuccess = { id -> continuation.resume(TransportSendResult.SentToChannel(endpointId, id)) },
                onFailure = { err -> continuation.resume(TransportSendResult.ChannelError(endpointId, err.message ?: "Error")) }
            )
        }
    }

    override suspend fun broadcastFrameToConnectedPeers(rawJsonUtf8: String): List<TransportSendResult> =
        _peers.value.values.filter { it.state == PeerConnectionState.CONNECTED }.map { sendFrame(it.endpointId, rawJsonUtf8) }

    override fun disconnectPeer(endpointId: String) {
        delegate.disconnectFromEndpoint(endpointId)
        updatePeerState(endpointId, state = PeerConnectionState.DISCONNECTED)
    }

    internal fun updatePeerState(
        endpointId: String,
        peerSenderId: String? = null,
        authDigits: String? = null,
        state: PeerConnectionState
    ) {
        _peers.update { current ->
            val existing = current[endpointId]
            val peer = NearbyPeer(
                endpointId = endpointId,
                peerSenderId = peerSenderId ?: existing?.peerSenderId ?: "unknown",
                authDigits = authDigits ?: existing?.authDigits,
                state = state
            )
            current + (endpointId to peer)
        }
    }
}