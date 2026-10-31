package com.resilia.app.p2p.transport

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface NearbyTransportContract {
    val peers: StateFlow<Map<String, NearbyPeer>>    
    val isMeshActive: StateFlow<Boolean>
    val incomingFrames: SharedFlow<IncomingRawFrame>

    fun startMeshTransport(localSenderId: String)
    fun stopMeshTransport()
    suspend fun sendFrame(endpointId: String, rawJsonUtf8: String): TransportSendResult
    suspend fun broadcastFrameToConnectedPeers(rawJsonUtf8: String): List<TransportSendResult>
    fun disconnectPeer(endpointId: String)
}
