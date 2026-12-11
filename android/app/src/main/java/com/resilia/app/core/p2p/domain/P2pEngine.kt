package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.p2p.model.DiffFrame
import com.resilia.app.core.p2p.model.HelloFrame
import com.resilia.app.core.p2p.model.InventoryFrame
import com.resilia.app.core.p2p.model.P2pEnvelope
import com.resilia.app.core.p2p.model.P2pFrame
import com.resilia.app.core.p2p.model.PeerSession
import com.resilia.app.core.p2p.model.ReceiveResult
import com.resilia.app.core.p2p.model.TransferFrame
import com.resilia.app.core.p2p.model.UpdateFrame
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.P2pTransport
import com.resilia.app.core.protocol.model.ResiliaMessageType
import java.util.concurrent.ConcurrentHashMap
import java.util.UUID
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

class P2pEngine(
    private val localSenderId: String,
    messageStore: MessageStore,
    private val transport: P2pTransport,
    inventoryPlanner: InventoryPlanner,
    messagePrioritizer: MessagePrioritizer,
    propagationPolicy: PropagationPolicy,
    receiveMessageUseCase: ReceiveMessageUseCase,
    private val frameCodec: P2pFrameCodec = P2pFrameCodec(),
    private val announceReceiptsOnReceive: Boolean = true,
    private val sessionIdFactory: () -> String = { UUID.randomUUID().toString() }
) {
    private val sessions = ConcurrentHashMap<String, PeerSession>()
    private val earlyHellos = mutableMapOf<String, P2pEnvelope>()
    private val events = PeerEventLanes()
    private val inventory = PeerInventoryExchange(
        messageStore, inventoryPlanner, propagationPolicy, ::send
    )
    private val delivery = PeerMessageDelivery(
        messageStore, messagePrioritizer, propagationPolicy, receiveMessageUseCase, ::send
    )

    init {
        require(localSenderId.isNotBlank() && localSenderId.length <= 128)
    }

    /**
     * Prepara el intercambio con un teléfono cercano y envía el saludo del protocolo. Si su saludo
     * llegó antes de que se abriera la conexión, lo procesa aquí.
     *
     * @param peerId Identificador del enlace que entrega Nearby.
     */
    suspend fun onConnected(peerId: String) {
        val receivedReceipt = events.run(peerId) {
            if (sessions.containsKey(peerId)) return@run false

            val session = PeerSession(peerId, sessionIdFactory())
            sessions[peerId] = session
            session.localHelloSent = sendHello(session)

            val earlyHello = synchronized(earlyHellos) { earlyHellos.remove(peerId) }
            earlyHello?.let { handleFrame(peerId, it) } == true
        }
        if (receivedReceipt && announceReceiptsOnReceive) announceReceiptsToPeers()
    }

    suspend fun onBytes(peerId: String, bytes: ByteArray) {
        val envelope = frameCodec.decodeOrNull(bytes) ?: return
        onFrame(peerId, envelope)
    }

    internal suspend fun onJson(peerId: String, json: JsonObject) {
        val envelope = frameCodec.decodeObjectOrNull(json) ?: return
        onFrame(peerId, envelope)
    }

    suspend fun onFrame(peerId: String, envelope: P2pEnvelope) {
        val receivedReceipt = events.run(peerId) { handleFrame(peerId, envelope) }
        if (receivedReceipt && announceReceiptsOnReceive) announceReceiptsToPeers()
    }

    suspend fun onDisconnected(peerId: String) {
        events.run(peerId) {
            removeSession(peerId)
        }
    }

    suspend fun retryPending(peerId: String) {
        events.run(peerId) {
            val session = sessions[peerId]?.takeIf { it.helloCompleted } ?: return@run
            delivery.retryPending(session, retrySubmitted = true)
        }
    }

    suspend fun announceReceipts(peerId: String) {
        events.run(peerId) {
            val session = sessions[peerId]?.takeIf { it.exchangeReady } ?: return@run
            inventory.sendUpdate(session)
        }
    }

    internal suspend fun announceInventory(peerId: String) {
        events.run(peerId) {
            val session = sessions[peerId]?.takeIf { it.helloCompleted } ?: return@run
            inventory.sendInventory(session)
        }
    }

    /**
     * Retoma el intercambio tras un fallo del canal. Libera los envíos fallidos para que puedan
     * volver a intentarse.
     *
     * @param peerId Identificador del enlace que se quiere recuperar.
     * @param failedIds Identificadores de los mensajes que el canal no pudo enviar.
     */
    internal suspend fun recoverPeer(peerId: String, failedIds: Set<String>) {
        events.run(peerId) {
            val session = sessions[peerId] ?: return@run
            session.submittedIds.removeAll(failedIds)
            if (!session.localHelloSent) session.localHelloSent = sendHello(session)
            if (!session.helloCompleted) return@run
            delivery.retryPending(session)
            if (session.inventoryInProgress) inventory.sendInventory(session)
        }
    }

    /** Reintenta el saludo y los envíos pendientes de un par conectado. */
    suspend fun refreshPeer(peerId: String) {
        events.run(peerId) {
            val session = sessions[peerId] ?: return@run
            session.localHelloSent = sendHello(session)
            if (!session.helloCompleted) {
                return@run
            }
            inventory.sendInventory(session, heartbeat = true)
            delivery.retryPending(session, retrySubmitted = true)
        }
    }

    private suspend fun handleFrame(peerId: String, envelope: P2pEnvelope): Boolean {
        if (envelope.protocolVersion != SUPPORTED_PROTOCOL_VERSION) return false

        val frame = envelope.frame
        val session = sessions[peerId]
        if (session == null) {
            if (frame is HelloFrame) {
                synchronized(earlyHellos) {
                    if (peerId in earlyHellos || earlyHellos.size < MAX_EARLY_HELLOS) earlyHellos[peerId] = envelope
                }
            }
            return false
        }

        if (frame !is HelloFrame) {
            if (!session.helloCompleted) {
                if (session.beforeHello.size < MAX_PRE_HELLO_FRAMES) {
                    session.beforeHello.add(envelope)
                }
                return false
            }
            if (!session.matches(envelope.sessionId, envelope.senderId)) return false
        }

        when (frame) {
            is HelloFrame -> return handleHello(session, envelope, frame)
            is InventoryFrame -> handleInventory(session, frame)
            is DiffFrame -> delivery.sendRequested(session, inventory.requestedPackets(session, frame))
            is TransferFrame -> return delivery.receiveTransfer(session, frame) == ReceiveResult.Accepted &&
                frame.packet.message.type == ResiliaMessageType.DELIVERY_RECEIPT
            is AckFrame -> delivery.handleAck(session, frame)
            is UpdateFrame -> inventory.handleUpdate(session, frame)
        }
        return false
    }

    private suspend fun handleHello(
        session: PeerSession,
        envelope: P2pEnvelope,
        frame: HelloFrame
    ): Boolean {
        if (SUPPORTED_PROTOCOL_VERSION !in frame.supportedVersions) return false

        val wasReady = session.matches(envelope.sessionId, envelope.senderId)
        if (!session.acceptHello(envelope.sessionId, envelope.senderId) &&
            !session.recoverRemoteSession(envelope.sessionId, envelope.senderId)) return false

        if (!session.localHelloSent) {
            session.localHelloSent = sendHello(session)
        }

        if (wasReady) return false

        inventory.sendInventory(session)
        var receivedReceipt = false
        while (session.beforeHello.isNotEmpty()) {
            if (handleFrame(session.peerId, session.beforeHello.removeFirst())) receivedReceipt = true
        }
        return receivedReceipt
    }

    private suspend fun handleInventory(session: PeerSession, frame: InventoryFrame) {
        when (inventory.receivePage(session, frame)) {
            PeerInventoryExchange.Progress.WAITING -> Unit
            PeerInventoryExchange.Progress.INVALID -> session.inventoryCompleted = false
            PeerInventoryExchange.Progress.COMPLETE -> {
                delivery.retryPending(session)
                inventory.sendUpdate(session)
            }
        }
    }

    private suspend fun announceReceiptsToPeers() = coroutineScope {
        sessions.keys.toList().forEach { peerId -> launch { announceReceipts(peerId) } }
    }

    private fun removeSession(peerId: String) {
        sessions.remove(peerId)
        synchronized(earlyHellos) { earlyHellos.remove(peerId) }
    }

    private suspend fun sendHello(session: PeerSession): Boolean =
        send(session, HelloFrame(listOf(SUPPORTED_PROTOCOL_VERSION)))

    private suspend fun send(session: PeerSession, frame: P2pFrame): Boolean {
        val envelope = P2pEnvelope(
            protocolVersion = SUPPORTED_PROTOCOL_VERSION,
            sessionId = session.localSessionId,
            senderId = localSenderId,
            frame = frame
        )
        return transport.send(session.peerId, frameCodec.encode(envelope))
    }

    private val PeerSession.exchangeReady: Boolean
        get() = helloCompleted && inventoryCompleted

    private companion object {
        const val SUPPORTED_PROTOCOL_VERSION = 1
        const val MAX_EARLY_HELLOS = 64
        const val MAX_PRE_HELLO_FRAMES = 128
    }
}
