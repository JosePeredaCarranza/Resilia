package com.resilia.app.ui.offline

import androidx.compose.runtime.Composable

@Composable
internal fun OfflineDataRoute(binding: OfflineDataBinding?, onBack: () -> Unit) {
    // Pasar aquí los valores observados del almacenamiento y del servicio de sincronización.
    // Mientras no se entregue ese estado, mostramos 0 % y dejamos las acciones deshabilitadas.
    OfflineDataScreen(
        state = binding?.state ?: OfflineDataUiState(),
        onBack = onBack,
        onResourceEnabledChange = { kind, enabled -> binding?.onResourceEnabledChange?.invoke(kind, enabled) },
        onSynchronize = { binding?.onSynchronize?.invoke() },
        onOpenMessages = { binding?.onOpenMessages?.invoke() },
        actionsEnabled = binding != null,
    )
}
