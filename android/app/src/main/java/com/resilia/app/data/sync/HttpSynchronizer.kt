package com.resilia.app.data.sync

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.PacketValidator
import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.auth.SessionRepository
import com.resilia.app.data.auth.LoginResponse
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.*
import com.resilia.app.data.local.model.*
import com.resilia.app.data.preferences.OfflinePreferencesStore
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.domain.trust.MobileTrustVerifier
import com.resilia.app.domain.trust.verificationFor
import com.resilia.app.ui.offline.OfflineResourceKind
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Room conserva los reintentos y el cursor; un error nunca borra mensajes ni cierra la sesión. */
class HttpSynchronizer(
    private val database: ResiliaDatabase,
    private val messages: MessageRepository,
    private val sessions: SessionRepository,
    private val api: NodeSyncApi,
    private val trust: MobileTrustVerifier,
    private val preferences: OfflinePreferencesStore,
    private val senderId: String,
    private val destination: String,
    private val clock: Clock = Clock.systemUTC(),
    private val scheduleUploadRetry: (Long) -> Unit = {},
) {
    private val uploads = Mutex()
    private val downloads = Mutex()
    private val dao = database.integrationDao()
    private val validator = PacketValidator(clock)
    private val sentHistory = SentHistorySync(database, messages, api, clock)

    suspend fun synchronize(force: Boolean = false): Result<Instant> {
        val session = try { sessions.restore() } catch (error: IOException) { return Result.failure(error) }
            ?: return Result.failure(IOException("Inicia sesión para sincronizar con el nodo."))
        return synchronize(session, force)
    }

    suspend fun synchronize(session: LoginResponse, force: Boolean = false): Result<Instant> {
        uploadPending(session, force).exceptionOrNull()?.let { return Result.failure(it) }
        return downloadUpdates(session)
    }

    suspend fun uploadPending(session: LoginResponse, force: Boolean = false): Result<Unit> = syncResult {
        uploads.withLock {
            ensureSession(session)
            try {
                if (force) dao.retryTransientNow(destination)
                upload(session)
            } finally {
                currentCoroutineContext().ensureActive()
                dao.nextNodeRetryAt(destination, nowIso())?.let(scheduleUploadRetry)
            }
        }
    }

    private suspend fun downloadUpdates(session: LoginResponse): Result<Instant> = syncResult {
        downloads.withLock {
            ensureSession(session)
            val stream = stream(session.user.id)
            val token = session.access_token
            val receiptRevision = sentHistory.download(token, session.user.id, "$stream|sent")
            refreshReceipts(token, session.user.id, stream, receiptRevision)
            if (preferences.isResourceEnabled(OfflineResourceKind.NOTICES)) download(token, stream)
            ensureSession(session)
            val now = clock.instant()
            database.withTransaction {
                val previous = dao.syncState(stream)
                dao.saveSyncState(SyncState(stream, previous?.cursor, now.toString()))
            }
            now
        }
    }

    private fun ensureSession(session: LoginResponse) {
        if (sessions.current.value?.access_token != session.access_token) throw IOException("La sesión cambió")
    }

    private suspend fun <T> syncResult(operation: suspend () -> T): Result<T> =
        try {
            Result.success(operation())
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            Result.failure(IOException(if (error is SyncHttpException) error.message
                else "No se pudo sincronizar con el Nodo UNMSM. Los mensajes siguen guardados.", error))
        }

    fun stream(owner: String) = "$destination|$owner|updates"

    private suspend fun upload(session: LoginResponse) {
        while (true) {
            ensureSession(session)
            val pending = dao.pendingForNode(destination, nowIso(), clock.millis())
            if (pending.isEmpty()) return
            val packets = pending.map(MessageMapper::toPacket)
            val batch = UploadBatch(batch_id = UUID.randomUUID().toString(), sender_id = senderId, messages = packets)
            val response = try { api.upload(session.access_token, batch) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                database.withTransaction { pending.forEach { scheduleRetry(it.id, null, false) } }
                throw error
            }
            currentCoroutineContext().ensureActive()
            database.withTransaction {
                response.results.forEach { result ->
                    val id = result.message_id!!
                    if (result.result == "REJECTED") {
                        scheduleRetry(id, result.reason, true)
                    } else {
                        messages.recordDeliveryAck(id, AckScope.ACK_NODE, response.receiver_id,
                            result.receipt_id, result.accepted_at!!)
                    }
                }
            }
        }
    }

    private fun nowIso() = clock.instant().truncatedTo(ChronoUnit.SECONDS).toString()

    private suspend fun scheduleRetry(id: String, reason: String?, rejected: Boolean) {
        val count = ((dao.attempt(id, destination)?.attempts ?: 0) + 1).coerceAtMost(20)
        val delay = (5_000L * (1L shl minOf(count - 1, 13))).coerceAtMost(6 * 60 * 60 * 1000L)
        dao.saveAttempt(SyncAttempt(id, destination, count, clock.millis() + delay, rejected, reason))
    }

    private suspend fun refreshReceipts(token: String, owner: String, stream: String, serverRevision: String?) {
        val receiptStream = "$stream|receipts"
        val localRevision = if (serverRevision == null) null else dao.receiptRevision()
        val current = localRevision?.let { "$serverRevision:$it" }
        val saved = dao.syncState(receiptStream)
        if (current != null && saved != null && saved.lastSuccess == current && saved.cursor == null) return
        var after = saved?.takeIf { current == null || it.lastSuccess == current }?.cursor.orEmpty()
        repeat(10) {
            val rows = dao.pendingReceipts(owner, after)
            if (rows.isEmpty()) {
                dao.saveSyncState(SyncState(receiptStream, null, current))
                return
            }
            val statuses = api.statuses(token, rows)
            currentCoroutineContext().ensureActive()
            database.withTransaction {
                statuses.forEach { status ->
                    listOfNotNull(status.node, status.central).forEach {
                        messages.recordDeliveryAck(status.message_id, AckScope.valueOf(it.scope),
                            it.receiver_id, it.receipt_id, it.accepted_at)
                    }
                }
                after = rows.last()
                dao.saveSyncState(SyncState(receiptStream, after, current))
            }
        }
    }

    private suspend fun download(token: String, stream: String) {
        var cursor = dao.syncState(stream)?.cursor
        var reset = false
        repeat(20) {
            val page = try { api.updates(token, cursor) }
            catch (error: SyncHttpException) {
                if (error.code != 400 || cursor == null || reset) throw error
                // El nodo pudo restaurar una copia anterior; se repite por UUID sin borrar Room.
                cursor = null
                reset = true
                return@repeat
            }
            currentCoroutineContext().ensureActive()
            database.withTransaction {
                page.items.forEach { packet ->
                    check(packet.message.type == ResiliaMessageType.NOTICE)
                    val rejection = validator.validate(packet, receivingPeer = false)
                    if (rejection != ProtocolRejectionReason.EXPIRED) {
                        check(rejection == null) { "Paquete HTTP inválido" }
                        val verification = trust.verificationFor(packet.message)
                        check(verification != SignatureVerification.INVALID_SIGNATURE)
                        val entity = MessageMapper.toEntity(packet, LocalMessageStatus.RECEIVED,
                            clock.instant().toString(), destination, false, incrementHop = false)
                        val event = ReceiptEventEntity(messageId = entity.id, ackScope = "RECEIVED_NODE",
                            receiverId = destination, receiptId = null, hopCount = entity.minHopCount,
                            recordedAt = clock.instant().toString())
                        val result = database.messageDao().persistIncomingMessage(entity, event)
                        check(result != DeduplicationResult.ID_CONFLICT)
                        if (result == DeduplicationResult.ACCEPTED) dao.setVerification(entity.id, verification.name)
                    }
                }
                dao.saveSyncState(SyncState(stream, page.next_cursor, dao.syncState(stream)?.lastSuccess))
            }
            cursor = page.next_cursor
            if (!page.has_more) return
        }
    }
}
