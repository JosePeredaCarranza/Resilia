package com.resilia.app.ui.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.data.repository.StoredMessage
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalCreationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class SosUiState(
    val ubicacionEstimada: String = "Ubicación GPS no disponible (modo offline)",
    val referencia: String = "",
    val incidenteSeleccionado: String = "",
    val hayHeridos: String = "",
    val cantidadPersonas: String = "",
    val vulnerableSeleccionado: String = "",
    val codigoSeguimiento: String = "",
    val horaEnvio: String = "",
    val historialAlertas: List<StoredMessage> = emptyList(),
    val pantallaActual: String = "FORMULARIO",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val selectedMessage: StoredMessage? = null,
)

class SosViewModel(
    private val createLocalMessageUseCase: CreateLocalMessageUseCase? = null,
    private val messageRepository: MessageRepository? = null
) : ViewModel() {

    private val _state = MutableStateFlow(SosUiState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            messageRepository?.observeStoredMessages()?.collect { lista ->
                val soloSos = lista.filter { it.message.type == ResiliaMessageType.SOS }
                _state.update { current -> current.copy(historialAlertas = soloSos,
                    selectedMessage = lista.firstOrNull { it.message.id == current.codigoSeguimiento }) }
            }
        }
    }

    fun updateReferencia(nuevoTexto: String) {
        _state.update { it.copy(referencia = nuevoTexto, errorMessage = null) }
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
            actual.copy(incidenteSeleccionado = nuevaLista.joinToString(", "), errorMessage = null)
        }
    }

    fun selectHeridos(valor: String) {
        _state.update {
            val nuevo = if (it.hayHeridos == valor) "" else valor
            it.copy(hayHeridos = nuevo, errorMessage = null)
        }
    }

    fun selectCantidadPersonas(cantidad: String) {
        _state.update {
            val nuevo = if (it.cantidadPersonas == cantidad) "" else cantidad
            it.copy(cantidadPersonas = nuevo, errorMessage = null)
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
            actual.copy(vulnerableSeleccionado = nuevaLista.joinToString(", "), errorMessage = null)
        }
    }

    fun enviarSos() {
        val actual = _state.value
        if (actual.isSubmitting) return

        val refFinal = actual.referencia.trim()
        val incFinal = actual.incidenteSeleccionado.ifBlank { "Emergencia general" }
        val heridosFinal = actual.hayHeridos.ifBlank { "No especificado" }
        val cantFinal = actual.cantidadPersonas.ifBlank { "No especificado" }
        val vulnerablesFinal = actual.vulnerableSeleccionado.ifBlank { "Ninguno" }

        val descripcionConsolidada = buildString {
            append(incFinal)
            if (refFinal.isNotEmpty()) append(" | Ref: $refFinal")
            append(" | Heridos: $heridosFinal | Personas: $cantFinal | Vulnerables: $vulnerablesFinal")
        }

        val useCase = createLocalMessageUseCase ?: run {
            _state.update { it.copy(errorMessage = "No se pudo preparar el almacenamiento local") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, errorMessage = null) }

            val request = LocalCreationRequest.Sos(
                description = descripcionConsolidada,
                building = refFinal.ifEmpty { null },
                floor = null,
                location = null
            )

            when (val result = useCase.execute(request)) {
                is LocalCreationResult.Success -> {
                    val msg = result.packet.message
                    val horaLocal = runCatching {
                        val instant = java.time.Instant.parse(msg.createdAt)
                        DateTimeFormatter.ofPattern("HH:mm")
                            .withZone(ZoneId.systemDefault())
                            .format(instant)
                    }.getOrDefault(msg.createdAt)

                    val storedMessage = messageRepository?.observeStoredMessages()?.first()
                        ?.firstOrNull { stored -> stored.message.id == msg.id }
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            codigoSeguimiento = msg.id,
                            selectedMessage = storedMessage,
                            horaEnvio = horaLocal,
                            referencia = refFinal.ifEmpty { "Sin referencia adicional" },
                            incidenteSeleccionado = incFinal,
                            hayHeridos = heridosFinal,
                            cantidadPersonas = cantFinal,
                            pantallaActual = "CONFIRMACION"
                        )
                    }
                }
                is LocalCreationResult.ValidationError -> {
                    _state.update { it.copy(isSubmitting = false, errorMessage = result.reason) }
                }
                is LocalCreationResult.StorageError -> {
                    _state.update { it.copy(isSubmitting = false, errorMessage = result.reason) }
                }
            }
        }
    }

    fun irAFormulario() {
        _state.value = SosUiState()
    }

    fun irATrazabilidad() {
        _state.update { it.copy(pantallaActual = "TRAZABILIDAD") }
    }

    fun openMessage(id: String) {
        _state.value = SosUiState(codigoSeguimiento = id, pantallaActual = "TRAZABILIDAD")
        viewModelScope.launch {
            val stored = messageRepository?.observeStoredMessages()?.first()?.firstOrNull { it.message.id == id }
                ?: return@launch
            val message = stored.message
            fun text(key: String) = message.payload[key]?.jsonPrimitive?.contentOrNull.orEmpty()
            _state.update {
                if (it.codigoSeguimiento != id) it else it.copy(selectedMessage = stored,
                    referencia = text("building"), incidenteSeleccionado = text("description").ifBlank {
                        text("condition").ifBlank { text("title") }
                    }, horaEnvio = message.createdAt)
            }
        }
    }

    fun irAAcercaDe() {
        _state.update { it.copy(pantallaActual = "ACERCA_DE") }
    }

    class Factory(
        private val createLocalMessageUseCase: CreateLocalMessageUseCase? = null,
        private val messageRepository: MessageRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SosViewModel(createLocalMessageUseCase, messageRepository) as T
        }
    }
}
