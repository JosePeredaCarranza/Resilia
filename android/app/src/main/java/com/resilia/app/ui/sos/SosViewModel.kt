package com.resilia.app.ui.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.resilia.app.data.local.model.LocalMessageStatus
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.data.repository.StoredMessage
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalCreationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class SosUiState(
    val referencia: String = "",
    val incidenteSeleccionado: String = "",
    val hayHeridos: String = "",
    val cantidadPersonas: String = "",
    val vulnerableSeleccionado: String = "",
    val codigoSeguimiento: String = "",
    val horaEnvio: String = "",
    val pantallaActual: String = "FORMULARIO",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val selectedMessage: StoredMessage? = null,
    val isLoadingMessage: Boolean = false,
    val position: SosPosition? = null,
    val isFindingPosition: Boolean = false,
)

class SosViewModel(
    private val createLocalMessageUseCase: CreateLocalMessageUseCase? = null,
    private val messageRepository: MessageRepository? = null,
    private val findPosition: (suspend (waitMillis: Long) -> SosPosition?)? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(SosUiState())
    val state = _state.asStateFlow()
    private var draft = SosUiState()
    private var accountId: String? = null
    private var positionSearch: Job? = null
    private var submission: Job? = null
    private var formOpen = false

    init {
        if (messageRepository != null) viewModelScope.launch {
            val displayedId = state.map { it.codigoSeguimiento }.distinctUntilChanged()
            combine(messageRepository.observeStoredMessages(), displayedId) { messages, id ->
                messages.firstOrNull { it.message.id == id }
            }.collect { stored ->
                _state.update { current ->
                    if (stored != null && stored.message.id == current.codigoSeguimiento && stored.isVisibleTo(accountId)) {
                        current.copy(selectedMessage = stored)
                    } else current
                }
            }
        }
    }

    fun bindAccount(id: String?) {
        if (accountId == id) return
        submission?.cancel()
        positionSearch?.cancel()
        accountId = id
        formOpen = false
        draft = SosUiState()
        _state.value = SosUiState()
    }

    fun updateLocation(allowed: Boolean) {
        positionSearch?.cancel()
        val search = allowed && findPosition != null
        _state.update { it.copy(position = null, isFindingPosition = search) }
        if (!search) return
        positionSearch = viewModelScope.launch {
            val position = locatePosition(PREVIEW_LOCATION_WAIT_MILLIS)
            _state.update { it.copy(position = position, isFindingPosition = false) }
        }
    }

    private suspend fun locatePosition(waitMillis: Long): SosPosition? {
        return try {
            withTimeoutOrNull(waitMillis + 500) { findPosition?.invoke(waitMillis) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    fun updateReferencia(nuevoTexto: String) {
        _state.update { it.copy(referencia = nuevoTexto, errorMessage = null) }
    }

    fun selectIncidente(incidente: String) {
        _state.update { it.copy(incidenteSeleccionado = toggleChoice(it.incidenteSeleccionado, incidente), errorMessage = null) }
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
        _state.update { it.copy(vulnerableSeleccionado = toggleChoice(it.vulnerableSeleccionado, vulnerable), errorMessage = null) }
    }

    private fun toggleChoice(current: String, option: String): String {
        val choices = if (current.isBlank()) emptyList() else current.split(", ")
        val updated = if (option in choices) choices - option else choices + option
        return updated.joinToString(", ")
    }

    fun enviarSos() {
        val actual = _state.value
        if (actual.isSubmitting || actual.pantallaActual != "FORMULARIO") return

        val refFinal = actual.referencia.trim()
        val incFinal = actual.incidenteSeleccionado.ifBlank { "Emergencia general" }
        val heridosFinal = actual.hayHeridos.ifBlank { "No especificado" }
        val cantFinal = actual.cantidadPersonas.ifBlank { "No especificado" }
        val vulnerablesFinal = actual.vulnerableSeleccionado.ifBlank { "No especificado" }

        val descripcionConsolidada = buildString {
            append(incFinal)
            if (refFinal.isNotEmpty()) append(" | Ref: $refFinal")
            append(" | Heridos: $heridosFinal | Personas: $cantFinal | Vulnerables: $vulnerablesFinal")
        }

        val useCase = createLocalMessageUseCase ?: run {
            _state.update { it.copy(errorMessage = "No se pudo preparar el almacenamiento local") }
            return
        }

        positionSearch?.cancel()
        _state.update { it.copy(isSubmitting = true, isFindingPosition = false, errorMessage = null) }
        submission = viewModelScope.launch {
            val position = locatePosition(SUBMIT_LOCATION_WAIT_MILLIS)

            val request = LocalCreationRequest.Sos(
                description = descripcionConsolidada,
                building = position?.reference ?: refFinal.ifEmpty { null },
                floor = null,
                location = position?.coordinates,
            )

            when (val result = useCase.execute(request, useDeviceLocation = findPosition == null)) {
                is LocalCreationResult.Success -> {
                    val msg = result.packet.message
                    val storedMessage = StoredMessage(
                        message = msg,
                        isLocalOrigin = true,
                        status = LocalMessageStatus.PENDING,
                        hopCount = result.packet.transit.hopCount,
                        peerAcknowledgements = 0,
                        acknowledgedByNode = false,
                        acknowledgedByCentral = false,
                    )
                    draft = SosUiState()
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            codigoSeguimiento = msg.id,
                            selectedMessage = storedMessage,
                            horaEnvio = localTime(msg.createdAt),
                            referencia = refFinal,
                            incidenteSeleccionado = incFinal,
                            hayHeridos = heridosFinal,
                            cantidadPersonas = cantFinal,
                            vulnerableSeleccionado = vulnerablesFinal,
                            pantallaActual = "CONFIRMACION",
                            position = position ?: msg.payload.reportCoordinates()?.let { SosPosition(it, null) },
                        )
                    }
                }
                is LocalCreationResult.Failure -> {
                    _state.update { it.copy(isSubmitting = false, errorMessage = result.reason) }
                }
            }
        }
    }

    fun irAFormulario() {
        formOpen = true
        _state.value = draft
    }

    fun leaveFlow() {
        saveDraft()
        formOpen = false
        positionSearch?.cancel()
        _state.value = SosUiState()
    }

    private fun saveDraft() {
        val current = _state.value
        if (formOpen && current.pantallaActual == "FORMULARIO" && !current.isSubmitting) {
            draft = current.copy(position = null, isFindingPosition = false, errorMessage = null)
        }
    }

    fun irATrazabilidad() {
        _state.update { it.copy(pantallaActual = "TRAZABILIDAD") }
    }

    fun openMessage(id: String) {
        if (_state.value.isSubmitting) return
        saveDraft()
        formOpen = false
        positionSearch?.cancel()
        _state.value = SosUiState(codigoSeguimiento = id, pantallaActual = "TRAZABILIDAD", isLoadingMessage = true)
        viewModelScope.launch {
            val stored = messageRepository?.getStoredMessage(id)?.takeIf { it.isVisibleTo(accountId) }
            if (stored == null) {
                _state.update { if (it.codigoSeguimiento == id) it.copy(isLoadingMessage = false) else it }
                return@launch
            }
            val message = stored.message
            fun text(key: String) = (message.payload[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
            _state.update {
                if (it.codigoSeguimiento != id) it else it.copy(selectedMessage = stored,
                    isLoadingMessage = false,
                    referencia = text("building"), incidenteSeleccionado = text("description").ifBlank {
                        text("condition").ifBlank { text("title") }
                    }, horaEnvio = localTime(message.createdAt))
            }
        }
    }

    fun irAAcercaDe() {
        saveDraft()
        formOpen = false
        positionSearch?.cancel()
        _state.update { it.copy(pantallaActual = "ACERCA_DE") }
    }

    private companion object {
        const val PREVIEW_LOCATION_WAIT_MILLIS = 20_000L
        const val SUBMIT_LOCATION_WAIT_MILLIS = 2_000L
    }
}

private fun localTime(timestamp: String): String = DateTimeFormatter.ofPattern("HH:mm")
    .withZone(ZoneId.systemDefault()).format(Instant.parse(timestamp))
