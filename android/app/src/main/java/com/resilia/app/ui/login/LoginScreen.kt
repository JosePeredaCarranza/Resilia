package com.resilia.app.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.resilia.app.ui.components.rememberFormKeyboard
import com.resilia.app.ui.theme.ResiliaColors

@Composable
fun LoginScreen(
    state: LoginUiState,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPasswordVisibilityChange: () -> Unit,
    onLogin: () -> Unit,
) {
    val keyboard = rememberFormKeyboard()
    BoxWithConstraints(Modifier.fillMaxSize().background(ResiliaColors.Background)) {
        val layout = LoginLayout(maxWidth)

        Box(Modifier.fillMaxSize().then(keyboard.outsideTaps()).imePadding().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(layout.height)) {
                LoginHeader(layout)
                LoginHighlights(layout)
                LoginForm(
                    layout = layout,
                    state = state,
                    onUsernameChange = onUsernameChange,
                    onPasswordChange = onPasswordChange,
                    onPasswordVisibilityChange = onPasswordVisibilityChange,
                    onLogin = {
                        keyboard.dismiss()
                        onLogin()
                    },
                    keyboard = keyboard,
                )
            }
        }
    }
}
