package com.resilia.app.ui.login

import com.resilia.app.data.auth.AuthUser
import com.resilia.app.data.auth.InvalidLoginResponseException
import com.resilia.app.data.auth.LoginHttpException
import com.resilia.app.data.auth.LoginResponse
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val session = LoginResponse(
        access_token = "token-de-prueba",
        token_type = "bearer",
        expires_in = 3600,
        user = AuthUser(id = "1", username = "usuario", role = "UNIVERSITY_USER"),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loginWithValidCredentialsStoresSessionAndClearsPassword() = runTest(dispatcher) {
        var credentials: Pair<String, String>? = null
        val viewModel = loginViewModel { username, password ->
            credentials = username to password
            session
        }

        viewModel.login()
        advanceUntilIdle()

        assertEquals("usuario" to "clave-de-prueba", credentials)
        assertEquals(session, viewModel.session)
        assertEquals(session, viewModel.state.value.session)
        assertEquals("", viewModel.state.value.password)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals("Sesión iniciada", withTimeout(1_000) { viewModel.messages.first() })
    }

    @Test
    fun loginWithInvalidCredentialsShowsErrorAndEndsLoading() = runTest(dispatcher) {
        val viewModel = loginViewModel { _, _ -> throw LoginHttpException(401) }

        viewModel.login()
        advanceUntilIdle()

        assertNull(viewModel.session)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals(
            "Usuario o contraseña incorrectos",
            withTimeout(1_000) { viewModel.messages.first() },
        )
    }

    @Test
    fun invalidResponseShowsExistingErrorWithoutAcceptingSession() = runTest(dispatcher) {
        val viewModel = loginViewModel { _, _ -> throw InvalidLoginResponseException() }

        viewModel.login()
        advanceUntilIdle()

        assertNull(viewModel.session)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals(
            "No se pudo iniciar sesión",
            withTimeout(1_000) { viewModel.messages.first() },
        )
    }

    @Test
    fun connectionFailureKeepsExistingNetworkMessage() = runTest(dispatcher) {
        val viewModel = loginViewModel { _, _ -> throw IOException("Fallo de prueba") }

        viewModel.login()
        advanceUntilIdle()

        assertNull(viewModel.session)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals(
            "No se pudo conectar con el Nodo UNMSM",
            withTimeout(1_000) { viewModel.messages.first() },
        )
    }

    @Test
    fun rateLimitAndServerErrorsKeepExistingMessages() = runTest(dispatcher) {
        val errors = listOf(
            429 to "Demasiados intentos. Intenta más tarde",
            500 to "No se pudo iniciar sesión",
        )
        for ((statusCode, message) in errors) {
            val viewModel = loginViewModel { _, _ -> throw LoginHttpException(statusCode) }

            viewModel.login()
            advanceUntilIdle()

            assertNull(viewModel.session)
            assertFalse(viewModel.state.value.isLoading)
            assertEquals(message, withTimeout(1_000) { viewModel.messages.first() })
        }
    }

    @Test
    fun cancellationEndsLoadingWithoutShowingAuthenticationError() = runTest(dispatcher) {
        val viewModel = loginViewModel { _, _ -> throw CancellationException("Cancelación de prueba") }
        val messages = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.messages.collect { messages.add(it) }
        }

        viewModel.login()
        advanceUntilIdle()

        assertNull(viewModel.session)
        assertFalse(viewModel.state.value.isLoading)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun repeatedLoginWhileLoadingSendsOneRequest() = runTest(dispatcher) {
        var requests = 0
        val viewModel = loginViewModel { _, _ ->
            requests++
            delay(1_000)
            session
        }

        viewModel.login()
        viewModel.login()
        runCurrent()
        assertTrue(viewModel.state.value.isLoading)
        assertEquals(1, requests)

        viewModel.login()
        advanceUntilIdle()

        assertEquals(1, requests)
        assertEquals(session, viewModel.session)
        assertFalse(viewModel.state.value.isLoading)
    }

    private fun loginViewModel(
        authenticate: suspend (String, String) -> LoginResponse,
    ): LoginViewModel = LoginViewModel(authenticate).apply {
        updateUsername(" usuario ")
        updatePassword("clave-de-prueba")
    }
}
