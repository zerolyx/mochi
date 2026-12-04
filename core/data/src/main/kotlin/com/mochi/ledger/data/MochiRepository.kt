package com.mochi.ledger.data

import androidx.paging.PagingData
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * 分域仓储兼容外观：委托给 [LedgerRepository]、[AccountRepository]、[EntryRepository]、
 * [PlanningRepository]、[ImportRepository] 与 [HealthRepository]，待 Phase 3–4 特性拆分后逐步直连分域仓储。
 */
@Suppress("TooManyFunctions", "LargeClass")
class MochiRepository(private val db: MochiDatabase) {
    val core: AccountingCore = AccountingCore(db)
    val ledgers: LedgerRepository = LedgerRepository(db, core)
    val accounts: AccountRepository = AccountRepository(db, core)
    val entries: EntryRepository = EntryRepository(db, core)
    val planning: PlanningRepository = PlanningRepository(db, core)
    val imports: ImportRepository = ImportRepository(db, core)
    val health: HealthRepository = HealthRepository(db)

    data class AccountReconciliation(
        val asOf: LocalDate,
        val openingMinor: Long,
        val movementMinor: Long,
        val adjustmentMinor: Long,
        val closingMinor: Long,
    )

    data class CreditCardCycle(
        val startDate: LocalDate,
        val endDate: LocalDate,
        val dueDate: LocalDate,
        val spentMinor: Long,
        val previousStatementMinor: Long,
        val balanceMinor: Long,
    )

    data class BatchOutcome(
        val changed: Int,
        val skipped: Int,
        val message: String,
        val groupKeys: List<String> = emptyList(),
    )

    data class BatchCorrectionOutcome(
        val changed: Int,
        val skipped: Int,
        val failed: Int,
        val reasons: List<String>,
    )

    data class ImportCommitResult(
        val batchId: String,
        val imported: Int,
        val skipped: Int,
        val pending: Int,
        val failed: Int,
        val duplicates: Int,
    )

    // ---------------------------------------------------------------- 初始化与账本

    suspend fun ensureSeed(now: Long = System.currentTimeMillis()) = ledgers.ensureSeed(now)
    fun observeLedgers(): Flow<List<LedgerEntity>> = ledgers.observeLedgers()
    fun observeAllLedgers(): Flow<List<LedgerEntity>> = ledgers.observeAllLedgers()
    suspend fun ledger(id: String): LedgerEntity? = ledgers.ledger(id)
    suspend fun ledgersNow(): List<LedgerEntity> = ledgers.ledgersNow()
    suspend fun createLedger(name: String, now: Long = System.currentTimeMillis()): LedgerEntity =
        ledgers.createLedger(name, now)
    suspend fun renameLedger(id: String, name: String) = ledgers.renameLedger(id, name)
    suspend fun archiveLedger(id: String) = ledgers.archiveLedger(id)
    suspend fun restoreLedger(id: String) = ledgers.restoreLedger(id)

    // ---------------------------------------------------------------- 账户与分期

    fun observeAccounts(): Flow<List<AccountWithBalance>> = accounts.observeAccounts()
    fun observeArchivedAccounts(): Flow<List<AccountWithBalance>> = accounts.observeArchivedAccounts()
    suspend fun account(id: String): AccountWithBalance? = accounts.account(id)
    suspend fun accountsNow(): List<AccountEntity> = accounts.accountsNow()
    suspend fun netWorthNow(): Long = accounts.netWorthNow()
    suspend fun netWorthAt(millis: Long): Long = accounts.netWorthAt(millis)
    suspend fun assetTotalNow(): Long = accounts.assetTotalNow()
    suspend fun liabilityTotalNow(): Long = accounts.liabilityTotalNow()

    suspend fun createAccount(
        name: String,
        type: String,
        subtype: String,
        openingBalanceMinor: Long = 0,
        openingDate: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): AccountEntity = accounts.createAccount(name, type, subtype, openingBalanceMinor, openingDate, now)

