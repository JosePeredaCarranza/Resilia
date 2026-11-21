package com.resilia.app.ui.sos

import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.model.DeduplicationResult
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
        val fakeDao = FakeMessageDao()
        val repo = MessageRepository(fakeDao)
        val useCase = CreateLocalMessageUseCase(repo, originIdProvider = { "android-test-01" })
        val viewModel = SosViewModel(createLocalMessageUseCase = useCase, messageRepository = repo)

        viewModel.enviarSos()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("CONFIRMACION", state.pantallaActual)
        assertEquals("Sin referencia adicional", state.referencia)
        assertEquals("Emergencia general", state.incidenteSeleccionado)
        assertEquals("No especificado", state.hayHeridos)
        assertEquals("No especificado", state.cantidadPersonas)
        assertTrue(state.codigoSeguimiento.isNotBlank())
        assertNotNull(fakeDao.savedEntity)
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

    private class FakeMessageDao : MessageDao {
        var savedEntity: MessageEntity? = null

        override fun observeAllMessages(): Flow<List<MessageEntity>> = flowOf(listOfNotNull(savedEntity))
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