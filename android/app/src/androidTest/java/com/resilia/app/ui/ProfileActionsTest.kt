package com.resilia.app.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.ui.home.HomeMessage
import com.resilia.app.ui.home.HomeMessages
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.home.MessageUrgency
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.navigation.MainScreens
import com.resilia.app.ui.theme.RESILIATheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProfileActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun profileOpensScannableIdentifierSettingsAndFilteredReports() {
        val account = AuthUser("9c3696a9-3c81-4be8-9067-ebce5db57ae1", "cuenta-prueba", "UNIVERSITY_USER")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefix = UUID.randomUUID().toString()
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                context.getSharedPreferences("$prefix-$name", mode)
        }
        val preferences = MobileSettingsStore(isolated)
        val reports = listOf(
            report("sos-id", "SOS de prueba", ResiliaMessageType.SOS),
            report("incident-id", "Ruta bloqueada", ResiliaMessageType.INCIDENT),
        )
        var opened: String? = null
        compose.setContent {
            val settings by preferences.state.collectAsState()
            RESILIATheme(darkTheme = settings.darkMode, dynamicColor = false) {
                MainScreens(account, HomeUiState(HomeMessages(sent = reports, condition = "Necesito ayuda urgente"),
                    isLoading = false), onRetry = {}, mobileSettings = preferences,
                    actions = MainActions(onMessageDetail = { opened = it }))
            }
        }
        compose.onNodeWithText("AVISOS OFICIALES").assertExists()
        compose.onNodeWithText("Perfil").performClick()
        compose.onNodeWithText("Necesito ayuda urgente").assertIsDisplayed()
        compose.onNodeWithText("Mi identificador").performClick()
        val bitmap = compose.onNodeWithContentDescription("Código QR de mi identificador")
            .captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertEquals(account.id, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(
            RGBLuminanceSource(bitmap.width, bitmap.height, pixels)))).text)
        compose.onNodeWithText("Cerrar").performClick()

        compose.onNodeWithText("Mis datos").performScrollTo().performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Nombre local")
        compose.onNodeWithText("Guardar").performClick()
        assertEquals("Nombre local", preferences.personalData(account.id).name)

        compose.onNodeWithContentDescription("Configuración").performScrollTo().performClick()
        compose.onNodeWithText("Modo oscuro").performScrollTo().performClick()
        assertEquals(false, MobileSettingsStore(isolated).state.value.darkMode)
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Notificaciones").performScrollTo().performClick()
        compose.onNodeWithText("Notificaciones de emergencia").assertIsDisplayed()
        compose.onNodeWithContentDescription("Volver").performClick()

        compose.onNodeWithText("Mis reportes").performScrollTo().performClick()
        compose.onNodeWithText("Filtrar").performClick()
        compose.onNodeWithText("Peligros").performClick()
        compose.onNodeWithText("SOS de prueba").assertDoesNotExist()
        compose.onNodeWithText("Ruta bloqueada", substring = true).performClick()
        compose.runOnIdle { assertEquals("incident-id", opened) }
    }

    private fun report(id: String, summary: String, type: ResiliaMessageType) =
        HomeMessage(id, summary, "", MessageUrgency.HIGH, listOf("Pendiente"), "Ahora", "cuenta-prueba",
            type = type, summary = summary)
}
