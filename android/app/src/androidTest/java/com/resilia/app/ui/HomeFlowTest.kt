package com.resilia.app.ui

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.graphics.toArgb
import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.MainActivity
import com.resilia.app.ResiliaApplication
import com.resilia.app.core.protocol.model.*
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.auth.AndroidSessionStore
import com.resilia.app.ui.theme.ResiliaColors
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HomeFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val fixtureIds = mutableListOf<String>()
    private val server = MockWebServer()

    @After
    fun cleanUp() {
        server.shutdown()
        runBlocking {
            val store = AndroidSessionStore(compose.activity)
            val state = store.read()
            if (state.session?.access_token == "test-session") {
                store.write(state.copy(session = null))
            }
        }
        // Eliminar solo los registros creados por esta prueba, nunca datos del usuario.
        val db = ResiliaDatabase.getInstance(compose.activity).openHelper.writableDatabase
        fixtureIds.forEach { id ->
            db.execSQL("DELETE FROM receipt_events WHERE message_id = ?", arrayOf(id))
            db.execSQL("DELETE FROM messages WHERE id = ?", arrayOf(id))
        }
    }

    @Test
    fun loginOpensRealRoomMessagesAndHomeProfileNavigationSurvivesRecreation() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        (com.resilia.app.p2p.transport.NearbyPermissionsHelper.getRequiredPermissions().toList() +
            if (android.os.Build.VERSION.SDK_INT >= 33) listOf(android.Manifest.permission.POST_NOTIFICATIONS) else emptyList())
            .forEach { automation.grantRuntimePermission("com.resilia.app", it) }
        server.start(8000)
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""
            {"access_token":"test-session","token_type":"bearer","expires_in":null,
             "user":{"id":"cuenta-prueba-22","username":"jose.prueba","role":"UNIVERSITY_USER",
                     "public_identifier":"RSL-42HF9P","display_name":"José Pereda","phone":null}}
        """.trimIndent()))
        seedMessages()

        compose.onAllNodes(hasSetTextAction())[0].performTextInput("jose.prueba")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("clave-de-prueba")
        compose.onAllNodes(hasSetTextAction())[1].performImeAction()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Avisos oficiales").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Guía de seguridad ante sismos").assertIsDisplayed()
        compose.onAllNodesWithText("No verificado", substring = true).assertCountEquals(2)
        SystemClock.sleep(2_000) // Permitir que desaparezca la notificación del login.
        screenshot("resilia-inicio-avisos")
        compose.onNodeWithText("Guía de seguridad ante sismos").performClick()
        compose.onNodeWithText("Consulta rutas y puntos de reunión.").assertIsDisplayed()
        compose.onNodeWithText("TRAZABILIDAD DE ENVÍO").assertDoesNotExist()
        compose.onNodeWithContentDescription("Volver").performClick()

        compose.onNodeWithText("Mis envíos").performClick()
        compose.onNodeWithText("SOS: Persona atrapada · Heridos: 2").assertIsDisplayed()
        compose.onNodeWithText("Enviado P2P").assertIsDisplayed()
        screenshot("resilia-inicio-envios")

        compose.onNodeWithText("Alertas cercanas").performClick()
        compose.onNodeWithText("Peligro: Cable caído cerca de la Biblioteca Central").assertIsDisplayed()
        compose.onNodeWithText("SOS: Persona atrapada · Heridos: 2").assertDoesNotExist()
        screenshot("resilia-inicio-alertas")

        compose.onNodeWithText("Perfil").performClick()
        compose.onNodeWithText("José Pereda").assertIsDisplayed()
        compose.onNodeWithText("RSL-42HF9P").assertIsDisplayed()
        compose.onNodeWithText("Estoy bien").assertIsDisplayed()
        screenshot("resilia-perfil")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("José Pereda").assertIsDisplayed()
        sendSosFromProfile()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Peligro: Cable caído cerca de la Biblioteca Central").assertIsDisplayed()
        compose.onNodeWithText("Perfil").performClick()
        compose.onNodeWithText("Inicio").performClick()
        compose.onNodeWithText("Peligro: Cable caído cerca de la Biblioteca Central").assertIsDisplayed()

        compose.onNodeWithText("Mis envíos").performClick()
        addLiveMessage()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("SOS: Actualización recibida en vivo").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("SOS: Actualización recibida en vivo").assertIsDisplayed()
        assertEquals("/v1/auth/login", server.takeRequest().path)
    }

    private fun sendSosFromProfile() {
        val reference = "Aula 204 · ${UUID.randomUUID()}"
        compose.onNodeWithText("SOS").performClick()
        compose.onNodeWithText("Solicita ayuda urgente").assertHasNoClickAction()
        compose.onNodeWithText("Creemos que te encuentras aquí").assertHasNoClickAction()
        compose.onNodeWithText("Persona\natrapada").performScrollTo().assertIsNotSelected().performClick().assertIsSelected()
        val field = compose.onNode(hasSetTextAction())
        field.performScrollTo().performClick().performTextInput(reference)
        field.assertIsFocused()
        compose.onNodeWithText("Pedir SOS").performTouchInput { click() }
        field.assertIsNotFocused()

        compose.onNodeWithText("ENVIAR SOS AHORA", substring = true).performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Alerta SOS guardada").fetchSemanticsNodes().isNotEmpty()
        }
        val app = compose.activity.application as ResiliaApplication
        val savedId = runBlocking {
            app.messages.observeStoredMessages().first()
                .first { it.isLocalOrigin && it.message.payload["building"] == kotlinx.serialization.json.JsonPrimitive(reference) }
                .message.id
        }
        fixtureIds.add(savedId)
        compose.onNodeWithText(reference, substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cerrar").assertIsDisplayed().performClick()
        compose.onNodeWithText("José Pereda").assertIsDisplayed()
    }

    private fun addLiveMessage() = runBlocking {
        val now = Instant.now()
        val id = UUID.randomUUID().toString().also { fixtureIds.add(it) }
        val packet = ResiliaPacket(ResiliaMessage(1, id, "cuenta-prueba-22", ResiliaMessageType.SOS,
            MessagePriority.P1, now.toString(), now.plusSeconds(3600).toString(), 8,
            buildJsonObject { put("description", "Actualización recibida en vivo") }, null), TransitMetadata(0))
        (compose.activity.application as ResiliaApplication).messages.storeLocalMessage(packet, now.toString())
    }

    private fun seedMessages() = runBlocking {
        val repository = (compose.activity.application as ResiliaApplication).messages
        val now = Instant.now()
        suspend fun add(type: ResiliaMessageType, description: String, minutes: Long, local: Boolean) {
            val id = UUID.randomUUID().toString().also { fixtureIds.add(it) }
            val packet = ResiliaPacket(ResiliaMessage(1, id, if (local) "cuenta-prueba-22" else "android-vecino",
                type, when (type) {
                    ResiliaMessageType.SOS -> MessagePriority.P1
                    ResiliaMessageType.INCIDENT -> MessagePriority.P2
                    ResiliaMessageType.CHECK_IN -> MessagePriority.P4
                    else -> MessagePriority.P3
                }, now.minusSeconds(minutes * 60).toString(), now.plusSeconds(3600).toString(), 8,
                buildJsonObject {
                    put("description", description)
                    put("title", "Guía de seguridad ante sismos")
                    put("condition", "Estoy bien")
                    put("building", "Ciudad Universitaria")
                }, null), TransitMetadata(0))
            if (local) repository.storeLocalMessage(packet, now.toString())
            else repository.receivePeerPacket(packet, "peer-prueba", now.toString())
            if (type == ResiliaMessageType.SOS) repository.recordDeliveryAck(id,
                com.resilia.app.data.local.model.AckScope.ACK_PEER, "otro-movil", null, now.toString())
        }
        add(ResiliaMessageType.SOS, "Persona atrapada · Heridos: 2", 2, true)
        add(ResiliaMessageType.INCIDENT, "Fuga de gas", 4, true)
        add(ResiliaMessageType.CHECK_IN, "", 1, true)
        add(ResiliaMessageType.INCIDENT, "Cable caído cerca de la Biblioteca Central", 1, false)
        add(ResiliaMessageType.NOTICE, "Consulta rutas y puntos de reunión.", 3, false)
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        SystemClock.sleep(400) // Esperar la presentación del frame y el final del ripple.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val sos = compose.onNodeWithTag("main-sos-circle", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        assertEquals("El botón SOS debe verse completo en $name", ResiliaColors.Sos.toArgb(),
            bitmap.getPixel((sos.center.x + sos.width * 0.35f).toInt(), sos.center.y.toInt()))
        File(instrumentation.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
