package com.resilia.app.ui.home

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.model.LocalMessageStatus
import com.resilia.app.data.repository.StoredMessage
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal val byPriority = compareBy<StoredMessage> { it.message.priority.ordinal }
    .thenByDescending { Instant.parse(it.message.createdAt) }

internal fun homeMessages(messages: List<StoredMessage>, now: Instant): HomeMessages {
    val visible = messages.filter { it.status != LocalMessageStatus.REJECTED }
    val own = visible.filter { it.isLocalOrigin && it.message.type in reportTypes }
        .sortedWith(byPriority)
    val received = visible.filter {
        !it.isLocalOrigin && it.status != LocalMessageStatus.EXPIRED &&
            Instant.parse(it.message.expiresAt) > now
    }
    val currentCondition = own.filter {
        it.message.type == ResiliaMessageType.CHECK_IN &&
            it.status != LocalMessageStatus.EXPIRED && Instant.parse(it.message.expiresAt) > now
    }.maxByOrNull { Instant.parse(it.message.createdAt) }?.text("condition")

    return HomeMessages(
        notices = received.filter { it.message.type == ResiliaMessageType.NOTICE }
            .sortedWith(byPriority).map { it.toCard(now) },
        sent = own.map { it.toCard(now) },
        alerts = received.filter { it.message.type in alertTypes }
            .sortedWith(byPriority).map { it.toCard(now) },
        condition = currentCondition,
    )
}

private val reportTypes = setOf(
    ResiliaMessageType.SOS, ResiliaMessageType.INCIDENT, ResiliaMessageType.CHECK_IN,
)
private val alertTypes = setOf(ResiliaMessageType.SOS, ResiliaMessageType.INCIDENT)

private fun StoredMessage.text(key: String): String? =
    (message.payload[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

internal fun StoredMessage.toCard(now: Instant): HomeMessage {
    val createdAt = Instant.parse(message.createdAt)
    val description = text("description").orEmpty()
    val title = when (message.type) {
        ResiliaMessageType.SOS -> "SOS: $description"
        ResiliaMessageType.INCIDENT -> "Peligro: $description"
        ResiliaMessageType.CHECK_IN -> "Check-in: ${text("condition").orEmpty()}"
        ResiliaMessageType.REPORT_CONFIRMATION -> "Confirmación de reporte"
        ResiliaMessageType.DELIVERY_RECEIPT -> "Acuse de entrega"
        else -> text("title").orEmpty()
    }
    return HomeMessage(
        id = message.id,
        title = title,
        description = if (message.type == ResiliaMessageType.NOTICE) description
            else text("building").orEmpty(),
        urgency = when (message.priority) {
            MessagePriority.P1 -> MessageUrgency.HIGH
            MessagePriority.P2 -> MessageUrgency.MEDIUM
            else -> MessageUrgency.LOW
        },
        delivery = if (isLocalOrigin) deliveryLabels(now) else emptyList(),
        time = relativeTime(createdAt, now),
        origin = message.originId,
        isVerified = verificationStatus == "VERIFIED_AUTHORIZED",
        type = message.type,
        summary = if (message.type == ResiliaMessageType.CHECK_IN) text("condition").orEmpty() else description,
        createdAt = createdAt,
    )
}

private fun StoredMessage.deliveryLabels(now: Instant): List<String> = buildList {
    // ACK_NODE y ACK_CENTRAL son independientes; ninguno acredita atención del SOS.
    if (acknowledgedByNode) add("Recibido en nodo")
    if (acknowledgedByCentral) add("Recibido en central")
    if (peerAcknowledgements > 0) add("Enviado P2P")
    if (status == LocalMessageStatus.EXPIRED || Instant.parse(message.expiresAt) <= now) {
        add("Expirado")
    } else if (isEmpty()) {
        add("Pendiente")
    }
}

private fun relativeTime(created: Instant, now: Instant): String {
    if (created > now) return created.toString()
    val age = Duration.between(created, now)
    return when {
        age.toMinutes() < 1 -> "Hace menos de 1 min"
        age.toHours() < 1 -> "Hace ${age.toMinutes()} min"
        age.toDays() < 1 -> "Hace ${age.toHours()} h"
        else -> "Hace ${age.toDays()} d"
    }
}
