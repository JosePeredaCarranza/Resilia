package com.resilia.app.data.sync

import android.content.Context
import androidx.work.*
import com.resilia.app.ResiliaApplication
import java.io.IOException
import java.util.concurrent.TimeUnit

class SyncScheduler(context: Context) {
    private val work = WorkManager.getInstance(context)

    fun start() {
        // El nodo puede estar en una LAN sin Internet validado; la petición comprueba su disponibilidad.
        work.enqueueUniquePeriodicWork("node-periodic", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NodeSyncWorker>(15, TimeUnit.MINUTES).build())
        request(force = true)
    }

    fun request(force: Boolean = false) {
        work.enqueueUniqueWork("node-reconnect", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<NodeSyncWorker>()
                .setInputData(workDataOf("force" to force, "immediate" to true)).build())
    }

    fun requestUpload() {
        work.enqueueUniqueWork("node-upload", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<NodeSyncWorker>()
                .setInputData(workDataOf("uploadOnly" to true, "immediate" to true)).build())
    }

    fun retry() {
        work.enqueueUniqueWork("node-retry", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<NodeSyncWorker>().setInitialDelay(5, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS).build())
    }

    fun requestPhotos() {
        work.enqueueUniqueWork("node-photos", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ReportPhotoWorker>()
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS).build())
    }

    /**
     * Deja un reintento programado a partir de la hora guardada, por si la app se cierra antes.
     *
     * @param dueAt Hora a partir de la cual se puede reintentar el envío, en milisegundos Unix.
     */
    fun retryUploadAt(dueAt: Long) {
        work.enqueueUniqueWork("node-upload-retry-$dueAt", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<NodeSyncWorker>()
                .setInputData(workDataOf("uploadOnly" to true, "uploadRetryAt" to dueAt))
                .setInitialDelay((dueAt - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                .addTag(UPLOAD_RETRY_TAG)
                .build())
    }

    fun stop() {
        work.cancelAllWorkByTag(UPLOAD_RETRY_TAG)
        work.cancelUniqueWork("node-sync")
        work.cancelUniqueWork("node-upload")
        work.cancelUniqueWork("node-reconnect")
        work.cancelUniqueWork("node-retry")
        work.cancelUniqueWork("node-periodic")
        work.cancelUniqueWork("node-photos")
    }

    private companion object {
        const val UPLOAD_RETRY_TAG = "node-upload-retry"
    }
}

class ReportPhotoWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        return try {
            val app = applicationContext as ResiliaApplication
            val session = app.sessions.restore() ?: return Result.success()
            if (app.photoSync.sync(session)) Result.success() else Result.retry()
        } catch (_: IOException) {
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }
}

class NodeSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as ResiliaApplication
        val session = app.sessions.restore() ?: return Result.success()
        val retryAt = inputData.getLong("uploadRetryAt", 0)
        if (retryAt > System.currentTimeMillis()) return Result.retry()
        val force = inputData.getBoolean("force", false) && runAttemptCount == 0
        val uploadOnly = inputData.getBoolean("uploadOnly", false)
        if (!uploadOnly && !inputData.getBoolean("immediate", false)) {
            val now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
            app.database.integrationDao().trimRelayHistory(
                session.user.id, now.toString(), now.minus(7, java.time.temporal.ChronoUnit.DAYS).toString(),
            )
        }
        val sync = if (uploadOnly) app.synchronizer.uploadPending(session)
            else app.synchronizer.synchronize(session, force)
        val alerts = if (uploadOnly) true else try {
            app.communityAlerts.synchronize(session)
            true
        } catch (error: SyncHttpException) {
            error.code == 404
        } catch (_: IOException) {
            false
        }
        if (sync.isSuccess && alerts) return Result.success()
        // Un fallo previo espera en su propio trabajo y deja avanzar los envíos nuevos.
        if (inputData.getBoolean("immediate", false)) {
            app.scheduler.retry()
            return Result.success()
        }
        return if (runAttemptCount < 4) Result.retry() else Result.failure()
    }
}
