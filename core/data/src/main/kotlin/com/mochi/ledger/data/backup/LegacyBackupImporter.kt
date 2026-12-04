package com.mochi.ledger.data.backup

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.healOpeningDates
import com.mochi.ledger.domain.RecurringSchedule
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class LegacyImportReport(
    val sourceFormatVersion: Int,
    val sourceSchemaVersion: Int,
    val tableCounts: Map<String, Int>,
    val warnings: List<String>,
)

/**
 * 路线 B：把旧 Mochi（0.2.0 schema 6 / 2.2.0 schema 12）的 v2/v3 备份导入 V3。
 *
 * 只读旧文件，不清空、不改写旧 App；先把整份备份解密、解析、校验，再在单个事务里替换 V3。
 * 旧版没有的字段（如 timeKnown）在 warnings 里显式列出，不静默假装。
 */
object LegacyBackupImporter {
    private const val FORMAT = "mochi-backup"
    private const val MAX_BYTES = 64 * 1024 * 1024
    private const val KDF_MIN = 10_000
    private const val KDF_MAX = 1_000_000

    private val v3Tables = listOf(
        "ledger", "account", "category", "tag", "entry", "entry_tag",
        "account_movement", "budget_month", "budget_category",
        "recurring_rule", "recurring_occurrence",
        "savings_goal", "savings_allocation",
        "loan", "loan_payment", "reimbursement", "reimbursement_receipt",
        "import_batch", "import_row",
        // 与 MochiBackup.tables 对齐：缺这几张表时，导入前的清表会残留旧附件/回收站/操作日志/分期数据。
        "entry_attachment", "trash_entry", "operation_log", "installment_plan", "installment_item",
    )

    private val schema6Tables = listOf(
        "ledger", "account", "category", "ledger_entry", "account_movement",
        "budget", "recurring_rule", "recurring_occurrence",
        "savings_goal", "savings_contribution", "reimbursement", "balance_adjustment",
    )

    private val schema12Tables = schema6Tables + listOf(
        "reimbursement_settlement", "import_batch", "import_row", "tag", "entry_tag",
    )

    private data class LegacySnapshot(
        val ledgers: List<LegacyRow>,
        val accounts: List<LegacyRow>,
        val categories: List<LegacyRow>,
        val entries: List<LegacyRow>,
        val movements: List<LegacyRow>,
        val budgets: List<LegacyRow>,
        val recurring: List<LegacyRow>,
        val occurrences: List<LegacyRow>,
        val savingsGoals: List<LegacyRow>,
        val savings: List<LegacyRow>,
        val reimbursements: List<LegacyRow>,
        val adjustments: List<LegacyRow>,
        val settlements: List<LegacyRow>,
        val importBatches: List<LegacyRow>,
        val importRows: List<LegacyRow>,
        val tags: List<LegacyRow>,
        val entryTags: List<LegacyRow>,
    )

    private class InsertSession(
        private val sqlite: androidx.sqlite.db.SupportSQLiteDatabase,
        val counts: LinkedHashMap<String, Int>,
    ) {
        fun insert(table: String, values: ContentValues) {
            require(sqlite.insert(table, SQLiteDatabase.CONFLICT_ABORT, values) != -1L) {
                "导入 $table 失败，已回滚"
            }
            counts[table] = (counts[table] ?: 0) + 1
        }
    }

    suspend fun import(
        db: MochiDatabase,
        json: String,
        passphrase: CharArray? = null,
        now: Long = System.currentTimeMillis(),
    ): LegacyImportReport {
        require(json.toByteArray(StandardCharsets.UTF_8).size <= MAX_BYTES) {
            "旧备份超过 ${MAX_BYTES / 1024 / 1024} MiB，拒绝导入"
        }
        val root = runCatching { JSONObject(json) }.getOrElse { error("旧备份不是有效 JSON") }
        require(root.optString("format") == FORMAT) { "这不是旧版 Mochi 的备份文件" }
        val formatVersion = root.optInt("version", -1)
        require(formatVersion in 1..3) { "不支持的旧备份格式版本：$formatVersion" }
        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion == 6 || schemaVersion == 12) {
            "只支持 0.2.0（schema 6）或 2.2.0（schema 12）的旧备份；当前为 $schemaVersion"
        }
        val tablesNode = if (root.optBoolean("encrypted", false)) {
            decrypt(root, passphrase, formatVersion, schemaVersion)
        } else {
            root.optJSONObject("tables") ?: error("旧备份缺少 tables")
        }

