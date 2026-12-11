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

    /**
     * Anuncia por partes los mensajes que aún pueden retransmitirse. Si el envío se interrumpe,
     * retoma desde los mensajes que faltan por anunciar.
     *
     * @param session Datos del intercambio con el otro teléfono.
     * @param heartbeat Permite emitir un anuncio vacío para mantener activo el intercambio.
     */
    suspend fun sendInventory(session: PeerSession, heartbeat: Boolean = false) {
        val items = messageStore.getRelayInventory(propagationPolicy)
            .filter {
                it.id !in session.inventoryItemsSent && it.id !in session.remoteAcknowledgedIds &&
                    session.remoteInventory[it.id] != it.contentHash
            }
            .sortedBy { it.priority.ordinal }
        if (items.isEmpty() && session.sentInventory && !session.inventoryInProgress && !heartbeat) return

        session.inventoryInProgress = true
        val pages = items.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }
        for ((index, page) in pages.withIndex()) {
            val hasMore = index < pages.lastIndex
            val cursor = if (hasMore) (session.inventoryItemsSent.size + page.size).toString() else null
            if (!send(session, InventoryFrame(page, hasMore, cursor))) return

            val sentIds = page.map { it.id }
            session.inventoryItemsSent.addAll(sentIds)
            session.advertisedMessageIds.addAll(sentIds)
        }
        session.inventoryItemsSent.clear()
        session.inventoryInProgress = false
        session.sentInventory = true
    }

    /**
     * Pide los mensajes que faltan o cuyo contenido difiere, empezando por los de mayor prioridad.
     *
     * @param session Intercambio con el teléfono que anunció sus mensajes.
     * @param frame Parte de la lista de mensajes anunciados por el otro teléfono.
     * @return Indica si la lista terminó, todavía falta una parte o la parte recibida era inválida.
     */
    suspend fun receivePage(session: PeerSession, frame: InventoryFrame): Progress {
        val ids = frame.items.map { it.id }
        if (ids.size > PAGE_SIZE || (frame.hasMore && ids.isEmpty()) || ids.toSet().size != ids.size) {
            return Progress.INVALID
        }

        val local = messageStore.getInventory(ids)
        val comparison = inventoryPlanner.compare(local, frame.items)
        val localHashes = local.associate { it.id to it.contentHash }
        for (item in frame.items) {
            if (localHashes[item.id] == item.contentHash) session.remoteInventory[item.id] = item.contentHash
            else session.remoteInventory.remove(item.id)
        }
        session.remoteAcknowledgedIds.removeAll(comparison.conflictingMessageIds.toSet())
        val wanted = (comparison.missingMessageIds + comparison.conflictingMessageIds).toSet()
        val orderedIds = frame.items
            .filter { it.id in wanted }
            .sortedWith(inventoryOrder)
            .map { it.id }

        request(session, orderedIds)
        session.inventoryCompleted = !frame.hasMore
        return if (frame.hasMore) Progress.WAITING else Progress.COMPLETE
    }

    suspend fun sendUpdate(session: PeerSession) {
        val receipts = messageStore.getRelayInventory(propagationPolicy, ResiliaMessageType.DELIVERY_RECEIPT)
            .map { it.id }
            .distinct()

        for (page in receipts.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }) {
            session.advertisedReceiptIds.addAll(page)
            if (!send(session, UpdateFrame(page))) return
        }
    }

    suspend fun handleUpdate(session: PeerSession, frame: UpdateFrame) {
        if (frame.knownReceipts.size > PAGE_SIZE ||
            frame.knownReceipts.size != frame.knownReceipts.distinct().size
        ) return

        val localIds = messageStore.getInventory(frame.knownReceipts).mapTo(mutableSetOf()) { it.id }
        request(session, frame.knownReceipts.filter { it !in localIds })
    }

    /**
     * Entrega solo los mensajes que este teléfono anunció a ese dispositivo durante el intercambio.
     *
     * @param session Intercambio que registra qué mensajes se anunciaron a ese teléfono.
     * @param frame Solicitud con los identificadores que el otro teléfono quiere recibir.
     * @return Los paquetes solicitados que están disponibles para ese intercambio.
     */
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
            if (!send(session, DiffFrame(page))) return
        }
    }

    private companion object {
        const val PAGE_SIZE = P2pFrameCodec.MAX_IDS_PER_FRAME
        val inventoryOrder = compareBy<InventoryItem>({ it.priority.ordinal }, { it.id })
    }
}
