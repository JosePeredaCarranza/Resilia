package com.resilia.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.resilia.app.core.protocol.model.*
import com.resilia.app.data.auth.*
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.preferences.OfflinePreferencesStore
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.data.sync.*
import com.resilia.app.domain.trust.InMemoryTrustedKeyStore
import com.resilia.app.domain.trust.MobileTrustVerifier
import com.resilia.app.ui.offline.OfflineResourceKind
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test

class MobileHttpSyncTest {
    private val owner = UUID.randomUUID().toString()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val preferences = object : OfflinePreferencesStore {
        override val enabledResources = MutableStateFlow(OfflineResourceKind.entries.toSet())
        override fun isResourceEnabled(kind: OfflineResourceKind) = kind in enabledResources.value
        override fun setResourceEnabled(kind: OfflineResourceKind, enabled: Boolean) {
            enabledResources.value = if (enabled) enabledResources.value + kind else enabledResources.value - kind
        }
    }

    @Test
    fun uploadStoresOnlyValidatedAcksAndDownloadKeepsTheOriginalHopCount() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        MockWebServer().use { server ->
            try {
                server.start()
                val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                val local = packet(ResiliaMessageType.SOS, now)
                val notice = packet(ResiliaMessageType.NOTICE, now)
                val receipt = UUID.randomUUID().toString()
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val text = when (request.path?.substringBefore('?')) {
                            "/v1/mobile/sent" -> return MockResponse().setResponseCode(404)
                            "/v1/messages/batch" -> {
                                val batchId = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["batch_id"]!!.jsonPrimitive.content
                                """{"protocol_version":1,"batch_id":"$batchId","receiver_id":"node",
                                   "results":[{"message_id":"${local.message.id}","result":"ACCEPTED","ack_scope":"ACK_NODE",
                                   "receipt_id":"$receipt","accepted_at":"$now"}]}"""
                            }
                            "/v1/mobile/message-status" -> """{"protocol_version":1,"items":[{"message_id":"${local.message.id}",
                                "central":{"scope":"ACK_CENTRAL","receiver_id":"central","receipt_id":"$receipt","accepted_at":"$now"}}]}"""
                            else -> """{"protocol_version":1,"items":[${Json.encodeToString(notice)}],"next_cursor":"saved","has_more":false}"""
                        }
                        return MockResponse().setBody(text)
                    }
                }
                val repo = MessageRepository(db.messageDao())
                repo.storeLocalMessage(local, now.toString())
                val sync = synchronizer(db, repo, server)
                val result = sync.synchronize()
                assertTrue(result.exceptionOrNull()?.stackTraceToString(), result.isSuccess)
                val saved = db.messageDao().getById(local.message.id)!!
                assertTrue(saved.ackNode)
                assertTrue(saved.ackCentral)
                assertEquals(0, saved.ackPeerCount)
                assertEquals(0, db.messageDao().getById(notice.message.id)?.minHopCount)
                assertEquals("UNVERIFIED", db.messageDao().getById(notice.message.id)?.verificationStatus)
                assertEquals("saved", db.integrationDao().syncState(sync.stream(owner))?.cursor)
                assertTrue(sync.synchronize().isSuccess)
                assertEquals(1, db.messageDao().getReceiptEventsForMessage(saved.id).count { it.ackScope == "ACK_NODE" })
                assertEquals(1, db.messageDao().getReceiptEventsForMessage(saved.id).count { it.ackScope == "ACK_CENTRAL" })
            } finally { db.close() }
        }
    }

    @Test
    fun reconnectOrManualSyncRetriesTransientFailuresImmediately() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        MockWebServer().use { server ->
            try {
                server.start()
                val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                val packet = packet(ResiliaMessageType.SOS, now)
                val repo = MessageRepository(db.messageDao())
                repo.storeLocalMessage(packet, now.toString())
                val sync = synchronizer(db, repo, server)
                server.enqueue(MockResponse().setResponseCode(503))
                assertTrue(sync.synchronize().isFailure)
                assertFalse(db.messageDao().getById(packet.message.id)!!.ackNode)
                assertTrue(db.integrationDao().attempt(packet.message.id, server.url("/").toString().trimEnd('/'))!!.retryAt > now.toEpochMilli())
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val text = when (request.path?.substringBefore('?')) {
                            "/v1/messages/batch" -> {
                                val id = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["batch_id"]!!.jsonPrimitive.content
                                """{"protocol_version":1,"batch_id":"$id","receiver_id":"node","results":[{
                                    "message_id":"${packet.message.id}","result":"ALREADY_PRESENT","ack_scope":"ACK_NODE",
                                    "receipt_id":"${UUID.randomUUID()}","accepted_at":"$now"}]}"""
                            }
                            "/v1/mobile/message-status" -> """{"protocol_version":1,"items":[]}"""
                            else -> """{"protocol_version":1,"items":[],"next_cursor":"end","has_more":false}"""
                        }
                        return MockResponse().setBody(text)
                    }
                }
                assertTrue(sync.synchronize(force = true).isSuccess)
                assertTrue(db.messageDao().getById(packet.message.id)!!.ackNode)
            } finally { db.close() }
        }
    }

    @Test
    fun invalidPageRollsBackItsMessagesAndCursorTogether() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        MockWebServer().use { server ->
            try {
                server.start()
                val notice = packet(ResiliaMessageType.NOTICE, Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS))
                val conflict = notice.copy(message = notice.message.copy(payload = buildJsonObject {
                    put("title", "Conflicto"); put("description", "Contenido diferente")
                }))
                server.enqueue(MockResponse().setResponseCode(404))
                server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[${Json.encodeToString(notice)},
                    ${Json.encodeToString(conflict)}],"next_cursor":"bad","has_more":false}"""))
                val sync = synchronizer(db, MessageRepository(db.messageDao()), server)
                assertTrue(sync.synchronize().isFailure)
                assertNull(db.messageDao().getById(notice.message.id))
                assertNull(db.integrationDao().syncState(sync.stream(owner)))
                server.enqueue(MockResponse().setResponseCode(404))
                server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[${Json.encodeToString(notice)}],
                    "next_cursor":"good","has_more":false}"""))
                val result = sync.synchronize()
                assertTrue(result.exceptionOrNull()?.stackTraceToString(), result.isSuccess)
                assertNotNull(db.messageDao().getById(notice.message.id))
            } finally { db.close() }
        }
    }

    @Test
    fun cleanDeviceRestoresOwnExpiredReportOnlyOnceAndKeepsItsReceipt() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        try {
            MockWebServer().use { server ->
                server.start()
                val savedAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).minusSeconds(7200)
                val packet = packet(ResiliaMessageType.INCIDENT, savedAt)
                val nodeReceipt = NodeReceipt("ACK_NODE", "node", UUID.randomUUID().toString(), savedAt.toString())
                val sent = SentResponse(1, listOf(SentItem(packet, nodeReceipt)), "saved-sent", false)
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val body = when (request.path?.substringBefore('?')) {
                            "/v1/mobile/sent" -> Json.encodeToString(sent)
                            "/v1/mobile/message-status" -> """{"protocol_version":1,"items":[]}"""
                            "/v1/sync/updates" -> """{"protocol_version":1,"items":[],"next_cursor":"end","has_more":false}"""
                            else -> return MockResponse().setResponseCode(500)
                        }
                        return MockResponse().setBody(body)
                    }
                }
                val sync = synchronizer(db, MessageRepository(db.messageDao()), server)
                repeat(2) {
                    val result = sync.synchronize()
                    assertTrue(result.exceptionOrNull()?.stackTraceToString(), result.isSuccess)
                }
                val row = db.integrationDao().allMessages().single()
                assertEquals(packet.message.id, row.id)
                assertEquals("EXPIRED", row.localStatus)
                assertNull(row.receivedFrom)
                assertTrue(row.ackNode)
                assertFalse(row.ackCentral)
                assertEquals(nodeReceipt.receipt_id, db.messageDao().getReceiptEventsForMessage(row.id).single().receiptId)
            }
        } finally { db.close() }
    }

    private fun synchronizer(db: ResiliaDatabase, repo: MessageRepository, server: MockWebServer): HttpSynchronizer {
        val session = LoginResponse("fixture-token", "bearer", null, AuthUser(owner, "fixture", "UNIVERSITY_USER"))
        val store = object : SessionStore {
            var state = SessionState(session)
            override suspend fun read() = state
            override suspend fun write(state: SessionState) { this.state = state }
        }
        return HttpSynchronizer(db, repo, SessionRepository(store, { _, _ -> session }, {}),
            NodeSyncApi(server.url("/").toString()), MobileTrustVerifier(InMemoryTrustedKeyStore()),
            preferences, "installation-fixture", server.url("/").toString().trimEnd('/'))
    }

    private fun packet(type: ResiliaMessageType, now: Instant) = ResiliaPacket(
        ResiliaMessage(1, UUID.randomUUID().toString(), owner, type, MessagePriority.P1, now.toString(),
            now.plusSeconds(3600).toString(), 8, buildJsonObject {
                put("title", "Aviso de prueba"); put("description", "Fixture de integración")
            }, null), TransitMetadata(0))
}
