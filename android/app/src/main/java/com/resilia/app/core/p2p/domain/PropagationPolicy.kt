package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.ResiliaPacket
import java.time.Clock
import java.time.Instant

class PropagationPolicy(
    private val clock: Clock,
    private val isResolved: (String) -> Boolean = { false }
) {
    fun evaluate(packet: ResiliaPacket): PropagationDecision =
        evaluate(packet.message.id, packet.message.expiresAt, packet.transit.hopCount, packet.message.maxHops)

    /**
     * Decide si un mensaje puede pasar a otro teléfono según su vigencia, los saltos que le quedan
     * y si ya se resolvió.
     *
     * @param id Identificador que se usa para comprobar si el reporte ya se resolvió.
     * @param expiresAt Fecha y hora de vencimiento, en UTC.
     * @param hopCount Saltos registrados hasta el momento.
     * @param maxHops Máximo de saltos que admite el mensaje.
     * @return Si puede retransmitirse o la razón por la que debe detenerse.
     */
    fun evaluate(id: String, expiresAt: String, hopCount: Int, maxHops: Int): PropagationDecision {
        if (isResolved(id)) {
            return PropagationDecision.RESOLVED
        }

        if (!Instant.parse(expiresAt).isAfter(clock.instant())) {
            return PropagationDecision.EXPIRED
        }

        if (hopCount >= maxHops) {
            return PropagationDecision.HOP_LIMIT_REACHED
        }

        return PropagationDecision.ALLOWED
    }
}
