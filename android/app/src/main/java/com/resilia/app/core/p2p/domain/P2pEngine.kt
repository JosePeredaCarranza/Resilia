package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.AckFrame
import com.resilia.app.core.p2p.model.AckStatus
import com.resilia.app.core.p2p.model.AckType
import com.resilia.app.core.p2p.model.DiffFrame
import com.resilia.app.core.p2p.model.HelloFrame
import com.resilia.app.core.p2p.model.InventoryFrame
import com.resilia.app.core.p2p.model.P2pFrame
import com.resilia.app.core.p2p.model.ReceiveResult
import com.resilia.app.core.p2p.model.TransferFrame
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.P2pTransport
import com.resilia.app.core.protocol.model.ResiliaPacket

class P2pEngine(
    private val messageStore: MessageStore,
    private val transport: P2pTransport,
    private val inventoryPlanner: InventoryPlanner,
    private val messagePrioritizer: MessagePrioritizer,
    private val propagationPolicy: PropagationPolicy,
    private val receiveMessageUseCase: ReceiveMessageUseCase
) {

    fun onConnected(
        peerId: String
    ) {
        transport.send(
            peerId,
            HelloFrame(
                supportedVersions = listOf(
                    SUPPORTED_PROTOCOL_VERSION
                )
            )
        )
    }

    fun onFrame(
        peerId: String,
        frame: P2pFrame
    ) {
        when (frame) {

            is HelloFrame ->
                handleHello(peerId, frame)

            is InventoryFrame ->
                handleInventory(peerId, frame)

            is DiffFrame ->
                handleDiff(peerId, frame)

            is TransferFrame ->
                handleTransfer(peerId, frame)

            is AckFrame ->
                handleAck(peerId, frame)
        }
    }

    fun onDisconnected(
        peerId: String
    ) {
        // Intencionalmente no eliminamos pendientes.
        // Deben sobrevivir para el siguiente encuentro.
    }

    fun retryPending(
        peerId: String
    ) {
        val pending = messageStore
            .getPendingForPeer(peerId)

        val ordered = messagePrioritizer.sort(
            pending
        )

        ordered.forEach { packet ->

            val decision =
                propagationPolicy.evaluate(packet)

            if (decision == PropagationDecision.ALLOWED) {
                sendPacket(
                    peerId = peerId,
                    packet = packet
                )
            } else {
                messageStore.clearPendingPeerAck(
                    messageId = packet.message.id,
                    peerId = peerId
                )
            }
        }
    }

    private fun handleHello(
        peerId: String,
        frame: HelloFrame
    ) {
        if (
            SUPPORTED_PROTOCOL_VERSION !in
            frame.supportedVersions
        ) {
            return
        }

        retryPending(peerId)

        sendInventory(peerId)
    }

    private fun sendInventory(
        peerId: String
    ) {
        val inventory = forwardableInventory()

        if (inventory.isEmpty()) {
            transport.send(
                peerId,
                InventoryFrame(
                    items = emptyList(),
                    hasMore = false,
                    cursor = null
                )
            )

            return
        }

        val pages = inventory.chunked(
            INVENTORY_PAGE_SIZE
        )

        pages.forEachIndexed { index, page ->

            val hasMore =
                index < pages.lastIndex

            val nextCursor =
                if (hasMore) {
                    ((index + 1) * INVENTORY_PAGE_SIZE)
                        .toString()
                } else {
                    null
                }

            transport.send(
                peerId,
                InventoryFrame(
                    items = page,
                    hasMore = hasMore,
                    cursor = nextCursor
                )
            )
        }
    }

    private fun forwardableInventory() =
        messageStore
            .getInventory()
            .filter { item ->

                val packet = messageStore
                    .getPackets(
                        listOf(item.id)
                    )
                    .firstOrNull()

                packet != null &&
                        propagationPolicy.evaluate(packet) ==
                        PropagationDecision.ALLOWED
            }

    private fun handleInventory(
        peerId: String,
        frame: InventoryFrame
    ) {
        val comparison =
            inventoryPlanner.compare(
                localInventory =
                    messageStore.getInventory(),
                remoteInventory =
                    frame.items
            )

        val requestedIds = (
                comparison.missingMessageIds +
                        comparison.conflictingMessageIds
                ).distinct()

        if (requestedIds.isEmpty()) {
            return
        }

        transport.send(
            peerId,
            DiffFrame(
                requestedIds = requestedIds
            )
        )
    }

    private fun handleDiff(
        peerId: String,
        frame: DiffFrame
    ) {
        val packets = messageStore.getPackets(
            frame.requestedIds
        )

        val allowedPackets = packets.filter { packet ->
            propagationPolicy.evaluate(packet) ==
                    PropagationDecision.ALLOWED
        }

        val orderedPackets =
            messagePrioritizer.sort(
                allowedPackets
            )

        orderedPackets.forEach { packet ->
            sendPacket(
                peerId = peerId,
                packet = packet
            )
        }
    }

    private fun sendPacket(
        peerId: String,
        packet: ResiliaPacket
    ) {
        if (
            propagationPolicy.evaluate(packet) !=
            PropagationDecision.ALLOWED
        ) {
            return
        }

        val outboundPacket =
            propagationPolicy.prepareForForward(
                packet
            )

        messageStore.markPendingPeerAck(
            messageId = packet.message.id,
            peerId = peerId
        )

        transport.send(
            peerId,
            TransferFrame(
                packet = outboundPacket
            )
        )

        // Aunque send() falle, NO eliminamos el pendiente.
        // Se reintentará en otro encuentro.
    }

    private fun handleTransfer(
        peerId: String,
        frame: TransferFrame
    ) {
        when (
            val result =
                receiveMessageUseCase.receive(
                    packet = frame.packet,
                    receivedFrom = peerId
                )
        ) {

            ReceiveResult.Accepted -> {
                sendSuccessfulAck(
                    peerId = peerId,
                    messageId =
                        frame.packet.message.id,
                    status = AckStatus.ACCEPTED
                )
            }

            ReceiveResult.AlreadyPresent -> {
                sendSuccessfulAck(
                    peerId = peerId,
                    messageId =
                        frame.packet.message.id,
                    status =
                        AckStatus.ALREADY_PRESENT
                )
            }

            is ReceiveResult.Rejected -> {
                transport.send(
                    peerId,
                    AckFrame(
                        messageId =
                            frame.packet.message.id,
                        status =
                            AckStatus.REJECTED,
                        ackType =
                            AckType.ACK_PEER,
                        reason =
                            result.reason
                    )
                )
            }

            is ReceiveResult.StorageFailure -> {
                // Regla crítica:
                // un fallo de almacenamiento
                // NO produce ACK exitoso.
            }
        }
    }

    private fun sendSuccessfulAck(
        peerId: String,
        messageId: String,
        status: AckStatus
    ) {
        transport.send(
            peerId,
            AckFrame(
                messageId = messageId,
                status = status,
                ackType = AckType.ACK_PEER
            )
        )
    }

    private fun handleAck(
        peerId: String,
        frame: AckFrame
    ) {
        if (frame.ackType != AckType.ACK_PEER) {
            return
        }

        when (frame.status) {

            AckStatus.ACCEPTED,
            AckStatus.ALREADY_PRESENT -> {
                messageStore.markPeerAcknowledged(
                    messageId = frame.messageId,
                    peerId = peerId
                )
            }

            AckStatus.REJECTED -> {
                messageStore.clearPendingPeerAck(
                    messageId = frame.messageId,
                    peerId = peerId
                )
            }
        }
    }

    private companion object {
        const val SUPPORTED_PROTOCOL_VERSION = 1
        const val INVENTORY_PAGE_SIZE = 50
    }
}