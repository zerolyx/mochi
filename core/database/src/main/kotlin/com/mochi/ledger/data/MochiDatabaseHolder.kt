package com.mochi.ledger.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 集中托管单例 Room 数据库连接。
 * 测试之间可显式关闭并重建底层连接，避免 Robolectric 回收句柄后复用失效实例。
 */
@Singleton
class MochiDatabaseHolder @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile
    private var instance: MochiDatabase? = null

    val database: MochiDatabase
        get() = instance ?: synchronized(this) {
            instance ?: MochiDatabase.build(context).also { instance = it }
        }

    @VisibleForTesting
    fun resetForTests() {
        synchronized(this) {
            runCatching { instance?.close() }
            instance = null
        }
    }
}
