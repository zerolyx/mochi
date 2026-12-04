package com.mochi.ledger

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.mochi.ledger.core.datastore.MochiPreferencesDataSource
import com.mochi.ledger.data.LegacyPrefsMigrator
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.domain.suspendRunCatching
import com.mochi.ledger.notification.RecurringNotifications
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MochiApplication : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var databaseHolder: MochiDatabaseHolder

    @Inject
    lateinit var preferencesDataSource: MochiPreferencesDataSource

    @Inject
    lateinit var legacyPrefsMigrator: LegacyPrefsMigrator

    @Inject
    lateinit var sessionState: MochiSessionState

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var repo: MochiRepository? = null

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        RecurringNotifications.ensureChannel(this)
        appScope.launch {
            suspendRunCatching { legacyPrefsMigrator.migrateIfNeeded() }
        }
    }

    val database: MochiDatabase
        get() = databaseHolder.database

    val repository: MochiRepository
        get() = repo ?: MochiRepository(database).also { repo = it }

    /**
     * Robolectric 在用例之间会回收 SQLite 连接；缓存实例会变成指向已关闭连接的壳。
     * 测试用它显式关闭并重建，生产代码不会调用。
     */
    @VisibleForTesting
    fun resetDatabaseForTests() {
        databaseHolder.resetForTests()
        repo = null
        if (::sessionState.isInitialized) {
            sessionState.resetForTests()
        }
    }
}
