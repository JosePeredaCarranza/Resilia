package com.resilia.app.data.sync

import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.domain.trust.TrustedPublicKey
import com.resilia.app.p2p.transport.PeerEnrollment
import com.resilia.app.p2p.transport.PeerCertificate
import java.io.IOException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Serializable
data class UploadBatch(val protocol_version: Int = 1, val batch_id: String,
    val sender_id: String, val messages: List<ResiliaPacket>)
@Serializable
data class UploadResult(val message_id: String? = null, val result: String,
    val reason: String? = null, val ack_scope: String? = null,
    val receipt_id: String? = null, val accepted_at: String? = null)
@Serializable
data class UploadResponse(val protocol_version: Int, val batch_id: String,
    val receiver_id: String, val results: List<UploadResult>)
@Serializable
data class NodeReceipt(val scope: String, val receiver_id: String,
    val receipt_id: String, val accepted_at: String)
@Serializable
data class OwnStatus(val message_id: String, val node: NodeReceipt? = null,
    val central: NodeReceipt? = null, val central_state: String? = null, val central_reason: String? = null,
    val proofs: List<ResiliaPacket> = emptyList())
@Serializable
data class StatusResponse(val protocol_version: Int, val items: List<OwnStatus>)
@Serializable
private data class StatusRequest(val protocol_version: Int = 1, val message_ids: List<String>)
@Serializable
data class UpdatesResponse(val protocol_version: Int, val items: List<ResiliaPacket>,
    val next_cursor: String, val has_more: Boolean)

@Serializable
data class SentItem(val packet: ResiliaPacket, val node: NodeReceipt)

@Serializable
data class SentResponse(val protocol_version: Int, val items: List<SentItem>,
    val next_cursor: String, val has_more: Boolean, val receipt_revision: String? = null,
    val central_route: Boolean = false, val trust_revision: String? = null, val photos: Boolean = false,
    val nearby_auth: Boolean = false)

@Serializable
internal data class TrustManifest(val revision: String, val keys: List<TrustedPublicKey>)

@Serializable
data class ReportAttention(val state: String, val updated_at: String? = null)

@Serializable
data class CommunityAlert(val report_id: String, val type: String, val priority: String,
    val published_at: String, val expires_at: String)

@Serializable
data class CommunityAlertsResponse(val protocol_version: Int, val items: List<CommunityAlert>,
    val next_cursor: String, val has_more: Boolean)

class SyncHttpException(val code: Int) : IOException(
    if (code == 401 || code == 403) "El nodo no autorizó la sincronización; los datos siguen guardados."
    else "El nodo no pudo completar la sincronización (HTTP $code)."
)

