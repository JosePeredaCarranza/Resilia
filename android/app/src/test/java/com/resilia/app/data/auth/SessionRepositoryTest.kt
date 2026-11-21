package com.resilia.app.data.auth

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SessionRepositoryTest {
    private val session = LoginResponse("token-de-prueba", "bearer", null,
        AuthUser("cuenta-prueba", "usuario", "UNIVERSITY_USER"))

    @Test
    fun loginPersistsSessionBeforeReturningIt() = runBlocking {
        val store = MemorySessionStore()
        val repository = SessionRepository(store, { _, _ -> session }, {})

        assertEquals(session, repository.login("usuario", "clave"))
        assertEquals(session, store.state.session)
    }

    @Test
    fun confirmedProfileIsRestoredOfflineAndFailedEditLeavesItIntact() = runBlocking {
        val store = MemorySessionStore()
        val updated = session.user.copy(publicIdentifier = "RSL-42HF9P", displayName = "Nombre confirmado", phone = null)
        val repository = SessionRepository(store, { _, _ -> session }, {}, writeProfile = { token, changes ->
            assertEquals(session.access_token, token)
            if (changes.displayName != updated.displayName) throw IOException("Sin red")
            updated
        })
        val active = repository.login("usuario", "clave")
        val saved = repository.saveProfile(active, ProfileUpdate(updated.profileName, null))
        try {
            repository.saveProfile(saved, ProfileUpdate("Sin confirmar", null))
            fail("Se esperaba un error de red")
        } catch (_: IOException) {
            assertEquals(saved, repository.current.value)
        }
        val reopened = SessionRepository(store, { _, _ -> error("La restauración no usa la red") }, {})
        assertEquals(updated, reopened.restore()?.user)
    }

    @Test
    fun restoreDoesNotRequireNetworkOrApplyLegacyLifetime() = runBlocking {
        val legacy = session.copy(expires_in = 1)
        val store = MemorySessionStore(SessionState(legacy))
        val repository = SessionRepository(store, { _, _ -> throw IOException("Sin red") }, {})

        assertEquals(legacy, repository.restore())
    }

    @Test
    fun invalidStoredSessionIsNotAcceptedOrErased() = runBlocking {
        val invalid = session.copy(access_token = "")
        val store = MemorySessionStore(SessionState(invalid))
        val repository = SessionRepository(store, { _, _ -> session }, {})
        try {
            repository.restore()
            fail("Se aceptó una sesión inválida")
        } catch (_: SessionStorageException) {
            assertEquals(invalid, store.state.session)
        }
    }

    @Test
    fun logoutIsLocalAndQueuesTheTokenBeforeUsingNetwork() = runBlocking {
        val store = MemorySessionStore(SessionState(session))
        var networkCalls = 0
        val repository = SessionRepository(store, { _, _ -> session }, {
            networkCalls++
            throw IOException("Sin red")
        })

        repository.logout()
        repository.logout()
        assertNull(repository.restore())
        assertEquals(0, networkCalls)
        assertEquals(listOf(session.access_token), store.state.pendingRevocations)
        repository.flushPendingRevocations()
        assertEquals(listOf(session.access_token), store.state.pendingRevocations)
    }

    @Test
    fun retryingRevocationPreservesANewLogin() = runBlocking {
        val store = MemorySessionStore(SessionState(session))
        val nextSession = session.copy(access_token = "token-nuevo")
        val revoked = mutableListOf<String>()
        val repository = SessionRepository(store, { _, _ -> nextSession }, { revoked.add(it) })

        repository.logout()
        repository.login("usuario", "clave")
        repository.flushPendingRevocations()

        assertEquals(listOf("token-de-prueba"), revoked)
        assertEquals(nextSession, repository.restore())
        assertTrue(store.state.pendingRevocations.isEmpty())
    }

    @Test
    fun rejectedRevocationStaysPendingUntilServerConfirms() = runBlocking {
        val store = MemorySessionStore(SessionState(pendingRevocations = listOf("token-viejo")))
        val repository = SessionRepository(store, { _, _ -> session }, { throw LoginHttpException(401) })

        repository.flushPendingRevocations()

        assertEquals(listOf("token-viejo"), store.state.pendingRevocations)
    }

    @Test
    fun failedServerResponseRetainsTheRevocation() = runBlocking {
        val store = MemorySessionStore(SessionState(pendingRevocations = listOf("token-viejo")))
        val repository = SessionRepository(store, { _, _ -> session }, { throw LoginHttpException(503) })

        repository.flushPendingRevocations()

        assertEquals(listOf("token-viejo"), store.state.pendingRevocations)
    }

    @Test
    fun cancellingRevocationDoesNotLoseThePendingToken() = runBlocking {
        val store = MemorySessionStore(SessionState(pendingRevocations = listOf("token-viejo")))
        val repository = SessionRepository(store, { _, _ -> session }, { throw CancellationException() })
        try {
            repository.flushPendingRevocations()
            fail("Se ocultó la cancelación")
        } catch (_: CancellationException) {
            assertEquals(listOf("token-viejo"), store.state.pendingRevocations)
        }
    }

    @Test
    fun failedLocalLogoutDoesNotPretendToClearTheSession() = runBlocking {
        val store = MemorySessionStore(SessionState(session)).apply { failWrites = true }
        val repository = SessionRepository(store, { _, _ -> session }, {})
        try {
            repository.logout()
            fail("Se ocultó el fallo de almacenamiento")
        } catch (_: SessionStorageException) {
            assertEquals(session, store.state.session)
        }
    }
}
