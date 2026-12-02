package com.resilia.app.domain.trust

import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64

@Serializable
data class TrustedPublicKey(
    val keyId: String,
    val rawPublicKeyBase64Url: String,
    val issuerRole: String,
    val allowedTypes: Set<ResiliaMessageType> = emptySet(),
    val allowedReceiptScopes: Set<String> = emptySet(),
    val revoked: Boolean = false,
)

/** Archivo privado de provisión; nunca descarga ni confía automáticamente en claves de la red. */
class FileTrustedKeyStore(private val file: File) : TrustedKeyStore {
    override fun findActiveKey(keyId: String): TrustedKeyEntry? = runCatching {
        if (!file.exists()) return null
        val entry = Json.decodeFromString<List<TrustedPublicKey>>(file.readText()).singleOrNull { it.keyId == keyId }
            ?: return null
        if (entry.revoked) return null
        TrustedKeyEntry(entry.keyId, Ed25519Verification.publicKey(Base64.getUrlDecoder().decode(entry.rawPublicKeyBase64Url)),
            entry.issuerRole, entry.revoked, entry.allowedTypes, entry.allowedReceiptScopes)
    }.getOrNull()
}

fun MobileTrustVerifier.verificationFor(message: ResiliaMessage): SignatureVerification {
    val (status, authorized) = check(message)
    return when (status) {
        TrustVerificationStatus.UNSIGNED -> SignatureVerification.UNVERIFIED
        TrustVerificationStatus.UNVERIFIED_KEY -> SignatureVerification.UNVERIFIED_KEY
        TrustVerificationStatus.INVALID_SIGNATURE -> SignatureVerification.INVALID_SIGNATURE
        TrustVerificationStatus.VERIFIED -> if (authorized) SignatureVerification.VERIFIED_AUTHORIZED
            else SignatureVerification.VERIFIED
    }
}
