package com.resilia.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.DeduplicationResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageDaoTest {

    private lateinit var database: ResiliaDatabase
    private lateinit var messageDao: MessageDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        messageDao = database.messageDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun persistIncomingMessage_acceptsNewAndDeduplicatesIdenticalHash() = runBlocking {
        val message = createSampleEntity(
            id = "550e8400-e29b-41d4-a716-446655440000",
            contentHash = "a".repeat(64),
            hopCount = 2
        )
        val firstEvent = ReceiptEventEntity(
            messageId = message.id,
            ackScope = "ACK_PEER",
            receiverId = "android-b",
            receiptId = null,
            hopCount = 2,
            recordedAt = "2026-10-25T15:31:00Z"
        )
        val secondCopy = message.copy(minHopCount = 1)
        val secondEvent = firstEvent.copy(receiverId = "android-c", hopCount = 1)

        val firstResult = messageDao.persistIncomingMessage(message, firstEvent)
        val secondResult = messageDao.persistIncomingMessage(secondCopy, secondEvent)
        val stored = messageDao.getById(message.id)
        val events = messageDao.getReceiptEventsForMessage(message.id)

        assertEquals(DeduplicationResult.ACCEPTED, firstResult)
        assertEquals(DeduplicationResult.ALREADY_PRESENT, secondResult)
        assertNotNull(stored)
        assertEquals(1, stored?.minHopCount)
        assertEquals(2, events.size)
    }

    @Test
    fun persistIncomingMessage_rejectsSameUuidWithDifferentContentHash() = runBlocking {
        val original = createSampleEntity(
            id = "550e8400-e29b-41d4-a716-446655440010",
            contentHash = "b".repeat(64),
            payloadJson = "{\"description\":\"Original\"}"
        )
        val conflicting = original.copy(
            contentHash = "c".repeat(64),
            payloadJson = "{\"description\":\"Alterado\"}"
        )
        val event = ReceiptEventEntity(
            messageId = original.id,
            ackScope = "ACK_PEER",
            receiverId = "android-b",
            receiptId = null,
            hopCount = 1,
            recordedAt = "2026-10-25T15:31:00Z"
        )

        val firstResult = messageDao.persistIncomingMessage(original, event)
        val secondResult = messageDao.persistIncomingMessage(conflicting, event)
        val stored = messageDao.getById(original.id)

        assertEquals(DeduplicationResult.ACCEPTED, firstResult)
        assertEquals(DeduplicationResult.ID_CONFLICT, secondResult)
        assertEquals("{\"description\":\"Original\"}", stored?.payloadJson)
    }

    @Test
    fun getRelayableInventoryPage_ordersByPriorityAndRespectsHopLimit() = runBlocking {
        val p3Message = createSampleEntity(
            id = "550e8400-e29b-41d4-a716-446655440021",
            priority = "P3",
            priorityRank = 3,
            hopCount = 1,
            maxHops = 8
        )
        val p1Message = createSampleEntity(
            id = "550e8400-e29b-41d4-a716-446655440022",
            priority = "P1",
            priorityRank = 1,
            hopCount = 1,
            maxHops = 8
        )
        val exhaustedHopsMessage = createSampleEntity(
            id = "550e8400-e29b-41d4-a716-446655440023",
            priority = "P1",
            priorityRank = 1,
            hopCount = 8,
            maxHops = 8
        )

        messageDao.insertMessageIfAbsent(p3Message)
        messageDao.insertMessageIfAbsent(p1Message)
        messageDao.insertMessageIfAbsent(exhaustedHopsMessage)

        val inventory = messageDao.getRelayableInventoryPage(
            nowIso = "2026-10-25T16:00:00Z",
            limit = 50,
            offset = 0
        )

        assertEquals(2, inventory.size)
        assertEquals(p1Message.id, inventory[0].id)
        assertEquals(p3Message.id, inventory[1].id)
    }

    private fun createSampleEntity(
        id: String,
        contentHash: String = "f".repeat(64),
        priority: String = "P1",
        priorityRank: Int = 1,
        hopCount: Int = 1,
        maxHops: Int = 8,
        payloadJson: String = "{\"description\":\"SOS FISI\"}"
    ): MessageEntity {
        return MessageEntity(
            id = id,
            protocolVersion = 1,
            originId = "android-a-8f42",
            type = "SOS",
            priority = priority,
            priorityRank = priorityRank,
            createdAt = "2026-10-25T15:30:00Z",
            expiresAt = "2026-10-26T15:30:00Z",
            maxHops = maxHops,
            payloadJson = payloadJson,
            signatureJson = null,
            contentHash = contentHash,
            minHopCount = hopCount,
            localStatus = "RECEIVED",
            receivedAt = "2026-10-25T15:31:00Z",
            receivedFrom = "android-peer-1"
        )
    }
}
