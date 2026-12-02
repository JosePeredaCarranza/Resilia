package com.resilia.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.domain.creation.GeoCoordinates
import com.resilia.app.ui.checkin.*
import com.resilia.app.ui.home.HomeUiState
import com.resilia.app.ui.navigation.MainScreens
import com.resilia.app.ui.offline.*
import com.resilia.app.ui.sos.SosLocationCard
import com.resilia.app.ui.sos.SosPosition
import com.resilia.app.ui.sos.SosViewModel
import com.resilia.app.ui.theme.RESILIATheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class AssignedScreensTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sosLocationRefreshReplacesTheShownReference() {
        val initial = SosPosition(GeoCoordinates(-12.0557652, -77.0856745, 5.0), "Biblioteca Central Pedro Zulen")
        val updated = SosPosition(GeoCoordinates(-12.0594961, -77.07757, 5.0), "A unos 200 m de Puerta 2")
        val viewModel = SosViewModel(findPosition = { _, refresh -> if (refresh) updated else initial })
        var locationServiceOff by mutableStateOf(false)
        compose.setContent {
            val state by viewModel.state.collectAsState()
            RESILIATheme {
                SosLocationCard(state, permissionHint = false, locationEnabled = !locationServiceOff,
                    locationServiceOff = locationServiceOff,
                    onRefresh = { viewModel.updateLocation(allowed = true, refresh = true) })
            }
        }
        compose.runOnIdle { viewModel.updateLocation(allowed = true) }
        compose.onNodeWithText("Biblioteca Central Pedro Zulen").assertIsDisplayed()
        compose.onNodeWithText("Actualizar").performClick()
        compose.onNodeWithText("A unos 200 m de Puerta 2").assertIsDisplayed()

        compose.runOnIdle { locationServiceOff = true }
        compose.onNodeWithText("Activar ubicación").assertIsDisplayed()
        compose.onNodeWithText("Activa la ubicación del teléfono o escribe una referencia.").assertIsDisplayed()
    }

    @Test
    fun navigationRetainsCheckInSelectionAndOfflineStartsEmptyWithoutSendingData() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            RESILIATheme {
                MainScreens(AuthUser("demo-ui", "Usuario de prueba", "UNIVERSITY_USER"),
                    HomeUiState(isLoading = false), {})
            }
        }
        compose.onNodeWithText("REPORTAR MI ESTADO").performClick()
        compose.onNodeWithText("REGISTRAR MI ESTADO").assertIsDisplayed().assertIsNotEnabled()
        screenshot("01-checkin-inicial")
        PersonalStatus.entries.forEachIndexed { index, status ->
            compose.onNodeWithContentDescription(status.condition).performClick().assertIsSelected()
            compose.onNodeWithText("REGISTRAR MI ESTADO").assertIsDisplayed().assertIsEnabled()
            screenshot("0${index + 2}-checkin-${status.name.lowercase()}")
        }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithContentDescription(PersonalStatus.URGENT.condition).assertIsSelected()
        compose.onNodeWithText("REGISTRAR MI ESTADO").performClick()
        compose.onNodeWithText("El registro de check-in no está disponible.").assertExists()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Perfil").performClick()
        compose.onNodeWithText("Datos sin conexión").performClick()
        compose.onNodeWithText("0%").assertIsDisplayed()
        compose.onNodeWithText("Aún no se ha sincronizado").assertExists()
        compose.onNodeWithText("180 MB", substring = true).assertDoesNotExist()
        compose.onNodeWithText("12 avisos almacenados").assertDoesNotExist()
        compose.onNodeWithText("3 pendientes de entrega").assertDoesNotExist()
        compose.onNodeWithText("Ejemplo").assertDoesNotExist()
        screenshot("06-datos-sin-conexion")
        compose.onNodeWithText("Avisos oficiales").performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText("Sincronizar ahora").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Usuario de prueba").assertIsDisplayed()
    }

    @Test
    fun checkInEmitsProvidedDataAndBlocksDuplicateSubmissions() {
        var state by mutableStateOf(CheckInUiState(building = "Pabellón de prueba",
            location = CheckInLocation(-12.0, -77.0)))
        var request: CheckInRequest? = null
        compose.setContent {
            RESILIATheme {
                CheckInScreen(state, {}, { state = state.copy(selectedStatus = it) }, {
                    request = it
                    state = state.copy(isSubmitting = true)
                })
            }
        }
        compose.onNodeWithText("REGISTRAR MI ESTADO").assertIsNotEnabled()
        assertNull(request)
        compose.onNodeWithContentDescription(PersonalStatus.SAFE.condition).performClick()
        compose.onNodeWithText("REGISTRAR MI ESTADO").performClick()
        compose.runOnIdle {
            assertEquals("Estoy bien", request?.condition)
            assertEquals(state.building, request?.building)
            assertEquals(state.location, request?.location)
        }
        compose.onNodeWithText("REGISTRANDO…").assertIsNotEnabled()
        compose.onNodeWithContentDescription(PersonalStatus.EVACUATING.condition).assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(isSubmitting = false, isSaved = true) }
        compose.onNodeWithText("ESTADO GUARDADO").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun offlineSyncRemainsControlledByTheCallerAndUnavailableResourcesStayDisabled() {
        var state by mutableStateOf(OfflineDataUiState())
        var syncRequests = 0
        compose.setContent {
            RESILIATheme {
                OfflineDataScreen(state, {}, { _, _ -> error("No hay recursos disponibles") }, {
                    syncRequests++
                    state = state.copy(syncStatus = OfflineSyncStatus.SYNCING)
                }, {})
            }
        }
        compose.onNodeWithText("Sin cuota de almacenamiento asignada").assertExists()
        compose.onNodeWithText("Avisos oficiales").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Sincronizar ahora").performScrollTo().performClick()
        compose.onNode(hasText("Sincronizando…") and hasClickAction()).assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, syncRequests) }
        compose.onNodeWithText("Datos actualizados").assertDoesNotExist()
        // El módulo entrega una actualización; la pantalla solo representa esos valores.
        compose.runOnIdle {
            state = state.copy(usedBytes = 25_000_000, allocatedBytes = 100_000_000,
                syncStatus = OfflineSyncStatus.READY)
        }
        compose.onNodeWithText("25%").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("25 MB utilizados de 100 MB asignados").assertExists()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), "mockup-$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
