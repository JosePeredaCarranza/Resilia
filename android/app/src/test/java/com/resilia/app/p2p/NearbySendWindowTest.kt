package com.resilia.app.p2p

import com.resilia.app.p2p.transport.NearbyRecovery
import com.resilia.app.p2p.transport.NearbySendWindow
import org.junit.Assert.*
import org.junit.Test

class NearbySendWindowTest {
    @Test
    fun ordinaryTrafficCannotConsumePriorityCapacityOrBlockAnotherPeer() {
        val window = NearbySendWindow()
        repeat(6) { assertTrue(window.reserve(it.toLong(), "first", false, 1000, null)) }
        assertFalse(window.reserve(20, "first", false, 1000, null))
        repeat(4) { assertTrue(window.reserve(30L + it, "first", true, 1000, null)) }
        assertFalse(window.reserve(40, "first", true, 1000, null))
        assertTrue(window.reserve(50, "second", false, 2000, null))
        assertEquals(NearbyRecovery("first"), window.finish(1, "first", true))
        assertNull(window.finish(1, "first", false))
    }

    @Test
    fun failureIdentifiesOnlyTheTrackedOutgoingMessage() {
        val window = NearbySendWindow()
        assertTrue(window.reserve(3, "first", true, 1000, "report"))
        assertNull(window.finish(3, "other", false))
        assertNull(window.finish(4, "first", false))
        assertEquals(listOf(3L to "first"), window.expired(1000))
        assertEquals(NearbyRecovery("first", "report"), window.finish(3, "first", false))
        assertTrue(window.expired(1000).isEmpty())
    }
}
