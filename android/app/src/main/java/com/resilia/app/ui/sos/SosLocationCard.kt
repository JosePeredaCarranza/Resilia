package com.resilia.app.ui.sos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.theme.LocalResiliaDark
import com.resilia.app.ui.theme.ResiliaColors
import com.resilia.app.ui.theme.SosColors

@Composable
internal fun SosLocationCard(
    state: SosUiState,
    permissionHint: Boolean,
    locationEnabled: Boolean,
    onRefresh: (() -> Unit)?,
    narrow: Boolean = false,
    locationServiceOff: Boolean = false,
) {
    val position = state.position.takeIf { locationEnabled }
    val reference = position?.reference
    val title = when {
        reference != null -> "Creemos que te encuentras aquí"
        state.isFindingPosition && position == null -> "Buscando tu ubicación…"
        else -> "Ubicación no identificada"
    }
    val detail = when {
        reference != null -> reference
        position != null -> "No pudimos asociar tu ubicación con un lugar del campus. Agrega una referencia."
        locationServiceOff -> "Activa la ubicación del teléfono o escribe una referencia."
        state.isFindingPosition -> "Buscando una referencia del campus."
        permissionHint -> "Permite la ubicación precisa en los ajustes de Android o escribe una referencia."
        locationEnabled -> "No se obtuvo una ubicación. Puedes escribir una referencia."
        else -> "Indica un lugar o referencia del campus."
    }
    val yellow = SosFormColors.Yellow
    val status = when {
        reference == null -> yellow
        LocalResiliaDark.current -> ResiliaColors.Success
        else -> SosColors.SuccessText
    }

    Column(verticalArrangement = Arrangement.spacedBy(if (narrow) 11.dp else 9.dp)) {
        SosFormHeading("Ubicación") {
            if (onRefresh != null && !state.isFindingPosition) {
                val label = when {
                    locationServiceOff -> "Activar ubicación"
                    permissionHint && !locationEnabled -> "Abrir ajustes de permisos"
                    locationEnabled -> "Actualizar"
                    else -> "Usar mi ubicación"
                }
                val color = if (state.isSubmitting) ResiliaColors.Muted else yellow
                Row(
                    modifier = Modifier.heightIn(min = 22.dp).clickable(
                        enabled = !state.isSubmitting,
                        onClickLabel = if (locationEnabled) "Actualizar ubicación" else label,
                        role = Role.Button,
                        onClick = onRefresh,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SosFormIcon(R.raw.sos_form_refresh, 15, color)
                    AppText(label, 12f, color = color, weight = FontWeight.Bold)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (narrow) 66.dp else 62.dp)
                .background(ResiliaColors.Card, RoundedCornerShape(12.dp))
                .padding(horizontal = 13.dp, vertical = if (narrow) 11.dp else 9.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).background(yellow.copy(alpha = .10f), CircleShape), Alignment.Center) {
                SosFormIcon(R.raw.sos_form_pin, 21, yellow)
            }
            Column(
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                AppText(title, 13f, weight = FontWeight.Bold)
                AppText(detail, 11f, color = if (reference != null) ResiliaColors.BrandText else ResiliaColors.Muted)
            }
            Box(Modifier.size(8.dp).background(status, CircleShape))
        }
    }
}
