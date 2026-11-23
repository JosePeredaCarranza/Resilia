package com.resilia.app.ui.profile

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.resilia.app.R
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.data.auth.ProfileUpdate
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.components.rememberFormKeyboard
import com.resilia.app.ui.login.ProfileEditState
import com.resilia.app.ui.theme.LocalResiliaDark
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun PersonalDataScreen(
    user: AuthUser,
    condition: String?,
    edit: ProfileEditState,
    onSave: ((ProfileUpdate) -> Unit)?,
    onBack: () -> Unit,
) {
    val keyboard = rememberFormKeyboard()
    var editedName by rememberSaveable(user.id) { mutableStateOf<String?>(null) }
    var editedPhone by rememberSaveable(user.id) { mutableStateOf<String?>(null) }
    val name = editedName ?: user.profileName
    val phone = editedPhone ?: user.phone.orEmpty()
    val update = ProfileUpdate(name.trim(), phone.trim().ifEmpty { null })
    val changed = update.displayName != user.profileName || update.phone != user.phone
    LaunchedEffect(user.profileName, user.phone) {
        if (editedName?.trim() == user.profileName) editedName = null
        if (editedPhone?.trim() == user.phone.orEmpty()) editedPhone = null
    }

    AccountScreen("Mis datos", "PERFIL · INFORMACIÓN", "Consulta y edita la información básica de tu perfil.",
        onBack, modifier = keyboard.outsideTaps()) {
        AccountHero(user.profileName, condition)
        AppText("Información personal", 13f, modifier = Modifier.padding(top = 8.dp),
            color = ResiliaColors.Secondary, weight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().accountPanel().padding(start = 16.dp, end = 16.dp, top = 17.dp, bottom = 23.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AccountField("Nombre para mostrar", name, { if (it.length <= 150) editedName = it },
                "El nombre que aparece en tu perfil.", R.raw.account_name, !edit.isSaving, modifier = keyboard.field())
            AccountField("Número de teléfono", phone, { if (it.length <= 24) editedPhone = it },
                "Puedes dejar este campo vacío.", R.raw.account_phone, !edit.isSaving, modifier = keyboard.field(), optional = true,
                placeholder = "Agregar número de teléfono")
            Box(Modifier.fillMaxWidth().height(1.dp).background(accountOutline))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AppText("Mi identificador", 11f, Modifier.weight(1f), color = ResiliaColors.Secondary)
                AppText(user.publicIdentifier ?: "Pendiente", 12f, weight = FontWeight.Bold)
            }
        }
        AccountButton(if (edit.isSaving) "Guardando…" else "Guardar cambios",
            {
                keyboard.dismiss()
                onSave?.invoke(update)
            }, Modifier.fillMaxWidth(),
            enabled = onSave != null && changed && update.displayName.isNotBlank() && !edit.isSaving)
        edit.message?.let { message ->
            AppText(message, 12f, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (edit.hasError) ResiliaColors.Danger else accountHighlight)
        }
        AccountInfo(R.raw.account_privacy, "Comparte únicamente los datos personales necesarios.")
    }
}

@Composable
private fun AccountHero(name: String, condition: String?) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(accountAccent).padding(start = 4.dp)
        .accountPanel().heightIn(min = 100.dp).padding(horizontal = 17.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(57.dp).border(2.dp, accountHighlight, CircleShape), Alignment.Center) {
            SvgImage(R.raw.account_avatar, Modifier.size(31.dp),
                colorFilter = if (LocalResiliaDark.current) null else ColorFilter.tint(ResiliaColors.BrandText))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(name, 18f, weight = FontWeight.Bold, maxLines = 2)
            if (condition != null) ProfileConditionBadge(condition, compact = true)
        }
    }
}

@Composable
private fun AccountField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    @RawRes icon: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    optional: Boolean = false,
    placeholder: String? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    val fieldSurface = if (LocalResiliaDark.current) Color(0xFF101F2B) else ResiliaColors.AppBackground
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AppText(label, 12f, weight = FontWeight.SemiBold)
            if (optional) AppText("Opcional", 10f, color = ResiliaColors.Secondary)
        }
        BasicTextField(
            value, onChange,
            modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
            singleLine = true, enabled = enabled,
            textStyle = TextStyle(color = ResiliaColors.BrandText, fontSize = 13.sp),
            cursorBrush = SolidColor(accountHighlight),
            keyboardOptions = KeyboardOptions(keyboardType = if (optional) KeyboardType.Phone else KeyboardType.Text),
            decorationBox = { inner ->
                Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).background(fieldSurface, shape)
                    .border(1.dp, Color(0xFF48606A), shape).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SvgImage(icon, Modifier.size(19.dp))
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            AppText(placeholder, 13f, color = ResiliaColors.Muted)
                        }
                        inner()
                    }
                }
            },
        )
        AppText(hint, 10f, color = ResiliaColors.Secondary)
    }
}
