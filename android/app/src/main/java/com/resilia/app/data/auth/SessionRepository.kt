package com.resilia.app.data.auth

import java.io.IOException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class SessionRepository(
    private val store: SessionStore,
    private val authenticate: suspend (String, String) -> LoginResponse,
    private val revoke: suspend (String) -> Unit,
    private val readProfile: suspend (String) -> AuthUser = { throw IOException("Perfil no disponible") },
    private val writeProfile: suspend (String, ProfileUpdate) -> AuthUser =
        { _, _ -> throw IOException("Perfil no disponible") },
) {
    private val mutation = Mutex()
    private val revocation = Mutex()
    private val profileUpdates = Mutex()
    private val _current = MutableStateFlow<LoginResponse?>(null)
    val current = _current.asStateFlow()
    private var restored = false

    /**
     * Recupera la sesión guardada sin consultar al Nodo.
     *
     * @return La sesión guardada, o `null` si el teléfono no tiene una.
     */
    suspend fun restore(): LoginResponse? = mutation.withLock {
        if (restored) return@withLock _current.value
        val session = store.read().session
        if (session != null && !session.hasValidCredentials()) {
            throw SessionStorageException(IOException("Datos de sesión inválidos"))
        }
        _current.value = session
        restored = true
        session
    }

    /**
     * Valida las credenciales con el Nodo y guarda la sesión antes de dar acceso a la app.
     *
     * @param username Nombre de usuario ingresado en la pantalla de acceso.
     * @param password Contraseña ingresada por el usuario.
     * @return La sesión que se guardó después de validar el acceso.
     */
    suspend fun login(username: String, password: String): LoginResponse {
        val session = authenticate(username, password)
        if (!session.hasValidCredentials()) throw InvalidLoginResponseException()
        mutation.withLock {
            store.write(store.read().copy(session = session))
            _current.value = session
            restored = true
        }
        return session
    }

    suspend fun refreshProfile(session: LoginResponse): LoginResponse =
        updateAccount(session, readProfile)

    suspend fun saveProfile(session: LoginResponse, profile: ProfileUpdate): LoginResponse =
        updateAccount(session) { token -> writeProfile(token, profile) }

    /**
     * Solo aplica la respuesta del perfil si la misma sesión sigue abierta. Así, una respuesta
     * tardía no actualiza la cuenta que se abrió después.
     *
     * @param session Sesión con la que se inició la consulta o edición del perfil.
     * @param request Operación que usa el acceso de la sesión para obtener los datos del perfil.
     * @return La sesión con los datos de perfil actualizados.
     */
    private suspend fun updateAccount(
        session: LoginResponse,
        request: suspend (String) -> AuthUser,
    ): LoginResponse = profileUpdates.withLock {
        val token = session.access_token
        if (_current.value?.access_token != token) throw IOException("La sesión cambió")
        val user = request(token)
        if (user.id != session.user.id || user.publicIdentifier.isNullOrBlank() ||
            user.displayName.isNullOrBlank() || user.username.isBlank() || user.role.isBlank() ||
            (session.user.publicIdentifier != null && user.publicIdentifier != session.user.publicIdentifier)) {
            throw IOException("Datos de perfil inválidos")
        }
        mutation.withLock {
            val state = store.read()
            val active = state.session
            if (active?.access_token != token) throw IOException("La sesión cambió")
            val updated = active.copy(user = user)
            store.write(state.copy(session = updated))
            _current.value = updated
            updated
        }
    }

    suspend fun saveCentralAccess(session: LoginResponse, access: CentralAccess?) = mutation.withLock {
        val state = store.read()
        val active = state.session ?: return@withLock
        if (active.access_token != session.access_token || active.centralAccess == access) return@withLock
        val updated = active.copy(centralAccess = access)
        store.write(state.copy(session = updated))
        _current.value = updated
    }

    /**
     * Cierra la sesión en el teléfono aunque no haya Internet. Deja pendiente avisar al Nodo para
     * que invalide ese acceso.
     */
    suspend fun logout() {
        mutation.withLock {
            val state = store.read()
            val session = state.session ?: return@withLock
            store.write(state.copy(session = null,
                pendingRevocations = (state.pendingRevocations + session.access_token).distinct()))
            _current.value = null
            restored = true
        }
    }

    /**
     * Avisa al Nodo de los cierres pendientes. Si la conexión falla, conserva los que quedan para
     * el próximo intento.
     */
    suspend fun flushPendingRevocations() {
        revocation.withLock {
            for (token in store.read().pendingRevocations) {
                try {
                    revoke(token)
                } catch (_: IOException) {
                    return
                }
                mutation.withLock {
                    val state = store.read()
                    store.write(state.copy(pendingRevocations = state.pendingRevocations - token))
                }
            }
        }
    }
}
