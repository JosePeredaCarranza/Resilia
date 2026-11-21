package com.resilia.app.domain.trust

import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.SignatureAlgorithm
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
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
    val revoked: Boolean = false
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
        // Prefijo ASN.1 X.509 estándar para claves públicas Ed25519 crudas de 32 bytes
        private val ED25519_X509_PREFIX = byteArrayOf(
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00
        )

        fun publicKeyFromRaw32Bytes(raw32Bytes: ByteArray): PublicKey {
            require(raw32Bytes.size == 32) { "Una clave pública Ed25519 debe tener 32 bytes" }
            val x509Bytes = ED25519_X509_PREFIX + raw32Bytes
            return KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(x509Bytes))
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
            val verifier = Signature.getInstance("Ed25519")
            verifier.initVerify(trustedKey.publicKey)
            verifier.update(canonicalBytes)
            if (verifier.verify(sigBytes)) {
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
        return runCatching { Base64.getUrlDecoder().decode(value) }.getOrNull()
    }

    companion object {
        private const val ED25519_SIGNATURE_BYTES = 64
        private val BASE64_URL_REGEX = Regex("^[A-Za-z0-9_-]+$")
    }
}