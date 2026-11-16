package com.resilia.app.ui.sos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
    fun enviarSosConCamposVaciosAplicaValoresPorDefectoYPasaAConfirmacion() = runTest(dispatcher) {
        val viewModel = SosViewModel()

        viewModel.enviarSos()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("CONFIRMACION", state.pantallaActual)
        assertEquals("Sin referencia adicional", state.referencia)
        assertEquals("Emergencia general (No especificado)", state.incidenteSeleccionado)
        assertEquals("No especificado", state.hayHeridos)
        assertEquals("No especificado", state.cantidadPersonas)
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
}