package com.resilia.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.ResiliaApplication
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.ui.sos.SosFlowScreen
import com.resilia.app.ui.sos.SosViewModel
import com.resilia.app.ui.theme.RESILIATheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SosFormTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun fixedSendButtonSavesIncidentAndQuickAnswers() {
        val app = compose.activity.application as ResiliaApplication
        val account = "cuenta-prueba-sos"
        val reference = "FISI, aula 204"
        val database = Room.inMemoryDatabaseBuilder(app, ResiliaDatabase::class.java).build()
        try {
            val messages = MessageRepository(database.messageDao())
            val creation = CreateLocalMessageUseCase(messages, originIdProvider = { account })
            val factory = viewModelFactory {
                initializer { SosViewModel(creation, messages).apply { bindAccount(account) } }
            }
            val viewModel = compose.runOnUiThread {
                compose.activity.enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                    navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                )
                ViewModelProvider.create(compose.activity, factory)[SosViewModel::class]
            }
            compose.setContent {
                RESILIATheme(dynamicColor = false) {
                    SosFlowScreen(viewModel, mobileSettings = app.mobileSettings)
                }
            }

            val submit = compose.onNodeWithText("ENVIAR SOS AHORA")
            submit.assertIsDisplayed().assertIsEnabled()
            compose.onNodeWithText("Persona\natrapada").performScrollTo().assertIsNotSelected()
                .performClick().assertIsSelected()
            compose.onNodeWithText("Emergencia\nmédica").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("Persona\natrapada").assertIsSelected()
            compose.onNodeWithText("Sí").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("+5").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("A. mayores").performScrollTo().performClick().assertIsSelected()
            submit.assertIsDisplayed()

            val field = compose.onNode(hasSetTextAction())
            field.performScrollTo()
            saveScreenshot()
            field.performClick().performTextInput(reference)
            field.assertIsFocused()
            compose.onNodeWithText("Pedir SOS").performTouchInput { click() }
            field.assertIsNotFocused()
            submit.assertIsDisplayed().performClick()

            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Alerta SOS guardada").fetchSemanticsNodes().isNotEmpty()
            }
            val message = runBlocking { messages.observeStoredMessages().first().single().message }
            assertEquals(JsonPrimitive(reference), message.payload["building"])
            assertEquals(
                JsonPrimitive("Persona atrapada, Emergencia médica | Ref: $reference | Heridos: SÍ | Personas: Más de 5 | Vulnerables: A. Mayores"),
                message.payload["description"],
            )
        } finally {
            compose.runOnUiThread { compose.activity.viewModelStore.clear() }
            database.close()
        }
    }

    private fun saveScreenshot() {
        compose.waitForIdle()
        SystemClock.sleep(400) // Espera a que termine el efecto táctil de la última selección.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(instrumentation.targetContext.getExternalFilesDir(null), "resilia-pedir-sos.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
