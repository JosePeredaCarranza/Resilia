package com.resilia.app.data.sync

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Un lote por conexión. La contraseña y el token de sesión nunca salen por Bluetooth. */
internal object LaptopProtocol {
    private const val MAX_RESPONSE = 512 * 1024

    fun exchange(token: String, batch: UploadBatch, input: InputStream, output: OutputStream): String {
        val body = NodeSyncApi.encodeUpload(batch)
        val grant = MessageDigest.getInstance("SHA-256").digest("resilia:bt-upload:v1:$token".toByteArray())
        DataOutputStream(output.buffered()).run {
            writeBytes("RSL1")
            write(grant)
            writeInt(body.size)
            write(body)
            flush()
        }
        val reader = DataInputStream(input.buffered())
        val size = reader.readInt()
        if (size !in 1..MAX_RESPONSE) throw IOException("Tamaño de respuesta inválido")
        return ByteArray(size).also(reader::readFully).decodeToString(throwOnInvalidSequence = true)
    }
}

/** Conserva la ruta habitual cuando hay red. Sin internet, prueba primero la laptop autorizada. */
internal suspend fun deliverBatch(
    online: Boolean,
    http: suspend () -> UploadResponse,
    bluetooth: suspend () -> UploadResponse,
): UploadResponse {
    if (!online) {
        return try { bluetooth() } catch (_: IOException) { http() }
    }
    return try {
        http()
    } catch (failure: IOException) {
        if (failure is SyncHttpException && failure.code in 400..499) throw failure
        try { bluetooth() } catch (_: IOException) { throw failure }
    }
}
