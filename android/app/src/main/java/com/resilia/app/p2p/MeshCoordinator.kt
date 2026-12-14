package com.resilia.app.p2p

import com.resilia.app.core.p2p.domain.P2pEngine
import com.resilia.app.p2p.transport.NearbyTransportContract
import com.resilia.app.p2p.transport.PeerConnectionState
import com.resilia.app.p2p.transport.isPriorityFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.JsonObject

/** Un único ciclo de motor por servicio; conserva Room y separa cada evento del SDK. */
class MeshCoordinator(
    private val nearby: NearbyTransportContract,
    private val engineFactory: (String) -> P2pEngine,
    private val parentScope: CoroutineScope,
    private val storedMessageChanges: Flow<*>,
) {
    private var running: CoroutineScope? = null
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError = _lastError.asStateFlow()

    /**
     * Inicia un solo motor para la malla. Organiza los eventos de cada teléfono por separado para
     * que un enlace lento no detenga los demás.
     *
     * @param senderId Identificador con el que este teléfono se presenta a otros dispositivos.
     * @param awaitTrust Operación que espera a que las claves de verificación estén listas.
     */
    fun start(senderId: String, awaitTrust: suspend () -> Unit = {}) {
        if (running != null) return
        val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
        running = scope
        val engine = engineFactory(senderId)
        val mailboxes = mutableMapOf<String, PeerMailbox>()
        val exchanges = mutableMapOf<String, PeerExchange>()
        val disconnecting = mutableMapOf<String, Job>()
        fun recover(peer: String, failedId: String? = null) {
            synchronized(exchanges) {
                val exchange = exchanges[peer] ?: return
                exchange.recovery.request(failedId)
                exchange.updates.trySend(Unit)
            }
        }
        scope.launch {
            nearby.peers.collect { peers ->
                val current = peers.values.filter { it.state == PeerConnectionState.CONNECTED }.map { it.endpointId }.toSet()
                synchronized(mailboxes) {
                    val obsolete = mailboxes.keys.filter { id ->
                        peers[id]?.state !in setOf(PeerConnectionState.CONNECTED, PeerConnectionState.CONNECTING)
                    }
                    obsolete.forEach { mailboxes.remove(it)?.cancel() }
                }
                synchronized(exchanges) {
                    disconnecting.entries.removeAll { it.value.isCompleted }
                    (exchanges.keys - current).forEach { peer ->
                        val exchange = exchanges.remove(peer) ?: return@forEach
                        exchange.updates.cancel()
                        disconnecting[peer] = scope.launch {
                            exchange.job.cancelAndJoin()
                            safely { engine.onDisconnected(peer) }
                        }
                    }
                    (current - exchanges.keys).forEach { peer ->
                        val previous = disconnecting[peer]
                        val updates = Channel<Unit>(Channel.CONFLATED)
                        val refresh = AtomicBoolean(false)
                        val recovery = PeerRecovery()
                        val job = scope.launch {
                            previous?.join()
                            awaitTrust()
                            safely { engine.onConnected(peer) }
                            for (update in updates) safely {
                                val failures = recovery.take()
                                when {
                                    refresh.getAndSet(false) -> engine.refreshPeer(peer)
                                    failures != null -> {
                                        delay(200)
                                        engine.recoverPeer(peer, failures + recovery.take().orEmpty())
                                    }
                                    else -> engine.announceInventory(peer)
                                }
                            }
                        }
                        exchanges[peer] = PeerExchange(updates, refresh, recovery, job)
                    }
                }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            nearby.incomingFrames.collect { frame ->
                synchronized(mailboxes) {
                    val peerId = frame.endpointId
                    val state = nearby.peers.value[peerId]?.state
                    if (state != PeerConnectionState.CONNECTED && state != PeerConnectionState.CONNECTING) return@collect
                    val mailbox = mailboxes.getOrPut(peerId) {
                        PeerMailbox().also { mailbox ->
                            scope.launch {
                                awaitTrust()
                                while (true) {
                                    val json = mailbox.receive() ?: break
                                    synchronized(exchanges) { disconnecting[peerId] }?.join()
                                    safely { engine.onJson(peerId, json) }
                                }
                            }
                        }
                    }
                    if (!mailbox.offer(frame.json)) {
                        _lastError.value = "El intercambio P2P debe recuperar mensajes pendientes"
                        recover(peerId)
                    }
                }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            nearby.recoveryRequests.collect { event ->
                recover(event.endpointId, event.failedMessageId)
            }
        }
        scope.launch {
            storedMessageChanges.conflate().collect {
                synchronized(exchanges) { exchanges.values.forEach { it.updates.trySend(Unit) } }
            }
        }
        scope.launch {
            while (true) {
                delay(10_000)
                synchronized(exchanges) {
                    exchanges.values.forEach {
                        it.refresh.set(true)
                        it.updates.trySend(Unit)
                    }
                }
                if (!nearby.isMeshActive.value) startNearby(senderId)
            }
        }
        scope.launch {
            while (true) {
                delay(1_000)
                nearby.retryConnections()
            }
        }
        startNearby(senderId)
    }

    fun stop() {
        running?.cancel()
        running = null
        nearby.stopMeshTransport()
    }

    private class PeerExchange(val updates: Channel<Unit>, val refresh: AtomicBoolean,
        val recovery: PeerRecovery, val job: Job)

    private class PeerRecovery {
        private var pending = false
        private val failedIds = mutableSetOf<String>()

        @Synchronized fun request(id: String?) {
            pending = true
            if (id != null) failedIds.add(id)
        }

        @Synchronized fun take(): Set<String>? {
            if (!pending) return null
            pending = false
            return failedIds.toSet().also { failedIds.clear() }
        }
    }

    private class PeerMailbox {
        private val priority = Channel<JsonObject>(32)
        private val normal = Channel<JsonObject>(64)
        fun offer(frame: JsonObject) = (if (frame.isPriorityFrame()) priority else normal).trySend(frame).isSuccess
        suspend fun receive(): JsonObject? = select {
            priority.onReceiveCatching { it.getOrNull() }
            normal.onReceiveCatching { it.getOrNull() }
        }
        fun cancel() {
            priority.cancel()
            normal.cancel()
        }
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
