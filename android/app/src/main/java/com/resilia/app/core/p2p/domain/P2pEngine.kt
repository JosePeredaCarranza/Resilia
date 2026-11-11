package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.*
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.P2pTransport
import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaPacket
import java.util.UUID

class P2pEngine(

    private val localSenderId: String,

    private val messageStore: MessageStore,
    private val transport: P2pTransport,
    private val inventoryPlanner: InventoryPlanner,
    private val messagePrioritizer: MessagePrioritizer,
    private val propagationPolicy: PropagationPolicy,
    private val receiveMessageUseCase: ReceiveMessageUseCase,

    private val frameCodec: P2pFrameCodec = P2pFrameCodec(),

    private val sessionIdFactory: () -> String = {
        UUID.randomUUID().toString()
    }
) {

    private val sessions =
        mutableMapOf<String, PeerSession>()

    private val earlyHellos =
        mutableMapOf<String, P2pEnvelope>()

    init {
        require(
            localSenderId.isNotBlank() &&
                    localSenderId.length <= 128
        )
    }

    fun onConnected(peerId: String) {
        if(sessions.containsKey(peerId)) return

        val session = PeerSession(
            peerId = peerId,
            localSessionId = sessionIdFactory()
        )

        sessions[peerId] = session

        session.localHelloSent = send(
            peerId,
            HelloFrame(
                supportedVersions = listOf(
                    SUPPORTED_PROTOCOL_VERSION
                )
            )
        )

        earlyHellos.remove(peerId)?.let { envelope ->
            onFrame(peerId, envelope)
        }
    }

    fun onBytes(
        peerId: String,
        bytes: ByteArray
    ) {
        val envelope = frameCodec.decodeOrNull(bytes)
            ?: return

        onFrame(peerId, envelope)
    }

    fun onFrame(
        peerId: String,
        envelope: P2pEnvelope
    ) {
        if (
            envelope.protocolVersion !=
            SUPPORTED_PROTOCOL_VERSION
        ) return

        val session = sessions[peerId]

        if(session == null){
            if(
                envelope.frame is HelloFrame &&
                (
                        peerId in earlyHellos ||
                        earlyHellos.size < MAX_EARLY_HELLOS
                )
            ){
                earlyHellos[peerId] = envelope
            }
            return
        }

        if(
            !session.helloCompleted &&
            envelope.frame !is HelloFrame
        ){
            if (
                session.beforeHello.size <
                MAX_PRE_HELLO_FRAMES
            ){
                session.beforeHello.add(envelope)
            }
            return
        }

        when (val frame = envelope.frame) {

            is HelloFrame -> {
                handleHello(session, envelope, frame)
            }

            is InventoryFrame -> {
                if (
                    session.matches(
                        envelope.sessionId,
                        envelope.senderId
                    )
                ) {
                    handleInventory(session, frame)
                }
            }

            is DiffFrame -> {
                if (
                    session.matches(
                        envelope.sessionId,
                        envelope.senderId
                    )
                ) {
                    handleDiff(session, frame)
                }
            }

            is TransferFrame -> {
                if (
                    session.matches(
                        envelope.sessionId,
                        envelope.senderId
                    )
                ) {
                    handleTransfer(session, frame)
                }
            }

            is AckFrame -> {
                if (
                    session.matches(
                        envelope.sessionId,
                        envelope.senderId
                    )
                ) {
                    handleAck(session, frame)
                }
            }

            is UpdateFrame ->{
                if(
                    session.matches(
                        envelope.sessionId,
                        envelope.senderId
                    )
                ){
                    handleUpdate(session, frame)
                }
            }
        }
    }

    fun onDisconnected(peerId: String) {

        sessions.remove(peerId)
        earlyHellos.remove(peerId)
    }

    fun retryPending(peerId: String) {

        val session = sessions[peerId]
            ?.takeIf { it.helloCompleted }
            ?: return

        val pending = messagePrioritizer.sort(
            messageStore.getPendingForPeer(peerId)
        )

        pending.forEach { packet ->

            if (
                propagationPolicy.evaluate(packet) ==
                PropagationDecision.ALLOWED
            ) {
                sendPacket(session, packet)
            } else {
                messageStore.clearPendingPeerAck(
                    packet.message.id,
                    peerId
                )

                session.awaitingAckIds.remove(
                    packet.message.id
                )
            }
        }
    }

    private fun handleHello(
        session: PeerSession,
        envelope: P2pEnvelope,
        frame: HelloFrame
    ) {

        if (
            SUPPORTED_PROTOCOL_VERSION !in
            frame.supportedVersions
        ) {
            return
        }

        val wasReady = session.helloCompleted

        val accepted = session.acceptHello(
            sessionId = envelope.sessionId,
            senderId = envelope.senderId
        )

        if(!accepted) return

        if(!session.localHelloSent){
            session.localHelloSent = send(
                session.peerId,
                HelloFrame(
                    listOf(SUPPORTED_PROTOCOL_VERSION)
                )
            )
        }

        if(wasReady) return

        sendInventory(session)

        while(session.beforeHello.isNotEmpty()){
            onFrame(
                session.peerId
,
                session.beforeHello.removeFirst()
            )
        }
    }

    private fun sendInventory(
        session: PeerSession
    ) {

        val allItems = messageStore.getInventory()

        val packetsById = messageStore.getPackets(
            allItems.map { it.id }
        ).associateBy {
            it.message.id
        }

        val inventory = allItems
            .filter { item ->
                packetsById[item.id]?.let {
                    propagationPolicy.evaluate(it) ==
                            PropagationDecision.ALLOWED
                } == true
            }
            .sortedWith(
                compareBy(
                    { priorityRank(it.priority) },
                    { it.id }
                )
            )

        session.advertisedMessageIds.addAll(
            inventory.map { it.id }
        )

        val pages = if (inventory.isEmpty()) {
            listOf(emptyList())
        } else {
            inventory.chunked(INVENTORY_PAGE_SIZE)
        }

        pages.forEachIndexed { index, items ->

            val hasMore = index < pages.lastIndex

            val cursor = if (hasMore) {
                (
                        (index + 1) *
                                INVENTORY_PAGE_SIZE
                        ).toString()
            } else {
                null
            }

            send(
                session.peerId,
                InventoryFrame(
                    items = items,
                    hasMore = hasMore,
                    cursor = cursor
                )
            )
        }
    }

    private fun handleInventory(
        session: PeerSession,
        frame: InventoryFrame
    ) {
        if (
            session.inventoryCompleted ||
            frame.items.size > INVENTORY_PAGE_SIZE
        ) {
            return
        }

        if (frame.hasMore && frame.items.isEmpty()) {
            onDisconnected(session.peerId)
            return
        }

        if (
            session.remoteInventory.size >
            MAX_REMOTE_INVENTORY_ITEMS - frame.items.size
        ) {
            onDisconnected(session.peerId)
            return
        }

        val seenIds = session.remoteInventory
            .mapTo(mutableSetOf<String>()) { it.id }

        if (frame.items.any { !seenIds.add(it.id) }) {
            onDisconnected(session.peerId)
            return
        }

        session.remoteInventory.addAll(frame.items)

        if (frame.hasMore) {
            return
        }

        session.inventoryCompleted = true

        val remoteItems = session.remoteInventory.toList()

        val comparison = inventoryPlanner.compare(
            localInventory = messageStore.getInventory(),
            remoteInventory = remoteItems
        )

        val wanted = (
                comparison.missingMessageIds +
                        comparison.conflictingMessageIds
                ).toSet()

        val orderedIds = remoteItems
            .filter { it.id in wanted }
            .sortedWith(
                compareBy(
                    { priorityRank(it.priority) },
                    { it.id }
                )
            )
            .map { it.id }

        orderedIds
            .chunked(INVENTORY_PAGE_SIZE)
            .forEach { ids ->
                send(
                    session.peerId,
                    DiffFrame(requestedIds = ids)
                )
            }

        retryPending(session.peerId)
        sendUpdate(session)
    }

    fun announceReceipts(peerId: String){
        val session = sessions[peerId]
            ?.takeIf{
                it.helloCompleted &&
                it.inventoryCompleted
            }
            ?:return

        sendUpdate(session)
    }

    private fun sendUpdate(
        session: PeerSession
    ){
        val items = messageStore.getInventory()

        val receipts = messageStore.getPackets(
            items.map{it.id}
        )
            .filter {
                it.message.type ==
                        com.resilia.app.core.protocol.model
                            .ResiliaMessageType.DELIVERY_RECEIPT &&
                        propagationPolicy.evaluate(it) ==
                        PropagationDecision.ALLOWED
            }
            .map{it.message.id}
            .distinct()
        session.advertisedReceiptIds.addAll(
            receipts
        )

        if(receipts.isEmpty()) {
            send(
                session.peerId,
                UpdateFrame(emptyList())
            )
        } else {
                receipts
                    .chunked(INVENTORY_PAGE_SIZE)
                    .forEach {
                        send(
                            session.peerId,
                            UpdateFrame(it)
                        )
                    }
            }
    }

    private fun handleUpdate(
        session:PeerSession,
        frame: UpdateFrame
    ){
        if(
            frame.knownReceipts.size > INVENTORY_PAGE_SIZE ||
            frame.knownReceipts.size != frame.knownReceipts.distinct().size
        ) return

        val localIds = messageStore.getInventory()
            .mapTo(mutableSetOf<String>()) {
                it.id
            }

        val missing = frame.knownReceipts
            .filter { it !in localIds }

        missing
            .chunked(INVENTORY_PAGE_SIZE)
            .forEach {
                send(
                    session.peerId,
                    DiffFrame(it)
                )
            }
    }
    private fun handleDiff(
        session: PeerSession,
        frame: DiffFrame
    ) {
        if (
            frame.requestedIds.size >
            INVENTORY_PAGE_SIZE
        ) return

        val requested = frame.requestedIds
            .distinct()
            .filter {
                it in session.advertisedMessageIds ||
                        it in session.advertisedReceiptIds
            }

        val packets = messageStore
            .getPackets(requested)
            .filter {
                propagationPolicy.evaluate(it) ==
                        PropagationDecision.ALLOWED &&
                        (
                                it.message.id in
                                        session.advertisedMessageIds ||
                                        (
                                                it.message.id in
                                                        session.advertisedReceiptIds &&
                                                        it.message.type ==
                                                        com.resilia.app.core.protocol.model
                                                            .ResiliaMessageType.DELIVERY_RECEIPT
                                                )
                                )
            }

        messagePrioritizer.sort(packets)
            .forEach {
                sendPacket(session, it)
            }
    }

    private fun sendPacket(
        session: PeerSession,
        packet: ResiliaPacket
    ) {
        if (
            propagationPolicy.evaluate(packet) !=
            PropagationDecision.ALLOWED
        ) {
            return
        }

        val outbound =
            propagationPolicy.prepareForForward(packet)

        messageStore.markPendingPeerAck(
            packet.message.id,
            session.peerId
        )

        session.awaitingAckIds.add(
            packet.message.id
        )

        send(
            session.peerId,
            TransferFrame(outbound)
        )

        // Si falla el envío, el pendiente permanece.
    }

    private fun handleTransfer(
        session: PeerSession,
        frame: TransferFrame
    ) {
        val result = receiveMessageUseCase.receive(
            packet = frame.packet,
            receivedFrom = session.peerId
        )

        val ack = when (result) {

            ReceiveResult.Accepted ->
                AckFrame(
                    messageId = frame.packet.message.id,
                    result = AckStatus.ACCEPTED,
                    scope = AckType.ACK_PEER
                )

            ReceiveResult.AlreadyPresent ->
                AckFrame(
                    messageId = frame.packet.message.id,
                    result = AckStatus.ALREADY_PRESENT,
                    scope = AckType.ACK_PEER
                )

            is ReceiveResult.Rejected ->
                AckFrame(
                    messageId = frame.packet.message.id,
                    result = AckStatus.REJECTED,
                    scope = AckType.ACK_PEER,
                    reason = result.reason
                )

            is ReceiveResult.StorageFailure ->
                null
        }

        if (ack != null) {
            send(session.peerId, ack)
        }

        if (
            result == ReceiveResult.Accepted &&
            frame.packet.message.type ==
            com.resilia.app.core.protocol.model
                .ResiliaMessageType.DELIVERY_RECEIPT
        ) {
            sessions.values
                .filter {
                    it.helloCompleted &&
                            it.inventoryCompleted
                }
                .forEach(::sendUpdate)
        }
    }

    private fun handleAck(
        session: PeerSession,
        frame: AckFrame
    ) {
        if (
            frame.scope != AckType.ACK_PEER
        ) {
            return
        }

        if (
            frame.messageId !in
            session.awaitingAckIds
        ) {
            return
        }

        val isPending = messageStore
            .getPendingForPeer(session.peerId)
            .any {
                it.message.id == frame.messageId
            }

        if (!isPending) return

        when (frame.result) {

            AckStatus.ACCEPTED,
            AckStatus.ALREADY_PRESENT ->
                messageStore.markPeerAcknowledged(
                    frame.messageId,
                    session.peerId
                )

            AckStatus.REJECTED ->
                messageStore.clearPendingPeerAck(
                    frame.messageId,
                    session.peerId
                )
        }

        session.awaitingAckIds.remove(
            frame.messageId
        )
    }

    private fun send(
        peerId: String,
        frame: P2pFrame
    ): Boolean {
        val session = sessions[peerId]
            ?: return false

        val envelope = P2pEnvelope(
            protocolVersion =
                SUPPORTED_PROTOCOL_VERSION,
            sessionId = session.localSessionId,
            senderId = localSenderId,
            frame = frame
        )

        val bytes = frameCodec.encode(envelope)

        return transport.send(
            peerId,
            bytes
        )
    }

    private fun priorityRank(
        priority: MessagePriority
    ): Int = when (priority) {
        MessagePriority.P1 -> 1
        MessagePriority.P2 -> 2
        MessagePriority.P3 -> 3
        MessagePriority.P4 -> 4
        MessagePriority.P5 -> 5
    }

    private companion object {
        const val SUPPORTED_PROTOCOL_VERSION = 1
        const val INVENTORY_PAGE_SIZE = 50
        const val MAX_REMOTE_INVENTORY_ITEMS = 5000
        const val MAX_EARLY_HELLOS = 64
        const val MAX_PRE_HELLO_FRAMES = 128
    }
}