package com.resilia.app.ui.checkin

enum class PersonalStatus(val condition: String) {
    SAFE("Estoy bien"),
    EVACUATING("Estoy evacuando / En movimiento"),
    NEEDS_SUPPORT("Necesito apoyo no urgente"),
    URGENT("Necesito ayuda urgente"),
}

data class CheckInLocation(val latitude: Double, val longitude: Double)

/** Datos de presentación. La ubicación y el edificio los entrega quien abre la pantalla. */
data class CheckInUiState(
    val selectedStatus: PersonalStatus? = null,
    val building: String? = null,
    val location: CheckInLocation? = null,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val feedbackMessage: String? = null,
)

/** Intención de envío; la UI no crea paquetes, identificadores ni registros locales. */
data class CheckInRequest(
    val status: PersonalStatus,
    val building: String?,
    val location: CheckInLocation?,
) {
    val condition: String get() = status.condition
}

data class CheckInBinding(
    val state: CheckInUiState,
    val onStatusSelected: (PersonalStatus) -> Unit,
    val onSubmit: (CheckInRequest) -> Unit,
)
