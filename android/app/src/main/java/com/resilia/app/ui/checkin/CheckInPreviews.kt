package com.resilia.app.ui.checkin

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.resilia.app.ui.theme.RESILIATheme

@Preview(name = "01 · Sin selección", widthDp = 412, heightDp = 890, showBackground = true)
@Composable
private fun CheckInInitialPreview() = CheckInPreview(null)

@Preview(name = "02 · Estoy bien", widthDp = 412, heightDp = 890, showBackground = true)
@Composable
private fun CheckInSafePreview() = CheckInPreview(PersonalStatus.SAFE)

@Preview(name = "03 · Evacuando", widthDp = 412, heightDp = 890, showBackground = true)
@Composable
private fun CheckInEvacuatingPreview() = CheckInPreview(PersonalStatus.EVACUATING)

@Preview(name = "04 · Apoyo no urgente", widthDp = 412, heightDp = 890, showBackground = true)
@Composable
private fun CheckInSupportPreview() = CheckInPreview(PersonalStatus.NEEDS_SUPPORT)

@Preview(name = "05 · Ayuda urgente", widthDp = 412, heightDp = 890, showBackground = true)
@Composable
private fun CheckInUrgentPreview() = CheckInPreview(PersonalStatus.URGENT)

@Composable
private fun CheckInPreview(status: PersonalStatus?) {
    RESILIATheme {
        CheckInScreen(CheckInUiState(selectedStatus = status), {}, {}, {})
    }
}
