package com.resilia.app.p2p.transport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Mantiene cada enlace fuera del motor hasta comprobar el desafío de Nearby por ambos lados. */
internal class NearbyLinkAuthentication(
    private val identity: PeerIdentity?,
    private val scope: CoroutineScope,
    private val lock: Any,
    private val timeoutMillis: Long,
    private val onReady: (String, String) -> Unit,
    private val onFailure: (String) -> Unit,
    private val deliver: (IncomingRawFrame) -> Unit,
) {
    private val links = mutableMapOf<String, Link>()
    val required get() = identity?.required == true

    fun open(endpoint: String, remote: String, local: String, token: ByteArray): Boolean {
        if (remote == local || token.isEmpty()) return false
        val link = Link(remote, token.copyOf())
        synchronized(lock) { links[endpoint] = link }
        scope.launch {
            delay(timeoutMillis)
            fail(endpoint, link)
        }
        return true
    }

    /**
     * Envía la prueba de identidad de este teléfono. El enlace queda listo cuando se acepta el
     * envío de esa prueba y se verifica la del otro teléfono.
     *
     * @param endpoint Identificador del enlace que se está autenticando.
     * @param send Operación que envía la prueba y avisa si Nearby aceptó o rechazó el envío.
     */
    fun exchange(endpoint: String, send: (ByteArray, () -> Unit, () -> Unit) -> Unit) {
        val link = synchronized(lock) { links[endpoint] }
        if (link == null) {
            onFailure(endpoint)
            return
        }
        scope.launch {
            val proof = identity?.createProof(link.token)
            if (proof == null) {
                fail(endpoint, link)
                return@launch
            }
            send(proof, { synchronized(lock) {
                if (links[endpoint] === link) {
                    link.sent = true
                    complete(endpoint, link)
                }
            } }, { fail(endpoint, link) })
        }
    }

    fun receive(frame: IncomingRawFrame) {
        if (identity?.required != true) {
            if ("certificate" !in frame.json) deliver(frame)
            return
        }
        val endpoint = frame.endpointId
        val link = synchronized(lock) { links[endpoint] } ?: return
        if ("certificate" in frame.json) {
            if (frame.byteSize > MAX_AUTH_BYTES) return
            scope.launch {
                if (!identity.verifyProof(frame.json, link.peer, link.token)) {
                    fail(endpoint, link)
                } else synchronized(lock) {
                    if (links[endpoint] === link) {
                        link.verified = true
                        complete(endpoint, link)
                    }
                }
            }
            return
        }
        if ((frame.json["sender_id"] as? JsonPrimitive)?.contentOrNull != link.peer) return
        synchronized(lock) {
            if (links[endpoint] !== link) return
            if (link.ready) deliver(frame)
            else if (link.early.size < 4 && frame.byteSize <= MAX_AUTH_BYTES) link.early.addLast(frame)
        }
    }

    fun remove(endpoint: String) { synchronized(lock) { links.remove(endpoint) } }
    fun clear() { synchronized(lock) { links.clear() } }

    private fun complete(endpoint: String, link: Link) {
        if (link.ready || !link.verified || !link.sent) return
        link.ready = true
        onReady(endpoint, link.peer)
        while (link.early.isNotEmpty()) deliver(link.early.removeFirst())
    }

    private fun fail(endpoint: String, link: Link) {
        synchronized(lock) {
            if (links[endpoint] !== link || link.ready) return
            links.remove(endpoint)
            onFailure(endpoint)
        }
    }

    private class Link(val peer: String, val token: ByteArray) {
        var verified = false
        var sent = false
        var ready = false
        val early = ArrayDeque<IncomingRawFrame>()
    }

    private companion object {
        const val MAX_AUTH_BYTES = 2048
    }
}
