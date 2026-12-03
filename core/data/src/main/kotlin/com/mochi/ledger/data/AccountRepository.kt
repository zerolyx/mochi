package com.mochi.ledger.data

import androidx.room.withTransaction
import com.mochi.ledger.domain.AccountMath
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.suspendRunCatching
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class AutoPayFailure(
    val planId: String,
    val itemId: String,
    val planTitle: String,
    val reason: String,
)

data class AutoPayResult(
    val paid: Int,
    val failures: List<AutoPayFailure>,
)

/**
 * 账户、净资产趋势、信用额度与分期计划仓储。
 */
class AccountRepository(
    private val db: MochiDatabase,
    private val core: AccountingCore = AccountingCore(db),
) {
    private val accountDao = db.accountDao()
    private val installmentDao = db.installmentDao()

    fun observeAccounts(): Flow<List<AccountWithBalance>> = accountDao.observeActive()
    fun observeArchivedAccounts(): Flow<List<AccountWithBalance>> = accountDao.observeArchived()
    suspend fun account(id: String): AccountWithBalance? = accountDao.byId(id)
    suspend fun accountsNow(): List<AccountEntity> = accountDao.allNow()

    suspend fun netWorthNow(): Long = AccountMath.netWorth(accountDao.assetTotalNow(), accountDao.liabilityTotalNow())

    suspend fun netWorthAt(millis: Long): Long =
        AccountMath.netWorth(accountDao.assetTotalAt(millis), accountDao.liabilityTotalAt(millis))

    suspend fun assetTotalNow(): Long = accountDao.assetTotalNow()
    suspend fun liabilityTotalNow(): Long = accountDao.liabilityTotalNow()

    suspend fun createAccount(
        name: String,
        type: String,
        subtype: String,
        openingBalanceMinor: Long = 0,
        openingDate: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): AccountEntity {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "账户名称不能为空" }
        require(type == AccountType.ASSET || type == AccountType.LIABILITY) { "账户类型不合法" }
        require(openingBalanceMinor >= 0) { "期初余额不能为负数" }
        val zone = ZoneId.systemDefault()
        val openingDay = Instant.ofEpochMilli(openingDate).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()
        require(openingDay <= now) { "开账日不能晚于今天" }
        val entity = AccountEntity(
            id = AccountingCore.newId("acc"),
            name = trimmed,
            type = type,
            subtype = subtype,
            openingBalanceMinor = openingBalanceMinor,
            openingDate = openingDay,
            sortOrder = accountDao.allNow().size,
            createdAt = now,
        )
        accountDao.insert(entity)
        return entity
    }

    suspend fun renameAccount(id: String, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "账户名称不能为空" }
        val account = accountDao.byId(id) ?: error("账户不存在")
        accountDao.update(account.account.copy(name = trimmed))
    }

    suspend fun archiveAccount(id: String) {
        val account = accountDao.byId(id) ?: error("账户不存在")
        require(account.balanceMinor == 0L) { "余额不为 0 的账户不能归档；先盘点或转出余额" }
        accountDao.update(account.account.copy(archived = true))
    }

    suspend fun restoreAccount(id: String) {
        val account = accountDao.byId(id) ?: error("账户不存在")
        accountDao.update(account.account.copy(archived = false))
    }

    suspend fun recalibrate(
        accountId: String,
        actualMinor: Long,
        note: String,
        now: Long = System.currentTimeMillis(),
    ): Long = db.withTransaction {
        val account = accountDao.byId(accountId) ?: error("账户不存在")
        val delta = actualMinor - account.balanceMinor
        require(delta != 0L) { "账面余额与录入金额一致，无需盘点" }
        accountDao.insertMovement(
            AccountMovementEntity(
                id = AccountingCore.newId("mv"),
                accountId = accountId,
                deltaMinor = delta,
                kind = "adjustment",
                reason = note.ifBlank { "余额盘点" },
                sourceEntryId = null,
                occurredAt = now,
                createdAt = now,
            ),
        )
        delta
    }

    suspend fun accountMovements(accountId: String, limit: Int = 100, offset: Int = 0): List<AccountMovementEntity> =
        accountDao.movements(accountId, limit, offset)

    suspend fun accountIdsWithMovements(accountIds: List<String>): Set<String> =
        accountIds.distinct().chunked(SQLITE_BIND_LIMIT).flatMap { accountDao.accountIdsWithMovements(it) }.toSet()

    suspend fun accountAdjustments(accountId: String): List<AccountMovementEntity> = accountDao.adjustments(accountId)

    suspend fun dailyBalances(
        accountId: String,
        days: Int = 30,
        today: LocalDate = LocalDate.now(),
    ): List<Pair<LocalDate, Long>> = dailyBalances(accountDao.byId(accountId)?.account, days, today)

    private suspend fun dailyBalances(
        account: AccountEntity?,
        days: Int,
        today: LocalDate,
    ): List<Pair<LocalDate, Long>> {
        if (days <= 0) return emptyList()
        val zone = ZoneId.systemDefault()
        val first = today.minusDays((days - 1).toLong())
        if (account == null) return (0 until days).map { first.plusDays(it.toLong()) to 0L }
        val firstMillis = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val openingDayInRange = if (account.openingDate >= firstMillis) {
            Instant.ofEpochMilli(account.openingDate).atZone(zone).toLocalDate()
        } else {
            null
        }
        var cursor = if (openingDayInRange == null) accountDao.balanceAt(account.id, firstMillis) ?: 0L else 0L
        val endExclusive = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val movements = accountDao.movementsBetween(account.id, maxOf(firstMillis, account.openingDate), endExclusive)
            .groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
        return (0 until days).map { offset ->
            val date = first.plusDays(offset.toLong())
            if (date == openingDayInRange) cursor += account.openingBalanceMinor
            movements[date].orEmpty().forEach { cursor += it.deltaMinor }
            date to cursor
        }
    }

    /**
     * P1 优化：用批量聚合替代逐账户 2N 次查询，无论账户数量多少固定 3 次 SQL 完成净资产曲线计算。
     */
    suspend fun netWorthHistory(
        days: Int = 30,
        today: LocalDate = LocalDate.now(),
    ): List<Pair<LocalDate, Long>> {
        if (days <= 0) return emptyList()
        val zone = ZoneId.systemDefault()
        val first = today.minusDays((days - 1).toLong())
        val active = accountDao.allNow().filter { !it.archived && it.includeInNetWorth }
        if (active.isEmpty()) return (0 until days).map { first.plusDays(it.toLong()) to 0L }

        val firstMillis = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val endExclusive = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val signsByAccount = active.associate { account ->
            account.id to if (account.type == AccountType.LIABILITY) -1L else 1L
        }
        val sumsBefore = loadMovementSumsBefore(
            accountIds = active.filter { it.openingDate < firstMillis }.map { it.id },
            beforeMillis = firstMillis,
        )
        val dayDeltas = HashMap<LocalDate, Long>()
        var runningTotal = 0L
        active.forEach { account ->
            val sign = signsByAccount.getValue(account.id)
            if (account.openingDate < firstMillis) {
                runningTotal += sign * (account.openingBalanceMinor + (sumsBefore[account.id] ?: 0L))
            } else {
                val openingDay = Instant.ofEpochMilli(account.openingDate).atZone(zone).toLocalDate()
                dayDeltas[openingDay] = (dayDeltas[openingDay] ?: 0L) + sign * account.openingBalanceMinor
            }
        }
        loadMovementsBetween(active.map { it.id }, firstMillis, endExclusive).forEach { movement ->
            val sign = signsByAccount[movement.accountId] ?: return@forEach
            val date = Instant.ofEpochMilli(movement.occurredAt).atZone(zone).toLocalDate()
            dayDeltas[date] = (dayDeltas[date] ?: 0L) + sign * movement.deltaMinor
        }
        return (0 until days).map { offset ->
            val date = first.plusDays(offset.toLong())
            runningTotal += dayDeltas[date] ?: 0L
            date to runningTotal
        }
    }

    suspend fun reconcileAccount(accountId: String, asOf: LocalDate): MochiRepository.AccountReconciliation? {
        val account = accountDao.byId(accountId)?.account ?: return null
        val zone = ZoneId.systemDefault()
        val end = asOf.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val movements = accountDao.movementSumBefore(accountId, end)
        val adjustments = accountDao.adjustmentSumBefore(accountId, end)
        val closing = accountDao.balanceAt(accountId, end) ?: return null
        return MochiRepository.AccountReconciliation(
            asOf, account.openingBalanceMinor, movements - adjustments, adjustments, closing,
        )
    }

    suspend fun updateAccountPreferences(
        accountId: String,
        hidden: Boolean,
        includeInNetWorth: Boolean,
        statementDay: Int,
        dueDay: Int,
    ) {
        val account = accountDao.byId(accountId) ?: error("账户不存在")
        require(statementDay in 0..28) { "账单日需在 1-28 日之间" }
        require(dueDay in 0..28) { "还款日需在 1-28 日之间" }
        accountDao.update(
            account.account.copy(
                hidden = hidden,
                includeInNetWorth = includeInNetWorth,
                statementDay = statementDay,
                dueDay = dueDay,
            ),
        )
    }

    suspend fun updateCreditLimit(accountId: String, limitMinor: Long) {
        accountDao.updateCreditLimit(accountId, limitMinor.coerceAtLeast(0L))
    }

    suspend fun moveAccount(accountId: String, delta: Int) = db.withTransaction {
        accountDao.byId(accountId) ?: error("账户不存在")
        val accounts = accountDao.allNow()
        val index = accounts.indexOfFirst { it.id == accountId }
        val target = if (index < 0) -1 else (index + delta).coerceIn(0, accounts.lastIndex)
        if (index >= 0 && target != index) {
            val reordered = accounts.toMutableList()
            val moved = reordered.removeAt(index)
            reordered.add(target, moved)
            reordered.forEachIndexed { idx, item -> accountDao.update(item.copy(sortOrder = idx)) }
        }
    }

    suspend fun creditCardCycle(accountId: String, today: LocalDate = LocalDate.now()): MochiRepository.CreditCardCycle? {
        val account = accountDao.byId(accountId) ?: return null
        val isActiveCycle = account.account.subtype == AccountType.CREDIT && account.account.statementDay > 0
        if (!isActiveCycle) return null
        val statementDay = account.account.statementDay.coerceIn(1, 28)
        val dueDay = account.account.dueDay.coerceIn(1, 28)
        val thisMonthStatement = today.withDayOfMonth(statementDay)
        val end = if (today.isAfter(thisMonthStatement)) thisMonthStatement.plusMonths(1) else thisMonthStatement
        val start = end.minusMonths(1).plusDays(1)
        val previousStart = start.minusMonths(1)
        val zone = ZoneId.systemDefault()
        suspend fun spend(from: LocalDate, to: LocalDate): Long = accountDao.movementSumInWindow(
            accountId = account.account.id,
            kind = "entry",
            start = from.atStartOfDay(zone).toInstant().toEpochMilli(),
            end = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        ).coerceAtLeast(0)
        return MochiRepository.CreditCardCycle(
            startDate = start,
            endDate = end,
            dueDate = end.plusMonths(1).withDayOfMonth(dueDay),
            spentMinor = spend(start, end),
            previousStatementMinor = spend(previousStart, start.minusDays(1)),
            balanceMinor = account.balanceMinor,
        )
    }

    suspend fun accountFlowTotals(accountId: String, from: Long, to: Long): Long =
        accountDao.movementSum(accountId, from, to)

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
    ) = db.withTransaction {
        require(title.isNotBlank()) { "请填写分期名称" }
        require(mode == "purchase" || mode == "statement") { "不支持的分期模式" }
        require(totalMinor > 0) { "分期总额必须大于 0" }
        require(periods in 1..120) { "期数需在 1-120 之间" }
        require(feeMinor >= 0) { "手续费不能为负" }
        validateInstallmentAccounts(accountId, creditAccountId)
        val now = System.currentTimeMillis()
        val purchaseEntryId = insertInstallmentPurchaseIfNeeded(
            ledgerId, mode, title, totalMinor, periods, startDate, creditAccountId, categoryId, now,
        )
        val planId = AccountingCore.newId("inst")
        installmentDao.insertPlan(
            InstallmentPlanEntity(
                id = planId,
                ledgerId = ledgerId,
                mode = mode,
                title = title.trim(),
                totalMinor = totalMinor,
                periods = periods,
                feeMinor = feeMinor,
                startDate = startDate,
                sourceEntryId = purchaseEntryId,
                createdAt = now,
                accountId = accountId,
                creditAccountId = creditAccountId,
                categoryId = categoryId,
            ),
        )
        installmentDao.insertItems(buildInstallmentItems(planId, totalMinor, feeMinor, periods, startDate, now))
        core.logOperation("installment", "创建分期「${title.trim()}」${periods} 期", null)
    }

    suspend fun installmentPlans(ledgerId: String): List<InstallmentPlanEntity> = installmentDao.plans(ledgerId)
    suspend fun installmentItems(planId: String): List<InstallmentItemEntity> = installmentDao.items(planId)

    suspend fun setInstallmentStatus(planId: String, status: String) {
        require(status in setOf("active", "completed", "cancelled")) { "分期状态不合法" }
        installmentDao.setStatus(planId, status)
    }

    suspend fun payInstallmentItem(
        planId: String,
        itemId: String,
        now: Long = System.currentTimeMillis(),
    ): String? = db.withTransaction {
        val plan = installmentDao.plan(planId) ?: error("分期计划不存在")
        require(plan.status != "cancelled") { "分期计划已取消" }
        val item = installmentDao.items(planId).firstOrNull { it.id == itemId } ?: error("分期期数不存在")
        if (item.entryId != null) return@withTransaction item.entryId
        val fromId = plan.accountId ?: return@withTransaction null
        val creditId = plan.creditAccountId ?: return@withTransaction null
        require(accountDao.byId(fromId) != null) { "还款账户不存在" }
        require(accountDao.byId(creditId) != null) { "信用卡账户不存在" }
        val transferId = core.insertEntryLocked(
            NewEntry(
                ledgerId = plan.ledgerId,
                type = EntryType.TRANSFER,
                amountMinor = item.amountMinor,
                primaryAccountId = fromId,
                counterAccountId = creditId,
                occurredAt = item.occurredAt,
                merchant = plan.title,
                note = "分期第 ${item.periodIndex + 1} 期 · 本金",
                source = EntrySource.MANUAL,
            ),
            now,
        )
        if (item.feeMinor > 0) {
            core.insertEntryLocked(
                NewEntry(
                    ledgerId = plan.ledgerId,
                    type = EntryType.EXPENSE,
                    amountMinor = item.feeMinor,
                    categoryId = core.resolveActiveCategory("cat-finance-cost-fee", plan.categoryId ?: "cat-other-expense-other"),
                    primaryAccountId = fromId,
                    occurredAt = item.occurredAt,
                    merchant = plan.title,
                    note = "分期第 ${item.periodIndex + 1} 期 · 手续费",
                    source = EntrySource.MANUAL,
                ),
                now,
            )
        }
        installmentDao.updateItem(item.copy(entryId = transferId))
        if (installmentDao.items(planId).all { it.entryId != null }) {
            installmentDao.setStatus(planId, "completed")
        }
        core.logOperation("installment", "分期还款：${plan.title} 第 ${item.periodIndex + 1} 期", transferId)
        transferId
    }

    suspend fun autoPayDueInstallments(today: LocalDate = LocalDate.now()): AutoPayResult {
        var paid = 0
        val failures = mutableListOf<AutoPayFailure>()
        val zone = ZoneId.systemDefault()
        for (item in installmentDao.unpaidItems()) {
            val plan = installmentDao.plan(item.planId)
            val due = Instant.ofEpochMilli(item.occurredAt).atZone(zone).toLocalDate()
            val canAutoPay = plan != null &&
                plan.status == "active" &&
                plan.accountId != null &&
                plan.creditAccountId != null &&
                !due.isAfter(today)
            if (canAutoPay && plan != null) {
                val result = suspendRunCatching { payInstallmentItem(plan.id, item.id) }
                if (result.isSuccess) {
                    paid++
                } else {
                    val reason = result.exceptionOrNull()?.message ?: "自动扣款失败"
                    core.logOperation("installment_error", "分期自动扣款失败「${plan.title}」第 ${item.periodIndex + 1} 期：$reason", null)
                    failures += AutoPayFailure(plan.id, item.id, plan.title, reason)
                }
            }
        }
        return AutoPayResult(paid, failures)
    }

    private suspend fun loadMovementSumsBefore(accountIds: List<String>, beforeMillis: Long): Map<String, Long> {
        if (accountIds.isEmpty()) return emptyMap()
        val result = HashMap<String, Long>(accountIds.size)
        accountIds.distinct().chunked(SQLITE_BIND_LIMIT).forEach { chunk ->
            accountDao.movementSumsBefore(chunk, beforeMillis).forEach { sum ->
                result[sum.accountId] = sum.totalMinor
            }
        }
        return result
    }

    private suspend fun loadMovementsBetween(
        accountIds: List<String>,
        start: Long,
        end: Long,
    ): List<AccountMovementEntity> {
        if (accountIds.isEmpty()) return emptyList()
        return accountIds.distinct().chunked(SQLITE_BIND_LIMIT).flatMap { chunk ->
            accountDao.movementsForAccountsBetween(chunk, start, end)
        }
    }

    private suspend fun validateInstallmentAccounts(accountId: String?, creditAccountId: String?) {
        if (accountId == null && creditAccountId == null) return
        require(accountId != null && creditAccountId != null) { "分期还款需要同时选择转出账户和信用卡账户" }
        require(accountId != creditAccountId) { "还款两端不能是同一账户" }
        require(accountDao.byId(accountId)?.account?.archived == false) { "还款账户不可用" }
        require(accountDao.byId(creditAccountId)?.account?.archived == false) { "信用卡账户不可用" }
    }

    private suspend fun insertInstallmentPurchaseIfNeeded(
        ledgerId: String,
        mode: String,
        title: String,
        totalMinor: Long,
        periods: Int,
        startDate: Long,
        creditAccountId: String?,
        categoryId: String?,
        now: Long,
    ): String? {
        if (mode != "purchase" || creditAccountId == null) return null
        val resolvedCat = categoryId ?: core.resolveActiveCategory("cat-other-expense-other", "cat-other-expense-other")
        return core.insertEntryLocked(
            NewEntry(
                ledgerId = ledgerId,
                type = EntryType.EXPENSE,
                amountMinor = totalMinor,
                categoryId = resolvedCat,
                primaryAccountId = creditAccountId,
                occurredAt = startDate,
                merchant = title.trim(),
                note = "分期购买 · 共 ${periods} 期",
                source = EntrySource.MANUAL,
            ),
            now,
        )
    }

    private fun buildInstallmentItems(
        planId: String,
        totalMinor: Long,
        feeMinor: Long,
        periods: Int,
        startDate: Long,
        now: Long,
    ): List<InstallmentItemEntity> {
        val base = totalMinor / periods
        val remainder = totalMinor % periods
        val feeBase = feeMinor / periods
        val feeRemainder = feeMinor % periods
        val zone = ZoneId.systemDefault()
        val startLocal = Instant.ofEpochMilli(startDate).atZone(zone).toLocalDate()
        return (0 until periods).map { index ->
            InstallmentItemEntity(
                id = AccountingCore.newId("inst_item"),
                planId = planId,
                periodIndex = index,
                amountMinor = base + if (index == 0) remainder else 0,
                feeMinor = feeBase + if (index == 0) feeRemainder else 0,
                occurredAt = startLocal.plusMonths(index.toLong()).atStartOfDay(zone).toInstant().toEpochMilli(),
                createdAt = now,
            )
        }
    }

    private companion object {
        const val SQLITE_BIND_LIMIT = 500
    }
}
