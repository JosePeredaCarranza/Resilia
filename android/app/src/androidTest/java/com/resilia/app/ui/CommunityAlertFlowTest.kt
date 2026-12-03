package com.resilia.app.ui

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.BuildConfig
import com.resilia.app.MainActivity
import com.resilia.app.ResiliaApplication
import com.resilia.app.core.protocol.model.TransitMetadata
import com.resilia.app.data.auth.AuthClient
import com.resilia.app.data.sync.NodeSyncApi
import com.resilia.app.data.sync.UploadBatch
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalMessageFactory
import com.resilia.app.p2p.transport.NearbyPermissionsHelper
import java.net.URI
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

@RealNodeTest
class CommunityAlertFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun isolatedAccountReceivesRelayedAlertAndMergesItWithNearbyCopy() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("communityIntegration") == "true")
        val url = BuildConfig.AUTH_BASE_URL
        require(URI(url).host in setOf("10.0.2.2", "127.0.0.1"))
        val password = requireNotNull(args.getString("testPassword"))
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val permissions = NearbyPermissionsHelper.getRequiredPermissions().toList() +
            if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        permissions.forEach { automation.grantRuntimePermission("com.resilia.app", it) }
        val app = compose.activity.application as ResiliaApplication
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("aislado-qa")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput(password)
        compose.onAllNodes(hasSetTextAction())[1].performImeAction()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Alertas cercanas").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Alertas cercanas").performClick()
        compose.onNodeWithText("0 dispositivos conectados").assertExists()

        val description = "Descripción privada ficticia"
        val packet = LocalMessageFactory().createPacket(LocalCreationRequest.Sos(description), "autor-qa")
            .copy(transit = TransitMetadata(hopCount = 1))
        val relayedAt = runBlocking {
            val auth = AuthClient(url)
            val relay = auth.login("relevo-qa", password)
            try {
                repeat(2) {
                    val batch = UploadBatch(batch_id = UUID.randomUUID().toString(),
                        sender_id = "retransmisor-qa", messages = listOf(packet))
                    val result = NodeSyncApi(url).upload(relay.access_token, batch).results.single()
                    assertEquals("ACK_NODE", result.ack_scope)
                }
                SystemClock.elapsedRealtime()
            } finally {
                auth.logout(relay.access_token)
            }
        }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Alerta SOS").fetchSemanticsNodes().isNotEmpty() }
        Log.i("ResiliaDeliveryQA", "Comunidad visible en ${SystemClock.elapsedRealtime() - relayedAt} ms tras ACK_NODE")
        compose.onAllNodesWithText("Alerta SOS").assertCountEquals(1)
        compose.onNodeWithText(description, substring = true).assertDoesNotExist()
        assertNull(runBlocking { app.database.messageDao().getById(packet.message.id) })

        runBlocking {
            app.messages.receivePeerPacket(packet, "retransmisor-qa", Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
        }
        compose.waitUntil(8_000) {
            compose.onAllNodesWithText("SOS: $description").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("SOS: $description").assertCountEquals(1)
        compose.onNodeWithText("Alerta SOS").assertDoesNotExist()
    }
}
