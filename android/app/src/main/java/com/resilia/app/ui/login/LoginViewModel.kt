package com.resilia.app.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.data.auth.AuthClient
import com.resilia.app.data.auth.InvalidLoginResponseException
import com.resilia.app.data.auth.LoginHttpException
import com.resilia.app.data.auth.LoginResponse
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val session: LoginResponse? = null,
)

class LoginViewModel(
    private val authenticate: suspend (username: String, password: String) -> LoginResponse,
) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state = _state.asStateFlow()

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    val session: LoginResponse? get() = _state.value.session

    fun updateUsername(value: String) = _state.update { it.copy(username = value) }
    fun updatePassword(value: String) = _state.update { it.copy(password = value) }
    fun togglePasswordVisibility() = _state.update {
        it.copy(passwordVisible = !it.passwordVisible)
    }

    fun login() {
        val current = _state.value
        if (current.isLoading) return
        if (current.username.isBlank() || current.password.isBlank()) {
            messageChannel.trySend("Ingresa tu usuario y contraseña")
            return
        }
        _state.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                val response = authenticate(current.username.trim(), current.password)
                _state.update { it.copy(password = "", session = response) }
                messageChannel.send("Sesión iniciada")
            } catch (error: LoginHttpException) {
                val message = when (error.statusCode) {
                    401 -> "Usuario o contraseña incorrectos"
                    429 -> "Demasiados intentos. Intenta más tarde"
                    else -> "No se pudo iniciar sesión"
                }
                messageChannel.send(message)
            } catch (_: InvalidLoginResponseException) {
                messageChannel.send("No se pudo iniciar sesión")
            } catch (_: IOException) {
                messageChannel.send("No se pudo conectar con el Nodo UNMSM")
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    class Factory(private val authClient: AuthClient) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LoginViewModel(authClient::login) as T
    }
}
