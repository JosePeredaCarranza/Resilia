package com.resilia.app.domain.trust

import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.SignatureAlgorithm
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import java.security.PublicKey
import java.util.Base64

enum class TrustVerificationStatus {
    UNSIGNED,
    VERIFIED,
    UNVERIFIED_KEY,
    INVALID_SIGNATURE
}

data class TrustedKeyEntry(
    val keyId: String,
    val publicKey: PublicKey,
    val issuerRole: String,
    val revoked: Boolean = false,
    val allowedTypes: Set<ResiliaMessageType> = emptySet(),
    val allowedReceiptScopes: Set<String> = emptySet(),
)

interface TrustedKeyStore {
    fun findActiveKey(keyId: String): TrustedKeyEntry?
}

class InMemoryTrustedKeyStore(
    entries: List<TrustedKeyEntry> = emptyList()
) : TrustedKeyStore {
    private val keysById = entries.associateBy { it.keyId }.toMutableMap()

    override fun findActiveKey(keyId: String): TrustedKeyEntry? =
        keysById[keyId]?.takeIf { !it.revoked }

    fun registerKey(entry: TrustedKeyEntry) {
        keysById[entry.keyId] = entry
    }

    fun revokeKey(keyId: String) {
        keysById[keyId]?.let { keysById[keyId] = it.copy(revoked = true) }
    }

    companion object {
        fun publicKeyFromRaw32Bytes(raw32Bytes: ByteArray): PublicKey {
            require(raw32Bytes.size == 32) { "Una clave pública Ed25519 debe tener 32 bytes" }
            return Ed25519Verification.publicKey(raw32Bytes)
        }
    }
}

class MobileTrustVerifier(
    private val keyStore: TrustedKeyStore
) {

    fun verify(message: ResiliaMessage): TrustVerificationStatus = check(message).first

    /**
     * Comprueba por separado si la firma es válida y si la clave tiene permiso para emitir ese
     * aviso o comprobante.
     *
     * @param message Mensaje cuya firma y permiso de emisión se quieren comprobar.
     * @return El estado de la firma y un valor que indica si la clave tiene permiso para emitir el
     *     mensaje.
     */
    internal fun check(message: ResiliaMessage): Pair<TrustVerificationStatus, Boolean> {
        val signature = message.signature ?: return TrustVerificationStatus.UNSIGNED to false

        if (signature.algorithm != SignatureAlgorithm.ED25519) {
            return TrustVerificationStatus.INVALID_SIGNATURE to false
        }

        val sigBytes = decodeBase64UrlStrict(signature.value)
            ?: return TrustVerificationStatus.INVALID_SIGNATURE to false

        if (sigBytes.size != ED25519_SIGNATURE_BYTES) {
            return TrustVerificationStatus.INVALID_SIGNATURE to false
        }

        val trustedKey = keyStore.findActiveKey(signature.keyId)
            ?: return TrustVerificationStatus.UNVERIFIED_KEY to false

        val canonicalBytes = canonicalBytesWithoutSignature(message)

        val verified = runCatching { Ed25519Verification.verify(trustedKey.publicKey, sigBytes, canonicalBytes) }.getOrDefault(false)
        if (!verified) return TrustVerificationStatus.INVALID_SIGNATURE to false
        return TrustVerificationStatus.VERIFIED to permitsInstitutionalMessage(message, trustedKey)
    }

    /**
     * Un aviso o comprobante es oficial si la firma es válida y la clave tiene permiso para
     * emitirlo.
     *
     * @param message Mensaje que se quiere comprobar.
     * @return `true` si es un aviso o comprobante con firma válida y una clave autorizada.
     */
    fun isAuthorizedInstitutionalMessage(message: ResiliaMessage): Boolean = check(message).second

    private fun permitsInstitutionalMessage(message: ResiliaMessage, key: TrustedKeyEntry): Boolean {
        val requiresAuthority = message.type == ResiliaMessageType.NOTICE ||
                message.type == ResiliaMessageType.DELIVERY_RECEIPT
        if (!requiresAuthority) return false
        if (message.type !in key.allowedTypes) return false
        if (message.type == ResiliaMessageType.DELIVERY_RECEIPT) {
            val scope = (message.payload["scope"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            if (scope !in key.allowedReceiptScopes) return false
        }
        return true
    }

    fun canonicalBytesWithoutSignature(message: ResiliaMessage): ByteArray {
        val unsignedMessage = message.copy(signature = null)
        val jsonObject = Json.encodeToJsonElement(unsignedMessage) as JsonObject
        val withoutSigField = JsonObject(jsonObject.filterKeys { it != "signature" })
        return JcsCanonicalizer.canonicalize(withoutSigField).toByteArray(Charsets.UTF_8)
    }

    private fun decodeBase64UrlStrict(value: String): ByteArray? {
        if (value.isBlank() || !BASE64_URL_REGEX.matches(value)) return null
        return runCatching { Base64.getUrlDecoder().decode(value).takeIf {
            Base64.getUrlEncoder().withoutPadding().encodeToString(it) == value
        } }.getOrNull()
    }

    companion object {
        private const val ED25519_SIGNATURE_BYTES = 64
        private val BASE64_URL_REGEX = Regex("^[A-Za-z0-9_-]+$")
    }
}
