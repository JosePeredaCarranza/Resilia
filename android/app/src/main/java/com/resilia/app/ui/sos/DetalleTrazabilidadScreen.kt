package com.resilia.app.ui.sos

import com.resilia.app.ui.theme.SosColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.ui.components.FeatureHeader
import com.resilia.app.ui.components.FeatureMessage
import java.io.File
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
fun DetalleTrazabilidadScreen(
    state: SosUiState,
    onVolverClick: () -> Unit,
    photo: File? = null,
) {
    val stored = state.selectedMessage
    val message = stored?.message
    val isOwn = stored?.isLocalOrigin == true
    val title = when (message?.type) {
        ResiliaMessageType.NOTICE -> "Aviso recibido"
        ResiliaMessageType.INCIDENT -> "Reporte de peligro"
        ResiliaMessageType.CHECK_IN -> "Estado personal"
        ResiliaMessageType.SOS -> "Alerta SOS"
        else -> "Detalle del mensaje"
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SosColors.Background)
            .navigationBarsPadding()
    ) {
        FeatureHeader(if (isOwn) "Detalle y trazabilidad" else title, onVolverClick,
            Modifier.background(SosColors.Panel).statusBarsPadding().padding(top = 8.dp))

        Column(
            modifier = Modifier
                .weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (message == null) {
                FeatureMessage(if (state.isLoadingMessage) "Cargando mensaje…" else "Mensaje no disponible.")
                return@Column
            }
            SosPanel {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        color = SosColors.DangerText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    val headline = (message.payload["title"] as? JsonPrimitive)?.contentOrNull
                        ?.takeIf { it.isNotBlank() } ?: state.referencia
                    if (headline.isNotBlank()) {
                        Text(headline, color = SosColors.Text, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    }
                    val description = state.incidenteSeleccionado
                    if (description.isNotBlank() && description != headline) {
                        Text(description, color = SosColors.Secondary, fontSize = 13.sp)
                    }
                    if (message.type != ResiliaMessageType.SOS) {
                        message.payload.reportCoordinates()?.let {
                            Text("Ubicación GPS · ${it.displayText()}", color = SosColors.Text, fontSize = 13.sp)
                        }
                    }
                    Text(
                        text = if (isOwn && message.type != ResiliaMessageType.CHECK_IN)
                            "#${state.codigoSeguimiento}" else state.horaEnvio,
                        color = SosColors.Secondary,
                        fontSize = 13.sp
                    )
                }
            }

            if (photo != null) {
                AsyncImage(model = photo, contentDescription = "Foto del reporte",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp))
            }

            if (isOwn) {
                TarjetaTransitoMesh(stored)
                TarjetaLineaTiempoTrazabilidad(hora = state.horaEnvio, message = stored)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
fun PreviewDetalleTrazabilidad() {
    DetalleTrazabilidadScreen(
        state = SosUiState(referencia = "Nuevo Pabellón FISI, Piso 2, aula 201"),
        onVolverClick = {}
    )
}
