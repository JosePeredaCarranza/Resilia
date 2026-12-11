package com.resilia.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Guarda las fotos del incidente en el teléfono. Se envían por separado después del reporte. */
class ReportPhotos(private val context: Context) {
    private val writes = Mutex()
    private val directory get() = File(context.noBackupFilesDir, "incident-photos")

    fun find(reportId: String): File? =
        runCatching { file(reportId).takeIf(File::isFile) }.getOrNull()

    /**
     * Guarda la foto como JPEG sin los metadatos del original. Si hay espacio y se guarda bien,
     * queda listada para enviarse después.
     *
     * @param reportId Identificador del incidente al que se adjunta la foto.
     * @param uri Ubicación de la imagen que eligió el usuario.
     * @return `true` si la foto se marcó para enviar por primera vez, o `false` si la marca ya
     *     existía.
     */
    suspend fun save(reportId: String, uri: Uri) = withContext(Dispatchers.IO) {
        val jpeg = jpeg(ImageDecoder.createSource(context.contentResolver, uri))
        writes.withLock {
            val destination = file(reportId)
            directory.mkdirs()
            val used = directory.listFiles().orEmpty().filter { it != destination && it.isFile }.sumOf { it.length() }
            if (used + jpeg.size > MAX_TOTAL_BYTES) throw IOException("No hay espacio reservado para más fotos")
            val atomic = AtomicFile(destination)
            val output = atomic.startWrite()
            try {
                output.write(jpeg)
                atomic.finishWrite(output)
            } catch (error: Exception) {
                atomic.failWrite(output)
                throw error
            }
            File(directory, destination.name + ".share").createNewFile()
        }
    }

    /**
     * Enumera solo las fotos que se marcaron para compartir. Las fotos guardadas por versiones
     * anteriores quedan fuera del envío.
     *
     * @return Las fotos marcadas para envío, ordenadas de la más antigua a la más reciente.
     */
    fun list(): List<File> = directory.listFiles().orEmpty().filter { entry ->
        entry.isFile && File(directory, entry.name + ".share").isFile &&
            runCatching { UUID.fromString(entry.name).toString() == entry.name }.getOrDefault(false)
    }.sortedBy(File::lastModified)

    suspend fun forUpload(file: File): ByteArray = withContext(Dispatchers.IO) {
        jpeg(ImageDecoder.createSource(file))
    }

    private fun jpeg(source: ImageDecoder.Source): ByteArray {
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > MAX_SIDE) {
                decoder.setTargetSize(
                    (info.size.width.toLong() * MAX_SIDE / largest).toInt().coerceAtLeast(1),
                    (info.size.height.toLong() * MAX_SIDE / largest).toInt().coerceAtLeast(1),
                )
            }
        }
        try {
            for (quality in listOf(82, 65, 45)) {
                val buffer = ByteArrayOutputStream()
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, buffer) && buffer.size() <= MAX_PHOTO_BYTES) {
                    return buffer.toByteArray()
                }
            }
            throw IOException("La foto supera el límite de envío")
        } finally {
            bitmap.recycle()
        }
    }

    private fun file(reportId: String): File =
        File(directory, UUID.fromString(reportId).toString())

    private companion object {
        const val MAX_PHOTO_BYTES = 1024 * 1024
        const val MAX_TOTAL_BYTES = 50L * 1024 * 1024
        const val MAX_SIDE = 1600
    }
}