    suspend fun renameAccount(id: String, name: String) = accounts.renameAccount(id, name)
    suspend fun archiveAccount(id: String) = accounts.archiveAccount(id)
    suspend fun restoreAccount(id: String) = accounts.restoreAccount(id)

    suspend fun recalibrate(
        accountId: String,
        actualMinor: Long,
        note: String,
        now: Long = System.currentTimeMillis(),
    ): Long = accounts.recalibrate(accountId, actualMinor, note, now)

    suspend fun accountMovements(accountId: String, limit: Int = 100, offset: Int = 0): List<AccountMovementEntity> =
        accounts.accountMovements(accountId, limit, offset)

    suspend fun accountIdsWithMovements(accountIds: List<String>): Set<String> =
        accounts.accountIdsWithMovements(accountIds)

    suspend fun accountAdjustments(accountId: String): List<AccountMovementEntity> =
        accounts.accountAdjustments(accountId)

    suspend fun dailyBalances(accountId: String, days: Int = 30, today: LocalDate = LocalDate.now()) =
        accounts.dailyBalances(accountId, days, today)

    suspend fun netWorthHistory(days: Int = 30, today: LocalDate = LocalDate.now()) =
        accounts.netWorthHistory(days, today)

    suspend fun reconcileAccount(accountId: String, asOf: LocalDate): AccountReconciliation? =
        accounts.reconcileAccount(accountId, asOf)

    suspend fun updateAccountPreferences(
        accountId: String,
        hidden: Boolean,
        includeInNetWorth: Boolean,
        statementDay: Int,
        dueDay: Int,
    ) = accounts.updateAccountPreferences(accountId, hidden, includeInNetWorth, statementDay, dueDay)

    suspend fun updateCreditLimit(accountId: String, limitMinor: Long) =
        accounts.updateCreditLimit(accountId, limitMinor)

    suspend fun moveAccount(accountId: String, delta: Int) = accounts.moveAccount(accountId, delta)

    suspend fun creditCardCycle(accountId: String, today: LocalDate = LocalDate.now()): CreditCardCycle? =
        accounts.creditCardCycle(accountId, today)

    @Suppress("LongParameterList")
    suspend fun createInstallmentPlan(
        ledgerId: String,
        mode: String,
        title: String,
        totalMinor: Long,
        periods: Int,
        feeMinor: Long,
        startDate: Long,
        accountId: String? = null,
        creditAccountId: String? = null,
        categoryId: String? = null,
    ) = accounts.createInstallmentPlan(
        ledgerId, mode, title, totalMinor, periods, feeMinor, startDate, accountId, creditAccountId, categoryId,
    )

    suspend fun installmentPlans(ledgerId: String) = accounts.installmentPlans(ledgerId)
    suspend fun installmentItems(planId: String) = accounts.installmentItems(planId)
    suspend fun setInstallmentStatus(planId: String, status: String) = accounts.setInstallmentStatus(planId, status)
    suspend fun payInstallmentItem(planId: String, itemId: String, now: Long = System.currentTimeMillis()) =
        accounts.payInstallmentItem(planId, itemId, now)

    suspend fun autoPayDueInstallments(today: LocalDate = LocalDate.now()): AutoPayResult =
        accounts.autoPayDueInstallments(today)

    suspend fun accountFlowTotals(accountId: String, from: Long, to: Long): Long =
        accounts.accountFlowTotals(accountId, from, to)

    // ---------------------------------------------------------------- 分类与标签

    fun observeCategories(): Flow<List<CategoryEntity>> = ledgers.observeCategories()
    suspend fun categoriesNow(): List<CategoryEntity> = ledgers.categoriesNow()
    suspend fun category(id: String): CategoryEntity? = ledgers.category(id)

