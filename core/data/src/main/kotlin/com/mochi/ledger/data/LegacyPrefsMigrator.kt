package com.mochi.ledger.data

import android.content.Context
import androidx.room.withTransaction
import com.mochi.ledger.core.datastore.MochiPreferencesDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 一次性无损迁移旧 SharedPreferences（模板 / 导入规则 / 记账记忆 / 信用卡额度）进入 Room v7 表。
 * 在未将所有 UI 读取切换到新表前保留旧偏好文件不变，迁移完成即在 DataStore 置位防重。
 */
@Singleton
class LegacyPrefsMigrator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val databaseHolder: MochiDatabaseHolder,
    private val preferencesDataSource: MochiPreferencesDataSource,
) {
    suspend fun migrateIfNeeded(now: Long = System.currentTimeMillis()) {
        if (preferencesDataSource.legacyPrefsMigrated.first()) return
        val templates = EntryTemplateStore.loadAll(context)
        val rules = ImportRuleStore.load(context)
        val hiddenMerchants = MemoryStore.hiddenMerchants(context)
        val hiddenNotes = MemoryStore.hiddenNotes(context)
        val creditLimits = CreditLimitStore.all(context)

        val db = databaseHolder.database
        db.withTransaction {
            if (templates.isNotEmpty()) {
                db.entryTemplateDao().upsertAll(
                    templates.mapIndexed { index, tpl ->
                        EntryTemplateEntity(
                            id = tpl.id,
                            name = tpl.name,
                            type = tpl.type,
                            amountMinor = tpl.amountMinor,
                            categoryId = tpl.categoryId,
                            accountId = tpl.accountId,
                            counterAccountId = tpl.counterAccountId,
                            merchant = tpl.merchant,
                            note = tpl.note,
                            ledgerId = tpl.ledgerId,
                            tagIdsJson = JSONArray(tpl.tagIds).toString(),
                            sortOrder = index,
                            createdAt = now,
                        )
                    },
                )
            }
            if (rules.isNotEmpty()) {
                db.importRuleDao().upsertAll(
                    rules.map { rule ->
                        ImportCategoryRuleEntity(
                            id = rule.id,
                            entryType = rule.entryType,
                            merchantPattern = rule.merchantPattern,
                            itemPattern = rule.itemPattern,
                            categoryId = rule.categoryId,
                            createdAt = now,
                        )
                    },
                )
            }
            val hiddenRows = hiddenMerchants.map { HiddenMemoryEntity(KIND_MERCHANT, it, now) } +
                hiddenNotes.map { HiddenMemoryEntity(KIND_NOTE, it, now) }
            if (hiddenRows.isNotEmpty()) {
                db.hiddenMemoryDao().insertAll(hiddenRows)
            }
            creditLimits.forEach { (accountId, limitMinor) ->
                if (limitMinor > 0L) db.accountDao().updateCreditLimit(accountId, limitMinor)
            }
        }
        preferencesDataSource.markLegacyPrefsMigrated()
    }

    companion object {
        const val KIND_MERCHANT = "merchant"
        const val KIND_NOTE = "note"
    }
}
