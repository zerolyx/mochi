package com.mochi.ledger.data.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mochi.ledger.data.MochiDatabaseHolder
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.io.File

@HiltWorker
class LocalBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val databaseHolder: MochiDatabaseHolder,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            val passphrase = LocalBackupKeyManager.getOrCreatePassphrase(context)
            val payload = try {
                MochiBackup.export(databaseHolder.database, passphrase = passphrase, context = context)
            } finally {
                passphrase.fill('\u0000')
            }
            val dir = File(context.filesDir, "backups").apply { mkdirs() }
            val target = File(dir, "mochi-auto-${System.currentTimeMillis()}.json")
            // 先写临时文件再改名：中途被杀不会留下半个 JSON 覆盖掉可用的旧备份。
            val temp = File(dir, "${target.name}.tmp")
            temp.writeText(payload.json, Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                temp.delete()
                error("备份写入失败")
            }
            dir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("mochi-auto-") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(3)
                ?.forEach { it.delete() }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (failure: IllegalArgumentException) {
            Result.failure()
        } catch (_: java.io.IOException) {
            Result.retry()
        } catch (_: java.security.GeneralSecurityException) {
            Result.failure()
        }
    }
}