    suspend fun createCategory(
        parentId: String?,
        entryType: String,
        name: String,
        iconKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ): CategoryEntity = ledgers.createCategory(parentId, entryType, name, iconKey, now)

    suspend fun renameCategory(id: String, name: String) = ledgers.renameCategory(id, name)
    suspend fun updateCategory(id: String, name: String, iconKey: String?) = ledgers.updateCategory(id, name, iconKey)
    suspend fun archiveCategory(id: String) = ledgers.archiveCategory(id)
    suspend fun restoreCategory(id: String) = ledgers.restoreCategory(id)
    suspend fun moveCategory(id: String, direction: Int) = ledgers.moveCategory(id, direction)
    suspend fun mergeCategory(sourceId: String, targetId: String, now: Long = System.currentTimeMillis()) =
        ledgers.mergeCategory(sourceId, targetId, now)

    fun observeTags(ledgerId: String): Flow<List<TagEntity>> = ledgers.observeTags(ledgerId)
    suspend fun tagsNow(ledgerId: String): List<TagEntity> = ledgers.tagsNow(ledgerId)
    suspend fun entryTagNames(): Map<String, List<String>> = ledgers.entryTagNames()
    suspend fun entryTagNames(ledgerIds: List<String>, start: Long, end: Long): Map<String, List<String>> =
        ledgers.entryTagNames(ledgerIds, start, end)

    suspend fun createTag(ledgerId: String, name: String, now: Long = System.currentTimeMillis()): TagEntity =
        ledgers.createTag(ledgerId, name, now)

    suspend fun tagUsage(tagId: String): Int = ledgers.tagUsage(tagId)
    suspend fun deleteTag(id: String) = ledgers.deleteTag(id)
    suspend fun renameTag(tagId: String, name: String) = ledgers.renameTag(tagId, name)
    suspend fun reorderTag(tagId: String, delta: Int) = ledgers.reorderTag(tagId, delta)
    suspend fun mergeTag(sourceId: String, targetId: String): Int = ledgers.mergeTag(sourceId, targetId)
    suspend fun changeTagsForEntries(entryIds: Collection<String>, tagIds: Collection<String>, add: Boolean) =
        ledgers.changeTagsForEntries(entryIds, tagIds, add)

    suspend fun entryTagIds(entryId: String): List<String> = ledgers.entryTagIds(entryId)
    suspend fun entriesWithTag(tagId: String): Set<String> = ledgers.entriesWithTag(tagId)

    // ---------------------------------------------------------------- 流水、回收站、附件与体检

    suspend fun recentEntries(ledgerIds: List<String>, limit: Int = 5): List<EntryEntity> =
        entries.recentEntries(ledgerIds, limit)

    suspend fun refundableExpenses(ledgerId: String, limit: Int = 30): List<EntryEntity> =
        entries.refundableExpenses(ledgerId, limit)

    fun observeEntries(ledgerIds: List<String>, start: Long, endExclusive: Long): Flow<List<EntryEntity>> =
        entries.observeEntries(ledgerIds, start, endExclusive)

    fun observeEntriesPage(
        ledgerIds: List<String>,
        start: Long,
        endExclusive: Long,
        limit: Int,
        offset: Int = 0,
    ): Flow<List<EntryEntity>> = entries.observeEntriesPage(ledgerIds, start, endExclusive, limit, offset)

    fun observeEntriesPaged(
        ledgerIds: List<String>,
        start: Long,
        endExclusive: Long,
        pageSize: Int = 40,
    ): Flow<PagingData<EntryEntity>> = entries.observeEntriesPaged(ledgerIds, start, endExclusive, pageSize)

    fun observeAllEntries(ledgerIds: List<String>): Flow<List<EntryEntity>> = entries.observeAllEntries(ledgerIds)

    fun observeRecentEntries(ledgerIds: List<String>, limit: Int = 5): Flow<List<EntryEntity>> =
        entries.observeRecentEntries(ledgerIds, limit)

