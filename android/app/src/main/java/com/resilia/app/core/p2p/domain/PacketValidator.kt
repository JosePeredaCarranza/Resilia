package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.protocol.model.ResiliaPacket
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeParseException

class PacketValidator(private val clock : Clock){

    private companion object {
        const val SUPPORTED_PROTOCOL_VERSION = 1

        val UUID_V4_REGEX = Regex(
            "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-" +
                    "[89ab][0-9a-f]{3}-[0-9a-f]{12}$"
        )
    }

    fun validate(packet: ResiliaPacket): ProtocolRejectionReason? {
        val message = packet.message

        if (message.protocolVersion != SUPPORTED_PROTOCOL_VERSION){
            return ProtocolRejectionReason.UNSUPPORTED_VERSION
        }

        if (!UUID_V4_REGEX.matches(message.id)){
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (message.originId.isBlank()){
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (message.maxHops < 0) {
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (packet.transit.hopCount < 0) {
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (packet.transit.hopCount > message.maxHops) {
            return ProtocolRejectionReason.HOP_LIMIT
        }

        val createdAt: Instant
        val expiresAt: Instant

        try{
            createdAt= Instant.parse(message.createdAt)
            expiresAt = Instant.parse(message.expiresAt)
        }catch (_: DateTimeParseException){
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (!expiresAt.isAfter((createdAt))){
            return ProtocolRejectionReason.INVALID_FORMAT
        }

        if (!expiresAt.isAfter(clock.instant())){
            return ProtocolRejectionReason.EXPIRED
        }

        return null
    }
}