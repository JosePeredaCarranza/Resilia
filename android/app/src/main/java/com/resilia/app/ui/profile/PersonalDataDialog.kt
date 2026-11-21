package com.resilia.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.resilia.app.data.preferences.PersonalData

@Composable
internal fun PersonalDataDialog(data: PersonalData, onSave: (PersonalData) -> Unit, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(data.name) }
    var phone by rememberSaveable { mutableStateOf(data.phone) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Mis datos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { if (it.length <= 80) name = it }, label = { Text("Nombre") }, singleLine = true)
                OutlinedTextField(phone, { if (it.length <= 24) phone = it },
                    label = { Text("Teléfono (opcional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                Text("Los datos se guardan en este teléfono.")
            }
        },
        confirmButton = { TextButton(onClick = { onSave(PersonalData(name, phone)) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
    )
}
