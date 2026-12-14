package com.resilia.app.ui.incident

import android.net.Uri
import androidx.annotation.RawRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.resilia.app.R
import com.resilia.app.data.local.ReportPhotos
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalCreationResult
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class IncidentKind(val title: String, @param:RawRes val icon: Int, val width: Float, val height: Float) {
    RUBBLE("Derrumbe/\nEscombros", R.raw.danger_rubble, 44.23f, 37.80f),
    BLOCKED_ROUTE("Ruta bloqueada", R.raw.danger_route, 41.20f, 42.72f),
    GAS("Fuga de gas", R.raw.danger_gas, 36.74f, 41.72f),
    CABLES("Poste caído /\nCables", R.raw.danger_cables, 39.52f, 42.12f),
}

internal data class IncidentState(
    val kind: IncidentKind? = null,
    val blocksPassage: Boolean? = null,
    val isSpreading: Boolean? = null,
    val details: String = "",
    val photo: Uri? = null,
    val submitting: Boolean = false,
    val saved: Boolean = false,
    val feedback: String? = null,
)

internal class IncidentViewModel(
    private val create: CreateLocalMessageUseCase,
    private val photos: ReportPhotos,
    private val prepareUpload: () -> Unit = {},
) : ViewModel() {
    private val mutableState = MutableStateFlow(IncidentState())
    val state = mutableState.asStateFlow()
    private var submission: Job? = null

    fun clearAccount() {
        submission?.cancel()
        mutableState.value = IncidentState()
    }

    fun open() {
        if (state.value.saved) reset()
    }

    fun reset() {
        if (!state.value.submitting) mutableState.value = IncidentState()
    }

    fun edit(change: (IncidentState) -> IncidentState) {
        mutableState.update { if (it.submitting) it else change(it).copy(saved = false, feedback = null) }
    }

    /**
     * Guarda el reporte de peligro antes de preparar su foto. Si la foto falla, el reporte sigue
     * guardado.
     */
    fun publish() {
        val draft = state.value
        val kind = draft.kind ?: return
        if (draft.submitting || draft.saved) return
        mutableState.value = draft.copy(submitting = true, feedback = null)
        submission = viewModelScope.launch {
            val description = buildString {
                append(kind.title.replace('\n', ' '))
                if (draft.details.isNotBlank()) append(" · ").append(draft.details.trim())
                draft.blocksPassage?.let { append(" · Impide el paso: ").append(if (it) "Sí" else "No") }
                draft.isSpreading?.let { append(" · Peligro expandiéndose: ").append(if (it) "Sí" else "No") }
            }
            val result = create.execute(LocalCreationRequest.Incident(description = description))
            when (result) {
                is LocalCreationResult.Success -> {
                    val message = "Reporte guardado en este dispositivo."
                    val photo = draft.photo
                    val confirmed = draft.copy(submitting = false, saved = true,
                        feedback = if (photo == null) message else "$message Guardando foto…")
                    mutableState.value = confirmed
                    if (photo != null) {
                        val detail = try {
                            photos.save(result.packet.message.id, photo)
                            prepareUpload()
                            ""
                        } catch (_: IOException) { " No se pudo guardar la foto." }
                        catch (_: SecurityException) { " No se pudo guardar la foto." }
                        mutableState.compareAndSet(confirmed, confirmed.copy(feedback = message + detail))
                    }
                }
                is LocalCreationResult.Failure ->
                    mutableState.value = draft.copy(submitting = false, feedback = result.reason)
            }
        }
    }
}
