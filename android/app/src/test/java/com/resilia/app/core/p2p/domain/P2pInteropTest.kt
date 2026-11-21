package com.resilia.app.core.p2p.domain

import com.resilia.app.core.p2p.fake.InMemoryMessageStore
import com.resilia.app.core.p2p.model.ProtocolRejectionReason
import com.resilia.app.core.p2p.model.ReceiveResult
import com.resilia.app.core.p2p.model.SignatureVerification
import com.resilia.app.core.p2p.port.MessageStore
import com.resilia.app.core.p2p.port.StoreAcceptanceResult
import com.resilia.app.core.protocol.model.MessageSignature
import com.resilia.app.core.protocol.model.ResiliaPacket
import com.resilia.app.core.protocol.model.SignatureAlgorithm
import com.resilia.app.core.protocol.serialization.ResiliaJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class P2pInteropTest {
    @Test
    fun signaturesAndCanonicalHashMatchTheNodeVectors() = runTest {
        val fixture = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("docs/protocols/test-vectors/p2p-interop-v1.json") }
            .first { it.isFile }
        val vectors = Json.parseToJsonElement(fixture.readText()).jsonObject
        val packet = ResiliaJson.codec.decodeFromJsonElement(
            ResiliaPacket.serializer(),
            vectors.getValue("packet")
        )
        val expectedHash = vectors.getValue("content_hash").jsonPrimitive.content
        val keyId = vectors.getValue("key_id").jsonPrimitive.content
        val clock = Clock.fixed(Instant.parse("2026-10-31T12:00:00Z"), ZoneOffset.UTC)
        val hasher = ContentHasher()
        val records = InMemoryMessageStore()
        val verifiedStates = mutableListOf<SignatureVerification>()
        val store = object : MessageStore by records {
            override suspend fun acceptIncoming(
                packet: ResiliaPacket,
                contentHash: String,
                canonicalContent: String,
                receivedFrom: String,
                verification: SignatureVerification
            ): StoreAcceptanceResult {
                assertEquals(expectedHash, contentHash)
                verifiedStates.add(verification)
                return records.acceptIncoming(
                    packet, contentHash, canonicalContent, receivedFrom, verification
                )
            }
        }

        assertEquals(expectedHash, hasher.hashCanonical(hasher.canonicalContent(packet.message)))

        val receiver = ReceiveMessageUseCase(store, hasher, PacketValidator(clock))
        for (vector in vectors.getValue("signatures").jsonArray) {
            val case = vector.jsonObject
            val signature = MessageSignature(
                SignatureAlgorithm.ED25519,
                keyId,
                case.getValue("value").jsonPrimitive.content
            )
            val signedPacket = packet.copy(message = packet.message.copy(signature = signature))
            val expected = when (case.getValue("expected").jsonPrimitive.content) {
                "UNVERIFIED_KEY" -> ReceiveResult.Accepted
                "INVALID_SIGNATURE" -> ReceiveResult.Rejected(ProtocolRejectionReason.INVALID_SIGNATURE)
                else -> error("Resultado inesperado en el vector de interoperabilidad")
            }

            assertEquals(
                case.getValue("name").jsonPrimitive.content,
                expected,
                receiver.receive(signedPacket, "phone-a")
            )
        }

        assertEquals(listOf(SignatureVerification.UNVERIFIED_KEY), verifiedStates)
        assertEquals(1, records.size())
    }
}
