package com.resilia.app.ui.offline

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.resilia.app.ui.theme.RESILIATheme
import java.time.ZoneId

@Preview(name = "06 · Datos sin conexión", widthDp = 412, heightDp = 890, showBackground = true)
@Composable
private fun OfflineDataPreview() {
    RESILIATheme {
        OfflineDataScreen(OfflineDataUiState(), {}, { _, _ -> }, {}, {},
            timeZone = ZoneId.of("America/Lima"), actionsEnabled = false)
    }
}
