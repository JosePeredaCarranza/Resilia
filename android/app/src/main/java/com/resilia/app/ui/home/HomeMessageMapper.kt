package com.resilia.app.ui.home

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.model.LocalMessageStatus
import com.resilia.app.data.local.entity.CommunityAlertEntity
import com.resilia.app.data.repository.StoredMessage
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal val byPriority = compareBy<StoredMessage> { it.message.priority.ordinal }
    .thenByDescending { it.createdAt }

/**
 * Organiza los avisos, envíos propios y alertas recibidas en las pestañas de Inicio. Los reportes
 * propios siguen en el historial cuando vencen.
 *
 * @param messages Mensajes de la cuenta disponibles en el teléfono.
 * @param now Hora para revisar la vigencia y calcular cuánto tiempo pasó.
 * @param communityAlerts Resúmenes de alertas que llegaron a través del Nodo.
 * @return Los avisos, envíos propios, alertas y estado personal que muestra Inicio.
 */
internal fun homeMessages(
    messages: List<StoredMessage>,
    now: Instant,
    communityAlerts: List<CommunityAlertEntity> = emptyList(),
): HomeMessages {
    val visible = messages.filter { it.status != LocalMessageStatus.REJECTED }
    val own = visible.filter { it.isLocalOrigin && it.message.type in reportTypes }
        .sortedWith(byPriority)
    val received = visible.filter {
        !it.isLocalOrigin && it.status != LocalMessageStatus.EXPIRED &&
            it.expiresAt > now
    }
    val currentCondition = own.asSequence().filter {
        it.message.type == ResiliaMessageType.CHECK_IN &&
            it.status != LocalMessageStatus.EXPIRED && it.expiresAt > now
    }.maxByOrNull { it.createdAt }?.text("condition")

    return HomeMessages(
        notices = received.filter { it.message.type == ResiliaMessageType.NOTICE }
            .sortedWith(byPriority).map { it.toCard(now) },
        sent = own.map { it.toCard(now) },
        alerts = alertCards(visible, received, communityAlerts, now),
        condition = currentCondition,
    )
}

private val reportTypes = setOf(
    ResiliaMessageType.SOS, ResiliaMessageType.INCIDENT, ResiliaMessageType.CHECK_IN,
)
private val alertTypes = setOf(ResiliaMessageType.SOS, ResiliaMessageType.INCIDENT)

/**
 * Une las alertas de Nearby con los resúmenes del Nodo. Si ya existe el paquete completo, muestra
 * ese en lugar del resumen.
 *
 * @param visible Mensajes guardados cuyos identificadores sirven para evitar duplicados.
 * @param received Mensajes recibidos que todavía están vigentes.
 * @param community Resúmenes de alertas que entregó el Nodo.
 * @param now Hora para descartar resúmenes vencidos.
 * @return Las tarjetas de alertas ordenadas por prioridad y, en caso de empate, por fecha.
 */
private fun alertCards(
    visible: List<StoredMessage>,
    received: List<StoredMessage>,
    community: List<CommunityAlertEntity>,
    now: Instant,
): List<HomeMessage> {
    val existingIds = visible.mapTo(mutableSetOf()) { it.message.id }
    val nearby = received.filter { it.message.type in alertTypes }.map { it.message.priority to it.toCard(now) }
    val fromNode = community.filter { it.reportId !in existingIds && Instant.parse(it.expiresAt) > now }.map {
        val priority = MessagePriority.valueOf(it.priority)
        val type = ResiliaMessageType.valueOf(it.type)
        val time = Instant.parse(it.publishedAt)
        priority to HomeMessage(
            id = it.reportId,
            title = if (type == ResiliaMessageType.SOS) "Alerta SOS" else "Reporte de peligro",
            description = "Reporte comunitario recibido por el Nodo",
            urgency = priority.urgency(),
            delivery = emptyList(),
            time = relativeTime(time, now),
            origin = "Nodo RESILIA",
            type = type,
            createdAt = time,
            canOpenDetails = false,
        )
    }
    return (nearby + fromNode)
        .sortedWith(compareBy<Pair<MessagePriority, HomeMessage>> { it.first.ordinal }
            .thenByDescending { it.second.createdAt })
        .map { it.second }
}

private fun MessagePriority.urgency() = when (this) {
    MessagePriority.P1 -> MessageUrgency.HIGH
    MessagePriority.P2 -> MessageUrgency.MEDIUM
    else -> MessageUrgency.LOW
}

private fun StoredMessage.text(key: String): String? =
    (message.payload[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

internal fun StoredMessage.toCard(now: Instant): HomeMessage {
    val createdAt = this.createdAt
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
        urgency = message.priority.urgency(),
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
    if (status == LocalMessageStatus.EXPIRED || expiresAt <= now) {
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
