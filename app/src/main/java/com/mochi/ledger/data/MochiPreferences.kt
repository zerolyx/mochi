package com.mochi.ledger.data

import android.content.SharedPreferences

/**
 * 设置项的唯一读写入口。
 * ViewModel 只依赖这层抽象，测试可以换成内存实现，不需要真实 SharedPreferences。
 */
interface MochiPreferences {
    fun getInt(key: String, default: Int): Int
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getString(key: String, default: String?): String?
    fun putInt(key: String, value: Int)
    fun putBoolean(key: String, value: Boolean)
    fun putString(key: String, value: String?)
}

/** 生产实现：写回策略与原来一致，全部走 apply() 的异步落盘。 */
class SharedPreferencesMochiPreferences(
    private val prefs: SharedPreferences,
) : MochiPreferences {
    override fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun getString(key: String, default: String?): String? = prefs.getString(key, default)

    override fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun putString(key: String, value: String?) {
        // SharedPreferences 把 putString(key, null) 视为移除，和原实现一致。
        prefs.edit().putString(key, value).apply()
    }
}
