package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.PeerSession
import org.junit.Assert.*
import org.junit.Test

class PeerSessionTest {

    private val session = PeerSession(
        "nearby-peer",
        "local-session"
    )

    @Test
    fun helloBindsRemoteSessionAndIdentity() {
        assertFalse(
            session.matches(
                "remote-session",
                "remote-sender"
            )
        )

        assertTrue(
            session.acceptHello(
                "remote-session",
                "remote-sender"
            )
        )

        assertTrue(
            session.matches(
                "remote-session",
                "remote-sender"
            )
        )

        assertFalse(
            session.matches(
                "other-session",
                "remote-sender"
            )
        )

        assertFalse(
            session.matches(
                "remote-session",
                "other-sender"
            )
        )
    }

    @Test
    fun secondHelloCannotReplaceIdentity() {
        assertTrue(
            session.acceptHello(
                "remote-session",
                "remote-sender"
            )
        )

        assertFalse(
            session.acceptHello(
                "different-session",
                "remote-sender"
            )
        )

        assertEquals(
            "remote-session",
            session.remoteSessionId
        )

        assertEquals(
            "remote-sender",
            session.remoteSenderId
        )
    }
}