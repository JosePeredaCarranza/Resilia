package com.resilia.app.data

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.core.p2p.domain.ContentHasher
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.*
import com.resilia.app.data.auth.*
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.DatabaseMigrations
import com.resilia.app.data.p2p.RoomMessageStore
import com.resilia.app.data.preferences.EmergencyNotifications
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.data.preferences.OfflinePreferencesStore
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.data.sync.*
import com.resilia.app.domain.trust.InMemoryTrustedKeyStore
import com.resilia.app.domain.trust.MobileTrustVerifier
import com.resilia.app.ui.offline.OfflineResourceKind
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test

class MobileHttpSyncTest {
    private val owner = UUID.randomUUID().toString()
    private val session = LoginResponse("fixture-token", "bearer", null, AuthUser(owner, "fixture", "UNIVERSITY_USER"))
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
    fun reconnectOrManualSyncRetriesTransientFailuresImmediately() = retryTransientFailure(encounter = false)

    @Test
    fun nearbyNodeRetriesTransientFailureWithoutWaitingForInternet() = retryTransientFailure(encounter = true)

    private fun retryTransientFailure(encounter: Boolean) = runBlocking {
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
                if (encounter) {
                    sync.onNodeEncounter(session)
                    assertEquals(2, server.requestCount)
                    sync.onNodeEncounter(session)
                    assertEquals(2, server.requestCount)
                } else assertTrue(sync.synchronize(force = true).isSuccess)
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

    @Test
    fun newSosUploadsWhileHistoryIsDownloading() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        try {
            MockWebServer().use { server ->
                val historyStarted = CountDownLatch(1)
                val releaseHistory = CountDownLatch(1)
                val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                val sos = packet(ResiliaMessageType.SOS, now)
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val body = when (request.path?.substringBefore('?')) {
                            "/v1/mobile/sent" -> {
                                historyStarted.countDown()
                                releaseHistory.await(10, TimeUnit.SECONDS)
                                """{"protocol_version":1,"items":[],"next_cursor":"sent","has_more":false}"""
                            }
                            "/v1/messages/batch" -> {
                                val id = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["batch_id"]!!.jsonPrimitive.content
                                """{"protocol_version":1,"batch_id":"$id","receiver_id":"node","results":[{
                                    "message_id":"${sos.message.id}","result":"ACCEPTED","ack_scope":"ACK_NODE",
                                    "receipt_id":"${UUID.randomUUID()}","accepted_at":"$now"}]}"""
                            }
                            "/v1/mobile/message-status" -> """{"protocol_version":1,"items":[]}"""
                            else -> """{"protocol_version":1,"items":[],"next_cursor":"end","has_more":false}"""
                        }
                        return MockResponse().setBody(body)
                    }
                }
                val repo = MessageRepository(db.messageDao())
                val sync = synchronizer(db, repo, server)
                val history = async(Dispatchers.IO) { sync.synchronize() }
                try {
                    assertTrue(historyStarted.await(5, TimeUnit.SECONDS))
                    repo.storeLocalMessage(sos, now.toString())
                    assertTrue(sync.uploadPending(session).isSuccess)
                    assertTrue(db.messageDao().getById(sos.message.id)!!.ackNode)
                    assertFalse(history.isCompleted)
                } finally {
                    releaseHistory.countDown()
                }
                assertTrue(history.await().isSuccess)
            }
        } finally { db.close() }
    }

    @Test
    fun unchangedReceiptRevisionSkipsStatusUntilTheNodePublishesAChange() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        try {
            DatabaseMigrations.installMessageRevision(db.openHelper.writableDatabase)
            val revision = AtomicReference("0")
            val statusRequests = AtomicInteger()
            val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
            val sos = packet(ResiliaMessageType.SOS, now)
            val repository = MessageRepository(db.messageDao())
            repository.storeLocalMessage(sos, now.toString())
            db.messageDao().markNodeAck(sos.message.id)
            MockWebServer().use { server ->
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val body = when (request.path?.substringBefore('?')) {
                            "/v1/mobile/sent" ->
                                Json.encodeToString(SentResponse(1, emptyList(), "sent", false, revision.get()))
                            "/v1/mobile/message-status" -> {
                                statusRequests.incrementAndGet()
                                if (revision.get() == "0") """{"protocol_version":1,"items":[]}"""
                                else """{"protocol_version":1,"items":[{"message_id":"${sos.message.id}",
                                    "central":{"scope":"ACK_CENTRAL","receiver_id":"central",
                                    "receipt_id":"${UUID.randomUUID()}","accepted_at":"$now"}}]}"""
                            }
                            else -> """{"protocol_version":1,"items":[],"next_cursor":"end","has_more":false}"""
                        }
                        return MockResponse().setBody(body)
                    }
                }
                val sync = synchronizer(db, repository, server)
                repeat(2) { assertTrue(sync.synchronize().isSuccess) }
                assertEquals(1, statusRequests.get())
                revision.set(UUID.randomUUID().toString())
                assertTrue(sync.synchronize().isSuccess)
                assertEquals(2, statusRequests.get())
                assertTrue(db.messageDao().getById(sos.message.id)!!.ackCentral)
            }
        } finally { db.close() }
    }

    @Test
    fun transientUploadIsRearmedAtItsStoredDeadlineAfterAnEarlyRun() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        try {
            MockWebServer().use { server ->
                var now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                val clock = object : Clock() {
                    override fun getZone(): ZoneId = ZoneOffset.UTC
                    override fun withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
                    override fun instant() = now
                }
                val sos = packet(ResiliaMessageType.SOS, now)
                val repo = MessageRepository(db.messageDao())
                val scheduled = mutableListOf<Long>()
                val sync = synchronizer(db, repo, server, clock, { scheduled += it })
                repo.storeLocalMessage(sos, now.toString())
                server.enqueue(MockResponse().setResponseCode(503))
                assertTrue(sync.synchronize().isFailure)
                val retryAt = now.plusSeconds(5).toEpochMilli()
                assertEquals(listOf(retryAt), scheduled)

                now = now.plusSeconds(2)
                assertTrue(sync.uploadPending(session).isSuccess)
                assertEquals(1, server.requestCount)
                assertEquals(listOf(retryAt, retryAt), scheduled)

                now = Instant.ofEpochMilli(retryAt)
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val batchId = Json.parseToJsonElement(request.body.readUtf8()).jsonObject["batch_id"]!!.jsonPrimitive.content
                        return MockResponse().setBody("""{"protocol_version":1,"batch_id":"$batchId","receiver_id":"node",
                            "results":[{"message_id":"${sos.message.id}","result":"ACCEPTED","ack_scope":"ACK_NODE",
                            "receipt_id":"${UUID.randomUUID()}","accepted_at":"$now"}]}""")
                    }
                }
                assertTrue(sync.uploadPending(session).isSuccess)
                assertTrue(db.messageDao().getById(sos.message.id)!!.ackNode)
                assertEquals(2, server.requestCount)
                assertEquals(listOf(retryAt, retryAt), scheduled)
            }
        } finally { db.close() }
    }

    @Test
    fun communityAlertNotifiesAndNearbyCopyDoesNotNotifyAgain() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, ResiliaDatabase::class.java).build()
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
        val original = packet(ResiliaMessageType.SOS, now)
        val incoming = original.copy(message = original.message.copy(originId = UUID.randomUUID().toString()))
        val id = incoming.message.id
        try {
            MockWebServer().use { server ->
                val base = server.url("/").toString()
                val sync = CommunityAlertSync(db, NodeSyncApi(base), base.trimEnd('/'))
                val handled = Channel<List<Boolean>>(Channel.CONFLATED)
                val notifier = EmergencyNotifications(context, MobileSettingsStore(context))
                val job = launch {
                    notifier.observe(owner, flow {
                        sync.observeEmergencyNotices(owner).collect { notices ->
                            emit(notices)
                            handled.send(notices.filter { it.id == id }.map { it.isSummary })
                        }
                    })
                }
                try {
                    assertTrue(withTimeout(5_000) { handled.receive() }.isEmpty())
                    server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[{"report_id":"$id",
                        "type":"SOS","priority":"P1","published_at":"$now","expires_at":"${incoming.message.expiresAt}"}],
                        "next_cursor":"alerts","has_more":false}"""))
                    assertTrue(sync.synchronize(session))
                    assertEquals(listOf(true), withTimeout(5_000) { handled.receive() })
                    withTimeout(5_000) {
                        while (manager.activeNotifications.none { it.tag == id }) delay(25)
                    }
                    manager.cancel(id, 1002)
                    withTimeout(5_000) {
                        while (manager.activeNotifications.any { it.tag == id }) delay(25)
                    }

                    val hash = ContentHasher()
                    RoomMessageStore(db, MessageRepository(db.messageDao())).acceptIncoming(
                        incoming, hash.hash(incoming.message), hash.canonicalContent(incoming.message),
                        "nearby-phone", SignatureVerification.UNVERIFIED)
                    assertEquals(listOf(false, true), withTimeout(5_000) { handled.receive() })
                    assertTrue(manager.activeNotifications.none { it.tag == id })
                } finally { job.cancelAndJoin() }
            }
        } finally {
            manager.cancel(id, 1002)
            db.close()
        }
    }

    private fun synchronizer(
        db: ResiliaDatabase,
        repo: MessageRepository,
        server: MockWebServer,
        clock: Clock = Clock.systemUTC(),
        scheduleUploadRetry: (Long) -> Unit = {},
    ): HttpSynchronizer {
        val store = object : SessionStore {
            var state = SessionState(session)
            override suspend fun read() = state
            override suspend fun write(state: SessionState) { this.state = state }
        }
        return HttpSynchronizer(db, repo, SessionRepository(store, { _, _ -> session }, {}),
            NodeSyncApi(server.url("/").toString()), MobileTrustVerifier(InMemoryTrustedKeyStore()),
            preferences, "installation-fixture", server.url("/").toString().trimEnd('/'),
            clock, scheduleUploadRetry)
    }

    private fun packet(type: ResiliaMessageType, now: Instant) = ResiliaPacket(
        ResiliaMessage(1, UUID.randomUUID().toString(), owner, type, MessagePriority.P1, now.toString(),
            now.plusSeconds(3600).toString(), 8, buildJsonObject {
                put("title", "Aviso de prueba"); put("description", "Fixture de integración")
            }, null), TransitMetadata(0))
}
