package com.resilia.app.domain

import com.resilia.app.core.protocol.model.MessagePriority
import com.resilia.app.core.protocol.model.MessageSignature
import com.resilia.app.core.protocol.model.ResiliaMessage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.core.protocol.model.SignatureAlgorithm
import com.resilia.app.domain.trust.InMemoryTrustedKeyStore
import com.resilia.app.domain.trust.JcsCanonicalizer
import com.resilia.app.domain.trust.MobileTrustVerifier
import com.resilia.app.domain.trust.TrustVerificationStatus
import com.resilia.app.domain.trust.TrustedKeyEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class MobileTrustVerifierTest {

    private fun sampleNotice(signature: MessageSignature? = null) = ResiliaMessage(
        protocolVersion = 1,
        id = "550e8400-e29b-41d4-a716-446655440000",
        originId = "nodo-unmsm-01",
        type = ResiliaMessageType.NOTICE,
        priority = MessagePriority.P1,
        createdAt = "2026-11-20T21:00:00Z",
        expiresAt = "2026-11-21T21:00:00Z",
        maxHops = 8,
        payload = buildJsonObject {
            put("title", JsonPrimitive("Evacuación preventiva"))
            put("description", JsonPrimitive("Dirigirse a la explanada central"))
        },
        signature = signature
    )

    @Test
    fun `JCS normaliza numeros equivalentes y ordena claves para coincidir con motor y nodo`() {
        val a = Json.parseToJsonElement("""{"b": 1.0, "a": "ok"}""")
        val b = Json.parseToJsonElement("""{"a": "ok", "b": 1}""")
        assertEquals(JcsCanonicalizer.canonicalize(a), JcsCanonicalizer.canonicalize(b))
        assertEquals("""{"a":"ok","b":1}""", JcsCanonicalizer.canonicalize(a))
    }

    @Test
    fun `distingue UNSIGNED, VERIFIED, UNVERIFIED_KEY e INVALID_SIGNATURE`() {
        val keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val keyStore = InMemoryTrustedKeyStore(
            listOf(TrustedKeyEntry(keyId = "unmsm-key-1", publicKey = keyPair.public, issuerRole = "OPERATOR",
                allowedTypes = setOf(ResiliaMessageType.NOTICE)))
        )
        val verifier = MobileTrustVerifier(keyStore)

        // 1. Sin firma -> UNSIGNED
        val unsignedMsg = sampleNotice(null)
        assertEquals(TrustVerificationStatus.UNSIGNED, verifier.verify(unsignedMsg))
        assertFalse(verifier.isAuthorizedInstitutionalMessage(unsignedMsg))

        // 2. Firmado con clave autorizada -> VERIFIED
        val canonicalBytes = verifier.canonicalBytesWithoutSignature(unsignedMsg)
        val signer = Signature.getInstance("Ed25519").apply {
            initSign(keyPair.private)
            update(canonicalBytes)
        }
        val sigBase64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign())
        val validSignedMsg = sampleNotice(MessageSignature(SignatureAlgorithm.ED25519, "unmsm-key-1", sigBase64Url))

        assertEquals(TrustVerificationStatus.VERIFIED, verifier.verify(validSignedMsg))
        assertTrue(verifier.isAuthorizedInstitutionalMessage(validSignedMsg))
        keyStore.registerKey(TrustedKeyEntry("unmsm-key-1", keyPair.public, "OPERATOR"))
        assertEquals(TrustVerificationStatus.VERIFIED, verifier.verify(validSignedMsg))
        assertFalse(verifier.isAuthorizedInstitutionalMessage(validSignedMsg))

        // 3. Clave desconocida -> UNVERIFIED_KEY (nunca se marca verificado por tener firma)
        val unknownKeyMsg = sampleNotice(MessageSignature(SignatureAlgorithm.ED25519, "clave-falsa", sigBase64Url))
        assertEquals(TrustVerificationStatus.UNVERIFIED_KEY, verifier.verify(unknownKeyMsg))
        assertFalse(verifier.isAuthorizedInstitutionalMessage(unknownKeyMsg))

        // 4. Firma truncada/corrupta -> INVALID_SIGNATURE
        val corruptSigMsg = sampleNotice(MessageSignature(SignatureAlgorithm.ED25519, "unmsm-key-1", "abc"))
        assertEquals(TrustVerificationStatus.INVALID_SIGNATURE, verifier.verify(corruptSigMsg))
    }
}
