package com.resilia.app.ui.sos

import com.resilia.app.ui.theme.SosColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SosLocationCard(
    state: SosUiState,
    permissionHint: Boolean,
    locationEnabled: Boolean,
    onRefresh: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(SosColors.Border), Alignment.Center) {
            Text("📍", fontSize = 16.sp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Creemos que te encuentras aquí", color = SosColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            val position = state.position.takeIf { locationEnabled }
            val reference = position?.reference
            val detail = when {
                reference != null -> reference
                position != null -> "No pudimos asociar tu ubicación con un lugar del campus. Agrega una referencia."
                state.isFindingPosition -> "Buscando tu ubicación…"
                permissionHint -> "Permite el acceso a la ubicación en los ajustes de Android o escribe una referencia."
                locationEnabled -> "No se obtuvo una ubicación. Puedes escribir una referencia."
                else -> "Usa tu ubicación para buscar una referencia del campus."
            }
            Text(
                text = detail,
                color = if (reference != null) SosColors.Text else SosColors.Secondary,
                fontSize = 14.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (onRefresh != null && !state.isFindingPosition) {
                TextButton(
                    onClick = onRefresh,
                    enabled = !state.isSubmitting,
                    colors = ButtonDefaults.textButtonColors(contentColor = SosColors.Focus),
                ) {
                    Text(if (locationEnabled) "Actualizar ubicación" else "Usar mi ubicación")
                }
            }
        }
    }
}
