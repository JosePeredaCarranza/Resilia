package com.resilia.app.data

import androidx.test.platform.app.InstrumentationRegistry
import com.resilia.app.data.auth.*
import com.resilia.app.ui.login.LoginViewModel
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class EncryptedSessionStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixture = UUID.randomUUID().toString()
    private val file = File(context.noBackupFilesDir, "test-session-$fixture.enc")
    private val alias = "test-session-key-$fixture"
    private val session = LoginResponse("token-exclusivo-de-esta-prueba", "bearer", null,
        AuthUser("cuenta-fixture", "usuario-fixture", "UNIVERSITY_USER"))

    private fun store() = AndroidSessionStore(context, file, alias)

    @After
    fun cleanUp() {
        android.util.AtomicFile(file).delete()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
    }

    @Test
    fun encryptedSessionSurvivesReopeningAndRestoresWithoutNetwork() = runBlocking {
        store().write(SessionState(session))

        val persistedBytes = file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(persistedBytes.contains(session.access_token))
        assertFalse(persistedBytes.contains(session.user.username))
        val reopened = store()
        assertEquals(session, reopened.read().session)
        val repository = SessionRepository(reopened, { _, _ -> error("No debe consultar el nodo") }, {})
        val viewModel = LoginViewModel(repository)
        val restored = withTimeout(5_000) { viewModel.state.first { !it.isRestoringSession } }
        assertEquals(session, restored.session)
    }

    @Test
    fun offlineLogoutAndPendingRevocationSurviveReopening() = runBlocking {
        store().write(SessionState(session))
        val repository = SessionRepository(store(), { _, _ -> session }, {})

        repository.logout()

        val reopened = store().read()
        assertNull(reopened.session)
        assertEquals(listOf(session.access_token), reopened.pendingRevocations)
    }

    @Test
    fun corruptCiphertextIsRejectedWithoutDeletingTheFile() = runBlocking {
        store().write(SessionState(session))
        val corrupted = file.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        file.writeBytes(corrupted)

        try {
            store().read()
            fail("Se aceptó una sesión manipulada")
        } catch (_: SessionStorageException) {
            assertArrayEquals(corrupted, file.readBytes())
        }
    }
}
