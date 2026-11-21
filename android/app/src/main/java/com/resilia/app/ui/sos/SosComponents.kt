package com.resilia.app.ui.sos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val SosBgDark = Color(0xFF0F161E)
internal val SosCardDark = Color(0xFF1A232C)
internal val SosCardSelected = Color(0xFF3A1D24)
internal val SosBorderDark = Color(0xFF2A3542)
internal val SosRedPrimary = Color(0xFFE61919)
internal val SosRedAccent = Color(0xFFFC4E4E)
internal val SosYellowFocus = Color(0xFFFFD900)
internal val SosTextWhite = Color(0xFFF4F4F4)
internal val SosTextGray = Color(0xFFA3ADB6)
internal val SosGreen = Color(0xFF22C55E)

@Composable
fun TarjetaIncidenteItem(
    modifier: Modifier = Modifier,
    icono: String,
    titulo: String,
    seleccionado: Boolean,
    onClick: () -> Unit
) {
    val colorFondo = if (seleccionado) SosCardSelected else SosCardDark
    val colorBorde = if (seleccionado) SosRedAccent else SosBorderDark

    Card(
        onClick = onClick,
        modifier = modifier.height(84.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = colorFondo),
        border = BorderStroke(if (seleccionado) 1.8.dp else 1.dp, colorBorde)
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            if (seleccionado) {
                Box(
                    modifier = Modifier.size(20.dp).clip(CircleShape).background(SosRedAccent).align(Alignment.TopEnd),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "✓", color = SosTextWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(modifier = Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                Text(text = icono, fontSize = 20.sp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = titulo, color = SosTextWhite, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun BotonOpcionRapida(
    texto: String,
    seleccionado: Boolean,
    onClick: () -> Unit
) {
    val fondo = if (seleccionado) SosRedAccent else SosCardDark
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = fondo),
        border = BorderStroke(1.dp, if (seleccionado) SosRedAccent else SosBorderDark)
    ) {
        Text(
            text = texto,
            color = SosTextWhite,
            fontSize = 13.sp,
            fontWeight = if (seleccionado) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun TarjetaTransitoMesh(message: com.resilia.app.data.repository.StoredMessage? = null) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SosCardDark),
        border = BorderStroke(1.dp, SosBorderDark)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text = "TRÁNSITO DE RED MESH P2P", color = SosTextGray, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                NodoRedItem(nombre = "Tú", detalle = "Guardado", activo = message != null)
                NodoRedItem(nombre = "Mesh P2P", detalle = if ((message?.peerAcknowledgements ?: 0) > 0) "Recibido" else "Pendiente",
                    activo = (message?.peerAcknowledgements ?: 0) > 0)
                NodoRedItem(nombre = "Nodo", detalle = "RESILIA", activo = message?.acknowledgedByNode == true)
                NodoRedItem(nombre = "Centro de", detalle = "Comando", activo = message?.acknowledgedByCentral == true)
            }
        }
    }
}

@Composable
fun NodoRedItem(nombre: String, detalle: String, activo: Boolean) {
    val color = if (activo) SosGreen else SosTextGray
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(30.dp).clip(CircleShape).background(if (activo) SosGreen else Color(0xFF253240)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = if (activo) "●" else "○", color = if (activo) SosBgDark else SosTextGray, fontSize = 14.sp)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = nombre, color = color, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        Text(text = detalle, color = color, fontSize = 10.sp)
    }
}

@Composable
fun TarjetaLineaTiempoTrazabilidad(hora: String, message: com.resilia.app.data.repository.StoredMessage? = null) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SosCardDark),
        border = BorderStroke(1.dp, SosBorderDark)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text = "TRAZABILIDAD DE ENVÍO", color = SosTextGray, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            val peer = (message?.peerAcknowledgements ?: 0) > 0
            val node = message?.acknowledgedByNode == true
            val central = message?.acknowledgedByCentral == true
            PasoTrazabilidadFila("1. Guardado en tu dispositivo", hora, activo = message != null, textoVerde = false)
            PasoTrazabilidadFila("2. Recibido por otro móvil", if (peer) "Acuse P2P confirmado" else "Pendiente de acuse",
                activo = peer, textoVerde = peer)
            PasoTrazabilidadFila("3. Recibido en Nodo RESILIA", if (node) "Acuse del nodo confirmado" else "Pendiente de conexión",
                activo = node, textoVerde = false)
            PasoTrazabilidadFila("4. Sincronizado en Comando", if (central) "Acuse central confirmado" else "Pendiente de acuse central",
                activo = central, textoVerde = false)
        }
    }
}

@Composable
fun PasoTrazabilidadFila(titulo: String, subtitulo: String, activo: Boolean, textoVerde: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(20.dp).clip(CircleShape).background(if (activo) SosGreen else Color(0xFF253240)),
            contentAlignment = Alignment.Center
        ) {
            if (activo) Text(text = "✓", color = SosBgDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            val colorTitulo = when {
                textoVerde -> SosGreen
                activo -> SosTextWhite
                else -> SosTextGray
            }
            Text(text = titulo, color = colorTitulo, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text = subtitulo, color = SosTextGray, fontSize = 12.sp)
        }
    }
}
