package com.resilia.app.p2p.transport

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.resilia.app.domain.trust.Ed25519Verification
import com.resilia.app.domain.trust.JcsCanonicalizer
import com.resilia.app.domain.trust.TrustedKeyStore
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.nio.ByteBuffer
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
internal data class PeerEnrollment(val peer_id: String, val public_key: String)

@Serializable
internal data class PeerCertificate(
    val peer_id: String,
    val public_key: String,
    val key_id: String,
    val issued_at: Long,
    val signature: String,
)

@Serializable
private data class PeerProof(val certificate: PeerCertificate, val link_signature: String)

internal class PeerIdentity(
    file: File,
    private val trustedKeys: TrustedKeyStore,
    private val keyAlias: String = "resilia-nearby-peer-v1",
) {
    private val storage = AtomicFile(file)
    @Volatile private var certificate = runCatching {
        storage.openRead().bufferedReader().use { Json.decodeFromString<PeerCertificate>(it.readText()) }
    }.getOrNull()

    val required: Boolean get() = certificate != null
    val current: PeerCertificate? get() = certificate
    val renew: Boolean get() = certificate?.let { trustedKeys.findActiveKey(it.key_id) == null } ?: true

    /**
     * Prepara el identificador y la clave pública para inscribir este teléfono. La clave privada
     * queda guardada en Android.
     *
     * @return El identificador de la instalación y su clave pública.
     */
    @Synchronized
    fun enrollment(): PeerEnrollment {
        val store = keyStore()
        if (!store.containsAlias(keyAlias)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256).build())
                generateKeyPair()
            }
        }
        val publicKey = store.getCertificate(keyAlias).publicKey.encoded
        return PeerEnrollment(peerId(publicKey), encode(publicKey))
    }

    /**
     * Guarda el certificado si lo firmó el Nodo y corresponde a la clave de esta instalación.
     *
     * @param value Certificado de instalación emitido por el Nodo.
     */
    @Synchronized
    fun install(value: PeerCertificate) {
        val own = enrollment()
        if (value.peer_id != own.peer_id || value.public_key != own.public_key || !verifyCertificate(value)) {
            throw java.io.IOException("El certificado Nearby no coincide con esta instalación")
        }
        val output = storage.startWrite()
        try {
            output.write(Json.encodeToString(value).toByteArray())
            storage.finishWrite(output)
            certificate = value
        } catch (error: Exception) {
            storage.failWrite(output)
            throw error
        }
    }

    fun createProof(channelToken: ByteArray): ByteArray? = runCatching {
        val own = certificate ?: return null
        if (!verifyCertificate(own)) return null
        val privateKey = keyStore().getKey(keyAlias, null) as java.security.PrivateKey
        val bytes = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(linkChallenge(own.peer_id, channelToken))
            sign()
        }
        Json.encodeToString(PeerProof(own, encode(bytes))).toByteArray()
    }.getOrNull()

    /**
     * Verifica el certificado del otro teléfono y su firma para esta conexión de Nearby. Una firma
     * de otro enlace no sirve para el actual.
     *
     * @param body Prueba con el certificado y la firma del otro teléfono.
     * @param expectedPeer Identificador que el otro teléfono anunció al conectarse.
     * @param channelToken Desafío que Nearby generó para esta conexión.
     * @return `true` si el certificado es de confianza y la firma corresponde al otro teléfono y a
     *     este enlace.
     */
    fun verifyProof(body: JsonObject, expectedPeer: String, channelToken: ByteArray): Boolean = runCatching {
        val proof = Json.decodeFromJsonElement(PeerProof.serializer(), body)
        val cert = proof.certificate
        if (cert.peer_id != expectedPeer || cert.peer_id == certificate?.peer_id || !verifyCertificate(cert)) return false
        val peerKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(cert.public_key)))
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(peerKey)
            update(linkChallenge(cert.peer_id, channelToken))
            verify(decode(proof.link_signature))
        }
    }.getOrDefault(false)

    private fun verifyCertificate(value: PeerCertificate): Boolean {
        if (value.issued_at <= 0 || value.public_key.length > 160) return false
        val key = trustedKeys.findActiveKey(value.key_id) ?: return false
        if (key.issuerRole != "NODE_INSTITUTIONAL") return false
        val fields = Json.encodeToJsonElement(value) as JsonObject
        val canonical = JcsCanonicalizer.canonicalize(JsonObject(fields.filterKeys { it != "signature" }))
        return peerId(decode(value.public_key)) == value.peer_id && Ed25519Verification.verify(key.publicKey, decode(value.signature),
            ("resilia-peer-certificate-v1\n" + canonical).toByteArray())
    }

    private fun peerId(publicKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKey)
        digest[6] = ((digest[6].toInt() and 0x0f) or 0x40).toByte()
        digest[8] = ((digest[8].toInt() and 0x3f) or 0x80).toByte()
        val bytes = ByteBuffer.wrap(digest)
        return UUID(bytes.long, bytes.long).toString()
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun linkChallenge(peer: String, token: ByteArray) =
        ("resilia-peer-link-v1\n" + peer + "\n" + encode(token)).toByteArray()
    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun decode(value: String) = Base64.getUrlDecoder().decode(value)
}
