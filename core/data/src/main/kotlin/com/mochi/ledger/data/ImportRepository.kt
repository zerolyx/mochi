package com.mochi.ledger.data

import androidx.room.withTransaction
import com.mochi.ledger.data.bill.BillParser
import com.mochi.ledger.data.bill.importRowSettlementIssue
import com.mochi.ledger.data.bill.isClosedImportExpense
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.suspendRunCatching
import kotlinx.coroutines.flow.Flow

/**
 * 账单导入批次提交、审计追溯、批次撤销与自动分类规则仓储。
 */
class ImportRepository(
    private val db: MochiDatabase,
    private val core: AccountingCore = AccountingCore(db),
) {
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val entryDao = db.entryDao()
    private val tagDao = db.tagDao()
    private val reimbursementDao = db.reimbursementDao()
    private val importDao = db.importDao()
    private val attachmentDao = db.attachmentDao()
    private val operationLogDao = db.operationLogDao()
    private val importRuleDao = db.importRuleDao()

    fun observeImportBatches(ledgerId: String): Flow<List<ImportBatchEntity>> = importDao.observeBatches(ledgerId)
    suspend fun importBatch(id: String): ImportBatchEntity? = importDao.batch(id)
    suspend fun importRows(batchId: String): List<ImportRowEntity> = importDao.rows(batchId)

    fun observeImportRules(): Flow<List<ImportCategoryRuleEntity>> = importRuleDao.observeAll()
    suspend fun importRulesNow(): List<ImportCategoryRuleEntity> = importRuleDao.allNow()
    suspend fun upsertImportRule(rule: ImportCategoryRuleEntity) = importRuleDao.upsert(rule)
    suspend fun deleteImportRule(id: String) = importRuleDao.deleteById(id)

    suspend fun existingExternalKeys(ledgerId: String, keys: Collection<String>): Set<String> {
        val unique = keys.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return emptySet()
        val found = LinkedHashSet<String>()
        unique.chunked(SQLITE_BIND_LIMIT).forEach { chunk ->
            found += entryDao.existingExternalKeys(ledgerId, chunk)
        }
        return found
    }

    /**
     * 提交导入：只写 entry / import_batch / import_row，永不写 account_movement。
     */
    suspend fun commitImport(
        batch: ImportBatchEntity,
        rows: List<ImportRowEntity>,
        now: Long = System.currentTimeMillis(),
        recordWithdrawalFees: Boolean = false,
    ): MochiRepository.ImportCommitResult = db.withTransaction {
        validateBatchReadyForCommit(batch, rows)
        val precomputedKeys = precomputeKeys(batch, rows)
        val knownKeys = existingExternalKeys(batch.ledgerId, rows.map { keyFor(batch, precomputedKeys, it) }).toMutableSet()
        val duplicateIds = rows.filter { it.status == ImportStatus.DUPLICATE }.mapTo(mutableSetOf()) { it.id }
        val rowEntryIds = mutableMapOf<String, String>()
        val finalById = mutableMapOf<String, ImportRowEntity>()
        rows.filter { it.status == ImportStatus.IMPORTED }.forEach { row ->
            row.entryId?.let { rowEntryIds[row.id] = it }
            finalById[row.id] = row
        }

        val ctx = CommitContext(batch, rows, now, recordWithdrawalFees, knownKeys, duplicateIds, rowEntryIds, finalById)
        val ordered = rows.filter { it.status != ImportStatus.IMPORTED }
            .sortedBy { if (it.normalizedType == EntryType.REFUND) 1 else 0 }
        ordered.forEach { row -> processImportRow(ctx, keyFor(batch, precomputedKeys, row), row) }

        rejectOrphanClosedExpenses(rows, ctx)

        val finalRows = rows.map { finalById[it.id] ?: it }.sortedBy { it.rowIndex }
        val pendingTotal = finalRows.count { it.status == ImportStatus.PENDING || it.status == ImportStatus.CANDIDATE }
        val duplicateRows = maxOf(duplicateIds.size, importDao.batch(batch.id)?.duplicateRows ?: 0)
        importDao.insertBatch(
            batch.copy(
                status = if (pendingTotal > 0 || ctx.failed > 0) ImportStatus.BATCH_PARTIAL else ImportStatus.BATCH_COMMITTED,
                importedRows = finalRows.count { it.status == ImportStatus.IMPORTED },
                skippedRows = finalRows.count { it.status == ImportStatus.SKIPPED },
                pendingRows = pendingTotal,
                failedRows = finalRows.count { it.status == ImportStatus.FAILED },
                duplicateRows = duplicateRows,
            ),
        )
        importDao.insertRows(finalRows)
        MochiRepository.ImportCommitResult(batch.id, ctx.imported, ctx.skipped, ctx.pending, ctx.failed, duplicateRows)
    }

    suspend fun undoImport(batchId: String): Int = db.withTransaction {
        val batch = importDao.batch(batchId) ?: error("导入批次不存在")
        require(batch.status != ImportStatus.BATCH_UNDONE) { "这个批次已经撤销过" }
        val entries = entryDao.byImportBatch(batchId)
        val batchEntryIds = entries.map { it.id }.toSet()
        entries.forEach { entry ->
            val outsideLinks = entryDao.linkedTo(entry.id).filter { it.id !in batchEntryIds }
            require(outsideLinks.isEmpty()) {
                "批次里有 ${outsideLinks.size} 笔退款/关联流水指向批次外记录，先解除关联再撤销"
            }
            require(reimbursementDao.byOriginal(entry.id).isEmpty()) { "批次里有支出已挂报销，先处理报销关系再撤销" }
            require(!core.hasSpecialReference(entry.id)) { "批次里有流水被借贷或储蓄引用，先到对应页面处理" }
            require(!core.hasDeletionReference(entry.id)) { "批次里有流水被固定开销或分期引用，先到对应页面处理" }
            require(attachmentDao.countForEntry(entry.id) == 0) { "批次里有流水已添加附件，先删除这些附件再撤销" }
        }
        entries.forEach { entry ->
            operationLogDao.clearEntryRef(entry.id)
            tagDao.clearEntry(entry.id)
            entryDao.delete(entry.id)
        }
        importDao.markUndoStatus(batchId, ImportStatus.UNDONE)
        importDao.updateBatch(batch.copy(status = ImportStatus.BATCH_UNDONE, importedRows = 0))
        entries.size
    }

    private suspend fun validateBatchReadyForCommit(batch: ImportBatchEntity, rows: List<ImportRowEntity>) {
        val stored = importDao.batch(batch.id)
        require(stored == null || stored.status != ImportStatus.BATCH_UNDONE) { "这批账单已经撤销，不能再提交" }
        val storedRows = if (stored == null) emptyList() else importDao.rows(batch.id)
        require(
            stored == null || stored.importedRows == 0 || storedRows.any { it.status != ImportStatus.IMPORTED },
        ) { "这批账单已经全部写入，请勿重复提交" }
        require(rows.any { it.status != ImportStatus.IMPORTED }) { "这批账单已经全部写入，请勿重复提交" }
    }

    private fun precomputeKeys(batch: ImportBatchEntity, rows: List<ImportRowEntity>): Map<String, String> {
        val fpCounts = mutableMapOf<String, Int>()
        val result = HashMap<String, String>(rows.size)
        rows.sortedBy { it.rowIndex }.forEach { row ->
            val rowOccurredAt = row.occurredAt
            result[row.id] = when {
                row.rawTransactionId.isNotBlank() -> "${batch.sourcePlatform}:${row.rawTransactionId}"
                rowOccurredAt != null && row.normalizedAmountMinor > 0L -> {
                    val base = BillParser.fallbackBaseFingerprint(
                        batch.sourcePlatform, rowOccurredAt, row.normalizedType, row.normalizedAmountMinor, row.merchant,
                    )
                    val occ = (fpCounts[base] ?: 0) + 1
                    fpCounts[base] = occ
                    BillParser.fallbackExternalKey(
                        batch.sourcePlatform, rowOccurredAt, row.normalizedType, row.normalizedAmountMinor, row.merchant, occ,
                    )
                }
                else -> "${batch.sourcePlatform}:${batch.fileHash}:${row.rowIndex}"
            }
        }
        return result
    }

    private fun keyFor(batch: ImportBatchEntity, precomputed: Map<String, String>, row: ImportRowEntity): String =
        precomputed[row.id] ?: "${batch.sourcePlatform}:${batch.fileHash}:${row.rowIndex}"

    private suspend fun processImportRow(ctx: CommitContext, externalKey: String, row: ImportRowEntity) {
        val knownDuplicate = externalKey in ctx.knownKeys
        if (knownDuplicate) {
            ctx.duplicateIds += row.id
            if (row.normalizedType == EntryType.EXPENSE) {
                entryDao.byExternalKey(ctx.batch.ledgerId, externalKey).singleOrNull()
                    ?.let { ctx.rowEntryIds[row.id] = it.id }
            }
        }
        val settlementIssue = importRowSettlementIssue(row, ctx.allRows, ctx.now)
        val linkedOriginal = row.linkedEntryId?.let { ctx.rowEntryIds[it] ?: it }
        val originalEntry = linkedOriginal?.let { entryDao.byId(it) }
        val pendingOrSkipped = nonReadyRowOutcome(ctx, row, knownDuplicate, settlementIssue, linkedOriginal, originalEntry)
        if (pendingOrSkipped != null) {
            ctx.finalById[row.id] = pendingOrSkipped
            return
        }
        ctx.finalById[row.id] = insertReadyRow(ctx, row, externalKey, linkedOriginal)
    }

    private suspend fun nonReadyRowOutcome(
        ctx: CommitContext,
        row: ImportRowEntity,
        knownDuplicate: Boolean,
        settlementIssue: String?,
        linkedOriginal: String?,
        originalEntry: EntryEntity?,
    ): ImportRowEntity? {
        val validShape = row.normalizedType in EntryType.all && row.normalizedAmountMinor > 0 && row.occurredAt != null
        return when {
            knownDuplicate -> {
                ctx.skipped++
                row.copy(status = ImportStatus.SKIPPED, selected = false, message = "账本已有同一笔平台流水")
            }
            settlementIssue != null -> {
                ctx.pending++
                row.copy(status = ImportStatus.PENDING, selected = false, message = settlementIssue)
            }
            !row.selected -> {
                ctx.skipped++
                row.copy(status = ImportStatus.SKIPPED, message = "本次未选中")
            }
            !validShape -> {
                ctx.pending++
                row.copy(status = ImportStatus.PENDING, message = row.message.ifBlank { "待确认金额、时间或方向" })
            }
            !isRefundLinkValid(ctx.batch.ledgerId, row, linkedOriginal, originalEntry) -> {
                ctx.pending++
                row.copy(status = ImportStatus.PENDING, message = "关联的原消费不存在或类型不符，请重新选择")
            }
            !isRefundAmountValid(row, originalEntry) -> {
                ctx.pending++
                row.copy(status = ImportStatus.PENDING, message = "退款超过原消费剩余可退金额，请核对")
            }
            else -> null
        }
    }

    private fun isRefundLinkValid(
        ledgerId: String,
        row: ImportRowEntity,
        linkedOriginal: String?,
        originalEntry: EntryEntity?,
    ): Boolean {
        if (row.normalizedType != EntryType.REFUND || linkedOriginal == null) return true
        val rowOccurredAt = row.occurredAt ?: return false
        return originalEntry != null &&
            originalEntry.ledgerId == ledgerId &&
            originalEntry.type == EntryType.EXPENSE &&
            originalEntry.occurredAt <= rowOccurredAt
    }

    private suspend fun isRefundAmountValid(row: ImportRowEntity, originalEntry: EntryEntity?): Boolean {
        if (row.normalizedType != EntryType.REFUND || originalEntry == null) return true
        val alreadyRefunded = entryDao.linkedTo(originalEntry.id)
            .filter { it.type == EntryType.REFUND }
            .sumOf { it.amountMinor }
        return alreadyRefunded + row.normalizedAmountMinor <= originalEntry.amountMinor
    }

    private suspend fun insertReadyRow(
        ctx: CommitContext,
        row: ImportRowEntity,
        externalKey: String,
        linkedOriginal: String?,
    ): ImportRowEntity {
        val categoryId = resolveImportCategoryId(row)
        val paired = row.normalizedType in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)
        val accountsReady = if (paired) {
            row.primaryAccountId != null && row.counterAccountId != null && row.primaryAccountId != row.counterAccountId
        } else {
            row.primaryAccountId != null
        }
        val primaryRef = row.primaryAccountId?.takeIf { accountDao.byId(it) != null }?.takeIf { !paired || accountsReady }
        val counterRef = row.counterAccountId?.takeIf { accountDao.byId(it) != null }?.takeIf { paired && accountsReady }
        val occurredAt = row.occurredAt!!
        val entryId = suspendRunCatching {
            core.insertEntryLocked(
                NewEntry(
                    ledgerId = ctx.batch.ledgerId,
                    type = row.normalizedType,
                    amountMinor = row.normalizedAmountMinor,
                    categoryId = categoryId,
                    primaryAccountId = primaryRef,
                    counterAccountId = counterRef,
                    occurredAt = occurredAt,
                    timeKnown = row.timeKnown,
                    merchant = row.merchant,
                    note = row.note,
                    source = EntrySource.IMPORT,
                    importBatchId = ctx.batch.id,
                    linkedEntryId = if (row.normalizedType == EntryType.REFUND) linkedOriginal else null,
                    platformStatus = row.platformStatus,
                    externalKey = externalKey,
                    affectsAssets = false,
                ),
                ctx.now,
            )
        }.getOrNull() ?: run {
            ctx.failed++
            return row.copy(status = ImportStatus.FAILED, message = "写入失败，未进入账本")
        }

        ctx.imported++
        ctx.knownKeys += externalKey
        ctx.rowEntryIds[row.id] = entryId
        maybeInsertWithdrawalFee(ctx, row, externalKey, primaryRef, occurredAt, entryId)
        return row.copy(
            status = ImportStatus.IMPORTED,
            entryId = entryId,
            linkedEntryId = if (row.normalizedType == EntryType.REFUND) linkedOriginal else row.linkedEntryId,
            message = "",
        )
    }

    private suspend fun resolveImportCategoryId(row: ImportRowEntity): String? {
        val category = row.categoryId?.let { categoryDao.byId(it) } ?: return null
        val allowed = !category.archived && when (row.normalizedType) {
            EntryType.INCOME -> category.entryType == "income"
            EntryType.EXPENSE, EntryType.REFUND, EntryType.REIMBURSEMENT -> category.entryType == "expense"
            else -> false
        }
        return category.takeIf { allowed }?.id
    }

    private suspend fun maybeInsertWithdrawalFee(
        ctx: CommitContext,
        row: ImportRowEntity,
        externalKey: String,
        primaryRef: String?,
        occurredAt: Long,
        entryId: String,
    ) {
        if (!ctx.recordWithdrawalFees || row.normalizedType != EntryType.TRANSFER) return
        val feeMinor = BillParser.extractFeeMinor(row.note)
        val feeKey = "$externalKey:fee"
        if (feeMinor <= 0L || feeKey in ctx.knownKeys) return
        val feeCatId = categoryDao.byId("cat-finance-cost-fee")?.takeIf { !it.archived }?.id ?: "cat-other-expense-other"
        val feeCreated = suspendRunCatching {
            core.insertEntryLocked(
                NewEntry(
                    ledgerId = ctx.batch.ledgerId,
                    type = EntryType.EXPENSE,
                    amountMinor = feeMinor,
                    categoryId = feeCatId,
                    primaryAccountId = primaryRef,
                    occurredAt = occurredAt,
                    timeKnown = row.timeKnown,
                    merchant = row.merchant.ifBlank { "提现手续费" },
                    note = "提现服务费",
                    source = EntrySource.TRANSFER_FEE,
                    importBatchId = ctx.batch.id,
                    linkedEntryId = entryId,
                    externalKey = feeKey,
                    affectsAssets = false,
                ),
                ctx.now,
            )
        }.getOrNull()
        if (feeCreated != null) ctx.knownKeys += feeKey
    }

    private suspend fun rejectOrphanClosedExpenses(rows: List<ImportRowEntity>, ctx: CommitContext) {
        val writtenRefundOriginals = ctx.finalById.values.asSequence()
            .filter { it.status == ImportStatus.IMPORTED && it.normalizedType == EntryType.REFUND }
            .mapNotNull { it.linkedEntryId }
            .toHashSet()
        rows.asSequence()
            .filter { it.status != ImportStatus.IMPORTED && isClosedImportExpense(it) }
            .forEach { draft ->
                val written = ctx.finalById[draft.id] ?: return@forEach
                val entryId = written.entryId ?: return@forEach
                if (written.status == ImportStatus.IMPORTED && entryId !in writtenRefundOriginals) {
                    entryDao.delete(entryId)
                    ctx.imported--
                    ctx.failed++
                    ctx.finalById[draft.id] = written.copy(
                        status = ImportStatus.FAILED,
                        entryId = null,
                        message = "关联退款未能入账，关闭的原支出未写入",
                    )
                }
            }
    }

    private class CommitContext(
        val batch: ImportBatchEntity,
        val allRows: List<ImportRowEntity>,
        val now: Long,
        val recordWithdrawalFees: Boolean,
        val knownKeys: MutableSet<String>,
        val duplicateIds: MutableSet<String>,
        val rowEntryIds: MutableMap<String, String>,
        val finalById: MutableMap<String, ImportRowEntity>,
    ) {
        var imported = 0
        var skipped = 0
        var pending = 0
        var failed = 0
    }

    private companion object {
        const val SQLITE_BIND_LIMIT = 500
    }
}
