package com.mochi.ledger.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class EntryTemplate(
    val id: String,
    val name: String,
    val type: String,
    val amountMinor: Long,
    val categoryId: String?,
    val accountId: String?,
    val merchant: String,
    val note: String,
    /** 模板作用域：空表示通用模板；否则只在该账本展示。 */
    val ledgerId: String = "",
    /** 转账模板的对方账户。 */
    val counterAccountId: String? = null,
    val tagIds: List<String> = emptyList(),
)

/** 模板写入结果：失败时保留已有模板，并把可行动的错误交给界面。 */
data class TemplateMutation(
    val templates: List<EntryTemplate>,
    val error: String? = null,
)

/**
 * 本地记账模板：只存常用字段，不进入账本数据库，也不影响任何余额。
 * 用 SharedPreferences 保存，避免为了 12 个字段再加一张 Room 表。
 */
object EntryTemplateStore {
    private const val PREFS = "mochi_entry_templates"
    private const val KEY = "templates"

    /** SharedPreferences 的实用上限；到边界时明确拒绝，绝不静默删除旧模板。 */
    const val MAX = 200

    fun load(context: Context, ledgerId: String? = null): List<EntryTemplate> {
        val all = loadAll(context)
        return if (ledgerId == null) all else all.filter { it.ledgerId.isBlank() || it.ledgerId == ledgerId }
    }

    fun loadAll(context: Context): List<EntryTemplate> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val node = array.optJSONObject(index) ?: return@mapNotNull null
                EntryTemplate(
                    id = node.optString("id"),
                    name = node.optString("name"),
                    type = node.optString("type", EntryType.EXPENSE),
                    amountMinor = node.optLong("amountMinor"),
                    categoryId = node.optString("categoryId").takeIf { it.isNotBlank() && it != "null" },
                    accountId = node.optString("accountId").takeIf { it.isNotBlank() && it != "null" },
                    merchant = node.optString("merchant"),
                    note = node.optString("note"),
                    ledgerId = node.optString("ledgerId"),
                    counterAccountId = node.optString("counterAccountId").takeIf { it.isNotBlank() && it != "null" },
                    tagIds = runCatching {
                        val tags = node.optJSONArray("tagIds") ?: return@runCatching emptyList()
                        (0 until tags.length()).map { tags.optString(it) }.filter { it.isNotBlank() }
                    }.getOrDefault(emptyList()),
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * 新增或按同名替换。同名模板保留原位置；新模板排在最前。
     * 达到 [MAX] 时返回错误并保持原数据不变。
     */
    fun add(context: Context, template: EntryTemplate): TemplateMutation {
        val current = loadAll(context)
        val index = current.indexOfFirst { it.name == template.name && it.ledgerId == template.ledgerId }
        if (index < 0 && current.size >= MAX) {
            return TemplateMutation(
                templates = current,
                error = "模板最多保存 $MAX 个，请先删掉不用的模板",
            )
        }
        val next = if (index >= 0) {
            current.toMutableList().also { it[index] = template }
        } else {
            listOf(template) + current
        }
        return TemplateMutation(next, write(context, next))
    }

    fun update(context: Context, template: EntryTemplate): TemplateMutation {
        val current = loadAll(context)
        val index = current.indexOfFirst { it.id == template.id }
        if (index < 0) return TemplateMutation(current, "模板不存在")
        val duplicate = current.any {
            it.id != template.id && it.name == template.name && it.ledgerId == template.ledgerId
        }
        if (duplicate) return TemplateMutation(current, "已有同名模板")
        val next = current.toMutableList().also { it[index] = template }
        return TemplateMutation(next, write(context, next))
    }

    fun move(context: Context, id: String, delta: Int): TemplateMutation {
        val current = loadAll(context).toMutableList()
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return TemplateMutation(current, "模板不存在")
        val target = (index + delta).coerceIn(0, current.lastIndex)
        if (target == index) return TemplateMutation(current)
        val item = current.removeAt(index)
        current.add(target, item)
        return TemplateMutation(current, write(context, current))
    }

    fun remove(context: Context, id: String): TemplateMutation {
        val current = loadAll(context)
        val next = current.filterNot { it.id == id }
        return TemplateMutation(next, write(context, next))
    }

    fun replaceAll(context: Context, templates: List<EntryTemplate>): TemplateMutation =
        TemplateMutation(templates, write(context, templates))

    fun newTemplate(
        name: String,
        type: String,
        amountMinor: Long,
        categoryId: String?,
        accountId: String?,
        merchant: String,
        note: String,
        ledgerId: String = "",
        counterAccountId: String? = null,
        tagIds: List<String> = emptyList(),
    ) = EntryTemplate(
        id = UUID.randomUUID().toString(),
        name = name.trim(),
        type = type,
        amountMinor = amountMinor,
        categoryId = categoryId,
        accountId = accountId,
        merchant = merchant.trim(),
        note = note.trim(),
        ledgerId = ledgerId,
        counterAccountId = counterAccountId,
        tagIds = tagIds,
    )

    /** 返回可显示的错误；写入成功返回 null。写入前不删除旧值。 */
    private fun write(context: Context, templates: List<EntryTemplate>): String? {
        val array = JSONArray()
        templates.forEach { template ->
            array.put(
                JSONObject()
                    .put("id", template.id)
                    .put("name", template.name)
                    .put("type", template.type)
                    .put("amountMinor", template.amountMinor)
                    .put("categoryId", template.categoryId ?: "")
                    .put("accountId", template.accountId ?: "")
                    .put("merchant", template.merchant)
                    .put("note", template.note)
                    .put("ledgerId", template.ledgerId)
                    .put("counterAccountId", template.counterAccountId ?: "")
                    .put("tagIds", JSONArray(template.tagIds)),
            )
        }
        return runCatching {
            val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, array.toString())
                .commit()
            if (!saved) "模板保存失败，请检查本地存储空间后重试" else null
        }.getOrElse { "模板保存失败：${it.message ?: "本地存储不可用"}" }
    }
}
