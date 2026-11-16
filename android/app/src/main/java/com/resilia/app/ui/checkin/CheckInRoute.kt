package com.resilia.app.ui.checkin

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
internal fun CheckInRoute(binding: CheckInBinding?, onBack: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<PersonalStatus?>(null) }
    var feedback by rememberSaveable { mutableStateOf<String?>(null) }

    // Al conectar el ViewModel, pasar su estado observado y sus eventos en CheckInBinding.
    // El resultado del envío debe volver por state; aquí no asumimos que ya se entregó.
    if (binding != null) {
        CheckInScreen(binding.state, onBack, binding.onStatusSelected, binding.onSubmit)
    } else {
        CheckInScreen(
            state = CheckInUiState(selectedStatus = selected, feedbackMessage = feedback),
            onBack = onBack,
            onStatusSelected = { selected = it; feedback = null },
            onSubmit = {
                feedback = "Vista de prueba: ${it.condition}. El envío todavía no está conectado."
            },
        )
    }
}
