package com.resilia.app.data.auth

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AuthClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: AuthClient
    private val validResponse = """
        {"access_token":"token-de-prueba","token_type":"bearer","expires_in":3600,
        "user":{"id":"usuario-1","username":"usuario","role":"UNIVERSITY_USER",
                "public_identifier":"RSL-42HF9P","display_name":"Nombre autenticado","phone":"+51 987654321"}}
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        client = AuthClient(
            server.url("/").toString(),
            OkHttpClient.Builder().retryOnConnectionFailure(false).build(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun validResponseReturnsSessionAndPostsCredentials() = runBlocking {
        server.enqueue(MockResponse().setBody(validResponse))

        val session = client.login("usuario", "clave-de-prueba")

        assertEquals("token-de-prueba", session.access_token)
        assertEquals("usuario", session.user.username)
        assertEquals("RSL-42HF9P", session.user.publicIdentifier)
        assertEquals("Nombre autenticado", session.user.profileName)
        assertEquals("+51 987654321", session.user.phone)
        val request = server.takeRequest(1, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("POST", request!!.method)
        assertEquals("/v1/auth/login", request.path)
        val payload = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("usuario", payload["username"]?.jsonPrimitive?.content)
        assertEquals("clave-de-prueba", payload["password"]?.jsonPrimitive?.content)
    }

    @Test
    fun profileUpdateUsesBearerAndCanClearTheOptionalPhone() = runBlocking {
        server.enqueue(MockResponse().setBody("""
            {"id":"usuario-1","username":"usuario","role":"UNIVERSITY_USER",
             "public_identifier":"RSL-42HF9P","display_name":"Nombre actualizado","phone":null}
        """.trimIndent()))
        val user = client.saveProfile("token-de-prueba", ProfileUpdate("Nombre actualizado", null))
        assertEquals("Nombre actualizado", user.profileName)
        assertEquals(null, user.phone)
        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("PUT", request.method)
        assertEquals("/v1/auth/me", request.path)
        assertEquals("Bearer token-de-prueba", request.getHeader("Authorization"))
        assertEquals(JsonNull, Json.parseToJsonElement(request.body.readUtf8()).jsonObject["phone"])
    }

    @Test
    fun responseAllowsAdditionalFields() = runBlocking {
        val extendedResponse = validResponse.dropLast(1) + ",\"additional_field\":true}"
        server.enqueue(MockResponse().setBody(extendedResponse))

        assertEquals("usuario-1", client.login("usuario", "clave").user.id)
    }

    @Test
    fun sessionWithoutAutomaticExpiryIsAccepted() = runBlocking {
        server.enqueue(MockResponse().setBody(validResponse.replace("3600", "null")))

        assertEquals(null, client.login("usuario", "clave").expires_in)
    }

    @Test
    fun logoutUsesBearerTokenAndTheLogoutRoute() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))

        client.logout("token-de-prueba")

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/v1/auth/logout", request.path)
        assertEquals("Bearer token-de-prueba", request.getHeader("Authorization"))
    }

    @Test
    fun malformedOrIncompleteResponsesAreControlledErrors() = runBlocking {
        val invalidBodies = listOf(
            "{", "{}", "null", "[]", "",
            validResponse.replace("\"expires_in\":3600", "\"expires_in\":\"mucho\""),
            validResponse.replace("\"username\":\"usuario\"", "\"username\":null"),
        )
        invalidBodies.forEach { assertInvalidResponse(it) }
        assertInvalidResponse("", statusCode = 204)
    }

    @Test
    fun invalidTokenOrLifetimeIsRejected() = runBlocking {
        val invalidBodies = listOf(
            validResponse.replace("token-de-prueba", ""),
            validResponse.replace("token-de-prueba", "   "),
            validResponse.replace("\"bearer\"", "\"basic\""),
            validResponse.replace("3600", "0"),
            validResponse.replace("3600", "-1"),
        )
        invalidBodies.forEach { assertInvalidResponse(it) }
    }

    @Test
    fun missingUserIdentityIsRejected() = runBlocking {
        val invalidBodies = listOf(
            validResponse.replace("usuario-1", ""),
            validResponse.replace("\"username\":\"usuario\"", "\"username\":\" \""),
            validResponse.replace("UNIVERSITY_USER", ""),
        )
        invalidBodies.forEach { assertInvalidResponse(it) }
    }

    @Test
    fun unsuccessfulHttpResponsesKeepTheirStatusCode() = runBlocking {
        for (statusCode in listOf(401, 429, 500)) {
            server.enqueue(MockResponse().setResponseCode(statusCode).setBody("{}"))
            try {
                client.login("usuario", "clave")
                fail("Se esperaba un error HTTP")
            } catch (error: LoginHttpException) {
                assertEquals(statusCode, error.statusCode)
            }
        }
    }

    @Test
    fun connectionFailureRemainsAnIoError() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        try {
            client.login("usuario", "clave")
            fail("Se esperaba un error de conexión")
        } catch (error: IOException) {
            assertFalse(error is InvalidLoginResponseException)
            assertFalse(error is LoginHttpException)
        }
    }

    private suspend fun assertInvalidResponse(body: String, statusCode: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(statusCode).setBody(body))
        try {
            client.login("usuario", "clave")
            fail("Se aceptó una respuesta de sesión inválida")
        } catch (_: InvalidLoginResponseException) {
            // El cliente identifica un error de respuesta, no de credenciales ni de red.
        }
    }
}
