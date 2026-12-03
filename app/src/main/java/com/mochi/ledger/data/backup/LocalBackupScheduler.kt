package com.mochi.ledger.data.backup

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.util.concurrent.TimeUnit

object LocalBackupScheduler {
    private const val WORK_NAME = "mochi-local-backup"

    fun ensureScheduled(context: Context) {
        runCatching {
            val request = PeriodicWorkRequestBuilder<LocalBackupWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    fun latest(context: Context): File? = File(context.filesDir, "backups")
        .listFiles()
        ?.filter { it.isFile && it.name.startsWith("mochi-auto-") }
        ?.maxByOrNull { it.lastModified() }
}
