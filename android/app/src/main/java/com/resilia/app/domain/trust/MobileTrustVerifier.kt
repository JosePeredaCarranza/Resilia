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

    fun verify(message: ResiliaMessage): TrustVerificationStatus {
        val signature = message.signature ?: return TrustVerificationStatus.UNSIGNED

        if (signature.algorithm != SignatureAlgorithm.ED25519) {
            return TrustVerificationStatus.INVALID_SIGNATURE
        }

        val sigBytes = decodeBase64UrlStrict(signature.value)
            ?: return TrustVerificationStatus.INVALID_SIGNATURE

        if (sigBytes.size != ED25519_SIGNATURE_BYTES) {
            return TrustVerificationStatus.INVALID_SIGNATURE
        }

        val trustedKey = keyStore.findActiveKey(signature.keyId)
            ?: return TrustVerificationStatus.UNVERIFIED_KEY

        val canonicalBytes = canonicalBytesWithoutSignature(message)

        return try {
            if (Ed25519Verification.verify(trustedKey.publicKey, sigBytes, canonicalBytes)) {
                TrustVerificationStatus.VERIFIED
            } else {
                TrustVerificationStatus.INVALID_SIGNATURE
            }
        } catch (_: Exception) {
            TrustVerificationStatus.INVALID_SIGNATURE
        }
    }

    /** Un aviso o comprobante solo puede mostrarse como oficial si está VERIFIED. */
    fun isAuthorizedInstitutionalMessage(message: ResiliaMessage): Boolean {
        val requiresAuthority = message.type == ResiliaMessageType.NOTICE ||
                message.type == ResiliaMessageType.DELIVERY_RECEIPT
        if (!requiresAuthority) return false
        val signature = message.signature ?: return false
        val key = keyStore.findActiveKey(signature.keyId) ?: return false
        if (message.type !in key.allowedTypes) return false
        if (message.type == ResiliaMessageType.DELIVERY_RECEIPT) {
            val scope = (message.payload["scope"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            if (scope !in key.allowedReceiptScopes) return false
        }
        return verify(message) == TrustVerificationStatus.VERIFIED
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
