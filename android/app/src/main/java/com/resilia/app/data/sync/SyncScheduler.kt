package com.resilia.app.data.sync

import android.content.Context
import androidx.work.*
import com.resilia.app.ResiliaApplication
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
        work.enqueueUniqueWork("node-sync", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<NodeSyncWorker>()
                .setInputData(workDataOf("force" to force))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    }

    fun stop() {
        work.cancelUniqueWork("node-sync")
        work.cancelUniqueWork("node-periodic")
    }
}

class NodeSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as ResiliaApplication
        if (app.sessions.restore() == null) return Result.success()
        val force = inputData.getBoolean("force", false) && runAttemptCount == 0
        return if (app.synchronizer.synchronize(force).isSuccess) Result.success()
            else if (runAttemptCount < 4) Result.retry() else Result.failure()
    }
}
