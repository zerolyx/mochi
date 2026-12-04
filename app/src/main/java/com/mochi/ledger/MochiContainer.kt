package com.mochi.ledger

import android.content.Context
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiPreferences
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.SharedPreferencesMochiPreferences

/**
 * 手动依赖容器：数据库、仓储与偏好存储只在这里创建一次。
 * ViewModel 通过构造参数取得依赖，测试可以换成内存数据库和内存偏好实现。
 */
class MochiContainer(context: Context) {
    private val appContext = context.applicationContext
    private val databaseLazy = lazy { MochiDatabase.build(appContext) }

    val database: MochiDatabase by databaseLazy

    val repository: MochiRepository by lazy { MochiRepository(database) }

    val preferences: MochiPreferences by lazy {
        SharedPreferencesMochiPreferences(
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        )
    }

    /** 测试在 Robolectric 用例之间回收连接时调用；生产代码不会主动关闭。 */
    fun close() {
        if (databaseLazy.isInitialized()) {
            runCatching { database.close() }
        }
    }

    companion object {
        const val PREFS_NAME = "mochi_prefs"
    }
}
