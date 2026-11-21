package com.resilia.app.p2p

import com.resilia.app.core.p2p.domain.P2pEngine
import com.resilia.app.p2p.transport.NearbyTransportContract
import com.resilia.app.p2p.transport.FrameCodecValidator
import com.resilia.app.p2p.transport.PeerConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Un único ciclo de motor por servicio; conserva Room y separa cada evento del SDK. */
class MeshCoordinator(
    private val nearby: NearbyTransportContract,
    private val engineFactory: (String) -> P2pEngine,
    private val parentScope: CoroutineScope,
) {
    private var running: CoroutineScope? = null
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError = _lastError.asStateFlow()

    fun start(senderId: String) {
        if (running != null) return
        val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
        running = scope
        val engine = engineFactory(senderId)
        scope.launch {
            var connected = emptySet<String>()
            nearby.peers.collect { peers ->
                val current = peers.values.filter { it.state == PeerConnectionState.CONNECTED }.map { it.endpointId }.toSet()
                (connected - current).forEach { peer -> safely { engine.onDisconnected(peer) } }
                (current - connected).forEach { peer -> safely { engine.onConnected(peer) } }
                connected = current
            }
        }
        scope.launch {
            nearby.incomingFrames.collect { frame ->
                val bytes = FrameCodecValidator.encodeFrameToBytes(frame.rawJsonUtf8).getOrNull() ?: return@collect
                safely { engine.onBytes(frame.endpointId, bytes) }
            }
        }
        scope.launch {
            while (true) {
                delay(10_000)
                nearby.peers.value.values.filter { it.state == PeerConnectionState.CONNECTED }.forEach {
                    safely { engine.refreshPeer(it.endpointId) }
                }
                if (!nearby.isMeshActive.value) startNearby(senderId)
            }
        }
        startNearby(senderId)
    }

    fun stop() {
        running?.cancel()
        running = null
        nearby.stopMeshTransport()
    }

    private suspend fun safely(action: suspend () -> Unit) {
        try { action(); _lastError.value = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { _lastError.value = "No se pudo completar el intercambio P2P" }
    }

    private fun startNearby(senderId: String) {
        runCatching { nearby.startMeshTransport(senderId) }.onFailure {
            _lastError.value = "No se pudo iniciar Nearby; revisa los permisos y la conexión"
        }
    }
}
