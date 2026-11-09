package com.resilia.app.p2p.transport

import android.content.Context
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class GoogleNearbyTransportManager(
    context: Context,
    private val externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : NearbyTransportContract {

    private val connectionsClient = Nearby.getConnectionsClient(context.applicationContext)
    private val strategy = Strategy.P2P_CLUSTER
    private var currentLocalSenderId = "android-unmsm-node"

    private val _peers = MutableStateFlow<Map<String, NearbyPeer>>(emptyMap())
    override val peers = _peers.asStateFlow()

    private val _isMeshActive = MutableStateFlow(false)
    override val isMeshActive = _isMeshActive.asStateFlow()

    private val _incomingFrames = MutableSharedFlow<IncomingRawFrame>(extraBufferCapacity = 64)
    override val incomingFrames = _incomingFrames.asSharedFlow()

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val rawBytes = payload.asBytes() ?: return

            FrameCodecValidator.decodeBytesToFrame(rawBytes).onSuccess { jsonUtf8 ->
                val senderId = _peers.value[endpointId]?.peerSenderId
                externalScope.launch {
                    _incomingFrames.emit(IncomingRawFrame(endpointId, senderId, jsonUtf8, rawBytes.size))
                }
            }
        }
        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            updatePeerState(endpointId, connectionInfo.endpointName, connectionInfo.authenticationDigits, PeerConnectionState.CONNECTING)
            connectionsClient.acceptConnection(endpointId, payloadCallback)
        }
        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            val state = if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) PeerConnectionState.CONNECTED else PeerConnectionState.FAILED
            updatePeerState(endpointId, state = state)
        }
        override fun onDisconnected(endpointId: String) {
            updatePeerState(endpointId, state = PeerConnectionState.DISCONNECTED)
        }
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != NearbyTransportConfig.SERVICE_ID) return
            updatePeerState(endpointId, info.endpointName, state = PeerConnectionState.DISCOVERED)

            if (_peers.value[endpointId]?.state == PeerConnectionState.DISCOVERED) {
                connectionsClient.requestConnection(currentLocalSenderId, endpointId, connectionLifecycleCallback)
                    .addOnFailureListener { updatePeerState(endpointId, state = PeerConnectionState.FAILED) }
            }
        }
        override fun onEndpointLost(endpointId: String) {
            _peers.update { it - endpointId }
        }
    }

    override fun startMeshTransport(localSenderId: String) {
        currentLocalSenderId = localSenderId
        connectionsClient.startAdvertising(currentLocalSenderId, NearbyTransportConfig.SERVICE_ID, connectionLifecycleCallback, AdvertisingOptions.Builder().setStrategy(strategy).build())
        connectionsClient.startDiscovery(NearbyTransportConfig.SERVICE_ID, endpointDiscoveryCallback, DiscoveryOptions.Builder().setStrategy(strategy).build())
        _isMeshActive.value = true
    }

    override fun stopMeshTransport() {
        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()
        _peers.value = emptyMap()
        _isMeshActive.value = false
    }

    override suspend fun sendFrame(endpointId: String, rawJsonUtf8: String): TransportSendResult {
        if (_peers.value[endpointId]?.state != PeerConnectionState.CONNECTED) return TransportSendResult.ChannelError(endpointId, "No conectado")

        val encoded = FrameCodecValidator.encodeFrameToBytes(rawJsonUtf8)
        if (encoded.isFailure) return TransportSendResult.RejectedByContract(encoded.exceptionOrNull()?.message ?: "INVALID_FORMAT")

        val payload = Payload.fromBytes(encoded.getOrThrow())
        return suspendCoroutine { continuation ->
            connectionsClient.sendPayload(endpointId, payload)
                .addOnSuccessListener { continuation.resume(TransportSendResult.SentToChannel(endpointId, payload.id)) }
                .addOnFailureListener { continuation.resume(TransportSendResult.ChannelError(endpointId, it.message ?: "Error")) }
        }
    }

    override suspend fun broadcastFrameToConnectedPeers(rawJsonUtf8: String): List<TransportSendResult> {
        return _peers.value.values.filter { it.state == PeerConnectionState.CONNECTED }
            .map { sendFrame(it.endpointId, rawJsonUtf8) }
    }

    override fun disconnectPeer(endpointId: String) {
        connectionsClient.disconnectFromEndpoint(endpointId)
        updatePeerState(endpointId, state = PeerConnectionState.DISCONNECTED)
    }

    private fun updatePeerState(endpointId: String, peerSenderId: String? = null, authDigits: String? = null, state: PeerConnectionState) {
        _peers.update { current ->
            val existing = current[endpointId]
            current + (endpointId to NearbyPeer(endpointId, peerSenderId ?: existing?.peerSenderId ?: "unknown", authDigits ?: existing?.authDigits, state))
        }
    }
}