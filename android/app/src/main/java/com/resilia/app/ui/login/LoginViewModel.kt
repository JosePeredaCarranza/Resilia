package com.resilia.app.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.data.auth.InvalidLoginResponseException
import com.resilia.app.data.auth.LoginHttpException
import com.resilia.app.data.auth.LoginResponse
import com.resilia.app.data.auth.SessionRepository
import com.resilia.app.data.auth.SessionStorageException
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
    val isRestoringSession: Boolean = true,
)

class LoginViewModel(
    private val sessions: SessionRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state = _state.asStateFlow()

    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    val session: LoginResponse? get() = _state.value.session

    init {
        viewModelScope.launch {
            try {
                val restored = sessions.restore()
                _state.update { it.copy(session = restored) }
            } catch (_: IOException) {
                messageChannel.send("No se pudo recuperar la sesión guardada")
            } finally {
                _state.update { it.copy(isRestoringSession = false) }
            }
        }
    }

    fun updateUsername(value: String) = _state.update { it.copy(username = value) }
    fun updatePassword(value: String) = _state.update { it.copy(password = value) }
    fun togglePasswordVisibility() = _state.update {
        it.copy(passwordVisible = !it.passwordVisible)
    }

    fun login() {
        val current = _state.value
        if (current.isLoading || current.isRestoringSession) return
        if (current.username.isBlank() || current.password.isBlank()) {
            messageChannel.trySend("Ingresa tu usuario y contraseña")
            return
        }
        _state.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                val response = sessions.login(current.username.trim(), current.password)
                _state.update { it.copy(password = "", session = response) }
                messageChannel.send("Sesión iniciada")
                retryRevocations()
            } catch (error: LoginHttpException) {
                val message = when (error.statusCode) {
                    401 -> "Usuario o contraseña incorrectos"
                    429 -> "Demasiados intentos. Intenta más tarde"
                    else -> "No se pudo iniciar sesión"
                }
                messageChannel.send(message)
            } catch (_: InvalidLoginResponseException) {
                messageChannel.send("No se pudo iniciar sesión")
            } catch (_: SessionStorageException) {
                messageChannel.send("No se pudo guardar la sesión")
            } catch (_: IOException) {
                messageChannel.send("No se pudo conectar con el Nodo UNMSM")
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            try {
                sessions.logout()
                _state.update { LoginUiState(isRestoringSession = false) }
                retryRevocations()
            } catch (_: IOException) {
                messageChannel.send("No se pudo cerrar sesión")
            }
        }
    }

    private fun retryRevocations() {
        viewModelScope.launch {
            try {
                sessions.flushPendingRevocations()
            } catch (_: IOException) {
                // La cola permanece guardada para reintentar sin bloquear el acceso local.
            }
        }
    }

    class Factory(private val sessions: SessionRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LoginViewModel(sessions) as T
    }
}
