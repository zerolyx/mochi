package com.mochi.ledger.data.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mochi.ledger.MochiApplication
import java.io.File

class LocalBackupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? MochiApplication ?: return Result.failure()
        return runCatching {
            val payload = MochiBackup.export(app.database, context = app)
            val dir = File(app.filesDir, "backups").apply { mkdirs() }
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
        }.getOrElse { failure ->
            // 数据超过上限（IllegalArgumentException）重试也不会成功，直接失败等下次周期任务；
            // 其他 IO 问题重试。
            if (failure is IllegalArgumentException) Result.failure() else Result.retry()
        }
    }
}
