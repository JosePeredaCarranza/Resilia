package com.resilia.app.data.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class AuthUser(
    val id: String,
    val username: String,
    val role: String,
    @SerialName("public_identifier") val publicIdentifier: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val phone: String? = null,
) {
    val profileName: String get() = displayName?.takeIf { it.isNotBlank() } ?: username
}

@Serializable
data class ProfileUpdate(
    @SerialName("display_name") val displayName: String,
    val phone: String?,
)

@Serializable
data class LoginResponse(
    val access_token: String,
    val token_type: String,
    val expires_in: Int? = null,
    val user: AuthUser,
    val centralAccess: CentralAccess? = null,
)

@Serializable
data class CentralAccess(val url: String, val receiver_id: String, val token: String, val expires_at: Long)

@Serializable
private data class LoginRequest(val username: String, val password: String)

class LoginHttpException(val statusCode: Int) : IOException()

class InvalidLoginResponseException(cause: Throwable? = null) :
    IOException("Respuesta de inicio de sesión inválida", cause)

class AuthClient(
    private val baseUrl: String,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun login(username: String, password: String): LoginResponse = withContext(Dispatchers.IO) {
        val body = json.encodeToString(LoginRequest(username, password)).toRequestBody(mediaType)
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/v1/auth/login")
            .post(body)
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw LoginHttpException(response.code)
            decodeSession(response.body?.string())
        }
    }

    private fun decodeSession(body: String?): LoginResponse {
        if (body == null) throw InvalidLoginResponseException()
        val session = try {
            json.decodeFromString<LoginResponse>(body)
        } catch (error: SerializationException) {
            throw InvalidLoginResponseException(error)
        }
        if (!session.hasValidCredentials()) {
            throw InvalidLoginResponseException()
        }
        return session
    }

    suspend fun profile(token: String): AuthUser = accountRequest(token)

    suspend fun saveProfile(token: String, profile: ProfileUpdate): AuthUser = accountRequest(token, profile)

    private suspend fun accountRequest(token: String, profile: ProfileUpdate? = null): AuthUser =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/v1/auth/me")
                .header("Authorization", "Bearer $token")
            if (profile != null) {
                request.put(json.encodeToString(profile).toRequestBody(mediaType))
            }
            httpClient.newCall(request.build()).execute().use { response ->
                if (!response.isSuccessful) throw LoginHttpException(response.code)
                val body = response.body?.string() ?: throw IOException("Respuesta de perfil vacía")
                try {
                    json.decodeFromString<AuthUser>(body)
                } catch (error: SerializationException) {
                    throw IOException("Respuesta de perfil inválida", error)
                }
            }
        }

    suspend fun logout(token: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/v1/auth/logout")
            .header("Authorization", "Bearer $token")
            .post("".toRequestBody(mediaType))
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw LoginHttpException(response.code)
        }
    }
}
