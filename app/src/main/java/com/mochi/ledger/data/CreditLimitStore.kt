package com.mochi.ledger.data

import android.content.Context

/** 本地保存各信用卡/负债账户的可选信用额度（单位：分）。 */
object CreditLimitStore {
    private const val PREFS = "mochi_credit_limits"

    fun get(context: Context, accountId: String): Long? {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(accountId, -1L)
        return v.takeIf { it > 0L }
    }

    fun all(context: Context): Map<String, Long> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .mapNotNull { (id, value) ->
                val limit = (value as? Long)?.takeIf { it > 0L } ?: return@mapNotNull null
                id to limit
            }
            .toMap()

    fun set(context: Context, accountId: String, limitMinor: Long?) {
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (limitMinor == null || limitMinor <= 0L) {
            editor.remove(accountId)
        } else {
            editor.putLong(accountId, limitMinor)
        }
        editor.commit()
    }
}