    fun observeEntriesForImportBatch(ledgerIds: List<String>, batchId: String): Flow<List<EntryEntity>> =
        entries.observeEntriesForImportBatch(ledgerIds, batchId)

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
    ): Flow<List<EntryEntity>> = entries.observeEntrySearch(
        ledgerIds, start, endExclusive, type, categoryId, accountId,
        source, minMinor, maxMinor, tagId, query, importBatchId,
    )

    suspend fun entriesBetween(ledgerIds: List<String>, start: Long, endExclusive: Long): List<EntryEntity> =
        entries.entriesBetween(ledgerIds, start, endExclusive)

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
    ): List<EntryEntity> = entries.searchEntriesNow(
        ledgerId, start, endExclusive, type, categoryId, accountId,
        source, minMinor, maxMinor, tagId, query, limit,
    )

    suspend fun entriesForMonth(
        ledgerId: String,
        month: YearMonth,
        zone: ZoneId = ZoneId.systemDefault(),
        startDay: Int = 1,
    ): List<EntryEntity> = entries.entriesForMonth(ledgerId, month, zone, startDay)

    suspend fun entry(id: String): EntryEntity? = entries.entry(id)
    suspend fun entriesByIds(ids: List<String>): List<EntryEntity> = entries.entriesByIds(ids)
    suspend fun linkedEntries(entryId: String): List<EntryEntity> = entries.linkedEntries(entryId)
    suspend fun addEntry(draft: NewEntry, now: Long = System.currentTimeMillis()): String = entries.addEntry(draft, now)

    @Suppress("LongParameterList")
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
    ): String = entries.addTransfer(
        ledgerId, fromAccountId, toAccountId, amountMinor, occurredAt, note, feeMinor,
        counterAmountMinor, counterOriginalAmountMinor, counterRateMicros, now,
    )

    suspend fun updateEntry(entryId: String, draft: NewEntry, now: Long = System.currentTimeMillis()) =
        entries.updateEntry(entryId, draft, now)

    suspend fun deleteEntry(entryId: String): String? = entries.deleteEntry(entryId)
    suspend fun trashEntries(): List<TrashEntryEntity> = entries.trashEntries()
    suspend fun restoreTrash(trashId: String): String = entries.restoreTrash(trashId)
    suspend fun restoreTrashGroup(groupKey: String): String = entries.restoreTrashGroup(groupKey)
    suspend fun purgeTrash(trashId: String) = entries.purgeTrash(trashId)
    suspend fun recentOperations(limit: Int = 50): List<OperationLogEntity> = health.recentOperations(limit)
    suspend fun invariantIssues(): List<Pair<String, Int>> = health.invariantIssues()

    suspend fun addAttachment(entryId: String, fileName: String, mime: String, bytes: ByteArray) =
        entries.addAttachment(entryId, fileName, mime, bytes)

    suspend fun attachments(entryId: String) = entries.attachments(entryId)
    suspend fun deleteAttachment(entryId: String, attachmentId: String) =
        entries.deleteAttachment(entryId, attachmentId)

    suspend fun merchantSuggestions(ledgerId: String): List<String> = entries.merchantSuggestions(ledgerId)
    suspend fun noteSuggestions(ledgerId: String): List<String> = entries.noteSuggestions(ledgerId)
    suspend fun lastEntryForMerchant(ledgerId: String, merchant: String): EntryEntity? =
        entries.lastEntryForMerchant(ledgerId, merchant)

    suspend fun refundCandidates(ledgerId: String, amountMinor: Long, occurredAt: Long): List<EntryEntity> =
        entries.refundCandidates(ledgerId, amountMinor, occurredAt)

    suspend fun countCategoryUsage(categoryId: String): Int = entries.countCategoryUsage(categoryId)
    suspend fun ledgerEntryCount(ledgerId: String): Int = entries.ledgerEntryCount(ledgerId)
    suspend fun batchSetCategory(ids: Collection<String>, categoryId: String): BatchOutcome =
        entries.batchSetCategory(ids, categoryId)

    suspend fun batchCorrect(
        ids: Collection<String>,
        accountId: String? = null,
        occurredAt: Long? = null,
        merchant: String? = null,
        note: String? = null,
        now: Long = System.currentTimeMillis(),
    ): BatchCorrectionOutcome = entries.batchCorrect(ids, accountId, occurredAt, merchant, note, now)

    suspend fun batchDelete(ids: Collection<String>): BatchOutcome = entries.batchDelete(ids)

    // ---------------------------------------------------------------- 预算、固定开销、储蓄、借贷与报销

    suspend fun monthlyBudget(ledgerId: String, month: YearMonth) = planning.monthlyBudget(ledgerId, month)
    suspend fun categoryBudgets(ledgerId: String, month: YearMonth) = planning.categoryBudgets(ledgerId, month)
    suspend fun copyBudgetFromPrevious(ledgerId: String, month: YearMonth, now: Long = System.currentTimeMillis()) =
        planning.copyBudgetFromPrevious(ledgerId, month, now)

    suspend fun budgetCarryover(ledgerId: String, month: YearMonth, startDay: Int = 1): Long? =
        planning.budgetCarryover(ledgerId, month, startDay)

    suspend fun excludeBudgetTagIdOrNull(ledgerId: String): String? = planning.excludeBudgetTagIdOrNull(ledgerId)
    suspend fun ensureExcludeBudgetTagId(ledgerId: String, now: Long = System.currentTimeMillis()): String =
        planning.ensureExcludeBudgetTagId(ledgerId, now)

    suspend fun budgetExcludedEntryIds(ledgerId: String): Set<String> = planning.budgetExcludedEntryIds(ledgerId)

    suspend fun setMonthlyBudget(ledgerId: String, month: YearMonth, totalMinor: Long, now: Long = System.currentTimeMillis()) =
        planning.setMonthlyBudget(ledgerId, month, totalMinor, now)

    suspend fun setCategoryBudget(
        ledgerId: String,
        month: YearMonth,
        categoryId: String,
        limitMinor: Long,
        now: Long = System.currentTimeMillis(),
    ) = planning.setCategoryBudget(ledgerId, month, categoryId, limitMinor, now)

    suspend fun removeCategoryBudget(ledgerId: String, month: YearMonth, categoryId: String) =
        planning.removeCategoryBudget(ledgerId, month, categoryId)

    fun observeRecurring(ledgerId: String) = planning.observeRecurring(ledgerId)
    suspend fun recurringRules(ledgerId: String) = planning.recurringRules(ledgerId)

    @Suppress("LongParameterList")
    suspend fun createRecurring(
        ledgerId: String,
        name: String,
        type: String,
        amountMinor: Long,
        categoryId: String?,
        accountId: String?,
        frequency: String,
        startDate: LocalDate,
        dayOfMonth: Int,
        endDate: LocalDate?,
        reminderDaysBefore: Int,
        intervalUnit: String = "month",
        intervalCount: Int = 1,
        autoPost: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ) = planning.createRecurring(
        ledgerId, name, type, amountMinor, categoryId, accountId, frequency,
        startDate, dayOfMonth, endDate, reminderDaysBefore, intervalUnit, intervalCount, autoPost, now,
    )

    suspend fun setRecurringEnabled(ruleId: String, enabled: Boolean) = planning.setRecurringEnabled(ruleId, enabled)
    suspend fun deleteRecurring(ruleId: String) = planning.deleteRecurring(ruleId)

    suspend fun upcomingRecurring(ledgerId: String, today: LocalDate = LocalDate.now(), withinDays: Int = 30) =
        planning.upcomingRecurring(ledgerId, today, withinDays)

    suspend fun confirmRecurring(
        ruleId: String,
        periodKeyValue: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = planning.confirmRecurring(ruleId, periodKeyValue, occurredAt, now)

    suspend fun skipRecurring(ruleId: String, periodKeyValue: String, now: Long = System.currentTimeMillis()) =
        planning.skipRecurring(ruleId, periodKeyValue, now)

    suspend fun recurringOccurrences(ruleId: String) = planning.recurringOccurrences(ruleId)

    fun observeSavings(ledgerId: String) = planning.observeSavings(ledgerId)

    suspend fun createSavingsGoal(
        ledgerId: String,
        name: String,
        targetMinor: Long,
        accountId: String?,
        targetDate: LocalDate? = null,
        now: Long = System.currentTimeMillis(),
    ) = planning.createSavingsGoal(ledgerId, name, targetMinor, accountId, targetDate, now)

    suspend fun updateSavingsGoal(goal: SavingsGoalEntity) = planning.updateSavingsGoal(goal)

    suspend fun allocateSavings(
        goalId: String,
        sourceAccountId: String,
        amountMinor: Long,
        deposit: Boolean,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ) = planning.allocateSavings(goalId, sourceAccountId, amountMinor, deposit, occurredAt, now)

    fun observeLoans(ledgerId: String) = planning.observeLoans(ledgerId)

    suspend fun createLoan(
        ledgerId: String,
        counterparty: String,
        direction: String,
        principalMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        dueDate: LocalDate? = null,
        note: String = "",
        now: Long = System.currentTimeMillis(),
    ) = planning.createLoan(ledgerId, counterparty, direction, principalMinor, accountId, occurredAt, dueDate, note, now)

    suspend fun payLoan(
        loanId: String,
        principalMinor: Long,
        interestMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ) = planning.payLoan(loanId, principalMinor, interestMinor, accountId, occurredAt, now)

    suspend fun loanPayments(loanId: String) = planning.loanPayments(loanId)
    suspend fun deleteLoan(loanId: String) = planning.deleteLoan(loanId)

    fun observeReimbursements(ledgerId: String) = planning.observeReimbursements(ledgerId)

    suspend fun createReimbursement(
        ledgerId: String,
        originalEntryId: String,
        title: String,
        amountMinor: Long,
        targetAccountId: String?,
        now: Long = System.currentTimeMillis(),
    ) = planning.createReimbursement(ledgerId, originalEntryId, title, amountMinor, targetAccountId, now)

    suspend fun receiveReimbursement(
        claimId: String,
        amountMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ) = planning.receiveReimbursement(claimId, amountMinor, accountId, occurredAt, now)

    suspend fun cancelReimbursement(claimId: String) = planning.cancelReimbursement(claimId)
    suspend fun reimbursementReceipts(claimId: String) = planning.reimbursementReceipts(claimId)

    // ---------------------------------------------------------------- 导入

    fun observeImportBatches(ledgerId: String) = imports.observeImportBatches(ledgerId)
    suspend fun importBatch(id: String) = imports.importBatch(id)
    suspend fun importRows(batchId: String) = imports.importRows(batchId)
    suspend fun existingExternalKeys(ledgerId: String, keys: Collection<String>) =
        imports.existingExternalKeys(ledgerId, keys)

    suspend fun commitImport(
        batch: ImportBatchEntity,
        rows: List<ImportRowEntity>,
        now: Long = System.currentTimeMillis(),
        recordWithdrawalFees: Boolean = false,
    ): ImportCommitResult = imports.commitImport(batch, rows, now, recordWithdrawalFees)

    suspend fun undoImport(batchId: String): Int = imports.undoImport(batchId)

    companion object {
        const val MAX_ATTACHMENT_BYTES = EntryRepository.MAX_ATTACHMENT_BYTES
        const val EXCLUDE_BUDGET_TAG_NAME = PlanningRepository.EXCLUDE_BUDGET_TAG_NAME

        fun newId(prefix: String): String = AccountingCore.newId(prefix)
    }
}