        val expected = if (schemaVersion == 6) schema6Tables else schema12Tables
        expected.forEach { table -> require(tablesNode.has(table)) { "旧备份缺少表：$table，拒绝导入" } }

        val snapshot = readSnapshot(tablesNode, schemaVersion)
        require(snapshot.ledgers.isNotEmpty()) { "旧备份里没有账本" }
        require(snapshot.accounts.isNotEmpty()) { "旧备份里没有账户" }

        val warnings = collectWarnings(snapshot)
        val counts = linkedMapOf<String, Int>()
        db.withTransaction {
            val sqlite = db.openHelper.writableDatabase
            v3Tables.reversed().forEach { sqlite.delete(it, null, null) }
            val session = InsertSession(sqlite, counts)
            insertCoreData(session, snapshot)
            insertEntriesAndMovements(session, snapshot)
            insertBudgetsAndRecurring(session, snapshot)
            insertGoalsAndImports(session, snapshot, schemaVersion)
            // 旧账户的开账日可能晚于旧流水：与启动修复同口径前移（期初为 0 时余额不变），不让流水被静默排除。
            healOpeningDates(db.accountDao(), now)
        }

        warnings += "旧备份导入完成：${counts.values.sum()} 行；旧文件未被修改。"
        return LegacyImportReport(formatVersion, schemaVersion, counts, warnings)
    }

    private fun readSnapshot(tablesNode: JSONObject, schemaVersion: Int): LegacySnapshot = LegacySnapshot(
        ledgers = table(tablesNode, "ledger"),
        accounts = table(tablesNode, "account"),
        categories = table(tablesNode, "category"),
        entries = table(tablesNode, "ledger_entry"),
        movements = table(tablesNode, "account_movement"),
        budgets = table(tablesNode, "budget"),
        recurring = table(tablesNode, "recurring_rule"),
        occurrences = table(tablesNode, "recurring_occurrence"),
        savingsGoals = table(tablesNode, "savings_goal"),
        savings = table(tablesNode, "savings_contribution"),
        reimbursements = table(tablesNode, "reimbursement"),
        adjustments = table(tablesNode, "balance_adjustment"),
        settlements = if (schemaVersion >= 12) table(tablesNode, "reimbursement_settlement") else emptyList(),
        importBatches = if (schemaVersion >= 12) table(tablesNode, "import_batch") else emptyList(),
        importRows = if (schemaVersion >= 12) table(tablesNode, "import_row") else emptyList(),
        tags = if (schemaVersion >= 12) table(tablesNode, "tag") else emptyList(),
        entryTags = if (schemaVersion >= 12) table(tablesNode, "entry_tag") else emptyList(),
    )

    private fun collectWarnings(snapshot: LegacySnapshot): MutableList<String> {
        val warnings = mutableListOf<String>()
        if (snapshot.entries.isNotEmpty()) {
            warnings += "旧版 entry 表没有 timeKnown；全部按 timeKnown=true 导入，date-only 行可能进入小时分布。"
        }
        val excluded = snapshot.accounts.count { it.has("includeInNetWorth") && !it.bool("includeInNetWorth", true) }
        if (excluded > 0) {
            warnings += "$excluded 个旧账户原本不计入净资产，已按 includeInNetWorth=false 保留。"
        }
        val scopedCats = snapshot.categories.count { it.has("ledgerId") && it.str("ledgerId").isNotBlank() }
        if (scopedCats > 0) {
            warnings += "$scopedCats 个旧分类带 ledgerId；V3 分类为全局，已合并展示。"
        }
        val descriptions = snapshot.ledgers.count { it.str("description").isNotBlank() }
        if (descriptions > 0) {
            warnings += "$descriptions 个账本有 description；V3 未保存该字段。"
        }
        val unsupported = snapshot.recurring.count {
            it.str("frequency", "monthly") !in setOf("weekly", "monthly", "yearly") ||
                it.long("intervalCount", 1) != 1L ||
                it.str("counterAccountId").isNotBlank()
        }
        if (unsupported > 0) {
            warnings += "$unsupported 条固定开销无法用 V3 的 frequency/dayOfMonth 模型表达，已暂停并保留，需手工确认。"
        }
        return warnings
    }

    private fun insertCoreData(session: InsertSession, snapshot: LegacySnapshot) {
        snapshot.ledgers.forEachIndexed { index, row ->
            session.insert(
                "ledger",
                cv(
                    "id" to row.str("id"),
                    "name" to row.str("name", "未命名账本"),
                    "sortOrder" to index,
                    "archived" to row.bool("archived"),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
        snapshot.accounts.forEachIndexed { index, row ->
            session.insert(
                "account",
                cv(
                    "id" to row.str("id"),
                    "name" to row.str("displayName").ifBlank { row.str("name", "未命名账户") },
                    "type" to row.str("accountType").ifBlank { row.str("type", "asset") },
                    "subtype" to row.str("subtype", "other"),
                    "openingBalanceMinor" to row.long("openingBalanceMinor"),
                    "openingDate" to row.long("openingDate"),
                    "currency" to "CNY",
                    "includeInNetWorth" to row.bool("includeInNetWorth", true),
                    "archived" to row.bool("archived"),
                    "sortOrder" to (row.long("sortOrder").toInt().takeIf { it != 0 } ?: index),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
        snapshot.categories.forEach { row ->
            val archived = if (row.has("isArchived")) row.bool("isArchived") else row.bool("archived")
            session.insert(
                "category",
                cv(
                    "id" to row.str("id"),
                    "parentId" to row.str("parentId").takeIf { it.isNotBlank() },
                    "entryType" to row.str("entryType", "expense"),
                    "name" to row.str("name", "未分类"),
                    "iconKey" to row.str("iconKey").takeIf { it.isNotBlank() },
                    "sortOrder" to row.long("sortOrder").toInt(),
                    "archived" to archived,
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
        snapshot.tags.forEach { row ->
            session.insert(
                "tag",
                cv(
                    "id" to row.str("id"),
                    "ledgerId" to row.str("ledgerId"),
                    "name" to row.str("name"),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
    }

    private fun insertEntriesAndMovements(session: InsertSession, snapshot: LegacySnapshot) {
        val entryTypeById = snapshot.entries.associate { it.str("id") to it.str("entryType", "expense") }
        val entryCreatedAtById = snapshot.entries.associate { it.str("id") to it.long("createdAt") }
        val movementEntryIds = snapshot.movements.mapNotNull { it.str("entryId").takeIf { id -> id.isNotBlank() } }.toSet()

        snapshot.entries.forEach { row ->
            val id = row.str("id")
            session.insert(
                "entry",
                cv(
                    "id" to id,
                    "ledgerId" to row.str("ledgerId"),
                    "type" to normalizeEntryType(row.str("entryType", "expense")),
                    "amountMinor" to row.long("amountMinor"),
                    "categoryId" to row.str("categoryId").takeIf { it.isNotBlank() },
                    "primaryAccountId" to row.str("primaryAccountId").takeIf { it.isNotBlank() },
                    "counterAccountId" to row.str("counterAccountId").takeIf { it.isNotBlank() },
                    "occurredAt" to row.long("occurredAt"),
                    "timeKnown" to true,
                    "merchant" to row.str("merchant"),
                    "note" to row.str("note"),
                    "source" to row.str("source", "manual"),
                    "importBatchId" to row.str("importBatchId").takeIf { it.isNotBlank() },
                    "linkedEntryId" to row.str("linkedEntryId").takeIf { it.isNotBlank() },
                    "externalKey" to row.str("externalKey").takeIf { it.isNotBlank() },
                    "affectsAssets" to movementEntryIds.contains(id),
                    "createdAt" to row.long("createdAt"),
                    "updatedAt" to (row.long("updatedAt").takeIf { it != 0L } ?: row.long("createdAt")),
                ),
            )
        }
        snapshot.entryTags.forEach { row ->
            session.insert("entry_tag", cv("entryId" to row.str("entryId"), "tagId" to row.str("tagId")))
        }
        snapshot.movements.forEach { row ->
            val entryId = row.str("entryId")
            val entryType = entryTypeById[entryId]
            val role = row.str("movementRole")
            val kind = when {
                role == "counter" -> "transfer_in"
                role == "primary" && entryType in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY) -> "transfer_out"
                role == "primary" || role.isBlank() -> "entry"
                else -> role
            }
            session.insert(
                "account_movement",
                cv(
                    "id" to row.str("id"),
                    "accountId" to row.str("accountId"),
                    "deltaMinor" to row.long("deltaMinor"),
                    "kind" to kind,
                    "reason" to row.str("note").ifBlank { kind },
                    "sourceEntryId" to entryId.takeIf { it.isNotBlank() },
                    "occurredAt" to row.long("occurredAt"),
                    "createdAt" to (entryCreatedAtById[entryId] ?: row.long("occurredAt")),
                ),
            )
        }
        snapshot.adjustments.forEach { row ->
            val target = row.long("targetMinor")
            val reason = listOf(
                row.str("note"),
                if (row.has("targetMinor")) "目标余额 ${moneyText(target)}" else "",
            ).filter { it.isNotBlank() }.joinToString(" · ")
            session.insert(
                "account_movement",
                cv(
                    "id" to ("adj-" + row.str("id")),
                    "accountId" to row.str("accountId"),
                    "deltaMinor" to row.long("deltaMinor"),
                    "kind" to "adjustment",
                    "reason" to reason.ifBlank { "余额校准" },
                    "sourceEntryId" to null,
                    "occurredAt" to row.long("createdAt"),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
    }

    private fun insertBudgetsAndRecurring(session: InsertSession, snapshot: LegacySnapshot) {
        insertBudgets(session, snapshot)
        insertRecurringRules(session, snapshot)
        insertRecurringOccurrences(session, snapshot)
    }

    private fun insertBudgets(session: InsertSession, snapshot: LegacySnapshot) {
        val totalBudgets = linkedMapOf<Pair<String, String>, LegacyRow>()
        val categoryBudgets = linkedMapOf<Triple<String, String, String>, LegacyRow>()
        snapshot.budgets.forEach { row ->
            val key = row.str("ledgerId") to row.str("periodMonth")
            if (row.str("scope", "total") == "category") {
                val categoryId = row.str("categoryId")
                if (categoryId.isNotBlank()) categoryBudgets[Triple(key.first, key.second, categoryId)] = row
            } else {
                totalBudgets[key] = row
            }
        }
        totalBudgets.forEach { (key, row) ->
            session.insert(
                "budget_month",
                cv(
                    "ledgerId" to key.first,
                    "yearMonth" to key.second,
                    "totalMinor" to row.long("amountMinor"),
                    "updatedAt" to row.long("createdAt"),
                ),
            )
        }
        categoryBudgets.forEach { (key, row) ->
            session.insert(
                "budget_category",
                cv(
                    "ledgerId" to key.first,
                    "yearMonth" to key.second,
                    "categoryId" to key.third,
                    "limitMinor" to row.long("amountMinor"),
                    "updatedAt" to row.long("createdAt"),
                ),
            )
        }
    }

    private fun insertRecurringRules(session: InsertSession, snapshot: LegacySnapshot) {
        snapshot.recurring.forEach { row ->
            val frequency = row.str("frequency", "monthly")
            val unsupported = frequency !in setOf("weekly", "monthly", "yearly") ||
                row.long("intervalCount", 1) != 1L || row.str("counterAccountId").isNotBlank()
            val start = row.long("startAt")
            val day = runCatching {
                Instant.ofEpochMilli(if (start > 0) start else row.long("nextDueAt"))
                    .atZone(ZoneId.systemDefault()).toLocalDate().dayOfMonth
            }.getOrDefault(1)
            session.insert(
                "recurring_rule",
                cv(
                    "id" to row.str("id"),
                    "ledgerId" to row.str("ledgerId"),
                    "name" to row.str("name", "固定开销"),
                    "type" to normalizeEntryType(row.str("entryType", "expense")),
                    "amountMinor" to row.long("amountMinor"),
                    "categoryId" to row.str("categoryId").takeIf { it.isNotBlank() },
                    "accountId" to row.str("primaryAccountId").takeIf { it.isNotBlank() },
                    "frequency" to frequency,
                    "dayOfMonth" to day,
                    "startDate" to start,
                    "endDate" to row.long("endAt").takeIf { it != 0L },
                    "reminderDaysBefore" to row.long("reminderDaysBefore", 7).toInt(),
                    "enabled" to (!row.bool("paused") && !unsupported),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
    }

    private fun insertRecurringOccurrences(session: InsertSession, snapshot: LegacySnapshot) {
        val ruleFrequencyById = snapshot.recurring.associate { it.str("id") to it.str("frequency", "monthly") }
        snapshot.occurrences.forEach { row ->
            val ruleId = row.str("ruleId")
            val frequency = ruleFrequencyById[ruleId] ?: "monthly"
            val due = row.long("dueAt")
            val periodKey = if (frequency in setOf("weekly", "monthly", "yearly")) {
                runCatching {
                    RecurringSchedule.key(Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).toLocalDate(), frequency)
                }.getOrNull()
            } else {
                null
            } ?: runCatching {
                Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            }.getOrElse { due.toString() }
            val status = when (row.str("status")) {
                "confirmed" -> "recorded"
                "recorded", "skipped", "pending" -> row.str("status")
                else -> "pending"
            }
            session.insert(
                "recurring_occurrence",
                cv(
                    "ruleId" to ruleId,
                    "periodKey" to periodKey,
                    "status" to status,
                    "entryId" to row.str("entryId").takeIf { it.isNotBlank() },
                    "handledAt" to row.long("createdAt"),
                ),
            )
        }
    }

    private fun insertGoalsAndImports(session: InsertSession, snapshot: LegacySnapshot, schemaVersion: Int) {
        snapshot.savingsGoals.forEach { row ->
            val status = when {
                row.has("status") && row.str("status").isNotBlank() -> row.str("status")
                row.has("isArchived") && row.bool("isArchived") -> "archived"
                else -> "active"
            }
            session.insert(
                "savings_goal",
                cv(
                    "id" to row.str("id"),
                    "ledgerId" to row.str("ledgerId"),
                    "name" to row.str("name", "储蓄目标"),
                    "targetMinor" to row.long("targetMinor"),
                    "targetDate" to row.long("targetDate").takeIf { it != 0L },
                    "accountId" to row.str("accountId").takeIf { it.isNotBlank() },
                    "status" to status,
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
        snapshot.savings.forEach { row ->
            session.insert(
                "savings_allocation",
                cv(
                    "id" to row.str("id"),
                    "goalId" to row.str("goalId"),
                    "entryId" to row.str("entryId").takeIf { it.isNotBlank() },
                    "amountMinor" to row.long("amountMinor"),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
        snapshot.reimbursements.forEach { row ->
            val amount = row.long("amountMinor")
            val settledMinor = if (row.has("settledMinor")) row.long("settledMinor") else 0L
            val status = row.str("status", "pending")
            val received = when {
                settledMinor > 0 -> settledMinor
                status == "settled" -> amount
                else -> 0L
            }
            session.insert(
                "reimbursement",
                cv(
                    "id" to row.str("id"),
                    "ledgerId" to row.str("ledgerId"),
                    "originalEntryId" to row.str("entryId").takeIf { it.isNotBlank() },
                    "title" to row.str("title", "报销"),
                    "amountMinor" to amount,
                    "receivedMinor" to received,
                    "targetAccountId" to row.str("accountId").takeIf { it.isNotBlank() },
                    "status" to status,
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
        insertReceiptsAndImports(session, snapshot, schemaVersion)
    }

    private fun insertReceiptsAndImports(session: InsertSession, snapshot: LegacySnapshot, schemaVersion: Int) {
        snapshot.settlements.forEach { row ->
            session.insert(
                "reimbursement_receipt",
                cv(
                    "id" to row.str("id"),
                    "claimId" to row.str("reimbursementId"),
                    "amountMinor" to row.long("amountMinor"),
                    "accountId" to row.str("accountId").takeIf { it.isNotBlank() },
                    "entryId" to row.str("entryId").takeIf { it.isNotBlank() },
                    "occurredAt" to row.long("occurredAt"),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
        if (schemaVersion == 6) {
            var receiptSeq = 0
            snapshot.reimbursements.forEach { row ->
                val settledEntry = row.str("settledEntryId")
                if (row.str("status") == "settled" && settledEntry.isNotBlank()) {
                    receiptSeq++
                    session.insert(
                        "reimbursement_receipt",
                        cv(
                            "id" to ("legacy-receipt-$receiptSeq"),
                            "claimId" to row.str("id"),
                            "amountMinor" to row.long("amountMinor"),
                            "accountId" to row.str("accountId").takeIf { it.isNotBlank() },
                            "entryId" to settledEntry,
                            "occurredAt" to row.long("settledAt"),
                            "createdAt" to (row.long("settledAt").takeIf { it != 0L } ?: row.long("createdAt")),
                        ),
                    )
                }
            }
        }
        snapshot.importBatches.forEach { row ->
            session.insert(
                "import_batch",
                cv(
                    "id" to row.str("id"),
                    "ledgerId" to row.str("ledgerId"),
                    "fileName" to row.str("fileName"),
                    "fileHash" to (row.str("fileSha256").ifBlank { row.str("fileHash") }),
                    "sourcePlatform" to row.str("source", "other"),
                    "createdAt" to row.long("createdAt"),
                    "status" to row.str("status", ImportStatus.BATCH_PARTIAL),
                    "totalRows" to row.long("totalRows").toInt(),
                    "importedRows" to row.long("importedCount", row.long("importedRows")).toInt(),
                    "skippedRows" to row.long("excludedCount", row.long("skippedRows")).toInt(),
                    "pendingRows" to row.long("pendingRows").toInt(),
                    "failedRows" to row.long("errorCount", row.long("failedRows")).toInt(),
                    "duplicateRows" to row.long("duplicateCount", row.long("duplicateRows")).toInt(),
                ),
            )
        }
        snapshot.importRows.forEach { row ->
            val status = row.str("status", ImportStatus.PENDING)
            val message = listOf(row.str("issue"), row.str("detail")).filter { it.isNotBlank() }.joinToString("；")
            session.insert(
                "import_row",
                cv(
                    "id" to row.str("id"),
                    "batchId" to row.str("batchId"),
                    "rowIndex" to row.long("rowIndex").toInt(),
                    "rawLine" to row.str("rawLine"),
                    "rawCells" to "",
                    "rawDirection" to row.str("direction"),
                    "rawAmountText" to moneyText(row.long("amountMinor")),
                    "rawTransactionId" to "",
                    "normalizedType" to normalizeImportType(row.str("entryType").ifBlank { row.str("kind") }),
                    "normalizedAmountMinor" to kotlin.math.abs(row.long("amountMinor")),
                    "merchant" to row.str("finalMerchant").ifBlank { row.str("counterparty") },
                    "note" to row.str("finalNote").ifBlank { row.str("product") },
                    "occurredAt" to row.long("occurredAt").takeIf { it != 0L },
                    "timeKnown" to true,
                    "categoryId" to row.str("categoryId").takeIf { it.isNotBlank() },
                    "suggestedCategoryName" to row.str("finalCategoryName").ifBlank { row.str("rawCategory") },
                    "accountName" to row.str("finalAccountName").ifBlank { row.str("paymentMethod") },
                    "primaryAccountId" to row.str("accountId").takeIf { it.isNotBlank() },
                    "counterAccountId" to row.str("counterAccountId").takeIf { it.isNotBlank() },
                    "status" to status,
                    "entryId" to row.str("entryId").takeIf { it.isNotBlank() },
                    "message" to message,
                    "selected" to (status != ImportStatus.IMPORTED && status != ImportStatus.SKIPPED),
                    "userModified" to false,
                    "undoStatus" to row.str("undoStatus"),
                    "createdAt" to row.long("createdAt"),
                ),
            )
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun table(tables: JSONObject, name: String): List<LegacyRow> {
        val node = tables.optJSONObject(name) ?: error("旧备份缺少表：$name")
        val columnsNode = node.optJSONArray("columns") ?: error("旧备份表 $name 缺少列定义")
        val rowsNode = node.optJSONArray("rows") ?: error("旧备份表 $name 缺少数据行")
        val columns = (0 until columnsNode.length()).map { columnsNode.getString(it) }
        require(columns.isNotEmpty()) { "旧备份表 $name 没有列定义" }
        require(columns.size == columns.toSet().size) { "旧备份表 $name 列定义重复" }
        return (0 until rowsNode.length()).map { index ->
            val row = rowsNode.optJSONArray(index) ?: error("旧备份表 $name 第 ${index + 1} 行不是数组")
            require(row.length() == columns.size) { "旧备份表 $name 第 ${index + 1} 行列数不一致" }
            LegacyRow(columns, row)
        }
    }

    private class LegacyRow(private val columns: List<String>, private val row: JSONArray) {
        fun has(name: String): Boolean = columns.contains(name)

        fun raw(name: String): Any? {
            val index = columns.indexOf(name)
            if (index < 0 || row.isNull(index)) return null
            return row.get(index)
        }

        fun str(name: String, default: String = ""): String =
            raw(name)?.toString() ?: default

        fun long(name: String, default: Long = 0L): Long =
            (raw(name) as? Number)?.toLong() ?: default

        fun bool(name: String, default: Boolean = false): Boolean = when (val value = raw(name)) {
            is Boolean -> value
            is Number -> value.toLong() != 0L
            is String -> value == "true" || value == "1"
            else -> default
        }
    }

    private fun cv(vararg pairs: Pair<String, Any?>): ContentValues = ContentValues().apply {
        pairs.forEach { (key, value) ->
            when (value) {
                null -> putNull(key)
                is Int -> put(key, value)
                is Long -> put(key, value)
                is Double -> put(key, value)
                is Boolean -> put(key, if (value) 1 else 0)
                else -> put(key, value.toString())
            }
        }
    }

    private fun normalizeEntryType(value: String): String =
        if (value in EntryType.all) value else EntryType.EXPENSE

    private fun normalizeImportType(value: String): String =
        if (value in EntryType.all) value else "unknown"

    private fun moneyText(minor: Long): String = String.format(Locale.US, "%.2f", minor / 100.0)

    private fun decrypt(
        root: JSONObject,
        passphrase: CharArray?,
        formatVersion: Int,
        schemaVersion: Int,
    ): JSONObject {
        val pwd = passphrase ?: error("这是加密的旧备份，请输入密码")
        require(pwd.isNotEmpty()) { "这是加密的旧备份，请输入密码" }
        val kdf = root.optJSONObject("kdf") ?: error("旧备份缺少密钥信息")
        require(kdf.optString("algorithm") == "PBKDF2WithHmacSHA256") { "不支持的旧备份密钥算法" }
        val iterations = kdf.optInt("iterations", 0)
        require(iterations in KDF_MIN..KDF_MAX) { "旧备份迭代次数不合法" }
        val salt = runCatching { Base64.getDecoder().decode(kdf.optString("salt")) }
            .getOrElse { error("旧备份盐值损坏") }
        val cipherInfo = root.optJSONObject("cipher") ?: error("旧备份缺少加密信息")
        require(cipherInfo.optString("algorithm") == "AES/GCM/NoPadding") { "不支持的旧备份加密算法" }
        val iv = runCatching { Base64.getDecoder().decode(cipherInfo.optString("iv")) }
            .getOrElse { error("旧备份 IV 损坏") }
        val payload = runCatching { Base64.getDecoder().decode(root.optString("payload")) }
            .getOrElse { error("旧备份密文损坏") }
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pwd, salt, iterations, 256))
            .let { SecretKeySpec(it.encoded, "AES") }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        if (formatVersion >= 3) {
            cipher.updateAAD("mochi-backup|$formatVersion|$schemaVersion".toByteArray(StandardCharsets.UTF_8))
        }
        val bytes = runCatching { cipher.doFinal(payload) }
            .getOrElse { error("密码错误或旧备份已损坏") }
        require(bytes.size <= MAX_BYTES) { "旧备份解密后超过 ${MAX_BYTES / 1024 / 1024} MiB，拒绝导入" }
        return runCatching { JSONObject(String(bytes, StandardCharsets.UTF_8)) }
            .getOrElse { error("旧备份解密后不是有效 JSON") }
    }
}
