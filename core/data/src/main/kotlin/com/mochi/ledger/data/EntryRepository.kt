package com.mochi.ledger.data

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.room.withTransaction
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.suspendRunCatching
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.YearMonth
import java.time.ZoneId

/**
 * 流水查询、编辑、回收站、附件、搜索与批量治理仓储。
 */
class EntryRepository(
    private val db: MochiDatabase,
    private val core: AccountingCore = AccountingCore(db),
) {
    private val ledgerDao = db.ledgerDao()
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val entryDao = db.entryDao()
    private val tagDao = db.tagDao()
    private val reimbursementDao = db.reimbursementDao()
    private val entryExtraDao = db.entryExtraDao()
    private val attachmentDao = db.attachmentDao()
    private val trashDao = db.trashDao()
    private val operationLogDao = db.operationLogDao()

    suspend fun recentEntries(ledgerIds: List<String>, limit: Int = 5): List<EntryEntity> =
        if (ledgerIds.isEmpty()) emptyList() else entryDao.recent(ledgerIds, limit)

    suspend fun refundableExpenses(ledgerId: String, limit: Int = 30): List<EntryEntity> =
        entryExtraDao.recentExpenses(ledgerId, limit)

    fun observeEntries(ledgerIds: List<String>, start: Long, endExclusive: Long): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeBetween(ledgerIds, start, endExclusive)

    fun observeEntriesPage(
        ledgerIds: List<String>,
        start: Long,
        endExclusive: Long,
        limit: Int,
        offset: Int = 0,
    ): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList())
        else entryDao.observePage(ledgerIds, start, endExclusive, limit, offset)

    fun observeEntriesPaged(
        ledgerIds: List<String>,
        start: Long,
        endExclusive: Long,
        pageSize: Int = 40,
    ): Flow<PagingData<EntryEntity>> {
        if (ledgerIds.isEmpty()) return flowOf(PagingData.empty())
        return Pager(PagingConfig(pageSize = pageSize, enablePlaceholders = false)) {
            entryDao.pagingSourceBetween(ledgerIds, start, endExclusive)
        }.flow
    }

    fun observeAllEntries(ledgerIds: List<String>): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeAll(ledgerIds)

    fun observeRecentEntries(ledgerIds: List<String>, limit: Int = 5): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeRecent(ledgerIds, limit)

    fun observeEntriesForImportBatch(ledgerIds: List<String>, batchId: String): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeByImportBatch(ledgerIds.first(), batchId)

    @Suppress("LongParameterList")
    fun observeEntrySearch(
        ledgerIds: List<String>,
        start: Long,
        endExclusive: Long,
        type: String,
        categoryId: String?,
        accountId: String?,
        source: String?,
        minMinor: Long?,
        maxMinor: Long?,
        tagId: String? = null,
        query: String,
        importBatchId: String? = null,
    ): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) {
            flowOf(emptyList())
        } else {
            entryDao.observeSearchTagged(
                ledgerIds, start, endExclusive, type, categoryId,
                accountId, source, minMinor, maxMinor, tagId, query, importBatchId,
            )
        }

    suspend fun searchFtsIds(ftsQuery: String): List<String> =
        if (ftsQuery.isBlank()) emptyList() else entryDao.searchFtsIds(ftsQuery)

    suspend fun entriesBetween(ledgerIds: List<String>, start: Long, endExclusive: Long): List<EntryEntity> =
        if (ledgerIds.isEmpty()) emptyList() else entryDao.between(ledgerIds, start, endExclusive)

    @Suppress("LongParameterList")
    suspend fun searchEntriesNow(
        ledgerId: String,
        start: Long,
        endExclusive: Long,
        type: String,
        categoryId: String?,
        accountId: String?,
        source: String?,
        minMinor: Long?,
        maxMinor: Long?,
        tagId: String?,
        query: String,
        limit: Int = 10_000,
    ): List<EntryEntity> = entryExtraDao.search(
        ledgerId, start, endExclusive, type, categoryId, accountId, source,
        minMinor, maxMinor, tagId, query.trim(), limit, 0,
    )

    suspend fun entriesForMonth(
        ledgerId: String,
        month: YearMonth,
        zone: ZoneId = ZoneId.systemDefault(),
        startDay: Int = 1,
    ): List<EntryEntity> {
        val (start, endInclusive) = BillingCycle.monthRange(month, startDay)
        return entryDao.month(
            ledgerId,
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    suspend fun entry(id: String): EntryEntity? = entryDao.byId(id)

    suspend fun entriesByIds(ids: List<String>): List<EntryEntity> =
        if (ids.isEmpty()) emptyList() else entryDao.byIds(ids)

    suspend fun linkedEntries(entryId: String): List<EntryEntity> = entryDao.linkedTo(entryId)

    suspend fun addEntry(draft: NewEntry, now: Long = System.currentTimeMillis()): String =
        db.withTransaction { core.insertEntryLocked(draft, now) }

    suspend fun addTransfer(
        ledgerId: String,
        fromAccountId: String,
        toAccountId: String,
        amountMinor: Long,
        occurredAt: Long,
        note: String = "",
        feeMinor: Long = 0,
        counterAmountMinor: Long? = null,
        counterOriginalAmountMinor: Long? = null,
        counterRateMicros: Long = 1_000_000,
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val id = core.insertEntryLocked(
            NewEntry(
                ledgerId = ledgerId,
                type = EntryType.TRANSFER,
                amountMinor = amountMinor,
                primaryAccountId = fromAccountId,
                counterAccountId = toAccountId,
                occurredAt = occurredAt,
                note = note,
                source = EntrySource.MANUAL,
                counterAmountMinor = counterAmountMinor,
                counterOriginalAmountMinor = counterOriginalAmountMinor,
                counterRateMicros = counterRateMicros,
            ),
            now,
        )
        if (counterAmountMinor != null && counterAmountMinor != amountMinor) {
            insertFxDifferenceEntry(ledgerId, id, counterAmountMinor - amountMinor, occurredAt, now)
        }
        if (feeMinor > 0) {
            core.insertEntryLocked(
                NewEntry(
                    ledgerId = ledgerId,
                    type = EntryType.EXPENSE,
                    amountMinor = feeMinor,
                    categoryId = "cat-other-expense-other",
                    primaryAccountId = fromAccountId,
                    occurredAt = occurredAt,
                    merchant = "转账手续费",
                    note = "转账手续费单独记一笔支出",
                    source = EntrySource.TRANSFER_FEE,
                ),
                now,
            )
        }
        id
    }

    suspend fun updateEntry(
        entryId: String,
        draft: NewEntry,
        now: Long = System.currentTimeMillis(),
    ) {
        db.withTransaction {
            val old = entryDao.byId(entryId) ?: error("这笔流水已经不在了")
            require(!core.hasSpecialReference(entryId)) { "这笔流水属于借贷/储蓄/报销关系，请到对应页面处理" }
            val merged = draft.copy(
                ledgerId = old.ledgerId,
                source = old.source,
                importBatchId = old.importBatchId,
                externalKey = old.externalKey,
                linkedEntryId = draft.linkedEntryId ?: old.linkedEntryId,
            )
            val primary = merged.primaryAccountId?.let { accountDao.byId(it)?.account ?: error("请选择有效账户") }
            val counter = merged.counterAccountId?.let { accountDao.byId(it)?.account ?: error("请选择有效账户") }
            com.mochi.ledger.domain.AccountingRules.validate(merged, primary, counter)
            validateAccountEdits(old, primary, counter)
            core.validateCategory(merged)
            val affects = resolveUpdateAffectsAssets(old, merged)
            core.validateRefundGuard(merged, entryId, affects)
            core.validateEntryExtensions(merged, primary, counter)
            validateExpenseRelationsOnUpdate(old, merged, entryId)

            accountDao.deleteMovementsOfEntry(entryId)
            tagDao.clearEntry(entryId)
            val updated = copyUpdatedEntry(old, merged, affects, now)
            entryDao.update(updated)
            core.syncEntrySplitsAndPayments(updated)
            core.writeMovements(updated, primary, counter, affects, now)
            core.writeTags(updated, merged.tagIds)
        }
    }

    suspend fun deleteEntry(entryId: String): String? = db.withTransaction {
        val entry = entryDao.byId(entryId) ?: return@withTransaction null
        val claims = reimbursementDao.byOriginal(entryId)
        require(claims.none { it.status != ClaimStatus.CANCELLED }) { "这笔支出已挂报销，先处理报销关系" }
        require(!core.hasSpecialReference(entryId)) { "这笔流水属于借贷/储蓄/报销关系，请到对应页面处理" }
        require(entry.source != EntrySource.IMPORT && entry.importBatchId == null) {
            "导入流水不能单独删除；请到「导入记录」撤销整批"
        }
        require(!core.hasDeletionReference(entryId)) {
            "这笔流水已用于固定开销或分期还款，请先到对应页面处理"
        }
        val linkedChildren = entryDao.linkedTo(entryId)
            .filter { it.type == EntryType.REFUND || it.source == EntrySource.TRANSFER_FEE }
        linkedChildren.forEach { child ->
            require(!core.hasSpecialReference(child.id)) { "关联流水被其他关系引用，先处理关联" }
        }
        claims.filter { it.status == ClaimStatus.CANCELLED }.forEach { reimbursementDao.delete(it.id) }
        val groupKey = AccountingCore.newId("tg")
        (listOf(entry) + linkedChildren).forEach { target -> core.trashOneLocked(target, groupKey) }
        val childNote = if (linkedChildren.isEmpty()) "" else " + ${linkedChildren.size} 笔关联流水"
        core.logOperation(
            "delete",
            "移入回收站：${EntryType.label(entry.type)} ${Money.formatMinor(entry.amountMinor)}$childNote",
            null,
        )
        groupKey
    }

    suspend fun trashEntries(): List<TrashEntryEntity> = trashDao.all()

    suspend fun restoreTrash(trashId: String): String = db.withTransaction {
        val trash = trashDao.byId(trashId) ?: error("回收站记录不存在")
        val group = if (trash.groupKey.isBlank()) listOf(trash) else trashDao.byGroup(trash.groupKey)
        val ordered = group.map { item -> item to TrashCodec.decodeEntry(item.entryJson) }
            .sortedBy { (_, entry) -> if (entry.linkedEntryId == null) 0 else 1 }
        var restoredId = ""
        ordered.forEach { (item, entry) ->
            validateRestoreTargets(entry)
            val movements = TrashCodec.decodeMovements(item.movementsJson)
            movements.forEach { movement ->
                require(accountDao.byId(movement.accountId) != null) { "这笔流水的资金账户已不存在，无法恢复" }
                core.coverOpeningDate(movement.accountId, movement.occurredAt)
            }
            entryDao.insert(entry)
            core.syncEntrySplitsAndPayments(entry)
            movements.forEach { movement -> accountDao.insertMovement(movement) }
            TrashCodec.decodeTags(item.tagsJson).forEach { tagId ->
                if (tagDao.byId(tagId) != null) tagDao.link(EntryTagCrossRef(entry.id, tagId))
            }
            restoredId = entry.id
            trashDao.delete(item.id)
        }
        core.logOperation("restore", "从回收站恢复 ${group.size} 笔", restoredId.ifBlank { null })
        restoredId
    }

    suspend fun restoreTrashGroup(groupKey: String): String {
        val first = trashDao.byGroup(groupKey).firstOrNull() ?: error("回收站记录不存在")
        return restoreTrash(first.id)
    }

    suspend fun purgeTrash(trashId: String) = db.withTransaction {
        val trash = trashDao.byId(trashId) ?: return@withTransaction
        val group = if (trash.groupKey.isBlank()) listOf(trash) else trashDao.byGroup(trash.groupKey)
        group.forEach { item ->
            val entry = TrashCodec.decodeEntry(item.entryJson)
            operationLogDao.clearEntryRef(entry.id)
            attachmentDao.deleteForEntry(entry.id)
            trashDao.delete(item.id)
        }
        core.logOperation("purge", "彻底删除 ${group.size} 笔", null)
    }

    suspend fun addAttachment(
        entryId: String,
        fileName: String,
        mime: String,
        bytes: ByteArray,
    ): EntryAttachmentEntity = db.withTransaction {
        require(entryDao.byId(entryId) != null) { "流水不存在" }
        require(bytes.isNotEmpty()) { "附件为空" }
        require(bytes.size <= MAX_ATTACHMENT_BYTES) { "附件超过 8 MiB，请压缩后再试" }
        val now = System.currentTimeMillis()
        val attachment = EntryAttachmentEntity(AccountingCore.newId("att"), entryId, fileName, mime, bytes, now)
        attachmentDao.insert(attachment)
        val entry = entryDao.byId(entryId)!!
        val ids = (EntryMeta.attachmentIds(entry.attachmentsJson) + attachment.id).distinct()
        entryDao.update(entry.copy(attachmentsJson = EntryMeta.encodeAttachmentIds(ids), updatedAt = now))
        core.logOperation("attachment", "添加凭证 $fileName", entryId)
        attachment
    }

    suspend fun attachments(entryId: String): List<EntryAttachmentEntity> = attachmentDao.list(entryId)

    suspend fun deleteAttachment(entryId: String, attachmentId: String) = db.withTransaction {
        attachmentDao.delete(attachmentId)
        val entry = entryDao.byId(entryId) ?: return@withTransaction
        val ids = EntryMeta.attachmentIds(entry.attachmentsJson).filterNot { it == attachmentId }
        entryDao.update(
            entry.copy(
                attachmentsJson = EntryMeta.encodeAttachmentIds(ids),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        core.logOperation("attachment", "移除凭证", entryId)
    }

    suspend fun merchantSuggestions(ledgerId: String): List<String> = entryExtraDao.recentMerchants(ledgerId)
    suspend fun noteSuggestions(ledgerId: String): List<String> = entryExtraDao.recentNotes(ledgerId)

    suspend fun lastEntryForMerchant(ledgerId: String, merchant: String): EntryEntity? =
        entryExtraDao.lastMerchantEntry(ledgerId, merchant)

    suspend fun refundCandidates(ledgerId: String, amountMinor: Long, occurredAt: Long): List<EntryEntity> {
        val day = 24L * 60 * 60 * 1000
        return entryExtraDao.forRange(ledgerId, occurredAt - 120 * day, occurredAt + 1)
            .filter { it.type == EntryType.EXPENSE && it.amountMinor >= amountMinor }
            .sortedByDescending { it.occurredAt }
            .filter { expense ->
                val refunded = entryDao.linkedTo(expense.id).filter { it.type == EntryType.REFUND }.sumOf { it.amountMinor }
                expense.amountMinor - refunded >= amountMinor
            }
            .take(20)
    }

    suspend fun countCategoryUsage(categoryId: String): Int = entryExtraDao.countByCategory(categoryId)
    suspend fun ledgerEntryCount(ledgerId: String): Int = entryDao.countForLedger(ledgerId)

    suspend fun batchSetCategory(ids: Collection<String>, categoryId: String): MochiRepository.BatchOutcome =
        db.withTransaction {
            val category = categoryDao.byId(categoryId) ?: error("分类不存在")
            var changed = 0
            var skipped = 0
            var splitSkipped = 0
            ids.forEach { id ->
                val entry = entryDao.byId(id) ?: return@forEach
                when {
                    entry.type !in EntryType.normal || entry.type != category.entryType -> skipped++
                    EntryMeta.splits(entry.splitsJson).isNotEmpty() -> splitSkipped++
                    else -> {
                        entryDao.update(entry.copy(categoryId = categoryId, updatedAt = System.currentTimeMillis()))
                        changed++
                    }
                }
            }
            val extra = if (splitSkipped > 0) "，$splitSkipped 笔拆分流水请逐笔修改" else ""
            MochiRepository.BatchOutcome(
                changed,
                skipped + splitSkipped,
                "已改 $changed 笔，跳过 $skipped 笔特殊或方向不符的流水$extra",
            )
        }

    suspend fun batchCorrect(
        ids: Collection<String>,
        accountId: String? = null,
        occurredAt: Long? = null,
        merchant: String? = null,
        note: String? = null,
        now: Long = System.currentTimeMillis(),
    ): MochiRepository.BatchCorrectionOutcome = db.withTransaction {
        var changed = 0
        var skipped = 0
        var failed = 0
        val reasons = mutableListOf<String>()
        for (id in ids) {
            val entry = entryDao.byId(id)
            val skipReason = batchSkipReason(id, entry, accountId, occurredAt)
            if (skipReason != null) {
                skipped++
                if (skipReason.isNotEmpty()) reasons += skipReason
                continue
            }
            val updated = entry!!.copy(
                primaryAccountId = accountId ?: entry.primaryAccountId,
                occurredAt = occurredAt ?: entry.occurredAt,
                merchant = merchant?.trim() ?: entry.merchant,
                note = note?.trim() ?: entry.note,
                updatedAt = now,
            )
            val outcome = suspendRunCatching { entryDao.update(updated) }
            if (outcome.isSuccess) {
                changed++
            } else {
                failed++
                reasons += outcome.exceptionOrNull()?.message ?: "写入失败"
            }
        }
        core.logOperation("batch", "批量修正 $changed 笔，跳过 $skipped 笔，失败 $failed 笔", null)
        MochiRepository.BatchCorrectionOutcome(changed, skipped, failed, reasons.distinct())
    }

    suspend fun batchDelete(ids: Collection<String>): MochiRepository.BatchOutcome = db.withTransaction {
        var changed = 0
        var skipped = 0
        val groupKeys = mutableListOf<String>()
        ids.forEach { id ->
            val entry = entryDao.byId(id) ?: return@forEach
            if (isBatchDeleteBlocked(id, entry)) {
                skipped++
            } else {
                val groupKey = AccountingCore.newId("tg")
                core.trashOneLocked(entry, groupKey)
                groupKeys += groupKey
                changed++
            }
        }
        if (changed > 0) core.logOperation("delete", "批量移入回收站 $changed 笔，保留 $skipped 笔", null)
        MochiRepository.BatchOutcome(
            changed,
            skipped,
            "已移入回收站 $changed 笔；有退款/报销/导入/固定开销或分期关联的 $skipped 笔保留",
            groupKeys,
        )
    }

    private suspend fun insertFxDifferenceEntry(
        ledgerId: String,
        transferId: String,
        diff: Long,
        occurredAt: Long,
        now: Long,
    ) {
        val isLoss = diff < 0L
        val fxDraft = NewEntry(
            ledgerId = ledgerId,
            type = if (isLoss) EntryType.EXPENSE else EntryType.INCOME,
            amountMinor = if (isLoss) -diff else diff,
            categoryId = if (isLoss) {
                core.resolveActiveCategory("cat-finance-cost-fee", "cat-other-expense-other")
            } else {
                core.resolveActiveCategory("cat-other-income-other", "cat-other-income-other")
            },
            primaryAccountId = null,
            occurredAt = occurredAt,
            merchant = "汇兑差额",
            note = if (isLoss) "跨币种转账汇兑损益" else "跨币种转账汇兑收益",
            source = EntrySource.TRANSFER_FEE,
            linkedEntryId = transferId,
            affectsAssets = false,
        )
        core.insertEntryLocked(fxDraft, now)
    }

    private fun validateAccountEdits(old: EntryEntity, primary: AccountEntity?, counter: AccountEntity?) {
        if (primary != null && primary.id != old.primaryAccountId) {
            require(!primary.archived) { "账户「${primary.name}」已归档，请换一个账户" }
        }
        if (counter != null && counter.id != old.counterAccountId) {
            require(!counter.archived) { "账户「${counter.name}」已归档，请换一个账户" }
        }
    }

    private fun resolveUpdateAffectsAssets(old: EntryEntity, merged: NewEntry): Boolean = when {
        old.source == EntrySource.IMPORT || old.importBatchId != null -> false
        merged.type == EntryType.TRANSFER -> true
        merged.primaryAccountId == null -> false
        merged.affectsAssets != null -> merged.affectsAssets!!
        else -> true
    }

    private suspend fun validateExpenseRelationsOnUpdate(old: EntryEntity, merged: NewEntry, entryId: String) {
        if (old.type == EntryType.EXPENSE) {
            val refunds = entryDao.linkedTo(entryId).filter { it.type == EntryType.REFUND }
            val refunded = refunds.sumOf { it.amountMinor }
            if (refunds.isNotEmpty()) require(merged.type == EntryType.EXPENSE) { "这笔支出已有退款，不能改成其他类型" }
            require(refunded <= merged.amountMinor) { "已退款 ${Money.formatMinor(refunded)}，金额不能改得比退款还小" }
        }
        if (old.type == EntryType.REFUND) {
            require(merged.type == EntryType.REFUND) { "退款记录不能改成其他类型，请删除后重新登记" }
        }
        val claims = reimbursementDao.byOriginal(entryId).filter { it.status != ClaimStatus.CANCELLED }
        if (claims.isNotEmpty()) {
            require(merged.type == EntryType.EXPENSE) { "这笔支出已挂报销，不能改成其他类型" }
            val claimed = claims.sumOf { it.amountMinor }
            require(claimed <= merged.amountMinor) { "已报销 ${Money.formatMinor(claimed)}，金额不能改得比报销还小" }
        }
    }

    private fun copyUpdatedEntry(old: EntryEntity, merged: NewEntry, affects: Boolean, now: Long): EntryEntity =
        old.copy(
            type = merged.type,
            amountMinor = merged.amountMinor,
            categoryId = merged.categoryId,
            primaryAccountId = merged.primaryAccountId,
            counterAccountId = merged.counterAccountId,
            occurredAt = merged.occurredAt,
            merchant = merged.merchant,
            note = merged.note,
            linkedEntryId = merged.linkedEntryId,
            affectsAssets = affects,
            updatedAt = now,
            currency = merged.currency,
            originalAmountMinor = merged.originalAmountMinor,
            rateMicros = merged.rateMicros,
            platformStatus = merged.platformStatus,
            splitsJson = merged.splitsJson,
            paymentsJson = merged.paymentsJson,
            counterAmountMinor = merged.counterAmountMinor,
            counterOriginalAmountMinor = merged.counterOriginalAmountMinor,
            counterRateMicros = merged.counterRateMicros,
        )

    private suspend fun validateRestoreTargets(entry: EntryEntity) {
        require(entryDao.byId(entry.id) == null) { "这笔流水已经存在，无法重复恢复" }
        require(ledgerDao.byId(entry.ledgerId) != null) { "这笔流水所属账本已不存在，无法恢复" }
        entry.categoryId?.let { id -> require(categoryDao.byId(id) != null) { "这笔流水的分类已不存在，无法恢复" } }
        listOfNotNull(entry.primaryAccountId, entry.counterAccountId).forEach { id ->
            require(accountDao.byId(id) != null) { "这笔流水的账户已不存在，无法恢复" }
        }
    }

    private suspend fun batchSkipReason(
        id: String,
        entry: EntryEntity?,
        accountId: String?,
        occurredAt: Long?,
    ): String? {
        if (entry == null) return ""
        val hasRelations = entryDao.linkedTo(id).isNotEmpty() ||
            reimbursementDao.byOriginal(id).isNotEmpty() ||
            core.hasSpecialReference(id)
        return when {
            entry.type !in EntryType.normal -> "特殊类型跳过"
            hasRelations -> "存在退款/报销/借贷关系，跳过"
            entry.affectsAssets && (accountId != null || occurredAt != null) -> "有资金流水，账户/日期请逐笔编辑"
            else -> null
        }
    }

    private suspend fun isBatchDeleteBlocked(id: String, entry: EntryEntity): Boolean =
        entry.source == EntrySource.IMPORT ||
            entry.importBatchId != null ||
            entryDao.linkedTo(id).isNotEmpty() ||
            reimbursementDao.byOriginal(id).isNotEmpty() ||
            core.hasSpecialReference(id) ||
            core.hasDeletionReference(id)

    companion object {
        const val MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024
    }
}
