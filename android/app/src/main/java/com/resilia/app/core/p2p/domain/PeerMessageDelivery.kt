package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.p2p.model.AckStatus
import com.resilia.app.core.p2p.model.AckType
import com.resilia.app.core.p2p.model.P2pFrame
import com.resilia.app.core.p2p.model.PeerSession
import com.resilia.app.core.p2p.model.ReceiveResult
import com.resilia.app.core.p2p.model.TransferFrame
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.protocol.model.ResiliaPacket

internal class PeerMessageDelivery(
    private val messageStore: MessageStore,
    private val messagePrioritizer: MessagePrioritizer,
    private val propagationPolicy: PropagationPolicy,
    private val receiveMessageUseCase: ReceiveMessageUseCase,
    private val send: suspend (PeerSession, P2pFrame) -> Boolean
) {
    suspend fun sendRequested(session: PeerSession, packets: List<ResiliaPacket>) {
        val peerSenderId = checkNotNull(session.remoteSenderId)
        for (packet in messagePrioritizer.sort(packets)) {
            if (packet.message.id !in session.submittedIds && canForward(packet) &&
                !sendPacket(session, packet, peerSenderId)) return
        }
    }

    suspend fun retryPending(session: PeerSession, retrySubmitted: Boolean = false) {
        val peerSenderId = checkNotNull(session.remoteSenderId)
        val pending = messageStore.getPendingForPeer(peerSenderId)

        for (packet in messagePrioritizer.sort(pending)) {
            if (canForward(packet)) {
                if (!retrySubmitted && packet.message.id in session.submittedIds) continue
                if (!sendPacket(session, packet, peerSenderId)) return
            } else {
                clearPending(session, packet.message.id, peerSenderId)
            }
        }
    }

    /**
     * Confirma la recepción cuando el mensaje quedó guardado o ya estaba en el teléfono. Si falla
     * el almacenamiento, deja que el otro teléfono vuelva a intentarlo.
     *
     * @param session Intercambio con el teléfono que envió el mensaje.
     * @param frame Trama con el paquete que se intenta guardar.
     * @return Si se guardó, ya existía, fue rechazado o falló el almacenamiento.
     */
    suspend fun receiveTransfer(session: PeerSession, frame: TransferFrame): ReceiveResult {
        val messageId = frame.packet.message.id
        val result = receiveMessageUseCase.receive(
            packet = frame.packet,
            receivedFrom = checkNotNull(session.remoteSenderId)
        )
        val ack = when (result) {
            ReceiveResult.Accepted -> AckFrame(messageId, AckStatus.ACCEPTED, AckType.ACK_PEER)
            ReceiveResult.AlreadyPresent ->
                AckFrame(messageId, AckStatus.ALREADY_PRESENT, AckType.ACK_PEER)
            is ReceiveResult.Rejected ->
                AckFrame(messageId, AckStatus.REJECTED, AckType.ACK_PEER, result.reason)
            is ReceiveResult.StorageFailure -> null
        }

        if (ack != null) send(session, ack)
        return result
    }

    /**
     * Acepta la respuesta del otro teléfono solo si hay un envío pendiente para ese mensaje y ese
     * par.
     *
     * @param session Intercambio donde se registró el envío pendiente.
     * @param frame Respuesta del otro teléfono sobre ese envío.
     */
    suspend fun handleAck(session: PeerSession, frame: AckFrame) {
        if (frame.scope != AckType.ACK_PEER || frame.messageId !in session.awaitingAckIds) return

        val peerSenderId = checkNotNull(session.remoteSenderId)
        if (!messageStore.hasPendingPeerAck(frame.messageId, peerSenderId)) return

        when (frame.result) {
            AckStatus.ACCEPTED,
            AckStatus.ALREADY_PRESENT -> {
                messageStore.markPeerAcknowledged(frame.messageId, peerSenderId)
                session.remoteAcknowledgedIds.add(frame.messageId)
            }
            AckStatus.REJECTED -> messageStore.clearPendingPeerAck(frame.messageId, peerSenderId)
        }

        session.awaitingAckIds.remove(frame.messageId)
        session.submittedIds.remove(frame.messageId)
    }

    private suspend fun sendPacket(
        session: PeerSession,
        packet: ResiliaPacket,
        peerSenderId: String
    ): Boolean {
        val messageId = packet.message.id
        messageStore.markPendingPeerAck(messageId, peerSenderId)

        // El registro del pendiente puede suspender y cruzar el vencimiento.
        if (!canForward(packet)) {
            clearPending(session, messageId, peerSenderId)
            return true
        }

        session.awaitingAckIds.add(messageId)
        // El receptor agrega el salto al guardar. Un fallo del canal conserva el pendiente.
        return send(session, TransferFrame(packet)).also { if (it) session.submittedIds.add(messageId) }
    }

    private suspend fun clearPending(session: PeerSession, messageId: String, peerSenderId: String) {
        messageStore.clearPendingPeerAck(messageId, peerSenderId)
        session.awaitingAckIds.remove(messageId)
        session.submittedIds.remove(messageId)
    }

    private fun canForward(packet: ResiliaPacket): Boolean =
        propagationPolicy.evaluate(packet) == PropagationDecision.ALLOWED
}
