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

    val remoteInventory: MutableList<InventoryItem> =
        mutableListOf()

    val advertisedMessageIds: MutableSet<String> =
        mutableSetOf()

    val awaitingAckIds: MutableSet<String> =
        mutableSetOf()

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