package com.resilia.app.ui.sos

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.resilia.app.ui.components.FeatureHeader
import com.resilia.app.ui.theme.LocalResiliaDark
import java.io.File

@Composable
fun DetalleTrazabilidadScreen(
    state: SosUiState,
    onVolverClick: () -> Unit,
    photo: File? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SosBgDark)
            .navigationBarsPadding()
    ) {
        CompositionLocalProvider(LocalResiliaDark provides true) {
            FeatureHeader("Detalle y Trazabilidad", onVolverClick,
                Modifier.background(SosCardDark).statusBarsPadding().padding(top = 8.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SosCardDark),
                border = BorderStroke(1.dp, SosBorderDark)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "TIPO: ${state.selectedMessage?.message?.type?.name.orEmpty()}  ·  #${state.codigoSeguimiento}",
                        color = SosRedAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.referencia.ifBlank { "Sin referencia adicional" },
                        color = SosTextWhite,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.incidenteSeleccionado,
                        color = SosTextGray,
                        fontSize = 13.sp
                    )
                }
            }

            if (photo != null) {
                AsyncImage(model = photo, contentDescription = "Foto del reporte",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp))
            }

            TarjetaTransitoMesh(state.selectedMessage)

            TarjetaLineaTiempoTrazabilidad(hora = state.horaEnvio, message = state.selectedMessage)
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
