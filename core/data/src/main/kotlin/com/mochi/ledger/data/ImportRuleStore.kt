package com.mochi.ledger.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ImportCategoryRule(
    val id: String,
    val entryType: String,
    val merchantPattern: String,
    val itemPattern: String = "",
    val categoryId: String,
)

/**
 * 本地账单导入自动分类规则存储：保存在 SharedPreferences，
 * 不改动数据库表结构，按商户（及可选商品关键词）记住用户的分类偏好。
 */
object ImportRuleStore {
    private const val PREFS = "mochi_import_rules"
    private const val KEY = "rules"
    const val MAX = 300

    fun load(context: Context): List<ImportCategoryRule> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val node = array.optJSONObject(index) ?: return@mapNotNull null
                val merchantPattern = node.optString("merchantPattern").trim()
                val categoryId = node.optString("categoryId").trim()
                if (merchantPattern.isEmpty() || categoryId.isEmpty()) return@mapNotNull null
                ImportCategoryRule(
                    id = node.optString("id").ifBlank { "rule-$index" },
                    entryType = node.optString("entryType", EntryType.EXPENSE),
                    merchantPattern = merchantPattern,
                    itemPattern = node.optString("itemPattern").trim(),
                    categoryId = categoryId,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun upsert(
        context: Context,
        entryType: String,
        merchantPattern: String,
        itemPattern: String = "",
        categoryId: String,
    ): List<ImportCategoryRule> {
        val cleanMerchant = merchantPattern.trim()
        val cleanItem = itemPattern.trim()
        if (cleanMerchant.isEmpty() || categoryId.isBlank()) return load(context)
        val current = load(context)
        val index = current.indexOfFirst {
            it.entryType == entryType &&
                it.merchantPattern.equals(cleanMerchant, ignoreCase = true) &&
                it.itemPattern.equals(cleanItem, ignoreCase = true)
        }
        val next = if (index >= 0) {
            current.toMutableList().apply {
                this[index] = this[index].copy(categoryId = categoryId)
            }
        } else {
            val rule = ImportCategoryRule(
                id = "rule-${UUID.randomUUID().toString().take(8)}",
                entryType = entryType,
                merchantPattern = cleanMerchant,
                itemPattern = cleanItem,
                categoryId = categoryId,
            )
            (listOf(rule) + current).take(MAX)
        }
        save(context, next)
        return next
    }

    fun remove(context: Context, id: String): List<ImportCategoryRule> {
        val next = load(context).filterNot { it.id == id }
        save(context, next)
        return next
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).commit()
    }

    private fun save(context: Context, rules: List<ImportCategoryRule>) {
        val array = JSONArray()
        rules.forEach { rule ->
            array.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("entryType", rule.entryType)
                    put("merchantPattern", rule.merchantPattern)
                    put("itemPattern", rule.itemPattern)
                    put("categoryId", rule.categoryId)
                },
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, array.toString())
            .commit()
    }
}
