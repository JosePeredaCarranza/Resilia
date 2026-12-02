package com.resilia.app.domain

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.GeoCoordinates
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalCreationResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class CreateLocalMessageUseCaseTest {

    private val fixedNow = Instant.parse("2026-11-20T21:15:30.456Z")

    @Test
    fun `crea SOS offline con prioridad P1, hop 0, fecha UTC sin milisegundos y sin GPS falso`() = runBlocking {
        val fakeDao = FakeMessageDao()
        val repo = MessageRepository(fakeDao)
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-erick-01" })

        val result = useCase.execute(
            LocalCreationRequest.Sos(
                description = "Persona atrapada en segundo piso",
                building = "FISI",
                floor = 2,
                location = null
            ),
            now = fixedNow
        )

        assertTrue(result is LocalCreationResult.Success)
        val packet: ResiliaPacket = (result as LocalCreationResult.Success).packet
        assertEquals(1, packet.message.protocolVersion)
        assertEquals(ResiliaMessageType.SOS, packet.message.type)
        assertEquals(MessagePriority.P1, packet.message.priority)
        assertEquals("2026-11-20T21:15:30Z", packet.message.createdAt)
        assertEquals("2026-11-21T21:15:30Z", packet.message.expiresAt)
        assertEquals(0, packet.transit.hopCount)
        assertNull(packet.message.signature)
        assertEquals(JsonNull, packet.message.payload["location"])
        assertNotNull(fakeDao.savedEntity)
    }

    @Test
    fun `crea CHECK_IN urgente con prioridad P4 y coordenadas validas`() = runBlocking {
        val repo = MessageRepository(FakeMessageDao())
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-erick-01" })

        val result = useCase.execute(
            LocalCreationRequest.CheckIn(
                condition = "Necesito ayuda urgente",
                building = "Biblioteca Central",
                location = GeoCoordinates(-12.056, -77.084, 5.0)
            ),
            now = fixedNow
        )

        assertTrue(result is LocalCreationResult.Success)
        val msg = (result as LocalCreationResult.Success).packet.message
        assertEquals(ResiliaMessageType.CHECK_IN, msg.type)
        assertEquals(MessagePriority.P4, msg.priority)
        assertEquals("Necesito ayuda urgente", msg.payload["condition"]?.jsonPrimitive?.content)
    }

    @Test
    fun `rechaza descripcion vacia y coordenadas fuera de rango`() = runBlocking {
        val repo = MessageRepository(FakeMessageDao())
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-erick-01" })

        val emptyResult = useCase.execute(LocalCreationRequest.Sos(description = "   "), now = fixedNow)
        assertTrue(emptyResult is LocalCreationResult.ValidationError)

        val badGps = useCase.execute(
            LocalCreationRequest.Incident(
                description = "Bloqueo de via",
                location = GeoCoordinates(lat = 120.0, lon = -77.0)
            ),
            now = fixedNow
        )
        assertTrue(badGps is LocalCreationResult.ValidationError)
    }

    private class FakeMessageDao : MessageDao {
        var savedEntity: MessageEntity? = null

        override fun observeAllMessages(): Flow<List<MessageEntity>> = flowOf(listOfNotNull(savedEntity))
        override fun observeById(id: String) = observeAllMessages().map { rows -> rows.firstOrNull { it.id == id } }
        override fun observeVisibleMessages(owner: String) = observeAllMessages().map { rows ->
            rows.filter { it.originId == owner || it.receivedFrom != null }
        }
        override fun observeIncomingEmergencyIds(owner: String) = observeAllMessages().map { rows ->
            rows.filter { it.receivedFrom != null && it.originId != owner && it.type in setOf("NOTICE", "SOS", "INCIDENT") }
                .map { it.id }
        }
        override suspend fun getById(id: String): MessageEntity? = savedEntity?.takeIf { it.id == id }
        override suspend fun insertMessageIfAbsent(message: MessageEntity): Long {
            savedEntity = message
            return 1L
        }
        override suspend fun getRelayableInventoryPage(nowIso: String, limit: Int, offset: Int): List<MessageEntity> = emptyList()
        override suspend fun getPendingForNodeBatch(nowIso: String, limit: Int): List<MessageEntity> = emptyList()
        override suspend fun getPendingForCentralBatch(nowIso: String, limit: Int): List<MessageEntity> = emptyList()
        override suspend fun getMessagesByIdsOrdered(ids: List<String>): List<MessageEntity> = emptyList()
        override suspend fun updateMinHopCountIfLower(id: String, newHopCount: Int): Int = 1
        override suspend fun incrementPeerAck(id: String): Int = 1
        override suspend fun markNodeAck(id: String): Int = 1
        override suspend fun markCentralAck(id: String): Int = 1
        override suspend fun markExpiredMessages(nowIso: String): Int = 0
        override suspend fun insertReceiptEvent(event: ReceiptEventEntity): Long = 1L
        override suspend fun getReceiptEventsForMessage(messageId: String): List<ReceiptEventEntity> = emptyList()
        override suspend fun persistIncomingMessage(entity: MessageEntity, event: ReceiptEventEntity): DeduplicationResult {
            savedEntity = entity
            return DeduplicationResult.ACCEPTED
        }
    }
}
