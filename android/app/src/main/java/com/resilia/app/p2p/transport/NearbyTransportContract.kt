package com.resilia.app.p2p.transport

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface NearbyTransportContract {
    val peers: StateFlow<kotlin.collections.Map<String, NearbyPeer>>
    val isMeshActive: StateFlow<Boolean>
    val incomingFrames: SharedFlow<IncomingRawFrame>
    val lastStartupError: StateFlow<String?>
        get() = MutableStateFlow(null)

    fun startMeshTransport(localSenderId: String)
    fun stopMeshTransport()
    suspend fun sendFrame(endpointId: String, rawJsonUtf8: String): TransportSendResult
    suspend fun broadcastFrameToConnectedPeers(rawJsonUtf8: String): List<TransportSendResult>
    fun disconnectPeer(endpointId: String)
}

interface NearbyOperationsDelegate {
    fun startAdvertising(
        localSenderId: String,
        serviceId: String,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit
    )
    fun startDiscovery(
        serviceId: String,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit
    )
    fun stopAdvertising()
    fun stopDiscovery()
    fun stopAllEndpoints()
    fun disconnectFromEndpoint(endpointId: String)
    fun sendBytes(
        endpointId: String,
        bytes: ByteArray,
        onSuccess: (Long) -> Unit,
        onFailure: (Exception) -> Unit
    )
}