package com.resilia.app.ui.sos

import com.resilia.app.ui.theme.SosColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.resilia.app.core.protocol.model.ResiliaMessageType
import com.resilia.app.ui.components.EmergencyHeader
import com.resilia.app.ui.components.FeatureMessage
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
fun DetalleTrazabilidadScreen(
    state: SosUiState,
    onVolverClick: () -> Unit,
    photo: File? = null,
    onRetryDelivery: (() -> Unit)? = null,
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
        EmergencyHeader(if (isOwn) "Detalle y trazabilidad" else title, onVolverClick, SosColors.Panel)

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
                    if (isOwn && message.type != ResiliaMessageType.SOS) {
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
                state.attention?.let { attention ->
                    val text = when (attention.state) {
                        "EN_ATENCION" -> "En atención"
                        "RESUELTO" -> "Resuelto"
                        else -> "En espera de atención"
                    }
                    SosPanel {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("Atención del reporte", color = SosColors.Text, fontWeight = FontWeight.Bold)
                            Text(text, color = SosColors.Secondary)
                            attention.updated_at?.let {
                                Text(deliveryTime(Instant.parse(it).toEpochMilli()), color = SosColors.Secondary)
                            }
                        }
                    }
                }
                if (!stored.acknowledgedByNode) {
                    DeliveryAttempt(state, stored.expiresAt > Instant.now(), onRetryDelivery)
                }
            }
        }
    }
}

@Composable
private fun DeliveryAttempt(state: SosUiState, canSend: Boolean, onRetry: (() -> Unit)?) {
    val attempt = state.syncAttempt
    SosPanel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Envío al Nodo", color = SosColors.Text, fontWeight = FontWeight.Bold)
            attempt?.attemptedAt?.let {
                Text("Último intento · " + deliveryTime(it), color = SosColors.Secondary)
            }
            if (attempt?.rejected == true) {
                Text(rejectionMessage(attempt.reason), color = SosColors.DangerText)
            } else if (!canSend) {
                Text("Terminó el plazo de envío. El reporte sigue en tu historial.", color = SosColors.Secondary)
            } else {
                if (attempt != null && attempt.retryAt > System.currentTimeMillis()) {
                    Text("Próximo intento · " + deliveryTime(attempt.retryAt), color = SosColors.Secondary)
                }
                state.retryFeedback?.let { Text(it, color = SosColors.Secondary) }
                if (onRetry != null) TextButton(onClick = onRetry, enabled = !state.isRetrying) {
                    Text(if (state.isRetrying) "Enviando…" else "Reintentar envío")
                }
            }
        }
    }
}

private fun rejectionMessage(reason: String?) = when (reason) {
    "EXPIRED" -> "El Nodo recibió el reporte después de su vencimiento."
    "HOP_LIMIT" -> "El reporte alcanzó el límite de retransmisiones."
    "ID_CONFLICT" -> "El Nodo ya tiene un reporte distinto con ese identificador."
    "INVALID_SIGNATURE" -> "El Nodo no pudo verificar la firma del reporte."
    "PAYLOAD_TOO_LARGE" -> "El reporte supera el tamaño que admite el Nodo."
    "UNSUPPORTED_VERSION" -> "La versión del mensaje no es compatible con el Nodo."
    else -> "El Nodo rechazó el formato del reporte. Puedes consultarlo en tu historial."
}

private fun deliveryTime(millis: Long) = DateTimeFormatter.ofPattern("dd/MM HH:mm")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))

@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
fun PreviewDetalleTrazabilidad() {
    DetalleTrazabilidadScreen(
        state = SosUiState(referencia = "Nuevo Pabellón FISI, Piso 2, aula 201"),
        onVolverClick = {}
    )
}
