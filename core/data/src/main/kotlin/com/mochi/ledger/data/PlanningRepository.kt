package com.mochi.ledger.data

import androidx.room.withTransaction
import com.mochi.ledger.domain.AccountMath
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.RecurringSchedule
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class UpcomingBill(
    val rule: RecurringRuleEntity,
    val dueDate: LocalDate,
    val periodKey: String,
    val daysAway: Long,
)

/**
 * 预算、固定开销、储蓄目标、借贷与报销仓储。
 */
class PlanningRepository(
    private val db: MochiDatabase,
    private val core: AccountingCore = AccountingCore(db),
) {
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val entryDao = db.entryDao()
    private val tagDao = db.tagDao()
    private val budgetDao = db.budgetDao()
    private val recurringDao = db.recurringDao()
    private val savingsDao = db.savingsDao()
    private val loanDao = db.loanDao()
    private val reimbursementDao = db.reimbursementDao()
    private val attachmentDao = db.attachmentDao()
    private val operationLogDao = db.operationLogDao()

    suspend fun monthlyBudget(ledgerId: String, month: YearMonth): BudgetMonthEntity? =
        budgetDao.month(ledgerId, month.toString())

    suspend fun categoryBudgets(ledgerId: String, month: YearMonth): List<BudgetCategoryEntity> =
        budgetDao.categories(ledgerId, month.toString())

    suspend fun copyBudgetFromPrevious(ledgerId: String, month: YearMonth, now: Long = System.currentTimeMillis()) {
        val previous = month.minusMonths(1)
        val oldTotal = budgetDao.month(ledgerId, previous.toString()) ?: error("上月没有预算可沿用")
        val oldCategories = budgetDao.categories(ledgerId, previous.toString())
        budgetDao.upsertMonth(BudgetMonthEntity(ledgerId, month.toString(), oldTotal.totalMinor, now))
        oldCategories.forEach { category ->
            budgetDao.upsertCategory(
                BudgetCategoryEntity(ledgerId, month.toString(), category.categoryId, category.limitMinor, now),
            )
        }
        core.logOperation("budget", "沿用 $previous 预算到 $month", null)
    }

    suspend fun budgetCarryover(ledgerId: String, month: YearMonth, startDay: Int = 1): Long? {
        val previous = month.minusMonths(1)
        val total = budgetDao.month(ledgerId, previous.toString())?.totalMinor ?: return null
        val zone = ZoneId.systemDefault()
        val (start, endInclusive) = BillingCycle.monthRange(previous, startDay)
        val entries = entryDao.month(
            ledgerId,
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        val excluded = budgetExcludedEntryIds(ledgerId)
        val expenseIds = entries.filter { it.type == EntryType.EXPENSE && it.id !in excluded }.map { it.id }.toSet()
        val refunds = entries.filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
            .groupBy { it.linkedEntryId }.mapValues { (_, list) -> list.sumOf { it.amountMinor } }
        val spent = entries.filter { it.id in expenseIds }.sumOf {
            (it.amountMinor - (refunds[it.id] ?: 0)).coerceAtLeast(0)
        }
        return (total - spent).coerceAtLeast(0)
    }

    suspend fun excludeBudgetTagIdOrNull(ledgerId: String): String? =
        tagDao.byName(ledgerId, EXCLUDE_BUDGET_TAG_NAME)?.id

    suspend fun ensureExcludeBudgetTagId(ledgerId: String, now: Long = System.currentTimeMillis()): String {
        tagDao.byName(ledgerId, EXCLUDE_BUDGET_TAG_NAME)?.let { return it.id }
        val id = AccountingCore.newId("tag")
        tagDao.insert(TagEntity(id = id, ledgerId = ledgerId, name = EXCLUDE_BUDGET_TAG_NAME, createdAt = now))
        return id
    }

    suspend fun budgetExcludedEntryIds(ledgerId: String): Set<String> {
        val tagId = tagDao.byName(ledgerId, EXCLUDE_BUDGET_TAG_NAME)?.id ?: return emptySet()
        return tagDao.entryIdsWithTag(tagId).toSet()
    }

    suspend fun setMonthlyBudget(ledgerId: String, month: YearMonth, totalMinor: Long, now: Long = System.currentTimeMillis()) {
        require(totalMinor >= 0) { "预算不能为负数" }
        budgetDao.upsertMonth(BudgetMonthEntity(ledgerId, month.toString(), totalMinor, now))
    }

    suspend fun setCategoryBudget(
        ledgerId: String,
        month: YearMonth,
        categoryId: String,
        limitMinor: Long,
        now: Long = System.currentTimeMillis(),
    ) {
        require(limitMinor >= 0) { "分类预算不能为负数" }
        budgetDao.upsertCategory(BudgetCategoryEntity(ledgerId, month.toString(), categoryId, limitMinor, now))
    }

    suspend fun removeCategoryBudget(ledgerId: String, month: YearMonth, categoryId: String) =
        budgetDao.deleteCategory(ledgerId, month.toString(), categoryId)

    fun observeRecurring(ledgerId: String): Flow<List<RecurringRuleEntity>> = recurringDao.observe(ledgerId)
    suspend fun recurringRules(ledgerId: String): List<RecurringRuleEntity> = recurringDao.allNow(ledgerId)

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
    ): RecurringRuleEntity {
        require(name.trim().isNotEmpty()) { "项目名称不能为空" }
        require(amountMinor > 0) { "金额必须大于 0" }
        require(type == EntryType.EXPENSE || type == EntryType.INCOME) { "固定开销只支持收入或支出" }
        require(frequency in setOf("monthly", "weekly", "yearly")) { "周期不合法" }
        require(dayOfMonth in 1..31) { "日期必须在 1–31 日之间" }
        require(reminderDaysBefore in setOf(0, 1, 3, 7, 14)) { "提醒天数不合法" }
        require(intervalUnit in setOf("day", "week", "month", "year")) { "间隔单位不合法" }
        require(intervalCount in 1..200) { "间隔次数需在 1-200 之间" }
        if (endDate != null) require(!endDate.isBefore(startDate)) { "结束日期不能早于开始日期" }
        val zone = ZoneId.systemDefault()
        val entity = RecurringRuleEntity(
            id = AccountingCore.newId("rule"),
            ledgerId = ledgerId,
            name = name.trim(),
            type = type,
            amountMinor = amountMinor,
            categoryId = categoryId,
            accountId = accountId,
            frequency = frequency,
            dayOfMonth = dayOfMonth,
            startDate = startDate.atStartOfDay(zone).toInstant().toEpochMilli(),
            endDate = endDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            reminderDaysBefore = reminderDaysBefore,
            intervalUnit = intervalUnit,
            intervalCount = intervalCount,
            autoPost = autoPost,
            createdAt = now,
        )
        recurringDao.insert(entity)
        return entity
    }

    suspend fun setRecurringEnabled(ruleId: String, enabled: Boolean) {
        val rule = recurringDao.byId(ruleId) ?: error("规则不存在")
        recurringDao.update(rule.copy(enabled = enabled))
    }

    suspend fun deleteRecurring(ruleId: String) = db.withTransaction {
        recurringDao.deleteOccurrences(ruleId)
        recurringDao.delete(ruleId)
    }

    suspend fun upcomingRecurring(
        ledgerId: String,
        today: LocalDate = LocalDate.now(),
        withinDays: Int = 30,
    ): List<UpcomingBill> = recurringDao.allNow(ledgerId)
        .filter { it.enabled }
        .mapNotNull { rule ->
            val due = RecurringSchedule.nextDueDate(rule, today) ?: return@mapNotNull null
            val days = ChronoUnit.DAYS.between(today, due)
            if (days > withinDays) return@mapNotNull null
            val key = RecurringSchedule.key(rule, due)
            val handled = recurringDao.occurrence(rule.id, key)?.status
            if (handled == "recorded" || handled == "skipped") return@mapNotNull null
            UpcomingBill(rule, due, key, days)
        }
        .sortedBy { it.dueDate }

    @Suppress("UnusedParameter")
    suspend fun confirmRecurring(
        ruleId: String,
        periodKeyValue: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val rule = recurringDao.byId(ruleId) ?: error("规则不存在")
        require(rule.enabled) { "这条规则已暂停" }
        val existing = recurringDao.occurrence(ruleId, periodKeyValue)
        val existingEntryId = existing?.entryId
        if (existing?.status == "recorded" && existingEntryId != null) return@withTransaction existingEntryId
        val due = RecurringSchedule.dueDate(rule, periodKeyValue) ?: error("这一期不在规则范围内")
        val zone = ZoneId.systemDefault()
        val entryId = core.insertEntryLocked(
            NewEntry(
                ledgerId = rule.ledgerId,
                type = rule.type,
                amountMinor = rule.amountMinor,
                categoryId = rule.categoryId,
                primaryAccountId = rule.accountId,
                occurredAt = due.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                merchant = rule.name,
                note = "固定开销 · $periodKeyValue",
                source = EntrySource.RECURRING,
            ),
            now,
        )
        recurringDao.upsertOccurrence(RecurringOccurrenceEntity(ruleId, periodKeyValue, "recorded", entryId, now))
        entryId
    }

    suspend fun skipRecurring(ruleId: String, periodKeyValue: String, now: Long = System.currentTimeMillis()) {
        recurringDao.upsertOccurrence(RecurringOccurrenceEntity(ruleId, periodKeyValue, "skipped", null, now))
    }

    suspend fun recurringOccurrences(ruleId: String): List<RecurringOccurrenceEntity> =
        recurringDao.occurrences(ruleId)

    fun observeSavings(ledgerId: String): Flow<List<SavingsGoalWithSaved>> = savingsDao.observe(ledgerId)

    suspend fun createSavingsGoal(
        ledgerId: String,
        name: String,
        targetMinor: Long,
        accountId: String?,
        targetDate: LocalDate? = null,
        now: Long = System.currentTimeMillis(),
    ): SavingsGoalEntity {
        require(name.trim().isNotEmpty()) { "目标名称不能为空" }
        require(targetMinor > 0) { "目标金额必须大于 0" }
        require(accountId != null) { "储蓄目标需要一个真实存放账户" }
        val zone = ZoneId.systemDefault()
        val entity = SavingsGoalEntity(
            id = AccountingCore.newId("goal"),
            ledgerId = ledgerId,
            name = name.trim(),
            targetMinor = targetMinor,
            targetDate = targetDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            accountId = accountId,
            createdAt = now,
        )
        savingsDao.insertGoal(entity)
        return entity
    }

    suspend fun updateSavingsGoal(goal: SavingsGoalEntity) = savingsDao.updateGoal(goal)

    suspend fun allocateSavings(
        goalId: String,
        sourceAccountId: String,
        amountMinor: Long,
        deposit: Boolean,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val goal = savingsDao.byId(goalId) ?: error("储蓄目标不存在")
        require(goal.goal.status == GoalStatus.ACTIVE) { "目标已暂停、完成或归档，不能继续存取" }
        require(amountMinor > 0) { "金额必须大于 0" }
        if (!deposit) {
            val saved = savingsDao.saved(goalId)
            require(amountMinor <= saved) { "取出金额不能超过已预留的 ${Money.formatMinor(saved)}" }
        }
        val target = goal.goal.accountId ?: error("目标没有设置存放账户")
        require(sourceAccountId != target) { "来源账户不能和目标账户相同" }
        val entryId = core.insertEntryLocked(
            NewEntry(
                ledgerId = goal.goal.ledgerId,
                type = EntryType.TRANSFER,
                amountMinor = amountMinor,
                primaryAccountId = if (deposit) sourceAccountId else target,
                counterAccountId = if (deposit) target else sourceAccountId,
                occurredAt = occurredAt,
                merchant = goal.goal.name,
                note = if (deposit) "存入储蓄目标" else "从储蓄目标取出",
            ),
            now,
        )
        savingsDao.insertAllocation(
            SavingsAllocationEntity(
                id = AccountingCore.newId("alloc"),
                goalId = goalId,
                entryId = entryId,
                amountMinor = if (deposit) amountMinor else -amountMinor,
                createdAt = now,
            ),
        )
        entryId
    }

    fun observeLoans(ledgerId: String): Flow<List<LoanWithPaid>> = loanDao.observe(ledgerId)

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
    ): LoanEntity = db.withTransaction {
        require(counterparty.trim().isNotEmpty()) { "对方/用途不能为空" }
        require(principalMinor > 0) { "本金必须大于 0" }
        require(direction == "lend" || direction == "borrow") { "借贷方向不合法" }
        val fundingAccount = accountDao.byId(accountId)?.account ?: error("账户不存在")
        require(!fundingAccount.archived) { "账户「${fundingAccount.name}」已归档，请换一个账户" }
        require(fundingAccount.type == AccountType.ASSET) {
            "借出或借入请选择现金、钱包或银行卡等资金账户；信用卡负债不能直接作为本金账户"
        }
        val zone = ZoneId.systemDefault()
        val entryType = if (direction == "lend") EntryType.LOAN_OUT else EntryType.LOAN_IN
        val entryId = core.insertEntryLocked(
            NewEntry(
                ledgerId = ledgerId,
                type = entryType,
                amountMinor = principalMinor,
                primaryAccountId = accountId,
                occurredAt = occurredAt,
                merchant = counterparty.trim(),
                note = note,
                source = EntrySource.MANUAL,
            ),
            now,
        )
        val loan = LoanEntity(
            id = AccountingCore.newId("loan"),
            ledgerId = ledgerId,
            counterparty = counterparty.trim(),
            direction = direction,
            principalMinor = principalMinor,
            accountId = accountId,
            occurredAt = occurredAt,
            dueDate = dueDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            note = note,
            status = LoanStatus.OPEN,
            entryId = entryId,
            createdAt = now,
        )
        loanDao.insert(loan)
        loan
    }

    suspend fun payLoan(
        loanId: String,
        principalMinor: Long,
        interestMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val loan = loanDao.byId(loanId) ?: error("借贷记录不存在")
        require(principalMinor >= 0 && interestMinor >= 0) { "金额不能为负数" }
        require(principalMinor > 0 || interestMinor > 0) { "还款金额必须大于 0" }
        val paid = loanDao.payments(loanId).sumOf { it.principalMinor }
        val remaining = (loan.principalMinor - paid).coerceAtLeast(0)
        require(principalMinor <= remaining) { "本金还款不能超过剩余 ${Money.formatMinor(remaining)}" }
        val primary = accountDao.byId(accountId)?.account ?: error("账户不存在")
        require(!primary.archived) { "账户「${primary.name}」已归档，请换一个账户" }
        require(primary.type == AccountType.ASSET) {
            "登记收回或还款请选择资金账户；信用卡负债不能直接作为收付账户"
        }
        val principalEntryId = if (principalMinor > 0) {
            recordLoanPrincipalRepayment(loan, primary, principalMinor, occurredAt, now)
        } else {
            null
        }
        val interestEntryId = if (interestMinor > 0) {
            recordLoanInterestEntry(loan, accountId, interestMinor, occurredAt, now)
        } else {
            null
        }
        loanDao.insertPayment(
            LoanPaymentEntity(
                id = AccountingCore.newId("pay"),
                loanId = loanId,
                principalMinor = principalMinor,
                interestMinor = interestMinor,
                accountId = accountId,
                occurredAt = occurredAt,
                entryId = principalEntryId,
                interestEntryId = interestEntryId,
                createdAt = now,
            ),
        )
        if (paid + principalMinor >= loan.principalMinor) loanDao.update(loan.copy(status = LoanStatus.CLOSED))
        principalEntryId ?: ""
    }

    suspend fun loanPayments(loanId: String): List<LoanPaymentEntity> = loanDao.payments(loanId)

    suspend fun deleteLoan(loanId: String): Unit = db.withTransaction {
        val loan = loanDao.byId(loanId) ?: error("借贷记录不存在")
        val payments = loanDao.payments(loanId)
        val entryIds = (listOfNotNull(loan.entryId) +
            payments.flatMap { listOfNotNull(it.entryId, it.interestEntryId) }).distinct()
        entryIds.forEach { entryId ->
            val entry = entryDao.byId(entryId)
                ?: error("这笔借贷的流水已不在账本里；先到回收站恢复，或彻底删除后再删除借贷")
            require(attachmentDao.countForEntry(entryId) == 0) {
                "这笔借贷的「${EntryType.label(entry.type)} ${Money.formatMinor(entry.amountMinor)}」已经上传了凭证；先删掉凭证，再删除借贷"
            }
            operationLogDao.clearEntryRef(entryId)
            accountDao.deleteMovementsOfEntry(entryId)
            tagDao.clearEntry(entryId)
            entryDao.delete(entryId)
        }
        loanDao.deletePayments(loanId)
        loanDao.delete(loanId)
        core.logOperation("delete", "删除借贷：${loan.counterparty} · ${Money.formatMinor(loan.principalMinor)}", null)
    }

    fun observeReimbursements(ledgerId: String): Flow<List<ReimbursementEntity>> = reimbursementDao.observe(ledgerId)

    suspend fun createReimbursement(
        ledgerId: String,
        originalEntryId: String,
        title: String,
        amountMinor: Long,
        targetAccountId: String?,
        now: Long = System.currentTimeMillis(),
    ): ReimbursementEntity = db.withTransaction {
        val original = entryDao.byId(originalEntryId) ?: error("原支出不存在")
        require(original.type == EntryType.EXPENSE) { "报销只能关联一笔支出" }
        require(original.ledgerId == ledgerId) { "原支出不在当前账本" }
        require(amountMinor > 0) { "报销金额必须大于 0" }
        val already = reimbursementDao.byOriginal(originalEntryId)
            .filter { it.status != ClaimStatus.CANCELLED }
            .sumOf { it.amountMinor }
        require(already + amountMinor <= original.amountMinor) { "报销总额不能超过原支出" }
        val claim = ReimbursementEntity(
            id = AccountingCore.newId("claim"),
            ledgerId = ledgerId,
            originalEntryId = originalEntryId,
            title = title.ifBlank { original.merchant.ifBlank { "报销" } },
            amountMinor = amountMinor,
            receivedMinor = 0,
            targetAccountId = targetAccountId,
            status = ClaimStatus.PENDING,
            createdAt = now,
        )
        reimbursementDao.insert(claim)
        claim
    }

    suspend fun receiveReimbursement(
        claimId: String,
        amountMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val claim = reimbursementDao.byId(claimId) ?: error("报销记录不存在")
        require(claim.status != ClaimStatus.CANCELLED) { "这笔报销已取消" }
        require(amountMinor > 0) { "到账金额必须大于 0" }
        val remaining = (claim.amountMinor - claim.receivedMinor).coerceAtLeast(0)
        require(amountMinor <= remaining) { "到账金额不能超过剩余应收 ${Money.formatMinor(remaining)}" }
        val entryId = core.insertEntryLocked(
            NewEntry(
                ledgerId = claim.ledgerId,
                type = EntryType.REIMBURSEMENT,
                amountMinor = amountMinor,
                categoryId = claim.originalEntryId?.let { entryDao.byId(it)?.categoryId },
                primaryAccountId = accountId,
                occurredAt = occurredAt,
                merchant = claim.title,
                note = "报销到账，不计普通收入",
                linkedEntryId = claim.originalEntryId,
            ),
            now,
        )
        reimbursementDao.insertReceipt(
            ReimbursementReceiptEntity(
                id = AccountingCore.newId("receipt"),
                claimId = claimId,
                amountMinor = amountMinor,
                accountId = accountId,
                entryId = entryId,
                occurredAt = occurredAt,
                createdAt = now,
            ),
        )
        val received = claim.receivedMinor + amountMinor
        reimbursementDao.update(
            claim.copy(
                receivedMinor = received,
                status = if (received >= claim.amountMinor) ClaimStatus.SETTLED else ClaimStatus.PARTIAL,
                targetAccountId = claim.targetAccountId ?: accountId,
            ),
        )
        entryId
    }

    suspend fun cancelReimbursement(claimId: String) {
        val claim = reimbursementDao.byId(claimId) ?: error("报销记录不存在")
        require(claim.receivedMinor == 0L) { "已有到账的报销不能直接取消" }
        reimbursementDao.update(claim.copy(status = ClaimStatus.CANCELLED))
    }

    suspend fun reimbursementReceipts(claimId: String): List<ReimbursementReceiptEntity> =
        reimbursementDao.receipts(claimId)

    private suspend fun recordLoanPrincipalRepayment(
        loan: LoanEntity,
        primary: AccountEntity,
        principalMinor: Long,
        occurredAt: Long,
        now: Long,
    ): String {
        core.coverOpeningDate(primary.id, occurredAt)
        val direction = if (loan.direction == "lend") "in" else "out"
        val entryId = AccountingCore.newId("e")
        val reason = if (loan.direction == "lend") "收回借出本金" else "归还借入本金"
        entryDao.insert(
            EntryEntity(
                id = entryId,
                ledgerId = loan.ledgerId,
                type = EntryType.LOAN_REPAY,
                amountMinor = principalMinor,
                primaryAccountId = primary.id,
                occurredAt = occurredAt,
                merchant = loan.counterparty,
                note = reason,
                source = EntrySource.MANUAL,
                affectsAssets = true,
                createdAt = now,
                updatedAt = now,
            ),
        )
        accountDao.insertMovement(
            AccountMovementEntity(
                id = AccountingCore.newId("mv"),
                accountId = primary.id,
                deltaMinor = AccountMath.delta(primary.type, direction, principalMinor),
                kind = "entry",
                reason = reason,
                sourceEntryId = entryId,
                occurredAt = occurredAt,
                createdAt = now,
            ),
        )
        return entryId
    }

    private suspend fun recordLoanInterestEntry(
        loan: LoanEntity,
        accountId: String,
        interestMinor: Long,
        occurredAt: Long,
        now: Long,
    ): String {
        val categoryId = if (loan.direction == "lend") {
            "cat-other-income-interest"
        } else {
            categoryDao.byId("cat-finance-cost-interest")?.takeUnless { it.archived }?.id ?: "cat-other-expense-other"
        }
        return core.insertEntryLocked(
            NewEntry(
                ledgerId = loan.ledgerId,
                type = if (loan.direction == "lend") EntryType.INCOME else EntryType.EXPENSE,
                amountMinor = interestMinor,
                categoryId = categoryId,
                primaryAccountId = accountId,
                occurredAt = occurredAt,
                merchant = loan.counterparty,
                note = if (loan.direction == "lend") "借出利息收入" else "借款利息/手续费",
            ),
            now,
        )
    }

    companion object {
        const val EXCLUDE_BUDGET_TAG_NAME = "不计预算"
    }
}
