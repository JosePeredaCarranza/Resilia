package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.DiffFrame
import com.resilia.app.core.p2p.model.InventoryFrame
import com.resilia.app.core.p2p.model.InventoryItem
import com.resilia.app.core.p2p.model.P2pFrame
import com.resilia.app.core.p2p.model.PeerSession
import com.resilia.app.core.p2p.model.UpdateFrame
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket

internal class PeerInventoryExchange(
    private val messageStore: MessageStore,
    private val inventoryPlanner: InventoryPlanner,
    private val propagationPolicy: PropagationPolicy,
    private val send: suspend (PeerSession, P2pFrame) -> Boolean
) {
    enum class Progress { WAITING, INVALID, COMPLETE }

    suspend fun sendInventory(session: PeerSession) {
        val allItems = messageStore.getInventory()
        val relayableIds = relayablePackets(allItems).mapTo(mutableSetOf()) { it.message.id }
        val items = allItems.filter { it.id in relayableIds }.sortedWith(inventoryOrder)
        session.advertisedMessageIds.addAll(items.map { it.id })

        val pages = items.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }
        pages.forEachIndexed { index, page ->
            val hasMore = index < pages.lastIndex
            val cursor = if (hasMore) ((index + 1) * PAGE_SIZE).toString() else null
            send(session, InventoryFrame(page, hasMore, cursor))
        }
    }

    suspend fun receivePage(session: PeerSession, frame: InventoryFrame): Progress {
        if (frame.items.size > PAGE_SIZE) {
            return Progress.WAITING
        }
        if (session.inventoryCompleted) {
            session.remoteInventory.clear()
            session.inventoryCompleted = false
        }

        if ((frame.hasMore && frame.items.isEmpty()) ||
            session.remoteInventory.size > MAX_REMOTE_ITEMS - frame.items.size
        ) {
            return Progress.INVALID
        }

        val seenIds = session.remoteInventory.mapTo(mutableSetOf()) { it.id }
        if (frame.items.any { !seenIds.add(it.id) }) return Progress.INVALID

        session.remoteInventory.addAll(frame.items)
        if (frame.hasMore) return Progress.WAITING

        session.inventoryCompleted = true
        val comparison = inventoryPlanner.compare(messageStore.getInventory(), session.remoteInventory)
        val wanted = (comparison.missingMessageIds + comparison.conflictingMessageIds).toSet()
        val orderedIds = session.remoteInventory
            .filter { it.id in wanted }
            .sortedWith(inventoryOrder)
            .map { it.id }

        request(session, orderedIds)
        return Progress.COMPLETE
    }

    suspend fun sendUpdate(session: PeerSession) {
        val receipts = relayablePackets(messageStore.getInventory())
            .filter { it.message.type == ResiliaMessageType.DELIVERY_RECEIPT }
            .map { it.message.id }
            .distinct()
        session.advertisedReceiptIds.addAll(receipts)

        for (page in receipts.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }) {
            send(session, UpdateFrame(page))
        }
    }

    suspend fun handleUpdate(session: PeerSession, frame: UpdateFrame) {
        if (frame.knownReceipts.size > PAGE_SIZE ||
            frame.knownReceipts.size != frame.knownReceipts.distinct().size
        ) return

        val localIds = messageStore.getInventory().mapTo(mutableSetOf()) { it.id }
        request(session, frame.knownReceipts.filter { it !in localIds })
    }

    suspend fun requestedPackets(session: PeerSession, frame: DiffFrame): List<ResiliaPacket> {
        if (frame.requestedIds.size > PAGE_SIZE) return emptyList()

        val requested = frame.requestedIds.distinct().filter {
            it in session.advertisedMessageIds || it in session.advertisedReceiptIds
        }
        return messageStore.getPackets(requested).filter {
            it.message.id in session.advertisedMessageIds ||
                (it.message.id in session.advertisedReceiptIds &&
                    it.message.type == ResiliaMessageType.DELIVERY_RECEIPT)
        }
    }

    private suspend fun request(session: PeerSession, ids: List<String>) {
        for (page in ids.chunked(PAGE_SIZE)) {
            send(session, DiffFrame(page))
        }
    }

    private suspend fun relayablePackets(inventory: List<InventoryItem>): List<ResiliaPacket> =
        messageStore.getPackets(inventory.map { it.id }).filter {
            propagationPolicy.evaluate(it) == PropagationDecision.ALLOWED
        }

    private companion object {
        const val PAGE_SIZE = P2pFrameCodec.MAX_IDS_PER_FRAME
        const val MAX_REMOTE_ITEMS = 5000
        val inventoryOrder = compareBy<InventoryItem>({ it.priority.ordinal }, { it.id })
    }
}
