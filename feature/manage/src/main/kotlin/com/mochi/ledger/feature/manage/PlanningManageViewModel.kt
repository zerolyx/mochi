package com.mochi.ledger.feature.manage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.BudgetCategoryEntity
import com.mochi.ledger.data.BudgetMonthEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.HealthRepository
import com.mochi.ledger.data.InstallmentItemEntity
import com.mochi.ledger.data.InstallmentPlanEntity
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.LoanPaymentEntity
import com.mochi.ledger.data.LoanWithPaid
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.RecurringOccurrenceEntity
import com.mochi.ledger.data.RecurringReminderTrigger
import com.mochi.ledger.data.RecurringRuleEntity
import com.mochi.ledger.data.ReimbursementEntity
import com.mochi.ledger.data.SavingsGoalEntity
import com.mochi.ledger.data.SavingsGoalWithSaved
import com.mochi.ledger.domain.BillingCycle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

data class RecurringScheduleSpec(
    val frequency: String,
    val startDate: LocalDate,
    val dayOfMonth: Int,
    val endDate: LocalDate?,
    val intervalUnit: String = "month",
    val intervalCount: Int = 1,
)

data class RecurringDraft(
    val name: String,
    val type: String,
    val amountMinor: Long,
    val categoryId: String?,
    val accountId: String?,
    val schedule: RecurringScheduleSpec,
    val reminderDaysBefore: Int,
    val autoPost: Boolean = false,
)

data class InstallmentPlanDraft(
    val mode: String,
    val title: String,
    val totalMinor: Long,
    val periods: Int,
    val feeMinor: Long,
    val startDate: Long,
    val accountId: String? = null,
    val creditAccountId: String? = null,
    val categoryId: String? = null,
)

