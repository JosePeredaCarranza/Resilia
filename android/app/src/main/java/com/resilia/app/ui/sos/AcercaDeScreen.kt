package com.resilia.app.ui.sos

import com.resilia.app.ui.theme.SosColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AcercaDeScreen(
    onVolverClick: () -> Unit
) {
    val links = LocalUriHandler.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SosColors.Background)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SosColors.Panel)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "←",
                color = SosColors.Text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable { onVolverClick() }
                    .padding(end = 14.dp)
            )
            Text(
                text = "Acerca de RESILIA",
                color = SosColors.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SosPanel {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "RESILIA UNMSM · Versión 1.0",
                        color = SosColors.Text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Red Mesh de Emergencia Offline-First",
                        color = SosColors.SuccessText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Sistema móvil de comunicación de emergencia diseñado para operar sin internet dentro de la Ciudad Universitaria de la UNMSM.",
                        color = SosColors.Secondary,
                        fontSize = 13.5.sp
                    )
                }
            }

            SosPanel {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "ARQUITECTURA IMPLEMENTADA",
                        color = SosColors.Secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(text = "• Transporte P2P: Google Nearby Connections", color = SosColors.Text, fontSize = 13.5.sp)
                    Text(text = "• Almacenamiento local: SQLite con Room ORM", color = SosColors.Text, fontSize = 13.5.sp)
                    Text(text = "• Interfaz reactiva: Jetpack Compose + StateFlow", color = SosColors.Text, fontSize = 13.5.sp)
                }
            }
            Text(
                text = "Cartografía del campus © OpenStreetMap contributors · ODbL 1.0",
                color = SosColors.Focus,
                fontSize = 12.sp,
                modifier = Modifier.clickable(role = Role.Button) {
                    links.openUri("https://www.openstreetmap.org/copyright")
                }.padding(vertical = 12.dp)
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
fun PreviewAcercaDe() {
    AcercaDeScreen(onVolverClick = {})
}
