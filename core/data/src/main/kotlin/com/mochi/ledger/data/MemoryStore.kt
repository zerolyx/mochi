package com.mochi.ledger.data

import android.content.Context

/** 记账记忆：商户/备注候选与用户隐藏规则，全部本地保存并随偏好备份。 */
object MemoryStore {
    private const val PREFS = "mochi_prefs"
    private const val HIDDEN_MERCHANTS = "hidden_merchants"
    private const val HIDDEN_NOTES = "hidden_notes"

    fun hiddenMerchants(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(HIDDEN_MERCHANTS, emptySet()).orEmpty()

    fun hiddenNotes(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(HIDDEN_NOTES, emptySet()).orEmpty()

    fun hideMerchant(context: Context, value: String) = update(context, HIDDEN_MERCHANTS, value)

    fun hideNote(context: Context, value: String) = update(context, HIDDEN_NOTES, value)

    fun clearMerchant(context: Context, value: String) = unset(context, HIDDEN_MERCHANTS, value)

    fun clearNote(context: Context, value: String) = unset(context, HIDDEN_NOTES, value)

    fun restoreAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(HIDDEN_MERCHANTS)
            .remove(HIDDEN_NOTES)
            .commit()
    }

    private fun update(context: Context, key: String, value: String) {
        val next = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(key, emptySet()).orEmpty() + value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(key, next).commit()
    }

    private fun unset(context: Context, key: String, value: String) {
        val next = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(key, emptySet()).orEmpty() - value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(key, next).commit()
    }
}
