package com.resilia.app.p2p.transport

/** El SDK puede aceptar el envío antes de transmitirlo. Se conserva la ventana hasta el resultado final. */
internal class NearbySendWindow {
    private data class Sent(val peer: String, val priority: Boolean, val expiresAt: Long, val messageId: String?)

    private val pending = mutableMapOf<Long, Sent>()
    private val waiting = mutableSetOf<String>()

    @Synchronized
    fun reserve(id: Long, peer: String, priority: Boolean, expiresAt: Long, messageId: String?): Boolean {
        val total = pending.values.count { it.peer == peer }
        if (total >= TOTAL_LIMIT || (!priority && pending.values.count { it.peer == peer && !it.priority } >= NORMAL_LIMIT)) {
            waiting.add(peer)
            return false
        }
        pending[id] = Sent(peer, priority, expiresAt, messageId)
        return true
    }

    @Synchronized
    fun finish(id: Long, peer: String, success: Boolean): NearbyRecovery? {
        val sent = pending[id]?.takeIf { it.peer == peer } ?: return null
        pending.remove(id)
        val capacityReturned = waiting.remove(peer)
        return when {
            !success -> NearbyRecovery(peer, sent.messageId)
            capacityReturned -> NearbyRecovery(peer)
            else -> null
        }
    }

    @Synchronized
    fun expired(now: Long): List<Pair<Long, String>> =
        pending.filterValues { it.expiresAt <= now }.map { (id, sent) -> id to sent.peer }

    @Synchronized
    fun clear(peer: String? = null) {
        if (peer == null) {
            pending.clear()
            waiting.clear()
        } else {
            pending.values.removeAll { it.peer == peer }
            waiting.remove(peer)
        }
    }

    private companion object {
        const val NORMAL_LIMIT = 6
        const val TOTAL_LIMIT = 10
    }
}
