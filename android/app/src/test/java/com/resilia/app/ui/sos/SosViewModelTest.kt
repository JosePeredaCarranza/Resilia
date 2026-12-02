package com.resilia.app.ui.sos

import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.GeoCoordinates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SosViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun seleccionarYDeseleccionarOpcionesActualizaUiState() = runTest(dispatcher) {
        val viewModel = SosViewModel()

        viewModel.updateReferencia("Pabellón FISI - Aula 204")
        viewModel.selectIncidente("Persona atrapada")
        viewModel.selectIncidente("Fuego o humo")
        viewModel.selectHeridos("SÍ")
        viewModel.selectCantidadPersonas("2 a 5")
        viewModel.selectVulnerable("Niños")

        assertEquals("Pabellón FISI - Aula 204", viewModel.state.value.referencia)
        assertEquals("Persona atrapada, Fuego o humo", viewModel.state.value.incidenteSeleccionado)
        assertEquals("SÍ", viewModel.state.value.hayHeridos)
        assertEquals("2 a 5", viewModel.state.value.cantidadPersonas)
        assertEquals("Niños", viewModel.state.value.vulnerableSeleccionado)

        viewModel.selectIncidente("Persona atrapada")
        viewModel.selectHeridos("SÍ")
        assertEquals("Fuego o humo", viewModel.state.value.incidenteSeleccionado)
        assertEquals("", viewModel.state.value.hayHeridos)
    }

    @Test
    fun enviarSosConCamposVaciosPersisteLocalmenteYPasaAConfirmacion() = runTest(dispatcher) {
        val fakeDao = FakeMessageDao(observation = flow { awaitCancellation() })
        val repo = MessageRepository(fakeDao)
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-test-01" })
        val viewModel = SosViewModel(createLocalMessageUseCase = useCase, messageRepository = repo)

        viewModel.enviarSos()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("CONFIRMACION", state.pantallaActual)
        assertEquals("", state.referencia)
        assertEquals("Emergencia general", state.incidenteSeleccionado)
        assertEquals("No especificado", state.hayHeridos)
        assertEquals("No especificado", state.cantidadPersonas)
        assertEquals("No especificado", state.vulnerableSeleccionado)
        assertTrue(state.codigoSeguimiento.isNotBlank())
        assertNotNull(fakeDao.savedEntity)
        assertEquals(state.codigoSeguimiento, state.selectedMessage?.message?.id)
    }

    @Test
    fun unErrorDeGpsNoImpideMostrarElResumenDelSos() = runTest(dispatcher) {
        val repo = MessageRepository(FakeMessageDao())
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-test-01" })
        val viewModel = SosViewModel(useCase, repo, findPosition = { _, _ -> error("GPS no disponible") })

        viewModel.enviarSos()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.isSubmitting)
        assertEquals("CONFIRMACION", viewModel.state.value.pantallaActual)
    }

    @Test
    fun previewAceptaUnaLecturaLentaYElEnvioEsperaUnSegundo() = runTest(dispatcher) {
        val repo = MessageRepository(FakeMessageDao())
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-test-01" })
        val position = SosPosition(GeoCoordinates(-12.05563, -77.08566, 5.0), null)
        val viewModel = SosViewModel(useCase, repo, findPosition = { _, _ ->
            delay(3_000)
            position
        })

        viewModel.updateLocation(allowed = true)
        advanceTimeBy(2_600)
        assertTrue(viewModel.state.value.isFindingPosition)
        advanceTimeBy(401)
        assertEquals(position, viewModel.state.value.position)

        viewModel.enviarSos()
        advanceTimeBy(999)
        assertTrue(viewModel.state.value.isSubmitting)
        advanceTimeBy(1)
        testScheduler.runCurrent()

        val state = viewModel.state.value
        assertEquals("CONFIRMACION", state.pantallaActual)
        assertFalse(state.isSubmitting)
        assertEquals(null, requireNotNull(state.selectedMessage).message.payload.reportCoordinates())
    }

    @Test
    fun sosConservaLaReferenciaAlVolverYGuardaElLugarConGps() = runTest(dispatcher) {
        val repo = MessageRepository(FakeMessageDao())
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-test-01" })
        val coordinates = GeoCoordinates(lat = -12.0557652, lon = -77.0856745, accuracyMeters = 5.0)
        val place = "Dentro de la Ciudad Universitaria · Biblioteca Central Pedro Zulen"
        val position = SosPosition(coordinates, place)
        val viewModel = SosViewModel(useCase, repo, findPosition = { _, _ -> position })

        viewModel.irAFormulario()
        viewModel.updateReferencia("Segundo piso")
        viewModel.leaveFlow()
        viewModel.irAFormulario()
        assertEquals("Segundo piso", viewModel.state.value.referencia)

        viewModel.updateLocation(allowed = true)
        advanceUntilIdle()
        assertEquals(position, viewModel.state.value.position)
        viewModel.enviarSos()
        advanceUntilIdle()

        val state = viewModel.state.value
        val payload = requireNotNull(state.selectedMessage).message.payload
        assertEquals("CONFIRMACION", state.pantallaActual)
        assertEquals(coordinates, payload.reportCoordinates())
        assertEquals("\"$place\"", payload["building"].toString())
        assertTrue(payload["description"].toString().contains("Ref: Segundo piso"))
    }

    @Test
    fun actualizarUbicacionPideUnaLecturaNuevaAunqueDemoreMasQueLaVistaPrevia() = runTest(dispatcher) {
        val position = SosPosition(GeoCoordinates(-12.05563, -77.08566, 5.0), null)
        val viewModel = SosViewModel(findPosition = { waitMillis, refresh ->
            assertTrue(refresh)
            assertEquals(30_000L, waitMillis)
            delay(25_000)
            position
        })

        viewModel.updateLocation(allowed = true, refresh = true)
        advanceTimeBy(24_999)
        assertTrue(viewModel.state.value.isFindingPosition)
        advanceUntilIdle()

        assertEquals(position, viewModel.state.value.position)
        assertFalse(viewModel.state.value.isFindingPosition)
    }

    @Test
    fun navegacionEntrePantallasSosCambiaEstadoCorrectamente() = runTest(dispatcher) {
        val viewModel = SosViewModel()

        viewModel.irATrazabilidad()
        assertEquals("TRAZABILIDAD", viewModel.state.value.pantallaActual)

        viewModel.irAAcercaDe()
        assertEquals("ACERCA_DE", viewModel.state.value.pantallaActual)

        viewModel.irAFormulario()
        assertEquals("FORMULARIO", viewModel.state.value.pantallaActual)
    }

    private class FakeMessageDao(private val observation: Flow<List<MessageEntity>>? = null) : MessageDao {
        var savedEntity: MessageEntity? = null

        override fun observeAllMessages(): Flow<List<MessageEntity>> = observation ?: flowOf(listOfNotNull(savedEntity))
        override fun observeById(id: String) = observeAllMessages().map { rows -> rows.firstOrNull { it.id == id } }
        override fun observeVisibleMessages(owner: String) = observeAllMessages().map { rows ->
            rows.filter { it.originId == owner || it.receivedFrom != null }
        }
        override fun observeIncomingEmergencyIds(owner: String) = observeAllMessages().map { rows ->
            rows.filter { it.receivedFrom != null && it.originId != owner && it.type in setOf("NOTICE", "SOS", "INCIDENT") }
                .map { it.id }
        }
        override suspend fun getById(id: String): MessageEntity? = savedEntity?.takeIf { it.id == id }
        override suspend fun insertMessageIfAbsent(message: MessageEntity): Long {
            savedEntity = message
            return 1L
        }
        override suspend fun getRelayableInventoryPage(nowIso: String, limit: Int, offset: Int): List<MessageEntity> = emptyList()
        override suspend fun getPendingForNodeBatch(nowIso: String, limit: Int): List<MessageEntity> = emptyList()
        override suspend fun getPendingForCentralBatch(nowIso: String, limit: Int): List<MessageEntity> = emptyList()
        override suspend fun getMessagesByIdsOrdered(requestedIds: List<String>): List<MessageEntity> = emptyList()
        override suspend fun updateMinHopCountIfLower(id: String, newHopCount: Int): Int = 1
        override suspend fun incrementPeerAck(id: String): Int = 1
        override suspend fun markNodeAck(id: String): Int = 1
        override suspend fun markCentralAck(id: String): Int = 1
        override suspend fun markExpiredMessages(nowIso: String): Int = 0
        override suspend fun insertReceiptEvent(receiptEvent: ReceiptEventEntity): Long = 1L
        override suspend fun getReceiptEventsForMessage(messageId: String): List<ReceiptEventEntity> = emptyList()
        override suspend fun persistIncomingMessage(entity: MessageEntity, receiptEvent: ReceiptEventEntity): DeduplicationResult {
            savedEntity = entity
            return DeduplicationResult.ACCEPTED
        }
    }
}
