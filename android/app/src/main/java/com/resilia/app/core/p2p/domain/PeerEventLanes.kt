package com.resilia.app.core.p2p.domain

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Ordena los eventos de un enlace sin retener los eventos de los demás enlaces. */
internal class PeerEventLanes {
    private class Lane(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val lanes = mutableMapOf<String, Lane>()

    suspend fun <T> run(peerId: String, action: suspend () -> T): T {
        val lane = synchronized(lanes) {
            lanes.getOrPut(peerId) { Lane() }.also { it.users++ }
        }
        try {
            return lane.mutex.withLock { action() }
        } finally {
            synchronized(lanes) {
                lane.users--
                if (lane.users == 0) lanes.remove(peerId)
            }
        }
    }
}
