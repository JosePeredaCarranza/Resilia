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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.ZoneId
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.data.local.entity.SyncAttempt
import com.resilia.app.data.sync.ReportAttention
import kotlinx.coroutines.flow.Flow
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
    val syncAttempt: SyncAttempt? = null,
    val isRetrying: Boolean = false,
    val retryFeedback: String? = null,
    val attention: ReportAttention? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SosViewModel(
    private val createLocalMessageUseCase: CreateLocalMessageUseCase? = null,
    private val messageRepository: MessageRepository? = null,
    private val findPosition: (suspend (waitMillis: Long, refresh: Boolean) -> SosPosition?)? = null,
    private val observeAttempt: (String) -> Flow<SyncAttempt?> = { flowOf(null) },
    private val retryReport: (suspend (String) -> Result<Unit>)? = null,
    private val observeAttention: (String) -> Flow<ReportAttention> = { flowOf() },
) : ViewModel() {

    private val _state = MutableStateFlow(SosUiState())
    val state = _state.asStateFlow()
    private var draft = SosUiState()
    private var accountId: String? = null
    private var positionSearch: Job? = null
    private var submission: Job? = null
    private var formOpen = false

    init {
        viewModelScope.launch {
            state.map { current ->
                current.selectedMessage?.takeIf { stored ->
                    current.pantallaActual == "TRAZABILIDAD" && stored.message.originId == accountId &&
                        stored.acknowledgedByNode && stored.message.type in setOf(ResiliaMessageType.SOS, ResiliaMessageType.INCIDENT)
                }?.message?.id
            }.distinctUntilChanged().flatMapLatest { id ->
                if (id == null) flowOf(null) else observeAttention(id).map { id to it }
            }.collect { result ->
                if (result != null) _state.update {
                    if (it.codigoSeguimiento == result.first) it.copy(attention = result.second) else it
                }
            }
        }
        viewModelScope.launch {
            state.map { it.codigoSeguimiento }.distinctUntilChanged()
                .flatMapLatest { id ->
                    if (id.isBlank()) flowOf(id to null) else observeAttempt(id).map { id to it }
                }
                .collect { (id, attempt) ->
                    _state.update { if (it.codigoSeguimiento == id) it.copy(syncAttempt = attempt) else it }
                }
        }
        if (messageRepository != null) viewModelScope.launch {
            val displayedId = state.map { it.codigoSeguimiento }.distinctUntilChanged()
            displayedId.flatMapLatest { id ->
                if (id.isBlank()) flowOf(null) else messageRepository.observeStoredMessage(id)
            }.collect { stored ->
                _state.update { current ->
                    if (stored != null && stored.message.id == current.codigoSeguimiento && stored.isVisibleTo(accountId)) {
                        current.copy(selectedMessage = stored)
                    } else current
                }
            }
        }
    }

    fun retryDelivery() {
        val current = state.value
        val owner = accountId ?: return
        val message = current.selectedMessage ?: return
        val retry = retryReport ?: return
        if (current.isRetrying || message.message.originId != owner ||
            message.acknowledgedByNode || current.syncAttempt?.rejected == true || message.expiresAt <= Instant.now()) return
        val id = message.message.id
        _state.update { it.copy(isRetrying = true, retryFeedback = null) }
        viewModelScope.launch {
            val result = retry(id)
            _state.update {
                if (it.codigoSeguimiento != id || accountId != owner) it
                else it.copy(isRetrying = false, retryFeedback = if (result.isFailure)
                    "El reporte sigue guardado. Volveremos a intentar el envío." else null)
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

    fun updateLocation(allowed: Boolean, refresh: Boolean = false) {
        positionSearch?.cancel()
        val search = allowed && findPosition != null
        _state.update { it.copy(position = null, isFindingPosition = search) }
        if (!search) return
        val waitMillis = if (refresh) REFRESH_LOCATION_WAIT_MILLIS else PREVIEW_LOCATION_WAIT_MILLIS
        positionSearch = viewModelScope.launch {
            val position = locatePosition(
                waitMillis,
                timeoutMillis = waitMillis + 500,
                refresh = refresh,
            )
            _state.update { it.copy(position = position, isFindingPosition = false) }
        }
    }

    private suspend fun locatePosition(
        waitMillis: Long,
        timeoutMillis: Long = waitMillis,
        refresh: Boolean = false,
    ): SosPosition? {
        return try {
            withTimeoutOrNull(timeoutMillis) { findPosition?.invoke(waitMillis, refresh) }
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

    /**
     * Espera un momento por la ubicación y guarda el SOS aunque no consiga una lectura. Muestra la
     * confirmación cuando el teléfono ya guardó el reporte.
     */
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

        val currentSearch = positionSearch?.takeIf { it.isActive }
        _state.update { it.copy(isSubmitting = true, isFindingPosition = false, errorMessage = null) }
        submission = viewModelScope.launch {
            val position = if (currentSearch == null) locatePosition(SUBMIT_LOCATION_WAIT_MILLIS)
                else withTimeoutOrNull(SUBMIT_LOCATION_WAIT_MILLIS) {
                    currentSearch.join()
                    _state.value.position
                }
            currentSearch?.cancel()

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
        const val REFRESH_LOCATION_WAIT_MILLIS = 30_000L
        const val SUBMIT_LOCATION_WAIT_MILLIS = 1_000L
    }
}

private fun localTime(timestamp: String): String = DateTimeFormatter.ofPattern("HH:mm")
    .withZone(ZoneId.systemDefault()).format(Instant.parse(timestamp))
