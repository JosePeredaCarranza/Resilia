package com.resilia.app.data.sync

import androidx.room.withTransaction
import com.resilia.app.core.p2p.domain.PacketValidator
import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.p2p.ReceiptProcessor
import com.resilia.app.data.auth.SessionRepository
import com.resilia.app.data.auth.LoginResponse
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.entity.*
import com.resilia.app.data.local.model.*
import com.resilia.app.data.preferences.OfflinePreferencesStore
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.domain.trust.MobileTrustVerifier
import com.resilia.app.domain.trust.TrustedPublicKey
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
import kotlinx.coroutines.flow.flow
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
    private val installTrust: (suspend (List<TrustedPublicKey>) -> Unit)? = null,
    private val requestPhotos: (suspend (String, Boolean) -> Unit)? = null,
    private val renewNearby: (suspend (LoginResponse) -> Unit)? = null,
    private val deliver: suspend (LoginResponse, UploadBatch) -> UploadResponse =
        { session, batch -> api.upload(session.access_token, batch) },
) {
    private val uploads = Mutex()
    private val downloads = Mutex()
    private val dao = database.integrationDao()
    private val validator = PacketValidator(clock)
    private val sentHistory = SentHistorySync(database, messages, api, clock)
    private val central = CentralUpload(database, messages, senderId, clock)

    suspend fun synchronize(force: Boolean = false): Result<Instant> {
        val session = try { sessions.restore() } catch (error: IOException) { return Result.failure(error) }
            ?: return Result.failure(IOException("Inicia sesión para sincronizar con el nodo."))
        return synchronize(session, force)
    }

    suspend fun synchronize(session: LoginResponse, force: Boolean = false): Result<Instant> {
        uploadPending(session, force).exceptionOrNull()?.let { return Result.failure(it) }
        return downloadUpdates(session)
    }

    /**
     * Envía los reportes sin esperar a que termine la descarga del historial. Si el Nodo falla y
     * hay un permiso válido, intenta la ruta de respaldo a la central.
     *
     * @param session Sesión con la que se autoriza el envío.
     * @param force Indica si se deben adelantar los reintentos por fallos temporales.
     * @return El resultado de la ronda de envío al Nodo.
     */
    suspend fun uploadPending(session: LoginResponse, force: Boolean = false): Result<Unit> = syncResult {
        uploads.withLock {
            ensureSession(session)
            try {
                if (force) dao.retryTransientNow(destination)
                upload(session)
            } catch (error: IOException) {
                val current = sessions.current.value
                val access = current?.centralAccess
                if (current?.access_token == session.access_token && access != null &&
                    (error !is SyncHttpException || error.code >= 500)) {
                    try { central.send(session.user.id, access) } catch (_: IOException) {
                        // El reintento al Nodo sigue pendiente y Room conserva los originales.
                    }
                }
                throw error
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
            val history = sentHistory.download(token, session.user.id, "$stream|sent")
            if (history != null) requestPhotos?.invoke(session.user.id, history.photos)
            history?.trust_revision?.let { refreshTrust(session, it) }
            if (history?.nearby_auth == true) renewNearby?.invoke(session)
            val grant = sessions.current.value?.centralAccess
            if (history?.central_route == true && (grant?.expires_at ?: 0) < clock.instant().epochSecond + 86_400) {
                try { sessions.saveCentralAccess(session, api.centralAccess(token)) }
                catch (_: IOException) { /* La central es opcional para completar la sincronización del Nodo. */ }
            } else if (history != null && !history.central_route && grant != null) {
                sessions.saveCentralAccess(session, null)
            }
            refreshReceipts(token, session.user.id, stream, history?.receipt_revision)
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

    private suspend fun refreshTrust(session: LoginResponse, revision: String) {
        val install = installTrust ?: return
        val keyStream = "$destination|trust"
        if (dao.syncState(keyStream)?.cursor == revision) return
        try {
            val keys = api.trustedKeys(session.access_token, revision)
            ensureSession(session)
            install(keys)
            dao.saveSyncState(SyncState(keyStream, revision, null))
        } catch (_: IOException) {
            // La última lista confiable queda disponible durante un corte.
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

    /** Al detectar el Nodo, adelanta solo los pendientes con fallo temporal. */
    internal suspend fun onNodeEncounter(session: LoginResponse): Result<Unit> = syncResult {
        if (dao.nextNodeRetryAt(destination, nowIso()) != null) {
            uploadPending(session, force = true).getOrThrow()
        }
    }

    fun observeAttempt(id: String) = dao.observeAttempt(id, destination)

    /**
     * Consulta el estado de atención del reporte y lo conserva en el teléfono.
     *
     * @param id Identificador del reporte cuyo estado de atención se quiere consultar.
     * @return Un flujo con el estado local, si existe, y después con la respuesta del Nodo, si está
     *     disponible.
     */
    fun observeAttention(id: String) = flow {
        val session = sessions.current.value ?: return@flow
        val key = "$destination|${session.user.id}|attention|$id"
        val saved = dao.syncState(key)
        saved?.cursor?.let { emit(ReportAttention(it, saved.lastSuccess)) }
        try {
            val fresh = api.attention(session.access_token, id)
            ensureSession(session)
            dao.saveSyncState(SyncState(key, fresh.state, fresh.updated_at))
            emit(fresh)
        } catch (_: IOException) {
            // El estado previo sigue disponible durante un corte.
        }
    }

    /**
     * Si un reporte propio todavía se puede enviar y el fallo fue temporal, intenta enviarlo sin
     * esperar al próximo reintento automático. Si el Nodo sigue sin responder, el reporte queda
     * guardado en el teléfono.
     *
     * @param id Identificador del reporte propio que se quiere reintentar.
     * @return El resultado de la ronda de envío al Nodo. El acuse indica si el Nodo recibió ese
     *     reporte.
     */
    suspend fun retryReport(id: String): Result<Unit> {
        val session = sessions.current.value ?: return Result.failure(IOException("Inicia sesión para enviar."))
        return syncResult {
            dao.releaseRetry(id, destination, session.user.id, nowIso())
            uploadPending(session).getOrThrow()
        }
    }

    private suspend fun upload(session: LoginResponse) {
        while (true) {
            ensureSession(session)
            val pending = dao.pendingForNode(destination, nowIso(), clock.millis())
            if (pending.isEmpty()) return
            val packets = pending.map(MessageMapper::toPacket)
            val batch = UploadBatch(batch_id = UUID.randomUUID().toString(), sender_id = senderId, messages = packets)
            val response = try { deliver(session, batch) }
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
        val now = clock.millis()
        dao.saveAttempt(SyncAttempt(id, destination, count, now + delay, rejected, reason, now))
    }

    /**
     * Consulta si la central ya confirmó los reportes que recibió el Nodo. Recuerda hasta dónde
     * avanzó para continuar en la siguiente sincronización.
     *
     * @param token Acceso de la cuenta para consultar sus confirmaciones.
     * @param owner Cuenta propietaria de los reportes que se consultan.
     * @param stream Identificador del historial cuya posición se guarda.
     * @param serverRevision Versión de las confirmaciones que anuncia el Nodo, si la ofrece.
     */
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
                    storeProofs(status)
                }
                after = rows.last()
                dao.saveSyncState(SyncState(receiptStream, after, current))
            }
        }
    }

    private suspend fun storeProofs(status: OwnStatus) {
        val processor = ReceiptProcessor(database, messages)
        for (proof in status.proofs.take(2)) {
            val message = proof.message
            if (message.type != ResiliaMessageType.DELIVERY_RECEIPT ||
                validator.validate(proof, receivingPeer = false) != null ||
                trust.verificationFor(message) != SignatureVerification.VERIFIED_AUTHORIZED ||
                (message.payload["message_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content != status.message_id) continue
            val entity = MessageMapper.toEntity(proof, LocalMessageStatus.RECEIVED, nowIso(), destination,
                isLocalOrigin = false, incrementHop = false).copy(verificationStatus = SignatureVerification.VERIFIED_AUTHORIZED.name)
            if (database.messageDao().insertMessageIfAbsent(entity) != -1L) processor.applyAuthorized(message)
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
                        if (verification == SignatureVerification.INVALID_SIGNATURE) return@forEach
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
