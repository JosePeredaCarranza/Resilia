package com.resilia.app.ui.checkin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.GeoCoordinates
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalCreationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CheckInViewModel(
    private val createLocalMessageUseCase: CreateLocalMessageUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(CheckInUiState())
    val state = _state.asStateFlow()

    fun onStatusSelected(status: PersonalStatus) {
        _state.update {
            it.copy(selectedStatus = status, errorMessage = null, feedbackMessage = null)
        }
    }

    fun submit(request: CheckInRequest) {
        if (_state.value.isSubmitting) return

        viewModelScope.launch {
            _state.update { it.copy(isSubmitting = true, errorMessage = null, feedbackMessage = null) }

            val domainRequest = LocalCreationRequest.CheckIn(
                condition = request.condition,
                building = request.building,
                location = request.location?.let { GeoCoordinates(it.latitude, it.longitude) }
            )

            when (val result = createLocalMessageUseCase.execute(domainRequest)) {
                is LocalCreationResult.Success -> {
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            selectedStatus = request.status,
                            feedbackMessage = "Estado guardado localmente (${result.packet.message.id.take(8)}). Pendiente de envío P2P/Nodo."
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

    class Factory(
        private val createLocalMessageUseCase: CreateLocalMessageUseCase
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CheckInViewModel(createLocalMessageUseCase) as T
        }
    }
}