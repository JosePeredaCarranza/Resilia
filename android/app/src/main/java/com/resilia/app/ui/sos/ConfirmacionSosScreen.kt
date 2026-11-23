package com.resilia.app.ui.sos

import com.resilia.app.ui.theme.SosColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ConfirmacionSosScreen(
    state: SosUiState,
    onCerrarClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SosColors.Background)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f)
                .verticalScroll(rememberScrollState()).padding(top = 28.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(SosColors.Success.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(SosColors.Success),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "✓",
                        color = SosColors.OnSuccess,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Text(
                text = "Alerta SOS guardada",
                color = SosColors.Text,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                text = "Código de seguimiento: ${state.codigoSeguimiento}",
                color = SosColors.Secondary,
                fontSize = 14.sp
            )

            SosPanel {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "DETALLES DEL SOS",
                        color = SosColors.Secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    val estimated = state.position?.reference
                    estimated?.let { Text(it, color = SosColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                    if (state.referencia.isNotBlank()) {
                        Text("Tu referencia · ${state.referencia}", color = SosColors.Text, fontSize = 14.sp)
                    } else if (estimated == null) {
                        Text("Sin referencia registrada", color = SosColors.Secondary, fontSize = 14.sp)
                    }
                    Text(
                        text = "⚠️  ${state.incidenteSeleccionado} | Hay heridos: ${state.hayHeridos}",
                        color = SosColors.Secondary,
                        fontSize = 14.sp
                    )
                }
            }

            TarjetaTransitoMesh(state.selectedMessage)

            TarjetaLineaTiempoTrazabilidad(hora = state.horaEnvio, message = state.selectedMessage)
        }

        Button(
            onClick = onCerrarClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .height(52.dp),
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SosColors.MutedPanel)
        ) {
            Text(
                text = "Cerrar",
                color = SosColors.Text,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
fun PreviewConfirmacionSos() {
    ConfirmacionSosScreen(
        state = SosUiState(referencia = "Nuevo Pabellón FISI - Piso 2 - Aula 201"),
        onCerrarClick = {}
    )
}
