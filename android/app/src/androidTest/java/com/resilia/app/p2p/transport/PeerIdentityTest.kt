package com.resilia.app.p2p.transport

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.crypto.tink.subtle.Ed25519Sign
import com.resilia.app.domain.trust.InMemoryTrustedKeyStore
import com.resilia.app.domain.trust.JcsCanonicalizer
import com.resilia.app.domain.trust.TrustedKeyEntry
import java.io.File
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerIdentityTest {
    @Test
    fun proofBindsTheSignedInstallationToThisNearbyConnection() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val issuer = Ed25519Sign.KeyPair.newKeyPair()
        val keys = InMemoryTrustedKeyStore(listOf(
            TrustedKeyEntry("nodo-qa", InMemoryTrustedKeyStore.publicKeyFromRaw32Bytes(issuer.publicKey),
                "NODE_INSTITUTIONAL"),
        ))
        val aliasA = UUID.randomUUID().toString()
        val aliasB = UUID.randomUUID().toString()
        val fileA = File(context.cacheDir, aliasA)
        val fileB = File(context.cacheDir, aliasB)
        try {
            val a = PeerIdentity(fileA, keys, aliasA)
            val b = PeerIdentity(fileB, keys, aliasB)
            val enrollment = a.enrollment()
            val unsigned = PeerCertificate(enrollment.peer_id, enrollment.public_key, "nodo-qa", 1_000, "")
            val fields = Json.encodeToJsonElement(unsigned).jsonObject
            val canonical = JcsCanonicalizer.canonicalize(JsonObject(fields.filterKeys { it != "signature" }))
            val signature = Ed25519Sign(issuer.privateKey).sign(("resilia-peer-certificate-v1\n" + canonical).toByteArray())
            a.install(unsigned.copy(signature = Base64.getUrlEncoder().withoutPadding().encodeToString(signature)))
            val token = byteArrayOf(5, 1, 8, 7)
            val proof = Json.parseToJsonElement(a.createProof(token)!!.decodeToString()).jsonObject
            assertTrue(b.verifyProof(proof, enrollment.peer_id, token))
            assertFalse(b.verifyProof(proof, enrollment.peer_id, byteArrayOf(7, 8, 1, 5)))
            assertFalse(b.verifyProof(proof, b.enrollment().peer_id, token))
            assertFalse(a.verifyProof(proof, enrollment.peer_id, token))
            keys.revokeKey("nodo-qa")
            assertFalse(b.verifyProof(proof, enrollment.peer_id, token))
        } finally {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry(aliasA)
                deleteEntry(aliasB)
            }
            fileA.delete()
            fileB.delete()
        }
    }
}
