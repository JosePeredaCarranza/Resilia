package com.resilia.app.ui.checkin

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
internal fun CheckInRoute(binding: CheckInBinding?, onBack: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<PersonalStatus?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    if (binding != null) {
        CheckInScreen(binding.state, onBack, binding.onStatusSelected, binding.onSubmit)
    } else {
        CheckInScreen(
            state = CheckInUiState(selectedStatus = selected, errorMessage = error),
            onBack = onBack,
            onStatusSelected = {
                selected = it
                error = null
            },
            onSubmit = { error = "El registro de check-in no está disponible." },
        )
    }
}
