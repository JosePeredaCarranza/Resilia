package com.resilia.app.ui.profile

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable
internal fun IdentifierDialog(identifier: String, onClose: () -> Unit, onCopy: () -> Unit) {
    val image = remember(identifier) { identifierQr(identifier).asImageBitmap() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Mi identificador") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(image, contentDescription = "Código QR de mi identificador",
                    modifier = Modifier.size(208.dp), filterQuality = FilterQuality.None)
                Text(identifier, textAlign = TextAlign.Center)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        dismissButton = { TextButton(onClick = onCopy) { Text("Copiar") } },
    )
}

private fun identifierQr(identifier: String): Bitmap {
    val code = QRCodeWriter().encode(identifier, BarcodeFormat.QR_CODE, 320, 320)
    val pixels = IntArray(code.width * code.height) { index ->
        if (code[index % code.width, index / code.width]) android.graphics.Color.BLACK
        else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, code.width, code.height, Bitmap.Config.ARGB_8888)
}
