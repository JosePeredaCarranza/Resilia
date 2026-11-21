package com.resilia.app.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.resilia.app.data.auth.InvalidLoginResponseException
import com.resilia.app.data.auth.LoginHttpException
import com.resilia.app.data.auth.LoginResponse
import com.resilia.app.data.auth.ProfileUpdate
import com.resilia.app.data.auth.SessionRepository
import com.resilia.app.data.auth.SessionStorageException
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileEditState(
    val isSaving: Boolean = false,
    val message: String? = null,
    val hasError: Boolean = false,
)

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
    private val _profileEdit = MutableStateFlow(ProfileEditState())
    val profileEdit = _profileEdit.asStateFlow()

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
                _profileEdit.value = ProfileEditState()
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

    fun resetProfileFeedback() {
        if (!_profileEdit.value.isSaving) _profileEdit.value = ProfileEditState()
    }

    suspend fun restoreProfileDetails(): Boolean {
        val active = session ?: return false
        if (active.user.publicIdentifier != null) return true
        return try {
            val response = sessions.refreshProfile(active)
            _state.update { if (it.session?.access_token == active.access_token) it.copy(session = response) else it }
            true
        } catch (_: IOException) {
            false
        }
    }

    fun saveProfile(profile: ProfileUpdate) {
        val active = session ?: return
        if (_profileEdit.value.isSaving) return
        _profileEdit.value = ProfileEditState(isSaving = true)
        viewModelScope.launch {
            val result = try {
                val response = sessions.saveProfile(active, profile)
                _state.update {
                    if (it.session?.access_token == active.access_token) it.copy(session = response) else it
                }
                ProfileEditState(message = "Cambios guardados")
            } catch (error: LoginHttpException) {
                val message = when (error.statusCode) {
                    401 -> "La sesión ya no tiene acceso al nodo"
                    422 -> "Revisa el nombre y el número de teléfono"
                    else -> "No se pudieron guardar los cambios"
                }
                ProfileEditState(message = message, hasError = true)
            } catch (_: IOException) {
                ProfileEditState(message = "No se pudieron guardar los cambios. Intenta de nuevo.", hasError = true)
            }
            if (session?.access_token == active.access_token) _profileEdit.value = result
        }
    }

    class Factory(private val sessions: SessionRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LoginViewModel(sessions) as T
    }
}
