package com.mochi.ledger

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.notification.RecurringNotifications

class MochiApplication : Application() {
    private var db: MochiDatabase? = null
    private var repo: MochiRepository? = null

    override fun onCreate() {
        super.onCreate()
        RecurringNotifications.ensureChannel(this)
    }

    val database: MochiDatabase
        get() = db ?: MochiDatabase.build(this).also { db = it }

    val repository: MochiRepository
        get() = repo ?: MochiRepository(database).also { repo = it }

    /**
     * Robolectric 在用例之间会回收 SQLite 连接；缓存实例会变成指向已关闭连接的壳。
     * 测试用它显式关闭并重建，生产代码不会调用。
     */
    @VisibleForTesting
    fun resetDatabaseForTests() {
        runCatching { db?.close() }
        db = null
        repo = null
    }
}
