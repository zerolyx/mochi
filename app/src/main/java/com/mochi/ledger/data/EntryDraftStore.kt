package com.mochi.ledger.data

import android.content.Context
import android.content.SharedPreferences
import com.mochi.ledger.domain.QuickDraft
import org.json.JSONArray
import org.json.JSONObject

/** 本地草稿按账本隔离，进程被杀或用户暂时退出后仍能继续上一笔录入。 */
object EntryDraftStore {
    private const val PREFS = "mochi_entry_draft"
    private const val LEGACY_KEY = "draft"
    private const val KEY_PREFIX = "draft:"

    private data class StoredDraft(
        val ledgerId: String,
        val draft: QuickDraft,
        val savedAt: Long,
    )

    /**
     * SharedPreferences.apply() 先原子更新内存态，再交给 Android 的串行磁盘写队列；
     * 输入变化不等待文件 I/O。每个账本单独存储，切换账本不会互相覆盖草稿。
     */
    fun save(context: Context, ledgerId: String, draft: QuickDraft) {
        if (ledgerId.isBlank()) return
        val tagIds = JSONArray().apply { draft.tagIds.forEach(::put) }
        val node = JSONObject()
            .put("ledgerId", ledgerId)
            .put("raw", draft.raw)
            .put("type", draft.type)
            .put("amountMinor", draft.amountMinor ?: JSONObject.NULL)
            .put("amountText", draft.amountText)
            .put("categoryId", draft.categoryId ?: JSONObject.NULL)
            .put("accountId", draft.accountId ?: JSONObject.NULL)
            .put("occurredAt", draft.occurredAt)
            .put("merchant", draft.merchant)
            .put("note", draft.note)
            .put("timeKnown", draft.timeKnown)
            .put("currencyCode", draft.currencyCode)
            .put("rateText", draft.rateText)
            .put("counterAccountId", draft.counterAccountId ?: JSONObject.NULL)
            .put("counterAmountText", draft.counterAmountText)
            .put("counterRateText", draft.counterRateText)
            .put("feeText", draft.feeText)
            .put("splitsJson", draft.splitsJson)
            .put("paymentsJson", draft.paymentsJson)
            .put("linkedOriginalId", draft.linkedOriginalId ?: JSONObject.NULL)
            .put("tagIds", tagIds)
            .put("expressionMode", draft.expressionMode)
            .put("expressionText", draft.expressionText)
            .put("accountTouched", draft.accountTouched)
            .put("counterTouched", draft.counterTouched)
            .put("savedAt", System.currentTimeMillis())

        val prefs = preferences(context)
        val editor = prefs.edit().putString(keyFor(ledgerId), node.toString())
        // 首次保存时顺便迁移同账本的旧版单草稿格式。
        if (read(prefs.getString(LEGACY_KEY, null))?.ledgerId == ledgerId) {
            editor.remove(LEGACY_KEY)
        }
        editor.apply()
    }

    /** 返回全部账本的草稿，按最近修改时间排序。 */
    fun loadAll(context: Context): List<Pair<String, QuickDraft>> {
        val prefs = preferences(context)
        val records = prefs.all.mapNotNull { (key, value) ->
            if (value !is String) return@mapNotNull null
            when {
                key == LEGACY_KEY -> read(value)
                key.startsWith(KEY_PREFIX) -> read(value)?.takeIf {
                    it.ledgerId == key.removePrefix(KEY_PREFIX)
                }
                else -> null
            }
        }
        return records
            .groupBy { it.ledgerId }
            .values
            .mapNotNull { entries -> entries.maxByOrNull { it.savedAt } }
            .sortedByDescending { it.savedAt }
            .map { it.ledgerId to it.draft }
    }

    /** 保留旧调用语义：返回最近更新的一笔草稿。 */
    fun load(context: Context): Pair<String, QuickDraft>? = loadAll(context).firstOrNull()

    /** 只清除指定账本的草稿，不影响其他账本。 */
    fun clear(context: Context, ledgerId: String) {
        if (ledgerId.isBlank()) return
        val prefs = preferences(context)
        val editor = prefs.edit().remove(keyFor(ledgerId))
        if (read(prefs.getString(LEGACY_KEY, null))?.ledgerId == ledgerId) {
            editor.remove(LEGACY_KEY)
        }
        editor.apply()
    }

    /** 清理所有草稿；保留给显式的全量清理操作。 */
    fun clear(context: Context) {
        val prefs = preferences(context)
        val editor = prefs.edit()
        prefs.all.keys
            .filter { it == LEGACY_KEY || it.startsWith(KEY_PREFIX) }
            .forEach(editor::remove)
        editor.apply()
    }

    private fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun keyFor(ledgerId: String) = "$KEY_PREFIX$ledgerId"

    private fun read(raw: String?): StoredDraft? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val node = JSONObject(raw)
            val ledgerId = node.optString("ledgerId").takeIf(String::isNotBlank) ?: return null
            val amountText = node.optString("amountText")
            val amount = if (node.isNull("amountMinor")) null else node.optLong("amountMinor")
            StoredDraft(
                ledgerId = ledgerId,
                draft = QuickDraft(
                    raw = node.optString("raw"),
                    type = node.optString("type", EntryType.EXPENSE),
                    amountMinor = amount,
                    amountText = amountText,
                    categoryId = if (node.isNull("categoryId")) null else node.optString("categoryId").takeIf(String::isNotBlank),
                    accountId = if (node.isNull("accountId")) null else node.optString("accountId").takeIf(String::isNotBlank),
                    occurredAt = node.optLong("occurredAt"),
                    merchant = node.optString("merchant"),
                    note = node.optString("note"),
                    timeKnown = node.optBoolean("timeKnown", true),
                    currencyCode = node.optString("currencyCode").ifBlank { "CNY" },
                    rateText = node.optString("rateText").ifBlank { "1" },
                    counterAccountId = if (node.isNull("counterAccountId")) null
                        else node.optString("counterAccountId").takeIf(String::isNotBlank),
                    counterAmountText = node.optString("counterAmountText"),
                    counterRateText = node.optString("counterRateText").ifBlank { "1" },
                    feeText = node.optString("feeText"),
                    splitsJson = node.optString("splitsJson"),
                    paymentsJson = node.optString("paymentsJson"),
                    linkedOriginalId = if (node.isNull("linkedOriginalId")) null
                        else node.optString("linkedOriginalId").takeIf(String::isNotBlank),
                    tagIds = node.optJSONArray("tagIds")?.let { tags ->
                        (0 until tags.length()).mapNotNull { index -> tags.optString(index).takeIf(String::isNotBlank) }
                    }.orEmpty(),
                    expressionMode = node.optBoolean("expressionMode", false),
                    expressionText = node.optString("expressionText"),
                    accountTouched = node.optBoolean("accountTouched", false),
                    counterTouched = node.optBoolean("counterTouched", false),
                ),
                savedAt = node.optLong("savedAt"),
            )
        }.getOrNull()
    }
}
