package com.resilia.app.data

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.TransitMetadata
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.hash.MessageContentHasher
import com.resilia.app.data.local.model.AckScope
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class MessageRepositoryTest {

    private lateinit var fakeDao: InMemoryMessageDao
    private lateinit var repository: MessageRepository

    @Before
    fun setUp() {
        fakeDao = InMemoryMessageDao()
        repository = MessageRepository(fakeDao)
    }

    @Test
    fun receivePeerPacket_storesAndIncrementsHopCount() = runTest {
        val packet = samplePacket(id = "550e8400-e29b-41d4-a716-446655440000", hopCount = 0)

        val result = repository.receivePeerPacket(
            packet = packet,
            fromPeerId = "android-peer-b",
            nowIso = "2026-10-25T16:00:00Z"
        )
        val stored = repository.getPacketById("550e8400-e29b-41d4-a716-446655440000")

        assertEquals(DeduplicationResult.ACCEPTED, result)
        assertNotNull(stored)
        assertEquals(1, stored?.transit?.hopCount)
    }

    @Test
    fun receiveDuplicatePacketWithSameContent_returnsAlreadyPresentAndKeepsMinHop() = runTest {
        val id = "550e8400-e29b-41d4-a716-446655440001"
        val firstCopy = samplePacket(id = id, hopCount = 3)
        val shorterRouteCopy = samplePacket(id = id, hopCount = 1)

        val firstResult = repository.receivePeerPacket(
            packet = firstCopy,
            fromPeerId = "peer-c",
            nowIso = "2026-10-25T16:00:00Z"
        )
        val secondResult = repository.receivePeerPacket(
            packet = shorterRouteCopy,
            fromPeerId = "peer-b",
            nowIso = "2026-10-25T16:01:00Z"
        )
        val stored = repository.getPacketById(id)

        assertEquals(DeduplicationResult.ACCEPTED, firstResult)
        assertEquals(DeduplicationResult.ALREADY_PRESENT, secondResult)
        assertEquals(2, stored?.transit?.hopCount)
    }

    @Test
    fun receivePacketWithSameIdAndDifferentContent_returnsIdConflictAndDoesNotOverwrite() = runTest {
        val id = "550e8400-e29b-41d4-a716-446655440002"
        val legitimate = samplePacket(id = id, description = "Reporte original")
        val tampered = samplePacket(id = id, description = "Reporte alterado")

        val firstResult = repository.receivePeerPacket(
            packet = legitimate,
            fromPeerId = "peer-a",
            nowIso = "2026-10-25T16:00:00Z"
        )
        val conflictResult = repository.receivePeerPacket(
            packet = tampered,
            fromPeerId = "peer-malicious",
            nowIso = "2026-10-25T16:02:00Z"
        )
        val stored = repository.getPacketById(id)

        assertEquals(DeduplicationResult.ACCEPTED, firstResult)
        assertEquals(DeduplicationResult.ID_CONFLICT, conflictResult)
        assertEquals("\"Reporte original\"", stored?.message?.payload?.get("description").toString())
    }

    @Test
    fun canonicalHash_isIndependentOfJsonPropertyOrder() {
        val payloadA = buildJsonObject {
            put("description", "Persona necesita asistencia")
            put("building", "Facultad FISI")
            put("floor", 3)
        }
        val payloadB = buildJsonObject {
            put("floor", 3)
            put("building", "Facultad FISI")
            put("description", "Persona necesita asistencia")
        }
        val msgA = samplePacket(id = "550e8400-e29b-41d4-a716-446655440099").message.copy(payload = payloadA)
        val msgB = samplePacket(id = "550e8400-e29b-41d4-a716-446655440099").message.copy(payload = payloadB)

        assertEquals(
            MessageContentHasher.computeContentHash(msgA),
            MessageContentHasher.computeContentHash(msgB)
        )
    }

    @Test
    fun ackNodeAndAckCentral_areTrackedIndependently() = runTest {
        val id = "550e8400-e29b-41d4-a716-446655440005"
        repository.storeLocalMessage(samplePacket(id = id), "2026-10-25T15:31:00Z")

        repository.recordDeliveryAck(
            messageId = id,
            scope = AckScope.ACK_NODE,
            receiverId = "resilia-unmsm-01",
            receiptId = "receipt-node-1",
            recordedAtIso = "2026-10-25T15:35:00Z"
        )

        val entity = fakeDao.getById(id)
        assertEquals(true, entity?.ackNode)
        assertEquals(false, entity?.ackCentral)
    }

    private fun samplePacket(
        id: String,
        hopCount: Int = 0,
        description: String = "Persona necesita asistencia"
    ): ResiliaPacket {
        return ResiliaPacket(
            message = ResiliaMessage(
                protocolVersion = 1,
                id = id,
                originId = "android-a-8f42",
                type = ResiliaMessageType.SOS,
                priority = MessagePriority.P1,
                createdAt = "2026-10-25T15:30:00Z",
                expiresAt = "2026-10-26T15:30:00Z",
                maxHops = 8,
                payload = buildJsonObject {
                    put("description", description)
                    put("building", "Facultad FISI")
                    put("floor", 3)
                },
                signature = null
            ),
            transit = TransitMetadata(hopCount = hopCount)
        )
    }

    private class InMemoryMessageDao : MessageDao {
        private val messages = linkedMapOf<String, MessageEntity>()
        private val events = mutableListOf<ReceiptEventEntity>()
        private val flow = MutableStateFlow<List<MessageEntity>>(emptyList())

        override suspend fun insertMessageIfAbsent(message: MessageEntity): Long {
            if (messages.containsKey(message.id)) return -1L
            messages[message.id] = message
            flow.value = messages.values.toList()
            return 1L
        }

        override suspend fun insertReceiptEvent(event: ReceiptEventEntity): Long {
            events.add(event.copy(eventId = (events.size + 1).toLong()))
            return events.size.toLong()
        }

        override suspend fun getById(id: String): MessageEntity? = messages[id]

        override fun observeAllMessages(): Flow<List<MessageEntity>> = flow
        override fun observeById(id: String) = observeAllMessages().map { rows -> rows.firstOrNull { it.id == id } }
        override fun observeVisibleMessages(owner: String) = observeAllMessages().map { rows ->
            rows.filter { it.originId == owner || it.receivedFrom != null }
        }
        override fun observeIncomingEmergencyIds(owner: String) = observeAllMessages().map { rows ->
            rows.filter { it.receivedFrom != null && it.originId != owner && it.type in setOf("NOTICE", "SOS", "INCIDENT") }
                .map { it.id }
        }

        override suspend fun getRelayableInventoryPage(
            nowIso: String,
            limit: Int,
            offset: Int
        ): List<MessageEntity> {
            return messages.values
                .filter { it.expiresAt > nowIso && it.minHopCount < it.maxHops }
                .sortedWith(compareBy<MessageEntity> { it.priorityRank }.thenBy { it.createdAt })
                .drop(offset)
                .take(limit)
        }

        override suspend fun getMessagesByIdsOrdered(requestedIds: List<String>): List<MessageEntity> {
            return messages.values
                .filter { it.id in requestedIds }
                .sortedWith(compareBy<MessageEntity> { it.priorityRank }.thenBy { it.createdAt })
        }

        override suspend fun getPendingForNodeBatch(nowIso: String, limit: Int): List<MessageEntity> {
            return messages.values.filter { !it.ackNode && it.expiresAt > nowIso }.take(limit)
        }

        override suspend fun getPendingForCentralBatch(nowIso: String, limit: Int): List<MessageEntity> {
            return messages.values.filter { !it.ackCentral && it.expiresAt > nowIso }.take(limit)
        }

        override suspend fun updateMinHopCountIfLower(id: String, newHopCount: Int): Int {
            val current = messages[id] ?: return 0
            if (newHopCount < current.minHopCount) {
                messages[id] = current.copy(minHopCount = newHopCount)
                return 1
            }
            return 0
        }

        override suspend fun incrementPeerAck(id: String): Int {
            val current = messages[id] ?: return 0
            messages[id] = current.copy(ackPeerCount = current.ackPeerCount + 1)
            return 1
        }

        override suspend fun markNodeAck(id: String): Int {
            val current = messages[id] ?: return 0
            messages[id] = current.copy(ackNode = true)
            return 1
        }

        override suspend fun markCentralAck(id: String): Int {
            val current = messages[id] ?: return 0
            messages[id] = current.copy(ackCentral = true)
            return 1
        }

        override suspend fun markExpiredMessages(nowIso: String): Int = 0

        override suspend fun getReceiptEventsForMessage(messageId: String): List<ReceiptEventEntity> {
            return events.filter { it.messageId == messageId }
        }
    }
}
