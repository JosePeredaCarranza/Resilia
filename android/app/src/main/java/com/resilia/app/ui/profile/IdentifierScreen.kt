package com.resilia.app.ui.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun IdentifierScreen(identifier: String?, onBack: () -> Unit, refreshing: Boolean, onRetry: (() -> Unit)?) {
    val context = LocalContext.current
    AccountScreen(
        "Mi identificador", "PERFIL · IDENTIDAD",
        "Utiliza tu código para identificar tu perfil de RESILIA cuando lo necesites.", onBack,
    ) {
        Column(Modifier.fillMaxWidth().accountPanel().padding(start = 19.dp, end = 19.dp, top = 23.dp, bottom = 15.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                AppText("Tu código personal", 14f, weight = FontWeight.Bold)
                if (identifier != null) {
                    val shape = RoundedCornerShape(30.dp)
                    AppText("Único", 11f, modifier = Modifier.background(Color(0xFF133A43), shape)
                        .border(1.dp, Color(0xFF387C7C), shape).padding(horizontal = 9.dp, vertical = 5.dp),
                        color = accountAccent, weight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (identifier != null) {
                val qr = remember(identifier) { identifierQr(identifier).asImageBitmap() }
                Box(Modifier.size(156.dp).background(Color.White, RoundedCornerShape(15.dp)), Alignment.Center) {
                    Image(qr, "Código QR de mi identificador", Modifier.size(132.dp), filterQuality = FilterQuality.None)
                }
                Spacer(Modifier.height(16.dp))
                AppText("ID DE USUARIO", 11f, color = ResiliaColors.Secondary)
                Spacer(Modifier.height(3.dp))
                AppText(identifier, 26f, weight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                AppText("Este QR representa el identificador mostrado arriba.", 11f, color = ResiliaColors.Secondary)
            } else {
                AppText(if (refreshing) "Cargando identificador…" else "Conéctate al nodo para obtener tu identificador.",
                    13f, color = ResiliaColors.Secondary, modifier = Modifier.padding(vertical = 12.dp))
                if (onRetry != null && !refreshing) AccountButton("Reintentar", onRetry)
            }
        }
        if (identifier != null) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AccountButton("Copiar ID", { copyProfileIdentifier(context, identifier) },
                    Modifier.weight(1f), icon = R.raw.account_copy)
                AccountButton("Compartir", {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, identifier)
                    }
                    context.startActivity(Intent.createChooser(share, "Compartir identificador"))
                }, Modifier.weight(1f), outlined = true, icon = R.raw.account_share)
            }
        }
        AppText("Información", 13f, modifier = Modifier.padding(top = 8.dp),
            color = ResiliaColors.Secondary, weight = FontWeight.Bold)
        AccountInfo(R.raw.account_info, "Es un código que distingue tu perfil en RESILIA. No incluye tu número de teléfono.",
            "¿Qué es mi identificador?")
    }
}

internal fun copyProfileIdentifier(context: Context, identifier: String) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Mi identificador", identifier))
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Identificador copiado", Toast.LENGTH_SHORT).show()
}

private fun identifierQr(identifier: String): Bitmap {
    val code = QRCodeWriter().encode(identifier, BarcodeFormat.QR_CODE, 320, 320)
    val pixels = IntArray(code.width * code.height) { index ->
        if (code[index % code.width, index / code.width]) android.graphics.Color.rgb(9, 35, 51)
        else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, code.width, code.height, Bitmap.Config.ARGB_8888)
}
