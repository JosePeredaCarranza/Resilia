package com.resilia.app.p2p.transport

import android.content.Context
import android.util.Log
import com.google.android.gms.common.api.ApiException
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class GoogleNearbyTransportManager internal constructor(
    private val externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val permissionChecker: () -> Boolean,
    private val elapsedMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    peerIdentity: PeerIdentity? = null,
    delegateFactory: (GoogleNearbyTransportManager) -> NearbyOperationsDelegate
) : NearbyTransportContract {

    internal constructor(
        context: Context,
        externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        peerIdentity: PeerIdentity? = null,
    ) : this(
        externalScope = externalScope,
        permissionChecker = { NearbyPermissionsHelper.hasAllPermissions(context.applicationContext) },
        peerIdentity = peerIdentity,
        delegateFactory = { it.createGoogleDelegate(Nearby.getConnectionsClient(context.applicationContext)) }
    )

    private val strategy = Strategy.P2P_CLUSTER
    private var currentLocalSenderId = "android-unmsm-node"
    private val startupLock = Any()
    private var advertisingActive = false
    private var discoveryActive = false
    private var startupGeneration = 0
    private val connectionLock = Any()
    private val visibleEndpoints = mutableMapOf<String, VisibleEndpoint>()
    private val authentication = NearbyLinkAuthentication(peerIdentity, externalScope, connectionLock,
        HANDSHAKE_TIMEOUT_MS, { endpoint, peer -> updatePeerState(endpoint, peer, state = PeerConnectionState.CONNECTED) },
        ::failAuthentication, ::enqueueFrame)

    private val _peers = MutableStateFlow<kotlin.collections.Map<String, NearbyPeer>>(emptyMap())
    override val peers = _peers.asStateFlow()

    private val _isMeshActive = MutableStateFlow(false)
    override val isMeshActive = _isMeshActive.asStateFlow()

    private val _lastStartupError = MutableStateFlow<String?>(null)
    override val lastStartupError = _lastStartupError.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<IncomingRawFrame>(extraBufferCapacity = 64)
    override val incomingFrames = _incomingFrames.asSharedFlow()
    private val frameInbox = Channel<IncomingRawFrame>(capacity = 128)
    private val recoveryInbox = Channel<NearbyRecovery>(capacity = 128)
    override val recoveryRequests = recoveryInbox.receiveAsFlow()
    private val outgoing = NearbySendWindow()

    private val delegate: NearbyOperationsDelegate = delegateFactory(this)

    init {
        externalScope.launch {
            for (frame in frameInbox) _incomingFrames.emit(frame)
        }
    }

    internal fun onRawPayloadBytesReceived(endpointId: String, rawBytes: ByteArray) {
        FrameCodecValidator.decodeObject(rawBytes).onSuccess { json ->
            val senderId = _peers.value[endpointId]?.peerSenderId
            authentication.receive(IncomingRawFrame(endpointId, senderId, json, rawBytes.size))
        }
    }

    private fun enqueueFrame(frame: IncomingRawFrame) {
        if (frameInbox.trySend(frame).isFailure) {
            Log.w(TAG, "Nearby receive queue full; inventory will reconcile missing frames")
            recoveryInbox.trySend(NearbyRecovery(frame.endpointId))
        }
    }

    private fun failAuthentication(endpoint: String) {
        markConnectionFailed(endpoint)
        delegate.disconnectFromEndpoint(endpoint)
    }

    private fun createGoogleDelegate(client: ConnectionsClient): NearbyOperationsDelegate {
        val payloadCallback = object : PayloadCallback() {
            override fun onPayloadReceived(endpointId: String, payload: Payload) {
                if (payload.type == Payload.Type.BYTES) {
                    payload.asBytes()?.let { onRawPayloadBytesReceived(endpointId, it) }
                }
            }
            override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
                when (update.status) {
                    PayloadTransferUpdate.Status.SUCCESS -> finishPayload(endpointId, update.payloadId, true)
                    PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED ->
                        finishPayload(endpointId, update.payloadId, false)
                }
            }
        }

        val lifecycleCallback = object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
                if (authentication.required &&
                    !authentication.open(endpointId, info.endpointName, currentLocalSenderId, info.rawAuthenticationToken)) {
                    client.rejectConnection(endpointId)
                    markConnectionFailed(endpointId)
                    return
                }
                updatePeerState(endpointId, info.endpointName, info.authenticationDigits, PeerConnectionState.CONNECTING)
                client.acceptConnection(endpointId, payloadCallback).addOnFailureListener { error ->
                    val status = (error as? ApiException)?.statusCode
                    Log.w(TAG, "acceptConnection failed: $status")
                    markConnectionFailed(endpointId)
                }
            }
            override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
                val status = result.status.statusCode
                if (status == ConnectionsStatusCodes.STATUS_OK) {
                    if (!authentication.required) updatePeerState(endpointId, state = PeerConnectionState.CONNECTED)
                    else authentication.exchange(endpointId) { proof, onSent, onFailure ->
                        client.sendPayload(endpointId, Payload.fromBytes(proof))
                            .addOnSuccessListener { onSent() }
                            .addOnFailureListener { onFailure() }
                    }
                } else {
                    Log.w(TAG, "Connection result: $status")
                    markConnectionFailed(endpointId)
                }
            }
            override fun onDisconnected(endpointId: String) {
                updatePeerState(endpointId, state = PeerConnectionState.DISCONNECTED)
            }
        }

        val discoveryCallback = object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                if (info.serviceId != NearbyTransportConfig.SERVICE_ID) return
                rememberDiscoveredEndpoint(endpointId, info.endpointName)
            }
            override fun onEndpointLost(endpointId: String) {
                forgetDiscoveredEndpoint(endpointId)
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
            override fun cancelPayload(payloadId: Long) { client.cancelPayload(payloadId) }
            override fun disconnectFromEndpoint(endpointId: String) = client.disconnectFromEndpoint(endpointId)
            override fun requestConnection(localSenderId: String, endpointId: String, onFailure: () -> Unit) {
                client.requestConnection(localSenderId, endpointId, lifecycleCallback)
                    .addOnFailureListener { error ->
                        val status = (error as? ApiException)?.statusCode
                        if (status != ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT) {
                            Log.w(TAG, "requestConnection failed: $status")
                            onFailure()
                        }
                    }
            }
            override fun sendBytes(
                endpointId: String,
                bytes: ByteArray,
                priority: Boolean,
                messageId: String?,
                onSuccess: (Long) -> Unit,
                onFailure: (Exception) -> Unit
            ) {
                val payload = Payload.fromBytes(bytes)
                if (!outgoing.reserve(payload.id, endpointId, priority, elapsedMillis() + PAYLOAD_TIMEOUT_MS, messageId)) {
                    onFailure(IllegalStateException("Ventana de envío ocupada"))
                    return
                }
                client.sendPayload(endpointId, payload)
                    .addOnSuccessListener { onSuccess(payload.id) }
                    .addOnFailureListener {
                        if ((it as? ApiException)?.statusCode == ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN) {
                            updatePeerState(endpointId, state = PeerConnectionState.DISCONNECTED)
                        } else {
                            finishPayload(endpointId, payload.id, false)
                        }
                        onFailure(it)
                    }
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
        synchronized(connectionLock) {
            visibleEndpoints.clear()
            authentication.clear()
        }
        _peers.value = emptyMap()
        outgoing.clear()
        while (frameInbox.tryReceive().isSuccess) Unit
        while (recoveryInbox.tryReceive().isSuccess) Unit
    }

    override suspend fun sendFrame(endpointId: String, rawJsonUtf8: String): TransportSendResult {
        val encoded = FrameCodecValidator.encodeFrameToBytes(rawJsonUtf8)
        if (encoded.isFailure) {
            return TransportSendResult.RejectedByContract(encoded.exceptionOrNull()?.message ?: "INVALID_FORMAT")
        }
        return sendEncodedFrame(endpointId, encoded.getOrThrow())
    }

    override suspend fun sendEncodedFrame(endpointId: String, payload: ByteArray): TransportSendResult {
        val json = FrameCodecValidator.decodeObject(payload).getOrElse {
            return TransportSendResult.RejectedByContract(it.message ?: "INVALID_FORMAT")
        }
        val messageId = (json.transferMessage()?.get("id") as? JsonPrimitive)?.contentOrNull
        return sendBytes(endpointId, payload, json.isPriorityFrame(), messageId)
    }

    private suspend fun sendBytes(endpointId: String, payload: ByteArray, priority: Boolean, messageId: String?): TransportSendResult {
        if (_peers.value[endpointId]?.state != PeerConnectionState.CONNECTED) {
            return TransportSendResult.ChannelError(endpointId, "No conectado")
        }
        return withTimeoutOrNull(NearbyTransportConfig.CONNECTION_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                delegate.sendBytes(
                    endpointId = endpointId,
                    bytes = payload,
                    priority = priority,
                    messageId = messageId,
                    onSuccess = { id ->
                        if (continuation.isActive) continuation.resume(TransportSendResult.SentToChannel(endpointId, id))
                    },
                    onFailure = { err ->
                        if (continuation.isActive) {
                            continuation.resume(TransportSendResult.ChannelError(endpointId, err.message ?: "Error"))
                        }
                    },
                )
            }
        } ?: TransportSendResult.ChannelError(endpointId, "El canal no confirmó el envío a tiempo")
    }

    override suspend fun broadcastFrameToConnectedPeers(rawJsonUtf8: String): List<TransportSendResult> =
        _peers.value.values.filter { it.state == PeerConnectionState.CONNECTED }.map { sendFrame(it.endpointId, rawJsonUtf8) }

    override fun disconnectPeer(endpointId: String) {
        delegate.disconnectFromEndpoint(endpointId)
        updatePeerState(endpointId, state = PeerConnectionState.DISCONNECTED)
    }

    internal fun rememberDiscoveredEndpoint(endpointId: String, senderId: String) {
        if (senderId == currentLocalSenderId) return
        synchronized(connectionLock) {
            visibleEndpoints.getOrPut(endpointId) {
                // Si ambos se descubren, un lado intenta primero. El otro sigue pudiendo conectar.
                val offset = when {
                    _peers.value[endpointId]?.state == PeerConnectionState.CONNECTING -> HANDSHAKE_TIMEOUT_MS
                    currentLocalSenderId < senderId -> 0
                    else -> CONNECTION_RETRY_BASE_MS
                }
                VisibleEndpoint(senderId, elapsedMillis() + offset)
            }
        }
        retryConnections()
    }

    override fun retryConnections() {
        for ((id, peer) in outgoing.expired(elapsedMillis())) {
            outgoing.finish(id, peer, false)?.let {
                delegate.cancelPayload(id)
                recoveryInbox.trySend(it)
            }
        }
        if (!_isMeshActive.value) return
        synchronized(connectionLock) {
            val now = elapsedMillis()
            for ((endpointId, endpoint) in visibleEndpoints) {
                if (now < endpoint.deadline) continue
                when (_peers.value[endpointId]?.state) {
                    PeerConnectionState.CONNECTED -> Unit
                    PeerConnectionState.CONNECTING -> {
                        markConnectionFailed(endpointId)
                        delegate.disconnectFromEndpoint(endpointId)
                    }
                    else -> if (beginConnection(endpointId, endpoint.senderId)) {
                        endpoint.deadline = now + HANDSHAKE_TIMEOUT_MS
                        delegate.requestConnection(currentLocalSenderId, endpointId) {
                            markConnectionFailed(endpointId, outgoingRequestOnly = true)
                        }
                    }
                }
            }
        }
    }

    internal fun beginConnection(endpointId: String, peerSenderId: String): Boolean {
        val previous = _peers.getAndUpdate { peers ->
            if (peers[endpointId]?.state.hasLiveConnection()) peers
            else peers + (endpointId to NearbyPeer(endpointId, peerSenderId, state = PeerConnectionState.CONNECTING))
        }
        return !previous[endpointId]?.state.hasLiveConnection()
    }

    internal fun forgetDiscoveredEndpoint(endpointId: String) {
        synchronized(connectionLock) { visibleEndpoints.remove(endpointId) }
        _peers.update { peers ->
            if (peers[endpointId]?.state == PeerConnectionState.CONNECTED) peers else peers - endpointId
        }
    }

    internal fun markConnectionFailed(endpointId: String, outgoingRequestOnly: Boolean = false) {
        synchronized(connectionLock) {
            val previous = _peers.getAndUpdate { peers ->
                val peer = peers[endpointId]
                if (peer == null || peer.state != PeerConnectionState.CONNECTING ||
                    (outgoingRequestOnly && peer.authDigits != null)) peers
                else peers + (endpointId to peer.copy(state = PeerConnectionState.FAILED))
            }
            val peer = previous[endpointId]
            if (peer?.state == PeerConnectionState.CONNECTING && (!outgoingRequestOnly || peer.authDigits == null)) {
                authentication.remove(endpointId)
                visibleEndpoints[endpointId]?.let { endpoint ->
                    endpoint.deadline = elapsedMillis() + (CONNECTION_RETRY_BASE_MS shl endpoint.failures)
                    endpoint.failures = (endpoint.failures + 1).coerceAtMost(3)
                }
            }
        }
    }

    private fun PeerConnectionState?.hasLiveConnection(): Boolean =
        this == PeerConnectionState.CONNECTING || this == PeerConnectionState.CONNECTED

    internal fun updatePeerState(
        endpointId: String,
        peerSenderId: String? = null,
        authDigits: String? = null,
        state: PeerConnectionState
    ) {
        if (state == PeerConnectionState.DISCONNECTED || state == PeerConnectionState.FAILED) outgoing.clear(endpointId)
        synchronized(connectionLock) {
            if (state == PeerConnectionState.DISCONNECTED || state == PeerConnectionState.FAILED) authentication.remove(endpointId)
            visibleEndpoints[endpointId]?.let {
                if (state == PeerConnectionState.CONNECTED) {
                    it.deadline = elapsedMillis() + CONNECTION_RETRY_BASE_MS
                    it.failures = 0
                } else if (state == PeerConnectionState.CONNECTING && authDigits != null) {
                    it.deadline = elapsedMillis() + HANDSHAKE_TIMEOUT_MS
                }
            }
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

    private data class VisibleEndpoint(val senderId: String, var deadline: Long, var failures: Int = 0)

    private fun finishPayload(endpointId: String, payloadId: Long, success: Boolean) {
        outgoing.finish(payloadId, endpointId, success)?.let { recoveryInbox.trySend(it) }
    }

    private companion object {
        const val TAG = "ResiliaNearby"
        const val HANDSHAKE_TIMEOUT_MS = 15_000L
        const val CONNECTION_RETRY_BASE_MS = 1_000L
        const val PAYLOAD_TIMEOUT_MS = 15_000L
    }
}