/** El token solo se envía al nodo configurado; no se siguen redirecciones. */
class NodeSyncApi(
    baseUrl: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build(),
) {
    private val base = baseUrl.trimEnd('/')
    internal val encryptedTransport = base.toHttpUrlOrNull()?.isHttps == true
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    internal suspend fun uploadPhoto(token: String, reportId: String, jpeg: ByteArray) {
        requireResponse(encryptedTransport && isUuid4(reportId) && jpeg.size in 1..1024 * 1024)
        val request = Request.Builder().url(base + "/v1/reports/$reportId/photo")
            .header("Authorization", "Bearer $token").put(jpeg.toRequestBody("image/jpeg".toMediaType())).build()
        execute(request)
    }

    internal suspend fun attention(token: String, reportId: String): ReportAttention {
        requireResponse(isUuid4(reportId))
        val request = Request.Builder().url(base + "/v1/reports/$reportId/attention")
            .header("Authorization", "Bearer $token").get().build()
        val result = decode<ReportAttention>(execute(request))
        requireResponse(result.state in setOf("RECIBIDO", "EN_ATENCION", "RESUELTO") &&
            (result.updated_at == null || runCatching { Instant.parse(result.updated_at) }.isSuccess))
        return result
    }

    internal suspend fun trustedKeys(token: String, revision: String): List<TrustedPublicKey> {
        val url = (base + "/v1/mobile/trusted-keys").toHttpUrl()
        requireResponse(url.isHttps)
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        val manifest = decode<TrustManifest>(execute(request))
        requireResponse(manifest.revision == revision && manifest.keys.size <= 32)
        return manifest.keys
    }

    internal suspend fun enrollNearby(token: String, enrollment: PeerEnrollment): PeerCertificate {
        requireResponse(base.toHttpUrl().isHttps)
        return decode(post("/v1/mobile/peer-certificate", token, json.encodeToString(enrollment)))
    }

    /**
     * Envía un lote y comprueba que cada resultado corresponda al mensaje, al destino y al tipo de
     * acuse esperados.
     *
     * @param token Acceso autorizado para el destino del lote.
     * @param batch Paquetes que se quieren enviar juntos e identificador del lote.
     * @param scope Tipo de acuse esperado, del Nodo o de la central.
     * @param receiver Identificador del receptor, si debe ser uno en particular.
     * @return La respuesta validada del lote, con el resultado de cada mensaje.
     */
    suspend fun upload(
        token: String,
        batch: UploadBatch,
        scope: String = "ACK_NODE",
        receiver: String? = null,
    ): UploadResponse {
        val body = encodeUpload(batch)
        val reply = post("/v1/messages/batch", token, body.toRequestBody(mediaType))
        return validateUpload(batch, reply, scope, receiver)
    }

    /** El mismo acuse del Nodo debe corresponder al lote y a cada mensaje, sin importar el enlace. */
    internal fun validateUpload(
        batch: UploadBatch, reply: String, scope: String = "ACK_NODE", receiver: String? = null,
    ): UploadResponse {
        val response = decode<UploadResponse>(reply)
        requireResponse(response.protocol_version == 1 && response.batch_id == batch.batch_id &&
            response.receiver_id.isNotBlank() && response.receiver_id.length <= 128 &&
            (receiver == null || response.receiver_id == receiver) &&
            response.results.size == batch.messages.size)
        response.results.zip(batch.messages).forEach { (result, packet) ->
            requireResponse(result.message_id == packet.message.id)
            when (result.result) {
                "ACCEPTED", "ALREADY_PRESENT" -> {
                    requireResponse(result.ack_scope == scope)
                    validateReceipt(NodeReceipt(scope, response.receiver_id,
                        result.receipt_id ?: "", result.accepted_at ?: ""), scope)
                }
                "REJECTED" -> requireResponse(!result.reason.isNullOrBlank() && result.ack_scope == null)
                else -> throw IOException("Respuesta de lote inválida")
            }
        }
        return response
    }

    /**
     * Solicita al Nodo autorización para enviar reportes propios a la central.
     *
     * @param token Acceso de la cuenta para pedir autorización al Nodo.
     * @return El permiso temporal y la dirección de la central, o `null` si la ruta no está
     *     disponible.
     */
    internal suspend fun centralAccess(token: String): com.resilia.app.data.auth.CentralAccess? {
        val request = Request.Builder().url(base + "/v1/mobile/central-access")
            .header("Authorization", "Bearer $token").get().build()
        val result = try { decode<com.resilia.app.data.auth.CentralAccess>(execute(request)) }
            catch (error: SyncHttpException) {
                if (error.code == 404) return null
                throw error
            }
        val url = result.url.toHttpUrlOrNull() ?: throw IOException("Dirección central inválida")
        requireResponse(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
            url.query == null && url.fragment == null && result.receiver_id.length in 1..128 &&
            result.token.startsWith("rsl1.") && result.token.length <= 1024 &&
            result.expires_at > Instant.now().epochSecond)
        return result
    }

    suspend fun statuses(token: String, ids: List<String>): List<OwnStatus> {
        val page = decode<StatusResponse>(post("/v1/mobile/message-status", token,
            json.encodeToString(StatusRequest(message_ids = ids))))
        requireResponse(page.protocol_version == 1 && page.items.size <= ids.size &&
            page.items.map { it.message_id }.distinct().size == page.items.size)
        page.items.forEach {
            requireResponse(it.message_id in ids)
            it.node?.let { receipt -> validateReceipt(receipt, "ACK_NODE") }
            it.central?.let { receipt -> validateReceipt(receipt, "ACK_CENTRAL") }
        }
        return page.items
    }

    suspend fun updates(token: String, cursor: String?): UpdatesResponse {
        val page = decode<UpdatesResponse>(getPage("/v1/sync/updates", token, cursor))
        requireResponse(page.protocol_version == 1 && page.items.size <= 50 &&
            page.next_cursor.length in 1..1024 && (!page.has_more || page.next_cursor != cursor))
        return page
    }

    suspend fun sent(token: String, cursor: String?): SentResponse {
        val page = decode<SentResponse>(getPage("/v1/mobile/sent", token, cursor))
        val ids = page.items.map { it.packet.message.id }
        requireResponse(page.protocol_version == 1 && ids.size <= 50 && ids.distinct().size == ids.size &&
            page.next_cursor.length in 1..1024 && (!page.has_more || page.next_cursor != cursor))
        requireResponse(page.receipt_revision == null || page.receipt_revision == "0" || isUuid4(page.receipt_revision))
        page.items.forEach { validateReceipt(it.node, "ACK_NODE") }
        return page
    }

    suspend fun communityAlerts(token: String, cursor: String?, waitMillis: Int = 0): CommunityAlertsResponse {
        val page = decode<CommunityAlertsResponse>(getPage("/v1/sync/alerts", token, cursor, waitMillis))
        val ids = page.items.map { it.report_id }
        requireResponse(page.protocol_version == 1 && ids.size <= 50 && ids.distinct().size == ids.size &&
            page.next_cursor.length in 1..1024 && (!page.has_more || page.next_cursor != cursor))
        page.items.forEach {
            val validTimes = runCatching {
                Instant.parse(it.expires_at) > Instant.parse(it.published_at)
            }.getOrDefault(false)
            requireResponse(isUuid4(it.report_id) && it.type in setOf("SOS", "INCIDENT") &&
                it.priority in setOf("P1", "P2", "P3", "P4", "P5") && validTimes)
        }
        return page
    }

    private suspend fun getPage(path: String, token: String, cursor: String?, waitMillis: Int = 0): String {
        val url = (base + path).toHttpUrl().newBuilder().addQueryParameter("limit", "50")
        cursor?.let { url.addQueryParameter("cursor", it) }
        if (waitMillis > 0) url.addQueryParameter("wait_ms", waitMillis.toString())
        return execute(Request.Builder().url(url.build()).header("Authorization", "Bearer $token").get().build())
    }

    private suspend fun post(path: String, token: String, body: String): String =
        post(path, token, body.toRequestBody(mediaType))

    private suspend fun post(path: String, token: String, body: RequestBody): String =
        execute(Request.Builder().url(base + path).header("Authorization", "Bearer $token").post(body).build())

    private suspend fun execute(request: Request): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use {
                        if (!it.isSuccessful) throw SyncHttpException(it.code)
                        val source = it.body?.source() ?: throw IOException("Respuesta vacía del nodo")
                        source.request(512L * 1024 + 1)
                        val bytes = source.buffer.readByteArray(minOf(source.buffer.size, 512L * 1024 + 1))
                        requireResponse(bytes.size <= 512 * 1024)
                        Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                            .decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                    }
                    if (continuation.isActive) continuation.resume(text)
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }
        })
    }

    private inline fun <reified T> decode(text: String): T = try { json.decodeFromString<T>(text) }
        catch (error: Exception) { throw IOException("Respuesta de sincronización inválida", error) }

    companion object {
        private val uploadJson = Json { encodeDefaults = true }

        /** La API exige protocol_version incluso cuando coincide con el valor por defecto. */
        internal fun encodeUpload(batch: UploadBatch): ByteArray {
            val bytes = uploadJson.encodeToString(batch).toByteArray()
            requireResponse(bytes.size <= 256 * 1024)
            return bytes
        }

        fun validateReceipt(receipt: NodeReceipt, scope: String) {
            requireResponse(receipt.scope == scope && receipt.receiver_id.isNotBlank() &&
                receipt.receiver_id.length <= 128 && isUuid4(receipt.receipt_id) &&
                runCatching { Instant.parse(receipt.accepted_at) }.isSuccess)
        }
        private fun isUuid4(value: String) = runCatching {
            val id = UUID.fromString(value)
            id.version() == 4 && id.toString() == value.lowercase()
        }.getOrDefault(false)
        private fun requireResponse(condition: Boolean) {
            if (!condition) throw IOException("Respuesta de sincronización inválida")
        }
    }
}
