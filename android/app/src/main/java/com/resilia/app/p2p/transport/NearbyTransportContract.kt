package com.resilia.app.p2p.transport

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface NearbyTransportContract {
    val peers: StateFlow<kotlin.collections.Map<String, NearbyPeer>>
    val isMeshActive: StateFlow<Boolean>
    val incomingFrames: SharedFlow<IncomingRawFrame>
    val recoveryRequests: Flow<NearbyRecovery>
        get() = emptyFlow()
    val lastStartupError: StateFlow<String?>
        get() = MutableStateFlow(null)

    fun startMeshTransport(localSenderId: String)
    fun stopMeshTransport()
    fun retryConnections()
    suspend fun sendFrame(endpointId: String, rawJsonUtf8: String): TransportSendResult
    suspend fun sendEncodedFrame(endpointId: String, payload: ByteArray): TransportSendResult {
        val frame = FrameCodecValidator.decodeBytesToFrame(payload).getOrElse {
            return TransportSendResult.RejectedByContract(it.message ?: "INVALID_FORMAT")
        }
        return sendFrame(endpointId, frame)
    }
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
    fun requestConnection(localSenderId: String, endpointId: String, onFailure: () -> Unit)
    fun cancelPayload(payloadId: Long) = Unit
    fun sendBytes(
        endpointId: String,
        bytes: ByteArray,
        priority: Boolean,
        messageId: String?,
        onSuccess: (Long) -> Unit,
        onFailure: (Exception) -> Unit
    )
}
