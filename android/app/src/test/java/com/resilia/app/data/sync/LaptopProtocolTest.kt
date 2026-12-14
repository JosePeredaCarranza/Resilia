package com.resilia.app.data.sync

import com.resilia.app.core.protocol.model.*
import java.io.*
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import org.junit.Assume.assumeTrue

class LaptopProtocolTest {
    private val api = NodeSyncApi("https://node.test/")
    private val id = UUID.randomUUID().toString()
    private val batchId = UUID.randomUUID().toString()
    private val batch = UploadBatch(batch_id = batchId, sender_id = "Android", messages = listOf(
        ResiliaPacket(ResiliaMessage(1, id, "local", ResiliaMessageType.SOS, MessagePriority.P1,
            "2026-12-13T12:00:00Z", "2026-12-13T13:00:00Z", 8, buildJsonObject {
                put("description", "Prueba · Perú")
            }, null), TransitMetadata(0))
    ))
    private val reply = """{"protocol_version":1,"batch_id":"$batchId","receiver_id":"node","results":[
        {"message_id":"$id","result":"ACCEPTED","ack_scope":"ACK_NODE",
        "receipt_id":"${UUID.randomUUID()}","accepted_at":"2026-12-13T12:01:02Z"}]}"""

    @Test
    fun wireFormatPreservesUtf8AndSendsOnlyTheScopedKey() {
        val request = ByteArrayOutputStream()
        val incoming = ByteArrayOutputStream()
        DataOutputStream(incoming).apply { writeInt(reply.toByteArray().size); write(reply.toByteArray()) }
        val text = LaptopProtocol.exchange("test-only", batch, incoming.toByteArray().inputStream(), request)
        assertEquals(id, api.validateUpload(batch, text).results.single().message_id)
        val stream = DataInputStream(request.toByteArray().inputStream())
        assertEquals("RSL1", String(stream.readNBytes(4)))
        assertEquals("1508ab77ca9ea8d18092d7bc0cbe10f15fd4b818ed60aa21819a03bf2db55580",
            stream.readNBytes(32).joinToString("") { "%02x".format(it) })
        val length = stream.readInt()
        val body = stream.readBytes()
        assertEquals(length, body.size)
        val document = kotlinx.serialization.json.Json.parseToJsonElement(body.decodeToString())
        assertEquals("1", (document as kotlinx.serialization.json.JsonObject)["protocol_version"].toString())
        assertArrayEquals(NodeSyncApi.encodeUpload(batch), body)
        assertTrue(body.decodeToString().contains("Prueba · Perú"))
        assertFalse(body.decodeToString().contains("test-only"))
    }

    @Test
    fun roundTripThroughWindowsReceiverWhenConfigured() {
        val port = System.getenv("RESILIA_TEST_BRIDGE_PORT")?.toIntOrNull()
        assumeTrue("Requiere un receptor de prueba local", port != null)
        val token = checkNotNull(System.getenv("RESILIA_TEST_BRIDGE_TOKEN"))
        val trusted = NearbyNode.parse("00:11:22:33:44:55 " + checkNotNull(System.getenv("RESILIA_TEST_CERT"))).single()
        assertEquals(System.getenv("RESILIA_TEST_SERVICE"), trusted.service.toString())
        // Una laptop que imita el anuncio no puede recibir el permiso ni el SOS.
        val other = NearbyNode.parse("00:11:22:33:44:55 " + checkNotNull(System.getenv("RESILIA_TEST_OTHER"))).single()
        java.net.Socket("127.0.0.1", port!!).use { socket ->
            socket.soTimeout = 10000
            assertThrows(IOException::class.java) {
                NodeTls(other, socket.getInputStream(), socket.getOutputStream()).connect()
            }
        }
        val now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
        val packet = batch.messages.single()
        val current = packet.copy(message = packet.message.copy(
            createdAt = now.toString(), expiresAt = now.plusSeconds(3600).toString()
        ))
        for (expected in listOf("ACCEPTED", "ALREADY_PRESENT")) {
            val request = batch.copy(batch_id = UUID.randomUUID().toString(), messages = listOf(current))
            val text = java.net.Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 10000
                val channel = NodeTls(trusted, socket.getInputStream(), socket.getOutputStream())
                channel.connect()
                LaptopProtocol.exchange(token, request, channel.input, channel.output)
            }
            val result = api.validateUpload(request, text).results.single()
            assertEquals(expected, result.result)
            assertEquals("ACK_NODE", result.ack_scope)
        }
    }

    @Test
    fun invalidAckDoesNotConfirmDelivery() {
        for (invalid in listOf(reply.replace(id, "other"), reply.replace(batchId, "other"),
            reply.replace("ACK_NODE", "ACK_PEER"), "{")) {
            assertThrows(IOException::class.java) { api.validateUpload(batch, invalid) }
        }
        for (size in listOf(-1, 0, 2, 524289)) {
            val bytes = java.nio.ByteBuffer.allocate(4).putInt(size).array()
            assertThrows(IOException::class.java) {
                LaptopProtocol.exchange("test", batch, bytes.inputStream(), ByteArrayOutputStream())
            }
        }
    }

    @Test
    fun offlineUsesTheLaptopFirstAndOnlinePreservesTheNormalRoute() = runBlocking {
        val result = api.validateUpload(batch, reply)
        assertSame(result, deliverBatch(false, { error("HTTP inesperado") }, { result }))
        assertSame(result, deliverBatch(true, { result }, { error("Bluetooth inesperado") }))
        assertSame(result, deliverBatch(false, { result }, { throw IOException() }))
        assertSame(result, deliverBatch(true, { throw IOException() }, { result }))
    }

    @Test
    fun rejectedSessionAndCancellationAreNotRetriedOnAnotherRoute() {
        assertThrows(SyncHttpException::class.java) {
            runBlocking { deliverBatch(true, { throw SyncHttpException(401) }, { error("Desvío de petición") }) }
        }
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            runBlocking { deliverBatch(false, { error("Cancelación ignorada") }, { throw kotlinx.coroutines.CancellationException() }) }
        }
    }
}
