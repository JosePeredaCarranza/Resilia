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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class P2pEngine(
    private val localSenderId: String,
    messageStore: MessageStore,
    private val transport: P2pTransport,
    inventoryPlanner: InventoryPlanner,
    messagePrioritizer: MessagePrioritizer,
    propagationPolicy: PropagationPolicy,
    receiveMessageUseCase: ReceiveMessageUseCase,
    private val frameCodec: P2pFrameCodec = P2pFrameCodec(),
    private val sessionIdFactory: () -> String = { UUID.randomUUID().toString() }
) {
    private val sessions = mutableMapOf<String, PeerSession>()
    private val earlyHellos = mutableMapOf<String, P2pEnvelope>()
    private val events = Mutex()
    private val inventory = PeerInventoryExchange(
        messageStore, inventoryPlanner, propagationPolicy, ::send
    )
    private val delivery = PeerMessageDelivery(
        messageStore, messagePrioritizer, propagationPolicy, receiveMessageUseCase, ::send
    )

    init {
        require(localSenderId.isNotBlank() && localSenderId.length <= 128)
    }

    suspend fun onConnected(peerId: String) {
        events.withLock {
            if (peerId in sessions) return

            val session = PeerSession(peerId, sessionIdFactory())
            sessions[peerId] = session
            session.localHelloSent = sendHello(session)

            earlyHellos.remove(peerId)?.let { handleFrame(peerId, it) }
        }
    }

    suspend fun onBytes(peerId: String, bytes: ByteArray) {
        events.withLock {
            val envelope = frameCodec.decodeOrNull(bytes) ?: return
            handleFrame(peerId, envelope)
        }
    }

    suspend fun onFrame(peerId: String, envelope: P2pEnvelope) {
        events.withLock {
            handleFrame(peerId, envelope)
        }
    }

    suspend fun onDisconnected(peerId: String) {
        events.withLock {
            removeSession(peerId)
        }
    }

    suspend fun retryPending(peerId: String) {
        events.withLock {
            val session = sessions[peerId]?.takeIf { it.helloCompleted } ?: return
            delivery.retryPending(session)
        }
    }

    suspend fun announceReceipts(peerId: String) {
        events.withLock {
            val session = sessions[peerId]?.takeIf { it.exchangeReady } ?: return
            inventory.sendUpdate(session)
        }
    }

    /** Incluye mensajes creados después del primer intercambio sin recrear conexiones. */
    suspend fun refreshPeer(peerId: String) {
        events.withLock {
            val session = sessions[peerId] ?: return
            session.localHelloSent = sendHello(session)
            if (!session.helloCompleted) {
                return
            }
            delivery.retryPending(session)
            inventory.sendInventory(session)
        }
    }

    private suspend fun handleFrame(peerId: String, envelope: P2pEnvelope) {
        if (envelope.protocolVersion != SUPPORTED_PROTOCOL_VERSION) return

        val frame = envelope.frame
        val session = sessions[peerId]
        if (session == null) {
            if (frame is HelloFrame &&
                (peerId in earlyHellos || earlyHellos.size < MAX_EARLY_HELLOS)
            ) {
                earlyHellos[peerId] = envelope
            }
            return
        }

        if (frame !is HelloFrame) {
            if (!session.helloCompleted) {
                if (session.beforeHello.size < MAX_PRE_HELLO_FRAMES) {
                    session.beforeHello.add(envelope)
                }
                return
            }
            if (!session.matches(envelope.sessionId, envelope.senderId)) return
        }

        when (frame) {
            is HelloFrame -> handleHello(session, envelope, frame)
            is InventoryFrame -> handleInventory(session, frame)
            is DiffFrame -> delivery.sendRequested(session, inventory.requestedPackets(session, frame))
            is TransferFrame -> handleTransfer(session, frame)
            is AckFrame -> delivery.handleAck(session, frame)
            is UpdateFrame -> inventory.handleUpdate(session, frame)
        }
    }

    private suspend fun handleHello(
        session: PeerSession,
        envelope: P2pEnvelope,
        frame: HelloFrame
    ) {
        if (SUPPORTED_PROTOCOL_VERSION !in frame.supportedVersions) return

        val wasReady = session.helloCompleted
        if (!session.acceptHello(envelope.sessionId, envelope.senderId)) return

        if (!session.localHelloSent) {
            session.localHelloSent = sendHello(session)
        }

        if (wasReady) return

        inventory.sendInventory(session)
        while (session.beforeHello.isNotEmpty()) {
            handleFrame(session.peerId, session.beforeHello.removeFirst())
        }
    }

    private suspend fun handleInventory(session: PeerSession, frame: InventoryFrame) {
        when (inventory.receivePage(session, frame)) {
            PeerInventoryExchange.Progress.WAITING -> Unit
            PeerInventoryExchange.Progress.INVALID -> removeSession(session.peerId)
            PeerInventoryExchange.Progress.COMPLETE -> {
                delivery.retryPending(session)
                inventory.sendUpdate(session)
            }
        }
    }

    private suspend fun handleTransfer(session: PeerSession, frame: TransferFrame) {
        val result = delivery.receiveTransfer(session, frame)
        if (result == ReceiveResult.Accepted &&
            frame.packet.message.type == ResiliaMessageType.DELIVERY_RECEIPT
        ) {
            for (readySession in sessions.values.filter { it.exchangeReady }) {
                inventory.sendUpdate(readySession)
            }
        }
    }

    private fun removeSession(peerId: String) {
        sessions.remove(peerId)
        earlyHellos.remove(peerId)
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
