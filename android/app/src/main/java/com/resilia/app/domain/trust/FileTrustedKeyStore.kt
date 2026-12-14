package com.resilia.app.domain.trust

import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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

/** Guarda en un archivo privado las claves públicas que la app usa para verificar mensajes sin conexión. */
class FileTrustedKeyStore(private val file: File) : TrustedKeyStore {
    /**
     * Comprueba las claves nuevas antes de sustituir la lista guardada. La app usa esa copia para
     * verificar mensajes sin conexión.
     *
     * @param keys Lista de claves públicas y tipos de mensajes que cada una tiene permiso para
     *     firmar.
     */
    @Synchronized
    fun install(keys: List<TrustedPublicKey>) {
        require(keys.size <= 32 && keys.map { it.keyId }.toSet().size == keys.size)
        keys.forEach { Ed25519Verification.publicKey(Base64.getUrlDecoder().decode(it.rawPublicKeyBase64Url)) }
        val directory = file.parentFile ?: error("Ruta privada de claves inválida")
        val temporary = Files.createTempFile(directory.toPath(), "trusted-keys", ".tmp")
        try {
            Files.write(temporary, Json.encodeToString(keys).toByteArray(Charsets.UTF_8))
            Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    @Synchronized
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
