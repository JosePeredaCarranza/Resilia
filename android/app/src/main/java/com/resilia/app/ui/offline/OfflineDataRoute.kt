package com.resilia.app.ui.offline

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.FeatureHeader
import com.resilia.app.ui.home.MessageCard
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun OfflineDataRoute(binding: OfflineDataBinding?, onBack: () -> Unit) {
    var showMessages by rememberSaveable { mutableStateOf(false) }
    if (showMessages && binding != null) {
        val closeMessages = { showMessages = false }
        BackHandler(onBack = closeMessages)
        Column(Modifier.fillMaxSize().background(ResiliaColors.AppBackground)) {
            FeatureHeader("Mensajes P2P", closeMessages)
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (binding.state.p2pMessages.isEmpty()) item {
                    AppText("Aún no hay mensajes P2P guardados.", 14f, color = ResiliaColors.Secondary)
                }
                items(binding.state.p2pMessages, key = { it.id }) { message ->
                    MessageCard(message, binding.onOpenMessage?.let { open -> { open(message.id) } })
                }
            }
        }
        return
    }
    OfflineDataScreen(
        state = binding?.state ?: OfflineDataUiState(),
        onBack = onBack,
        onResourceEnabledChange = { kind, enabled -> binding?.onResourceEnabledChange?.invoke(kind, enabled) },
        onSynchronize = { binding?.onSynchronize?.invoke() },
        onOpenMessages = { showMessages = true },
        actionsEnabled = binding != null,
    )
}
