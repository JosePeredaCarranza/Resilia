package com.resilia.app.data.auth

import java.io.IOException
import kotlinx.serialization.Serializable

@Serializable
data class SessionState(
    val session: LoginResponse? = null,
    val pendingRevocations: List<String> = emptyList(),
)

interface SessionStore {
    suspend fun read(): SessionState
    suspend fun write(state: SessionState)
}

class SessionStorageException(cause: Throwable) : IOException("No se pudo acceder a la sesión guardada", cause)

internal fun LoginResponse.hasValidCredentials(): Boolean =
    access_token.isNotBlank() && token_type.equals("bearer", ignoreCase = true) &&
        (expires_in == null || expires_in > 0) && user.id.isNotBlank() &&
        user.username.isNotBlank() && user.role.isNotBlank()
