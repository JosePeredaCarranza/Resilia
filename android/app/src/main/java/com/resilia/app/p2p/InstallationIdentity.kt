package com.resilia.app.p2p

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.util.UUID

object InstallationIdentity {
    @Synchronized
    fun read(context: Context): String {
        val file = AtomicFile(File(context.noBackupFilesDir, "mesh-identity"))
        if (file.baseFile.exists()) return file.openRead().bufferedReader().use { it.readText() }.also {
            require(UUID.fromString(it).toString() == it)
        }
        val id = UUID.randomUUID().toString()
        val output = file.startWrite()
        try { output.write(id.toByteArray()); file.finishWrite(output) }
        catch (error: Exception) { file.failWrite(output); throw error }
        return id
    }
}
