package com.mochi.ledger

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiPreferences
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.notification.RecurringNotifications

class MochiApplication : Application() {
    @Volatile
    private var appContainer: MochiContainer? = null

    /** 数据库、仓储与偏好存储的唯一装配点。 */
    val container: MochiContainer
        get() = appContainer ?: synchronized(this) {
            appContainer ?: MochiContainer(this).also { appContainer = it }
        }

    val database: MochiDatabase
        get() = container.database

    val repository: MochiRepository
        get() = container.repository

    val preferences: MochiPreferences
        get() = container.preferences

    override fun onCreate() {
        super.onCreate()
        RecurringNotifications.ensureChannel(this)
    }

    /**
     * Robolectric 在用例之间会回收 SQLite 连接；缓存实例会变成指向已关闭连接的壳。
     * 测试用它显式关闭并重建，生产代码不会调用。
     */
    @VisibleForTesting
    fun resetDatabaseForTests() {
        synchronized(this) {
            appContainer?.close()
            appContainer = null
        }
    }
}
