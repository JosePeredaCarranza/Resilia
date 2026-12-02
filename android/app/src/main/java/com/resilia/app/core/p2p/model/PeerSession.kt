package com.resilia.app.core.p2p.model

class PeerSession(
    val peerId: String,
    val localSessionId: String
) {
    var remoteSessionId: String? = null
        private set

    var remoteSenderId: String? = null
        private set

    var helloCompleted: Boolean = false
        private set

    var inventoryCompleted: Boolean = false

    var localHelloSent: Boolean = false

    val beforeHello: ArrayDeque<P2pEnvelope> = ArrayDeque()

    val advertisedReceiptIds: MutableSet<String> = mutableSetOf()
    val remoteInventory: MutableMap<String, String> = mutableMapOf()
    val remoteAcknowledgedIds: MutableSet<String> = mutableSetOf()
    var sentInventory: Boolean = false
    internal var inventoryInProgress = false
    internal val inventoryItemsSent = mutableSetOf<String>()

    val advertisedMessageIds: MutableSet<String> =
        mutableSetOf()

    val awaitingAckIds: MutableSet<String> =
        mutableSetOf()
    val submittedIds: MutableSet<String> = mutableSetOf()
    private val retiredRemoteSessions = ArrayDeque<String>()

    fun recoverRemoteSession(sessionId: String, senderId: String): Boolean {
        val previous = remoteSessionId ?: return false
        if (senderId != remoteSenderId || sessionId == previous || sessionId in retiredRemoteSessions) return false
        retiredRemoteSessions.addLast(previous)
        if (retiredRemoteSessions.size > 8) retiredRemoteSessions.removeFirst()
        remoteSessionId = sessionId
        localHelloSent = false
        inventoryCompleted = false
        sentInventory = false
        inventoryInProgress = false
        inventoryItemsSent.clear()
        awaitingAckIds.clear()
        submittedIds.clear()
        advertisedReceiptIds.clear()
        advertisedMessageIds.clear()
        remoteInventory.clear()
        remoteAcknowledgedIds.clear()
        beforeHello.clear()
        return true
    }

    fun acceptHello(
        sessionId: String,
        senderId: String
    ): Boolean {
        if (helloCompleted) {
            return remoteSessionId == sessionId &&
                    remoteSenderId == senderId
        }

        remoteSessionId = sessionId
        remoteSenderId = senderId
        helloCompleted = true

        return true
    }

    fun matches(
        sessionId: String,
        senderId: String
    ): Boolean {
        return helloCompleted &&
                remoteSessionId == sessionId &&
                remoteSenderId == senderId
    }
}
