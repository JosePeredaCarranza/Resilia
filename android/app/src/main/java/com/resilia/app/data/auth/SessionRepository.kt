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
) {
    private val mutation = Mutex()
    private val revocation = Mutex()
    private val _current = MutableStateFlow<LoginResponse?>(null)
    val current = _current.asStateFlow()

    suspend fun restore(): LoginResponse? = mutation.withLock {
        val session = store.read().session
        if (session != null && !session.hasValidCredentials()) {
            throw SessionStorageException(IOException("Datos de sesión inválidos"))
        }
        _current.value = session
        session
    }

    suspend fun login(username: String, password: String): LoginResponse {
        val session = authenticate(username, password)
        if (!session.hasValidCredentials()) throw InvalidLoginResponseException()
        mutation.withLock {
            store.write(store.read().copy(session = session))
            _current.value = session
        }
        return session
    }

    suspend fun logout() {
        mutation.withLock {
            val state = store.read()
            val session = state.session ?: return@withLock
            store.write(state.copy(session = null,
                pendingRevocations = (state.pendingRevocations + session.access_token).distinct()))
            _current.value = null
        }
    }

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
