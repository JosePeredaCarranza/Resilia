package com.resilia.app.core.p2p.domain

import com.resilia.app.core.protocol.model.*
import java.time.Clock
import java.time.Instant

class PropagationPolicy(
    private val clock : Clock,

    private val isResolved: (String) -> Boolean = {false}

){
    fun evaluate(packet : ResiliaPacket) : PropagationDecision{

        if (isResolved(packet.message.id)){
            return PropagationDecision.RESOLVED
        }

        val expiresAt = Instant.parse(packet.message.expiresAt)

        if (!expiresAt.isAfter(clock.instant())){
            return PropagationDecision.EXPIRED
        }

        if (packet.transit.hopCount >= packet.message.maxHops){
            return PropagationDecision.HOP_LIMIT_REACHED
        }

        return PropagationDecision.ALLOWED
    }

    fun prepareForForward(packet: ResiliaPacket) : ResiliaPacket{
        val decision = evaluate(packet)

        require(decision == PropagationDecision.ALLOWED){
            "Packet cannot reenviar/forwared: $decision"
        }

        return packet.copy(
            transit = packet.transit.copy(
                hopCount = packet.transit.hopCount + 1
            )
        )
    }
}
