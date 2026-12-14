package com.resilia.app.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AndroidSessionStore(
    context: Context,
    file: File = File(context.noBackupFilesDir, "resilia-session.enc"),
    private val keyAlias: String = "resilia-session-key",
) : SessionStore {
    private val storage = AtomicFile(file)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Lee la sesión cifrada. Si el archivo existe y no se puede leer, informa el error.
     *
     * @return La sesión y los cierres pendientes. Devuelve un estado vacío si falta el archivo.
     */
    override suspend fun read(): SessionState = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val bytes = try {
                    storage.openRead().use { it.readBytes() }
                } catch (error: FileNotFoundException) {
                    if (!storage.baseFile.exists()) return@withLock SessionState()
                    throw error
                }
                if (bytes.size < 2 + IV_BYTES + 16 || bytes[0] != FORMAT_VERSION || bytes[1].toInt() != IV_BYTES) {
                    throw IOException("Formato de sesión inválido")
                }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, sessionKey(create = false),
                    GCMParameterSpec(128, bytes.copyOfRange(2, 2 + IV_BYTES)))
                cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
                val plaintext = cipher.doFinal(bytes.copyOfRange(2 + IV_BYTES, bytes.size))
                json.decodeFromString<SessionState>(plaintext.toString(Charsets.UTF_8))
            } catch (error: IOException) {
                throw SessionStorageException(error)
            } catch (error: GeneralSecurityException) {
                throw SessionStorageException(error)
            } catch (error: SerializationException) {
                throw SessionStorageException(error)
            }
        }
    }

    /**
     * Cifra la sesión con una clave de Android y reemplaza el archivo solo después de terminar la
     * escritura.
     *
     * @param state Sesión actual y accesos que se deben invalidar en el Nodo.
     */
    override suspend fun write(state: SessionState) = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, sessionKey(create = true))
                cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
                val plaintext = json.encodeToString(state).toByteArray(Charsets.UTF_8)
                val encrypted = cipher.doFinal(plaintext)
                check(cipher.iv.size == IV_BYTES)
                val stream = storage.startWrite()
                try {
                    stream.write(byteArrayOf(FORMAT_VERSION, IV_BYTES.toByte()) + cipher.iv + encrypted)
                    storage.finishWrite(stream)
                } catch (error: Exception) {
                    storage.failWrite(stream)
                    throw error
                }
            } catch (error: IOException) {
                throw SessionStorageException(error)
            } catch (error: GeneralSecurityException) {
                throw SessionStorageException(error)
            }
        }
    }

    private fun sessionKey(create: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        if (!create) throw GeneralSecurityException("No se encuentra la clave de sesión")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }

    private companion object {
        const val FORMAT_VERSION: Byte = 1
        const val IV_BYTES = 12
    }
}
