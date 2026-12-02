package com.resilia.app.data.local.entity

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.MessageSignature
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import com.resilia.app.core.protocol.serialization.ResiliaJson
import com.resilia.app.data.local.hash.MessageContentHasher
import com.resilia.app.data.local.model.LocalMessageStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

object MessageMapper {

    fun toEntity(
        packet: ResiliaPacket,
        localStatus: LocalMessageStatus,
        receivedAtIso: String,
        receivedFromPeerId: String?,
        isLocalOrigin: Boolean,
        incrementHop: Boolean = true,
        knownContentHash: String? = null,
    ): MessageEntity {
        val msg = packet.message
        val effectiveHopCount = if (isLocalOrigin) 0 else packet.transit.hopCount + if (incrementHop) 1 else 0
        val payloadString = ResiliaJson.codec.encodeToString(JsonObject.serializer(), msg.payload)
        val signatureString = msg.signature?.let {
            ResiliaJson.codec.encodeToString(MessageSignature.serializer(), it)
        }
        val contentHash = knownContentHash ?: MessageContentHasher.computeContentHash(msg)

        return MessageEntity(
            id = msg.id,
            protocolVersion = msg.protocolVersion,
            originId = msg.originId,
            type = msg.type.name,
            priority = msg.priority.name,
            priorityRank = priorityToRank(msg.priority),
            createdAt = msg.createdAt,
            expiresAt = msg.expiresAt,
            maxHops = msg.maxHops,
            payloadJson = payloadString,
            signatureJson = signatureString,
            contentHash = contentHash,
            minHopCount = effectiveHopCount,
            localStatus = localStatus.name,
            receivedAt = receivedAtIso,
            receivedFrom = receivedFromPeerId,
            receiptTargetId = if (msg.type == ResiliaMessageType.DELIVERY_RECEIPT)
                (msg.payload["message_id"] as? JsonPrimitive)?.contentOrNull else null,
        )
    }

    fun toPacket(entity: MessageEntity): ResiliaPacket {
        val payloadObj = ResiliaJson.codec.decodeFromString(
            JsonObject.serializer(),
            entity.payloadJson
        )
        val signatureObj = entity.signatureJson?.let {
            ResiliaJson.codec.decodeFromString(MessageSignature.serializer(), it)
        }
        val message = ResiliaMessage(
            protocolVersion = entity.protocolVersion,
            id = entity.id,
            originId = entity.originId,
            type = ResiliaMessageType.valueOf(entity.type),
            priority = MessagePriority.valueOf(entity.priority),
            createdAt = entity.createdAt,
            expiresAt = entity.expiresAt,
            maxHops = entity.maxHops,
            payload = payloadObj,
            signature = signatureObj
        )
        return ResiliaPacket(
            message = message,
            transit = TransitMetadata(hopCount = entity.minHopCount)
        )
    }

    fun priorityToRank(priority: MessagePriority): Int {
        return when (priority) {
            MessagePriority.P1 -> 1
            MessagePriority.P2 -> 2
            MessagePriority.P3 -> 3
            MessagePriority.P4 -> 4
            MessagePriority.P5 -> 5
        }
    }
}
