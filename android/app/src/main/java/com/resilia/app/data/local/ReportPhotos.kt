package com.resilia.app.data.local

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** El protocolo v1 transporta los datos del incidente. La foto queda en este dispositivo. */
class ReportPhotos(private val context: Context) {
    fun find(reportId: String): File? =
        runCatching { file(reportId).takeIf(File::isFile) }.getOrNull()

    suspend fun save(reportId: String, uri: Uri) = withContext(Dispatchers.IO) {
        val destination = file(reportId)
        destination.parentFile?.mkdirs()
        val atomicFile = AtomicFile(destination)
        val output = atomicFile.startWrite()
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Foto no disponible")
            input.use {
                val buffer = ByteArray(8192)
                var size = 0
                while (true) {
                    val read = it.read(buffer)
                    if (read == -1) break
                    size += read
                    if (size > 10 * 1024 * 1024) throw IOException("La foto supera 10 MB")
                    output.write(buffer, 0, read)
                }
                if (size == 0) throw IOException("Foto vacía")
            }
            atomicFile.finishWrite(output)
        } catch (error: Exception) {
            atomicFile.failWrite(output)
            throw error
        }
    }

    private fun file(reportId: String): File =
        File(context.noBackupFilesDir, "incident-photos/${UUID.fromString(reportId)}")
}
