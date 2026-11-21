package com.resilia.app.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.data.auth.ProfileUpdate
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.ui.home.HomeMessage
import com.resilia.app.ui.home.HomeMessages
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.home.MessageUrgency
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.navigation.MainScreens
import com.resilia.app.ui.theme.RESILIATheme
import java.util.UUID
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProfileActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun profileOpensScannableIdentifierSettingsAndFilteredReports() {
        val account = AuthUser("9c3696a9-3c81-4be8-9067-ebce5db57ae1", "cuenta-prueba", "UNIVERSITY_USER",
            publicIdentifier = "RSL-42HF9P", displayName = "Cuenta de prueba", phone = "+51 987 654 321")
        val authenticatedUser = mutableStateOf(account)
        var profileUpdate: ProfileUpdate? = null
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
                MainScreens(authenticatedUser.value, HomeUiState(HomeMessages(sent = reports, condition = "Necesito ayuda urgente"),
                    isLoading = false), onRetry = {}, mobileSettings = preferences,
                    onSaveProfile = { update ->
                        profileUpdate = update
                        authenticatedUser.value = account.copy(displayName = update.displayName, phone = update.phone)
                    },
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
        assertEquals(account.publicIdentifier, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(
            RGBLuminanceSource(bitmap.width, bitmap.height, pixels)))).text)
        compose.onNodeWithText("Copiar ID").assertIsEnabled()
        compose.onNodeWithText("Compartir").assertIsEnabled()
        screenshot("mi-identificador")
        compose.onNodeWithContentDescription("Volver").performClick()

        compose.onNodeWithText("Mis datos").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Nombre para mostrar").assertTextContains("Cuenta de prueba")
        compose.onNodeWithContentDescription("Número de teléfono").assertTextContains("+51 987 654 321")
        screenshot("mis-datos")
        compose.onNodeWithContentDescription("Nombre para mostrar").performTextReplacement("Nombre actualizado")
        compose.onNodeWithContentDescription("Número de teléfono").performTextClearance()
        compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(ProfileUpdate("Nombre actualizado", null), profileUpdate) }
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Nombre actualizado").assertIsDisplayed()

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

    private fun screenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "profile-$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun report(id: String, summary: String, type: ResiliaMessageType) =
        HomeMessage(id, summary, "", MessageUrgency.HIGH, listOf("Pendiente"), "Ahora", "cuenta-prueba",
            type = type, summary = summary)
}
