package com.resilia.app.data.sync

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.PacketValidator
import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.auth.SessionRepository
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
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
) {
    private val mutex = Mutex()
    private val dao = database.integrationDao()
    private val validator = PacketValidator(clock)
    private val sentHistory = SentHistorySync(database, messages, api, clock)

    suspend fun synchronize(force: Boolean = false): Result<Instant> = mutex.withLock {
        try {
            val session = sessions.restore() ?: throw IOException("Inicia sesión para sincronizar con el nodo.")
            val token = session.access_token
            val owner = session.user.id
            val stream = stream(owner)
            if (force) dao.retryTransientNow(destination)
            upload(token)
            sentHistory.download(token, owner, "$stream|sent")
            refreshReceipts(token, owner, stream)
            if (preferences.isResourceEnabled(OfflineResourceKind.NOTICES)) download(token, stream)
            currentCoroutineContext().ensureActive()
            val now = clock.instant()
            database.withTransaction {
                val previous = dao.syncState(stream)
                dao.saveSyncState(SyncState(stream, previous?.cursor, now.toString()))
            }
            Result.success(now)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            Result.failure(IOException(if (error is SyncHttpException) error.message
                else "No se pudo sincronizar con el Nodo UNMSM. Los mensajes siguen guardados.", error))
        }
    }

    fun stream(owner: String) = "$destination|$owner|updates"

    private suspend fun upload(token: String) {
        repeat(10) {
            val pending = dao.pendingForNode(destination, clock.instant().toString(), clock.millis())
            if (pending.isEmpty()) return
            val packets = pending.map(MessageMapper::toPacket)
            val batch = UploadBatch(batch_id = UUID.randomUUID().toString(), sender_id = senderId, messages = packets)
            check(Json.encodeToString(batch).toByteArray().size <= 256 * 1024)
            val response = try { api.upload(token, batch) }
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

    private suspend fun scheduleRetry(id: String, reason: String?, rejected: Boolean) {
        val count = ((dao.attempt(id, destination)?.attempts ?: 0) + 1).coerceAtMost(20)
        val delay = (30_000L * (1L shl minOf(count - 1, 10))).coerceAtMost(6 * 60 * 60 * 1000L)
        dao.saveAttempt(SyncAttempt(id, destination, count, clock.millis() + delay, rejected, reason))
    }

    private suspend fun refreshReceipts(token: String, owner: String, stream: String) {
        val receiptStream = "$stream|receipts"
        var after = dao.syncState(receiptStream)?.cursor.orEmpty()
        repeat(10) {
            val rows = dao.pendingReceipts(owner, after)
            if (rows.isEmpty()) {
                dao.saveSyncState(SyncState(receiptStream, null, null))
                return
            }
            val statuses = api.statuses(token, rows.map { it.id })
            currentCoroutineContext().ensureActive()
            database.withTransaction {
                statuses.forEach { status ->
                    listOfNotNull(status.node, status.central).forEach {
                        messages.recordDeliveryAck(status.message_id, AckScope.valueOf(it.scope),
                            it.receiver_id, it.receipt_id, it.accepted_at)
                    }
                }
                after = rows.last().id
                dao.saveSyncState(SyncState(receiptStream, after, null))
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
