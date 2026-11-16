package com.resilia.app.ui.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SosUiState(
    val ubicacionEstimada: String = "Pabellón de Sistemas (FISI) - Aprox. 30 m",
    val referencia: String = "",
    val incidenteSeleccionado: String = "",
    val hayHeridos: String = "",
    val cantidadPersonas: String = "",
    val vulnerableSeleccionado: String = "",
    val codigoSeguimiento: String = "SOS-7F3K9D",
    val horaEnvio: String = "10:32",
    val historialAlertas: List<SosEntity> = emptyList(),
    val pantallaActual: String = "FORMULARIO"
)

class SosViewModel(
    private val repository: SosRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(SosUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository?.listarTodas()?.collect { lista ->
                _state.update { it.copy(historialAlertas = lista) }
            }
        }
    }

    fun updateReferencia(nuevoTexto: String) {
        _state.update { it.copy(referencia = nuevoTexto) }
    }

    fun selectIncidente(incidente: String) {
        _state.update { actual ->
            val listaActual = if (actual.incidenteSeleccionado.isBlank()) {
                emptyList()
            } else {
                actual.incidenteSeleccionado.split(", ")
            }
            val nuevaLista = if (incidente in listaActual) {
                listaActual - incidente
            } else {
                listaActual + incidente
            }
            actual.copy(incidenteSeleccionado = nuevaLista.joinToString(", "))
        }
    }

    fun selectHeridos(valor: String) {
        _state.update {
            val nuevo = if (it.hayHeridos == valor) "" else valor
            it.copy(hayHeridos = nuevo)
        }
    }

    fun selectCantidadPersonas(cantidad: String) {
        _state.update {
            val nuevo = if (it.cantidadPersonas == cantidad) "" else cantidad
            it.copy(cantidadPersonas = nuevo)
        }
    }

    fun selectVulnerable(vulnerable: String) {
        _state.update { actual ->
            val listaActual = if (actual.vulnerableSeleccionado.isBlank()) {
                emptyList()
            } else {
                actual.vulnerableSeleccionado.split(", ")
            }
            val nuevaLista = if (vulnerable in listaActual) {
                listaActual - vulnerable
            } else {
                listaActual + vulnerable
            }
            actual.copy(vulnerableSeleccionado = nuevaLista.joinToString(", "))
        }
    }

    fun enviarSos() {
        val actual = _state.value
        val refFinal = actual.referencia.ifBlank { "Sin referencia adicional" }
        val incFinal = actual.incidenteSeleccionado.ifBlank { "Emergencia general (No especificado)" }
        val heridosFinal = actual.hayHeridos.ifBlank { "No especificado" }
        val cantFinal = actual.cantidadPersonas.ifBlank { "No especificado" }

        viewModelScope.launch {
            repository?.insertar(
                SosEntity(
                    codigoSeguimiento = actual.codigoSeguimiento,
                    referencia = refFinal,
                    incidente = incFinal,
                    hayHeridos = heridosFinal,
                    cantidadPersonas = cantFinal,
                    vulnerables = actual.vulnerableSeleccionado.ifBlank { "Ninguno" },
                    horaEnvio = actual.horaEnvio
                )
            )
            _state.update {
                it.copy(
                    referencia = refFinal,
                    incidenteSeleccionado = incFinal,
                    hayHeridos = heridosFinal,
                    cantidadPersonas = cantFinal,
                    pantallaActual = "CONFIRMACION"
                )
            }
        }
    }

    fun irAFormulario() {
        _state.update { it.copy(pantallaActual = "FORMULARIO") }
    }

    fun irATrazabilidad() {
        _state.update { it.copy(pantallaActual = "TRAZABILIDAD") }
    }

    fun irAAcercaDe() {
        _state.update { it.copy(pantallaActual = "ACERCA_DE") }
    }

    class Factory(private val repository: SosRepository? = null) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SosViewModel(repository) as T
        }
    }
}