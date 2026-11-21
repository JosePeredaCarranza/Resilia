package com.resilia.app.data.sync

import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class NodeSyncApiTest {
    @Test
    fun validatesAccountStatusReceiptsAndDoesNotFollowRedirects() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = NodeSyncApi(server.url("/").toString())
            val id = UUID.randomUUID().toString()
            val receiptId = UUID.randomUUID().toString()
            server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[{"message_id":"$id",
                "node":{"scope":"ACK_NODE","receiver_id":"node","receipt_id":"$receiptId","accepted_at":"2026-11-20T15:00:00Z"}}]}"""))
            assertEquals("ACK_NODE", api.statuses("private-token", listOf(id)).single().node?.scope)
            val request = server.takeRequest()
            assertEquals("Bearer private-token", request.getHeader("Authorization"))
            assertEquals("/v1/mobile/message-status", request.path)
            server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[{"message_id":"other"}]}"""))
            assertThrows(IOException::class.java) { runBlocking { api.statuses("token", listOf(id)) } }
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/wrong")))
            assertThrows(SyncHttpException::class.java) { runBlocking { api.statuses("token", listOf(id)) } }
            assertEquals(3, server.requestCount)
        }
    }

    @Test
    fun rejectsFalseCentralReceiptsAndNonAdvancingPages() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = NodeSyncApi(server.url("/").toString())
            val id = UUID.randomUUID().toString()
            server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[{"message_id":"$id",
                "central":{"scope":"ACK_PEER","receiver_id":"node","receipt_id":"$id","accepted_at":"2026-11-20T15:00:00Z"}}]}"""))
            assertThrows(IOException::class.java) { runBlocking { api.statuses("token", listOf(id)) } }
            server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[],"next_cursor":"same","has_more":true}"""))
            assertThrows(IOException::class.java) { runBlocking { api.updates("token", "same") } }
            server.enqueue(MockResponse().setBody("""{"protocol_version":1,"items":[],"next_cursor":"next","has_more":false}"""))
            assertEquals("next", api.updates("token", null).next_cursor)
        }
    }
}