data class LoanDraft(
    val counterparty: String,
    val direction: String,
    val principalMinor: Long,
    val accountId: String,
    val dueDate: LocalDate?,
    val note: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlanningManageViewModel @Inject constructor(
    ledgerRepo: LedgerRepository,
    private val accountRepo: AccountRepository,
    private val entryRepo: EntryRepository,
    private val planningRepo: PlanningRepository,
    private val healthRepo: HealthRepository,
    private val sessionState: MochiSessionState,
    private val reminderTrigger: RecurringReminderTrigger,
) : ViewModel() {

    private val zone = ZoneId.systemDefault()

    val selectedLedgerId: StateFlow<String?> = sessionState.selectedLedgerId
    val month: StateFlow<YearMonth> = sessionState.month
    val monthStartDay: StateFlow<Int> = sessionState.monthStartDay

    val monthEntries: StateFlow<List<EntryEntity>> = combine(
        selectedLedgerId,
        month,
        monthStartDay,
        sessionState.statsRevision,
    ) { ledgerId, m, startDay, _ ->
        Triple(ledgerId, m, startDay)
    }.flatMapLatest { (ledgerId, m, startDay) ->
        if (ledgerId == null) {
            flowOf(emptyList())
        } else {
            val (start, end) = BillingCycle.monthRange(m, startDay)
            val startMillis = start.atStartOfDay(zone).toInstant().toEpochMilli()
            val endExclusiveMillis = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            entryRepo.observeEntries(listOf(ledgerId), startMillis, endExclusiveMillis)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = ledgerRepo.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<AccountWithBalance>> = accountRepo.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recurring: StateFlow<List<RecurringRuleEntity>> = selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else planningRepo.observeRecurring(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val savings: StateFlow<List<SavingsGoalWithSaved>> = selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else planningRepo.observeSavings(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val loans: StateFlow<List<LoanWithPaid>> = selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else planningRepo.observeLoans(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reimbursements: StateFlow<List<ReimbursementEntity>> = selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else planningRepo.observeReimbursements(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun previousMonth() = sessionState.previousMonth()

    fun nextMonth() = sessionState.nextMonth()

    suspend fun monthlyBudget(targetMonth: YearMonth): BudgetMonthEntity? =
        selectedLedgerId.value?.let { planningRepo.monthlyBudget(it, targetMonth) }

    suspend fun categoryBudgets(targetMonth: YearMonth): List<BudgetCategoryEntity> =
        selectedLedgerId.value?.let { planningRepo.categoryBudgets(it, targetMonth) }.orEmpty()

    suspend fun budgetCarryover(targetMonth: YearMonth): Long? =
        selectedLedgerId.value?.let { planningRepo.budgetCarryover(it, targetMonth, monthStartDay.value) }

    suspend fun budgetExcludedEntryIds(ledgerId: String? = selectedLedgerId.value): Set<String> =
        if (ledgerId.isNullOrBlank()) emptySet() else planningRepo.budgetExcludedEntryIds(ledgerId)

    suspend fun copyBudgetFromPrevious(targetMonth: YearMonth): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        planningRepo.copyBudgetFromPrevious(ledgerId, targetMonth)
        sessionState.invalidateStats()
        sessionState.emitMessage("已沿用上月预算")
    }.onFailure { sessionState.emitMessage(it.message ?: "沿用失败") }

    suspend fun setMonthlyBudget(targetMonth: YearMonth, totalMinor: Long): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        planningRepo.setMonthlyBudget(ledgerId, targetMonth, totalMinor)
        sessionState.invalidateStats()
    }.onSuccess { sessionState.emitMessage("预算已更新") }
        .onFailure { sessionState.emitMessage(it.message ?: "保存预算失败") }

    suspend fun setCategoryBudget(
        targetMonth: YearMonth,
        categoryId: String,
        limitMinor: Long,
    ): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        planningRepo.setCategoryBudget(ledgerId, targetMonth, categoryId, limitMinor)
        sessionState.invalidateStats()
    }.onSuccess { sessionState.emitMessage("分类预算已更新") }
        .onFailure { sessionState.emitMessage(it.message ?: "保存分类预算失败") }

    suspend fun removeCategoryBudget(targetMonth: YearMonth, categoryId: String): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        planningRepo.removeCategoryBudget(ledgerId, targetMonth, categoryId)
        sessionState.invalidateStats()
    }.onFailure { sessionState.emitMessage(it.message ?: "移除失败") }

    suspend fun createRecurring(draft: RecurringDraft): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        planningRepo.createRecurring(
            ledgerId = ledgerId,
            name = draft.name,
            type = draft.type,
            amountMinor = draft.amountMinor,
            categoryId = draft.categoryId,
            accountId = draft.accountId,
            frequency = draft.schedule.frequency,
            startDate = draft.schedule.startDate,
            dayOfMonth = draft.schedule.dayOfMonth,
            endDate = draft.schedule.endDate,
            reminderDaysBefore = draft.reminderDaysBefore,
            intervalUnit = draft.schedule.intervalUnit,
            intervalCount = draft.schedule.intervalCount,
            autoPost = draft.autoPost,
        )
        Unit
    }.onSuccess { sessionState.emitMessage("固定开销已创建") }
        .onFailure { sessionState.emitMessage(it.message ?: "创建失败") }

    suspend fun setRecurringEnabled(ruleId: String, enabled: Boolean): Result<Unit> = suspendRunCatching {
        planningRepo.setRecurringEnabled(ruleId, enabled)
    }.onFailure { sessionState.emitMessage(it.message ?: "更新失败") }

    suspend fun deleteRecurring(ruleId: String): Result<Unit> = suspendRunCatching {
        planningRepo.deleteRecurring(ruleId)
    }.onSuccess { sessionState.emitMessage("规则已删除") }
        .onFailure { sessionState.emitMessage(it.message ?: "删除失败") }

    suspend fun confirmRecurring(ruleId: String, periodKey: String): Result<String> = suspendRunCatching {
        planningRepo.confirmRecurring(ruleId, periodKey).also { sessionState.notifyDataMutated() }
    }.onSuccess { sessionState.emitMessage("本期已确认入账") }
        .onFailure { sessionState.emitMessage(it.message ?: "确认失败") }

    suspend fun skipRecurring(ruleId: String, periodKey: String): Result<Unit> = suspendRunCatching {
        planningRepo.skipRecurring(ruleId, periodKey)
    }.onSuccess { sessionState.emitMessage("本期已跳过") }
        .onFailure { sessionState.emitMessage(it.message ?: "跳过失败") }

    suspend fun recurringOccurrences(ruleId: String): List<RecurringOccurrenceEntity> =
        planningRepo.recurringOccurrences(ruleId)

    fun checkRecurringReminders() = reminderTrigger.checkNow()

    suspend fun createInstallmentPlan(draft: InstallmentPlanDraft): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        accountRepo.createInstallmentPlan(
            ledgerId = ledgerId,
            mode = draft.mode,
            title = draft.title,
            totalMinor = draft.totalMinor,
            periods = draft.periods,
            feeMinor = draft.feeMinor,
            startDate = draft.startDate,
            accountId = draft.accountId,
            creditAccountId = draft.creditAccountId,
            categoryId = draft.categoryId,
        )
        sessionState.notifyDataMutated()
        sessionState.emitMessage("分期计划已创建")
    }.onFailure { sessionState.emitMessage(it.message ?: "创建分期失败") }

    suspend fun payInstallmentItem(planId: String, itemId: String): Result<String?> = suspendRunCatching {
        accountRepo.payInstallmentItem(planId, itemId).also { sessionState.notifyDataMutated() }
    }.onSuccess { sessionState.emitMessage(if (it == null) "请先为计划选择还款账户" else "本期已入账") }
        .onFailure { sessionState.emitMessage(it.message ?: "分期入账失败") }

    suspend fun installmentPlans(): List<InstallmentPlanEntity> =
        selectedLedgerId.value?.let { accountRepo.installmentPlans(it) }.orEmpty()

    suspend fun installmentItems(planId: String): List<InstallmentItemEntity> =
        accountRepo.installmentItems(planId)

    suspend fun setInstallmentStatus(planId: String, status: String): Result<Unit> = suspendRunCatching {
        accountRepo.setInstallmentStatus(planId, status)
    }.onSuccess { sessionState.emitMessage("分期状态已更新") }
        .onFailure { sessionState.emitMessage(it.message ?: "更新失败") }

    suspend fun createLoan(draft: LoanDraft): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        planningRepo.createLoan(
            ledgerId = ledgerId,
            counterparty = draft.counterparty,
            direction = draft.direction,
            principalMinor = draft.principalMinor,
            accountId = draft.accountId,
            dueDate = draft.dueDate,
            note = draft.note,
        ).also { sessionState.notifyDataMutated() }
        Unit
    }.onSuccess { sessionState.emitMessage("借贷已记下") }
        .onFailure { sessionState.emitMessage(it.message ?: "创建失败") }

    suspend fun payLoan(
        loanId: String,
        principalMinor: Long,
        interestMinor: Long,
        accountId: String,
    ): Result<Unit> = suspendRunCatching {
        planningRepo.payLoan(loanId, principalMinor, interestMinor, accountId)
            .also { sessionState.notifyDataMutated() }
        Unit
    }.onSuccess { sessionState.emitMessage("还款已记下") }
        .onFailure { sessionState.emitMessage(it.message ?: "还款失败") }

    suspend fun deleteLoan(loanId: String): Result<Unit> = suspendRunCatching {
        planningRepo.deleteLoan(loanId).also { sessionState.notifyDataMutated() }
    }.onSuccess { sessionState.emitMessage("借贷已删除，流水与余额已撤销") }
        .onFailure { sessionState.emitMessage(it.message ?: "删除失败") }

    suspend fun loanPayments(loanId: String): List<LoanPaymentEntity> = planningRepo.loanPayments(loanId)

    suspend fun entry(id: String): EntryEntity? = entryRepo.entry(id)

    suspend fun createSavingsGoal(
        name: String,
        targetMinor: Long,
        accountId: String,
        targetDate: LocalDate?,
    ): Result<Unit> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        planningRepo.createSavingsGoal(ledgerId, name, targetMinor, accountId, targetDate)
        Unit
    }.onSuccess { sessionState.emitMessage("储蓄目标已创建") }
        .onFailure { sessionState.emitMessage(it.message ?: "创建失败") }

    suspend fun allocateSavings(
        goalId: String,
        sourceAccountId: String,
        amountMinor: Long,
        deposit: Boolean,
    ): Result<Unit> = suspendRunCatching {
        planningRepo.allocateSavings(goalId, sourceAccountId, amountMinor, deposit)
            .also { sessionState.notifyDataMutated() }
        Unit
    }.onSuccess { sessionState.emitMessage(if (deposit) "已存入目标" else "已从目标取出") }
        .onFailure { sessionState.emitMessage(it.message ?: "划拨失败") }

    suspend fun updateSavingsGoal(goal: SavingsGoalEntity): Result<Unit> = suspendRunCatching {
        planningRepo.updateSavingsGoal(goal)
    }.onFailure { sessionState.emitMessage(it.message ?: "更新失败") }

    suspend fun receiveReimbursement(claimId: String, amountMinor: Long, accountId: String): Result<String> =
        suspendRunCatching {
            planningRepo.receiveReimbursement(claimId, amountMinor, accountId)
                .also { sessionState.notifyDataMutated() }
        }.onSuccess { sessionState.emitMessage("报销已入账") }
            .onFailure { sessionState.emitMessage(it.message ?: "登记到账失败") }

    suspend fun cancelReimbursement(claimId: String): Result<Unit> = suspendRunCatching {
        planningRepo.cancelReimbursement(claimId)
    }.onSuccess { sessionState.emitMessage("报销已取消") }
        .onFailure { sessionState.emitMessage(it.message ?: "取消失败") }

    suspend fun accountIdsWithMovements(ids: List<String>): Set<String> =
        accountRepo.accountIdsWithMovements(ids)

    suspend fun invariantIssues(): List<Pair<String, Int>> = healthRepo.invariantIssues()

    suspend fun allEntries(): List<EntryEntity> {
        val id = selectedLedgerId.value ?: return emptyList()
        return entryRepo.entriesBetween(listOf(id), 0L, Long.MAX_VALUE)
    }
}
