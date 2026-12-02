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
