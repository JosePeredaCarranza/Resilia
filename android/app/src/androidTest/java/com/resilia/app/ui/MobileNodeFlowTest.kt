package com.resilia.app.ui

import android.app.ActivityManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.MainActivity
import com.resilia.app.ResiliaApplication
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.p2p.MeshService
import com.resilia.app.p2p.transport.NearbyPermissionsHelper
import com.resilia.app.ui.checkin.PersonalStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Prueba opcional con nodo real y cuenta exclusiva: ver docs/android/integracion-movil.md. */
@RealNodeTest
class MobileNodeFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as ResiliaApplication

    @Test
    fun realNodeAndOfflineRestartKeepSavedMessagesAndBackgroundMesh() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("nodeIntegration") == "true")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        (NearbyPermissionsHelper.getRequiredPermissions().toList() +
            if (Build.VERSION.SDK_INT >= 33) listOf(android.Manifest.permission.POST_NOTIFICATIONS) else emptyList())
            .forEach { automation.grantRuntimePermission("com.resilia.app", it) }
        if (arguments.getString("phase") == "resume") {
            waitHome()
            compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
            val saved = runBlocking { app.database.integrationDao().allMessages() }
            assertTrue(saved.any { it.type == "SOS" && it.ackNode })
            assertTrue(saved.any { it.type == "CHECK_IN" && it.ackNode })
            assertTrue(saved.any { it.type == "INCIDENT" && it.ackNode })
            assertNotNull(runBlocking { app.sessions.restore() })
            verifyBackgroundService()
            compose.onNodeWithText("Perfil").performClick()
            compose.onNodeWithText("Cerrar sesión").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 2 }
            assertNull(runBlocking { app.sessions.restore() })
            assertEquals(saved.size, runBlocking { app.database.integrationDao().allMessages().size })
            return
        }
        val username = requireNotNull(arguments.getString("nodeTestUsername"))
        val password = requireNotNull(arguments.getString("nodeTestPassword"))
        compose.onAllNodes(hasSetTextAction())[0].performTextInput(username)
        compose.onAllNodes(hasSetTextAction())[1].performTextInput(password)
        compose.onAllNodes(hasSetTextAction())[1].performImeAction()
        waitHome()
        val offlineFirst = arguments.getString("offlineFirst") == "true"
        if (offlineFirst) assumeTrue(Build.HARDWARE == "ranchu")
        try {
            if (offlineFirst) {
                setEmulatorNetwork(enabled = false)
                val connectivity = app.getSystemService(ConnectivityManager::class.java)
                compose.waitUntil(15_000) { connectivity.activeNetwork == null }
            }
            createReports()
            if (offlineFirst) {
                val rows = runBlocking { app.database.integrationDao().allMessages() }
                assertEquals(
                    setOf(ResiliaMessageType.SOS.name, ResiliaMessageType.CHECK_IN.name, ResiliaMessageType.INCIDENT.name),
                    rows.filterNot { it.ackNode }.map { it.type }.toSet(),
                )
            }
        } finally {
            if (offlineFirst) setEmulatorNetwork(enabled = true)
        }
        compose.waitUntil(40_000) {
            runBlocking {
                val rows = app.database.integrationDao().allMessages()
                rows.any { it.type == ResiliaMessageType.SOS.name && it.ackNode } &&
                    rows.any { it.type == ResiliaMessageType.CHECK_IN.name && it.ackNode } &&
                    rows.any { it.type == ResiliaMessageType.INCIDENT.name && it.ackNode }
            }
        }
        compose.activityRule.scenario.recreate()
        waitHome()
        assertNotNull(runBlocking { app.sessions.restore() })
        verifyBackgroundService()
    }

    private fun createReports() {
        compose.onNodeWithText("PEDIR AUXILIO SOS").performClick()
        compose.onNodeWithText("ENVIAR SOS AHORA", substring = true).performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Alerta SOS guardada").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cerrar").performClick()
        compose.onNodeWithText("REPORTAR MI ESTADO").performClick()
        compose.onNodeWithContentDescription(PersonalStatus.SAFE.condition).performClick()
        compose.onNodeWithText("REGISTRAR MI ESTADO").performClick()
        compose.waitUntil(10_000) {
            runBlocking { app.database.integrationDao().allMessages().any { it.type == "CHECK_IN" } }
        }
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("REPORTAR PELIGRO").performClick()
        compose.onNodeWithText("Reporte de peligro").assertIsDisplayed()
        compose.onNodeWithText("PUBLICAR REPORTE").assertIsNotEnabled()
        compose.onNodeWithText("Ruta bloqueada").performClick()
        compose.onNodeWithText("DETALLES Y FOTO").performScrollTo()
        compose.onNodeWithText("Reporte de peligro").assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Referencia ficticia de QA")
        compose.onNodeWithText("PUBLICAR REPORTE").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Reporte guardado en este dispositivo.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Volver").performClick()
    }

    private fun setEmulatorNetwork(enabled: Boolean) {
        val action = if (enabled) "enable" else "disable"
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        for (service in listOf("wifi", "data")) {
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("svc $service $action"))
                .bufferedReader().use { it.readText() }
        }
    }

    private fun waitHome() {
        compose.waitUntil(15_000) {
            runCatching { compose.onAllNodesWithText("Avisos oficiales").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyBackgroundService() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        val manager = app.getSystemService(ActivityManager::class.java)
        compose.waitUntil(10_000) {
            manager.getRunningServices(50).any { it.service.className == MeshService::class.java.name && it.foreground }
        }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }
}
