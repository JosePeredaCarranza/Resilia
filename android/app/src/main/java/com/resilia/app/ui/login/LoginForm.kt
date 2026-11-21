package com.resilia.app.ui.login

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.resilia.app.R
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun LoginForm(
    layout: LoginLayout,
    state: LoginUiState,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPasswordVisibilityChange: () -> Unit,
    onLogin: () -> Unit,
) {
    val passwordFocus = remember { FocusRequester() }

    LoginField(
        value = state.username,
        onValueChange = onUsernameChange,
        placeholder = "Correo institucional o usuario",
        icon = R.raw.login_user,
        layout = layout,
        modifier = layout.at(43f, 616f, 326f, 43f),
        imeAction = ImeAction.Next,
        keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
    )
    LoginField(
        value = state.password,
        onValueChange = onPasswordChange,
        placeholder = "Contraseña",
        icon = R.raw.login_lock,
        layout = layout,
        modifier = layout.at(43f, 667f, 326f, 43f).focusRequester(passwordFocus),
        imeAction = ImeAction.Done,
        keyboardActions = KeyboardActions(onDone = { onLogin() }),
        isPassword = true,
        passwordVisible = state.passwordVisible,
        onPasswordVisibilityChange = onPasswordVisibilityChange,
    )
    LoginText(
        "¿Olvidaste tu contraseña?", 12f, FontWeight.Normal, ResiliaColors.Accent, layout,
        layout.at(230f, 710f, 139f, 29f),
    )
    Box(
        layout.at(43f, 740f, 326f, 43f)
            .clip(RoundedCornerShape(layout.dp(20f)))
            .background(ResiliaColors.Accent)
            .clickable(enabled = !state.isLoading, onClick = onLogin),
        contentAlignment = Alignment.Center,
    ) {
        LoginText("Iniciar sesión", 15f, FontWeight.Bold, ResiliaColors.OnAccent, layout)
    }
}

@Composable
private fun LoginField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    @RawRes icon: Int,
    layout: LoginLayout,
    modifier: Modifier,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onPasswordVisibilityChange: () -> Unit = {},
) {
    val shape = RoundedCornerShape(layout.dp(20f))
    var focused by remember { mutableStateOf(false) }
    val fontSize = if (focused) 14f else 12f

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(ResiliaColors.Background)
            .border(layout.dp(1f), ResiliaColors.Outline, shape),
        singleLine = true,
        textStyle = TextStyle(
            color = ResiliaColors.TextPrimary,
            fontSize = layout.sp(fontSize),
            fontWeight = FontWeight.ExtraLight,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        cursorBrush = SolidColor(ResiliaColors.Accent),
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
            imeAction = imeAction,
        ),
        keyboardActions = keyboardActions,
        decorationBox = { input ->
            Row(
                Modifier.fillMaxSize().padding(horizontal = layout.dp(12f)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SvgImage(icon, Modifier.size(layout.dp(if (isPassword) 24f else 18f)))
                Spacer(Modifier.width(layout.dp(if (isPassword) 6f else 11f)))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        LoginText(
                            placeholder, fontSize, FontWeight.ExtraLight, ResiliaColors.TextPrimary, layout,
                        )
                    }
                    input()
                }
                if (isPassword) {
                    SvgImage(
                        R.raw.login_eye,
                        Modifier.size(layout.dp(24f)).clickable(onClick = onPasswordVisibilityChange),
                    )
                }
            }
        },
    )
}
