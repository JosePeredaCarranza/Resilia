package com.resilia.app.ui.home

import com.resilia.app.core.protocol.model.*
import com.resilia.app.data.local.model.LocalMessageStatus
import com.resilia.app.data.repository.StoredMessage
import java.time.Instant
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class HomeMessageMapperTest {
    private val now = Instant.parse("2026-11-12T12:00:00Z")

    @Test
    fun tabsSeparateOwnReportsReceivedAlertsAndNotices() {
        val own = stored("own", ResiliaMessageType.SOS, local = true)
        val alert = stored("alert", ResiliaMessageType.INCIDENT)
        val notice = stored("notice", ResiliaMessageType.NOTICE)
        val receipt = stored("receipt", ResiliaMessageType.DELIVERY_RECEIPT, local = true)
        val result = homeMessages(listOf(own, alert, notice, receipt), now)

        assertEquals(listOf("own"), result.sent.map { it.id })
        assertEquals(listOf("alert"), result.alerts.map { it.id })
        assertEquals(listOf("notice"), result.notices.map { it.id })
    }

    @Test
    fun expiredIncomingAndRejectedMessagesAreExcludedButOwnHistoryRemains() {
        val expired = stored("expired", ResiliaMessageType.SOS, expiresAt = now.toString())
        val own = expired.copy(isLocalOrigin = true)
        val rejected = stored("rejected", ResiliaMessageType.NOTICE)
            .copy(status = LocalMessageStatus.REJECTED)

        val result = homeMessages(listOf(expired, own, rejected), now)

        assertTrue(result.alerts.isEmpty())
        assertTrue(result.notices.isEmpty())
        assertEquals(listOf("Expirado"), result.sent.single().delivery)
    }

    @Test
    fun receiptsRemainIndependentAndDoNotClaimTheEmergencyWasAttended() {
        val own = stored("own", ResiliaMessageType.SOS, local = true)
            .copy(acknowledgedByNode = true)
        assertEquals(listOf("Recibido en nodo"), homeMessages(listOf(own), now).sent.single().delivery)

        val central = own.copy(acknowledgedByNode = false, acknowledgedByCentral = true)
        assertEquals(listOf("Recibido en central"), homeMessages(listOf(central), now).sent.single().delivery)

        val all = own.copy(acknowledgedByCentral = true, peerAcknowledgements = 2)
        assertEquals(listOf("Recibido en nodo", "Recibido en central", "Enviado P2P"),
            homeMessages(listOf(all), now).sent.single().delivery)
    }

    @Test
    fun hopCountWithoutPeerAcknowledgementDoesNotClaimDelivery() {
        val own = stored("own", ResiliaMessageType.INCIDENT, local = true).copy(hopCount = 2)
        assertEquals(listOf("Pendiente"), homeMessages(listOf(own), now).sent.single().delivery)
    }

    @Test
    fun reportsAndAlertsPrioritizeUrgencyThenRecency() {
        val older = stored("older", ResiliaMessageType.SOS, createdAt = now.minusSeconds(300).toString())
        val recent = stored("recent", ResiliaMessageType.INCIDENT, createdAt = now.minusSeconds(60).toString())
        val sos = stored("sos", ResiliaMessageType.SOS, local = true, createdAt = now.minusSeconds(120).toString())
        val checkIn = stored("checkin", ResiliaMessageType.CHECK_IN, local = true, createdAt = now.toString())
        val result = homeMessages(listOf(checkIn, recent, older, sos,
            older.copy(isLocalOrigin = true), recent.copy(isLocalOrigin = true)), now)
        assertEquals(listOf("older", "recent"), result.alerts.map { it.id })
        assertEquals(listOf("sos", "older", "recent", "checkin"), result.sent.map { it.id })
        assertEquals(MessageUrgency.LOW, result.sent.last().urgency)
    }

    @Test
    fun profileHasNoDefaultHealthConditionAndDoesNotUseAnotherPhonesCheckIn() {
        assertNull(homeMessages(emptyList(), now).condition)
        val other = stored("other", ResiliaMessageType.CHECK_IN)
        assertNull(homeMessages(listOf(other), now).condition)
        val own = other.copy(isLocalOrigin = true)
        assertEquals("Necesito ayuda", homeMessages(listOf(own), now).condition)
        assertNull(homeMessages(listOf(own), now.plusSeconds(3600)).condition)
    }

    @Test
    fun cardsKeepActualPayloadTextAndDoNotInventDistances() {
        val alert = stored("alert", ResiliaMessageType.INCIDENT)
        val card = homeMessages(listOf(alert), now).alerts.single()
        assertEquals("Peligro: Descripción real", card.title)
        assertEquals("Biblioteca", card.description)
        assertEquals("Hace 2 min", card.time)
        assertTrue(card.delivery.isEmpty())
    }

    @Test
    fun creatingASosDoesNotReplaceTheCurrentCheckIn() {
        val checkIn = stored("checkin", ResiliaMessageType.CHECK_IN, local = true,
            createdAt = now.minusSeconds(300).toString())
        val sos = stored("sos", ResiliaMessageType.SOS, local = true)
        assertEquals("Necesito ayuda", homeMessages(listOf(checkIn, sos), now).condition)
    }

    private fun stored(
        id: String, type: ResiliaMessageType, local: Boolean = false,
        createdAt: String = now.minusSeconds(120).toString(),
        expiresAt: String = now.plusSeconds(3600).toString(),
    ) = StoredMessage(
        message = ResiliaMessage(1, id, "android-emisor", type,
            when (type) {
                ResiliaMessageType.SOS -> MessagePriority.P1
                ResiliaMessageType.INCIDENT -> MessagePriority.P2
                ResiliaMessageType.CHECK_IN -> MessagePriority.P4
                else -> MessagePriority.P3
            },
            createdAt, expiresAt, 8, buildJsonObject {
                put("title", "Título real")
                put("description", "Descripción real")
                put("building", "Biblioteca")
                put("condition", "Necesito ayuda")
            }, null),
        isLocalOrigin = local,
        status = if (local) LocalMessageStatus.PENDING else LocalMessageStatus.RECEIVED,
        hopCount = 0, peerAcknowledgements = 0,
        acknowledgedByNode = false, acknowledgedByCentral = false,
    )
}
