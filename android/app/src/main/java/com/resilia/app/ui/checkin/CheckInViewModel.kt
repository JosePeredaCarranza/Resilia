package com.resilia.app.ui.checkin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.domain.creation.GeoCoordinates
import com.resilia.app.domain.creation.LocalCreationRequest
import com.resilia.app.domain.creation.LocalCreationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CheckInViewModel(
    private val createLocalMessageUseCase: CreateLocalMessageUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(CheckInUiState())
    val state = _state.asStateFlow()
    private var submission: Job? = null

    fun clearAccount() {
        submission?.cancel()
        _state.value = CheckInUiState()
    }

    fun reset() {
        if (!_state.value.isSubmitting) _state.value = CheckInUiState()
    }

    fun onStatusSelected(status: PersonalStatus) {
        _state.update {
            if (it.isSubmitting || it.selectedStatus == status) it
            else it.copy(selectedStatus = status, isSaved = false, errorMessage = null)
        }
    }

    fun submit(request: CheckInRequest) {
        val current = _state.value
        if (current.isSubmitting || current.isSaved || request.status != current.selectedStatus) return
        _state.value = current.copy(isSubmitting = true, errorMessage = null)

        submission = viewModelScope.launch {
            val domainRequest = LocalCreationRequest.CheckIn(
                condition = request.condition,
                building = request.building,
                location = request.location?.let { GeoCoordinates(it.latitude, it.longitude) }
            )

            when (val result = createLocalMessageUseCase.execute(domainRequest)) {
                is LocalCreationResult.Success -> _state.update { it.copy(isSubmitting = false, isSaved = true) }
                is LocalCreationResult.Failure -> {
                    _state.update { it.copy(isSubmitting = false, errorMessage = result.reason) }
                }
            }
        }
    }
}
