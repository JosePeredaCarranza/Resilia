package com.resilia.app.ui.incident

import android.net.Uri
import androidx.annotation.RawRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.R
import com.resilia.app.data.local.ReportPhotos
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalCreationResult
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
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
    val blocksPassage: Boolean = false,
    val isSpreading: Boolean = false,
    val details: String = "",
    val photo: Uri? = null,
    val submitting: Boolean = false,
    val saved: Boolean = false,
    val feedback: String? = null,
)

internal class IncidentViewModel(
    private val create: CreateLocalMessageUseCase,
    private val photos: ReportPhotos,
) : ViewModel() {
    private val mutableState = MutableStateFlow(IncidentState())
    val state = mutableState.asStateFlow()

    fun reset() { if (!state.value.submitting) mutableState.value = IncidentState() }

    fun edit(change: (IncidentState) -> IncidentState) {
        mutableState.update { if (it.submitting) it else change(it).copy(saved = false, feedback = null) }
    }

    fun publish() {
        val draft = state.value
        val kind = draft.kind ?: return
        if (draft.submitting || draft.saved) return
        mutableState.value = draft.copy(submitting = true, feedback = null)
        viewModelScope.launch {
            val description = buildString {
                append(kind.title.replace('\n', ' '))
                if (draft.details.isNotBlank()) append(" · ").append(draft.details.trim())
                append(" · Impide el paso: ").append(if (draft.blocksPassage) "Sí" else "No")
                append(" · Peligro expandiéndose: ").append(if (draft.isSpreading) "Sí" else "No")
            }
            val result = create.execute(LocalCreationRequest.Incident(description = description))
            mutableState.value = when (result) {
                is LocalCreationResult.Success -> {
                    val photoSaved = try {
                        draft.photo?.let { photos.save(result.packet.message.id, it) }
                        true
                    } catch (_: IOException) { false }
                    catch (_: SecurityException) { false }
                    val detail = if (photoSaved) "" else " No se pudo guardar la foto."
                    draft.copy(submitting = false, saved = true,
                        feedback = "Reporte guardado en este dispositivo.$detail")
                }
                is LocalCreationResult.ValidationError -> draft.copy(submitting = false, feedback = result.reason)
                is LocalCreationResult.StorageError -> draft.copy(submitting = false, feedback = result.reason)
            }
        }
    }

    class Factory(private val create: CreateLocalMessageUseCase, private val photos: ReportPhotos) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = IncidentViewModel(create, photos) as T
    }
}
