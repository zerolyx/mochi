package com.mochi.ledger.domain

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

data class KpiChange(
    val currentMinor: Long,
    val previousMinor: Long,
) {
    val deltaMinor: Long get() = currentMinor - previousMinor
    val percent: Double? get() = if (previousMinor == 0L) null else deltaMinor.toDouble() / abs(previousMinor) * 100.0
}

data class TrendBucket(
    val start: LocalDate,
    val label: String,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val count: Int,
    val hasData: Boolean,
    val expenseCount: Int = 0,
    val incomeCount: Int = 0,
    val refundCount: Int = 0,
)

data class CategorySlice(
    val categoryId: String?,
    val name: String,
    val path: String,
    val amountMinor: Long,
    val count: Int,
    val percent: Double,
    val colorIndex: Int,
)

enum class ContributionDimension {
    OVERALL,
    CATEGORY,
    ACCOUNT,
    MERCHANT,
}

/** One bill's allocated value in a statistical dimension. Repeated dimensions never form a cross product. */
data class StatsContribution(
    val entryId: String,
    val entryType: String,
    val occurredAt: Long,
    val dimension: ContributionDimension,
    val key: String?,
    val grossMinor: Long,
    val refundMinor: Long,
) {
    val netMinor: Long get() = (grossMinor - refundMinor).coerceAtLeast(0)
}

data class MerchantRow(
    /** 原始商户值，也作为下钻匹配键；空字符串表示未填写商户。 */
    val merchant: String,
    /** 展示名：空商户显示为「未填写商户」，但匹配仍使用原始空值。 */
    val displayName: String,
    val amountMinor: Long,
    val count: Int,
    val averageMinor: Long,
)

data class CalendarDay(
    val date: LocalDate,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val count: Int,
    val recorded: Boolean,
    val level: Int,
    /** 是否落在当前统计范围内；范围外的格子只用于补足整月布局。 */
    val inRange: Boolean = true,
)

data class WeekdayRow(
    val day: DayOfWeek,
    val label: String,
    val totalMinor: Long,
    val days: Int,
    val averageMinor: Long,
)

data class HourRow(
    val hour: Int,
    val amountMinor: Long,
    val count: Int,
)

data class BudgetProgress(
    val totalMinor: Long,
    val spentMinor: Long,
    val remainingMinor: Long,
    val percent: Double,
    val over: Boolean,
)

data class Insight(
    val title: String,
    val body: String,
)

data class AccountSlice(
    val accountId: String?,
    val name: String,
    val amountMinor: Long,
    val count: Int,
)

data class TagSlice(
    val name: String,
    val amountMinor: Long,
    val count: Int,
)

data class StatsResult(
    val window: StatsWindow,
    val granularity: Granularity,
    val expense: KpiChange,
    val income: KpiChange,
    val net: KpiChange,
    val averageDailyMinor: Long,
    val buckets: List<TrendBucket>,
    val categories: List<CategorySlice>,
    val merchants: List<MerchantRow>,
    val calendarDays: List<CalendarDay>,
    val weekdays: List<WeekdayRow>,
    val hours: List<HourRow>,
    val insights: List<Insight>,
    /** 本期退款中已关联本期原支出的金额。 */
    val refundedMinor: Long,
    /** 本期退款中未关联原支出或原支出不在本期的金额，只提示，不静默冲减。 */
    val unmatchedRefundMinor: Long,
    val sampleCount: Int,
    val missingTimeCount: Int,
    val budget: BudgetProgress?,
    val previousCategories: List<CategorySlice> = emptyList(),
    val accountSlices: List<AccountSlice> = emptyList(),
    val tagSlices: List<TagSlice> = emptyList(),
) {
    val hasData: Boolean get() = sampleCount > 0
}

data class StatsInput(
    val window: StatsWindow,
    val granularity: Granularity,
    val entries: List<EntryEntity>,
    val previousEntries: List<EntryEntity>,
    val refunds: List<EntryEntity>,
    val categories: List<CategoryEntity>,
    val budgetTotalMinor: Long? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
    val accountNames: Map<String, String> = emptyMap(),
    val entryTags: Map<String, List<String>> = emptyMap(),
    /** IDs of known expenses outside the comparison windows, used to distinguish old-linked refunds. */
    val knownExpenseIds: Set<String> = emptySet(),
    val weekStartMonday: Boolean = true,
    val monthStartDay: Int = 1,
)

/**
 * 统计只读交易，不读资产余额。转账、借入/借出本金、报销到账不进普通收支；
 * 退款按「本期退款 + 本期原支出」冲减，关联往期或未关联的退款单列提示。
 */
object StatsEngine {
    /**
     * Allocates each ordinary bill and its linked refunds across a single dimension at a time.
     * Callers can use the same rows for ranking and drilldown without attributing a split payment
     * to an unrelated category or counting one source bill more than once.
     */
    fun contributions(
        entries: List<EntryEntity>,
        refunds: List<EntryEntity>,
        categories: List<CategoryEntity>,
    ): List<StatsContribution> {
        val expenses = entries.filter { it.type == EntryType.EXPENSE }
        val credit = linkedRefundCreditFor(expenses, refunds)
        val categoryById = categories.associateBy { it.id }
        val result = mutableListOf<StatsContribution>()

        entries.filter { it.type == EntryType.EXPENSE || it.type == EntryType.INCOME }.forEach { entry ->
            val expenseCredit = if (entry.type == EntryType.EXPENSE) credit[entry.id] ?: 0 else 0
            val gross = entry.amountMinor
            val net = (gross - expenseCredit).coerceAtLeast(0)
            result += StatsContribution(
                entry.id,
                entry.type,
                entry.occurredAt,
                ContributionDimension.OVERALL,
                null,
                gross,
                expenseCredit,
            )
            result += StatsContribution(
                entry.id,
                entry.type,
                entry.occurredAt,
                ContributionDimension.MERCHANT,
                entry.merchant,
                gross,
                expenseCredit,
            )

            if (entry.type == EntryType.EXPENSE) {
                val categoryShares = EntryMeta.categoryShares(entry)
                StatsDetailBuilders.allocateNet(categoryShares.map { it.second }, net).forEachIndexed { index, amount ->
                    val categoryId = categoryShares[index].first
                    val category = categoryId?.let(categoryById::get)
                    val topLevelId = category?.parentId?.takeIf(categoryById::containsKey) ?: categoryId
                    val originalShare = categoryShares[index].second
                    val refundShare = (originalShare - amount).coerceAtLeast(0)
                    result += StatsContribution(
                        entry.id,
                        entry.type,
                        entry.occurredAt,
                        ContributionDimension.CATEGORY,
                        topLevelId,
                        originalShare,
                        refundShare,
                    )
                }

                val paymentShares = EntryMeta.payments(entry.paymentsJson)
                if (paymentShares.isEmpty()) {
                    result += StatsContribution(
                        entry.id,
                        entry.type,
                        entry.occurredAt,
                        ContributionDimension.ACCOUNT,
                        entry.primaryAccountId,
                        gross,
                        expenseCredit,
                    )
                } else {
                    StatsDetailBuilders.allocateNet(paymentShares.map { it.amountMinor }, net).forEachIndexed { index, amount ->
                        val payment = paymentShares[index]
                        result += StatsContribution(
                            entry.id,
                            entry.type,
                            entry.occurredAt,
                            ContributionDimension.ACCOUNT,
                            payment.accountId,
                            payment.amountMinor,
                            (payment.amountMinor - amount).coerceAtLeast(0),
                        )
                    }
                }
            } else {
                val categoryShares = EntryMeta.categoryShares(entry)
                categoryShares.forEach { (categoryId, amount) ->
                    val category = categoryId?.let(categoryById::get)
                    val topLevelId = category?.parentId?.takeIf(categoryById::containsKey) ?: categoryId
                    result += StatsContribution(
                        entry.id,
                        entry.type,
                        entry.occurredAt,
                        ContributionDimension.CATEGORY,
                        topLevelId,
                        amount,
                        0,
                    )
                }
            }
        }
        return result
    }

    /** Returns each original category's gross and refund-adjusted share for one expense. */
    fun categoryBreakdown(
        entry: EntryEntity,
        refundCreditMinor: Long,
        @Suppress("UnusedParameter") categories: List<CategoryEntity>,
    ): Map<String?, Pair<Long, Long>> {
        val shares = EntryMeta.categoryShares(entry)
        if (shares.isEmpty()) return emptyMap()
        val netShares = if (entry.type == EntryType.EXPENSE) {
            StatsDetailBuilders.allocateNet(shares.map { it.second }, (entry.amountMinor - refundCreditMinor).coerceAtLeast(0))
        } else {
            shares.map { it.second }
        }
        return buildMap {
            shares.forEachIndexed { index, (categoryId, gross) ->
                val (grossSoFar, netSoFar) = get(categoryId) ?: (0L to 0L)
                put(categoryId, (grossSoFar + gross) to (netSoFar + netShares[index]))
            }
        }
    }

    fun analyze(input: StatsInput): StatsResult {
        val zone = input.zone
        val window = input.window
        val categories = input.categories.associateBy { it.id }

        val currentEntries = input.entries.filter { inWindow(it.occurredAt, window, zone) }
        val previousEntries = input.previousEntries.filter { inWindow(it.occurredAt, window, zone, previous = true) }
        val currentRefunds = input.refunds.filter {
            it.type == EntryType.REFUND && inWindow(it.occurredAt, window, zone)
        }
        val previousRefunds = input.refunds.filter {
            it.type == EntryType.REFUND && inWindow(it.occurredAt, window, zone, previous = true)
        }

        val currentExpenseById = currentEntries.filter { it.type == EntryType.EXPENSE }.associateBy { it.id }
        val previousExpenseById = previousEntries.filter { it.type == EntryType.EXPENSE }.associateBy { it.id }

        val currentCredit = linkedRefundCredit(currentRefunds, currentExpenseById)
        val previousCredit = linkedRefundCredit(previousRefunds, previousExpenseById)

        val grossExpense = sumOf(currentEntries, EntryType.EXPENSE)
        val income = sumOf(currentEntries, EntryType.INCOME)
        val refunded = currentCredit.values.sum()
        val netExpense = (grossExpense - refunded).coerceAtLeast(0)

        val prevGrossExpense = sumOf(previousEntries, EntryType.EXPENSE)
        val prevIncome = sumOf(previousEntries, EntryType.INCOME)
        val prevNetExpense = (prevGrossExpense - previousCredit.values.sum()).coerceAtLeast(0)

        val unmatchedRefund = currentRefunds
            .filter {
                it.linkedEntryId == null ||
                    (it.linkedEntryId !in currentExpenseById && it.linkedEntryId !in input.knownExpenseIds)
            }
            .sumOf { it.amountMinor }

        val averageDaily = if (window.dayCount == 0) 0 else netExpense / window.dayCount
        val categorySlices = StatsDetailBuilders.buildCategories(currentEntries, currentCredit, categories, incomeMode = false)
        val sampleCount = currentEntries.count { it.type in EntryType.normal }
        val budget = input.budgetTotalMinor?.takeIf { it > 0 }?.let {
            BudgetProgress(
                totalMinor = it,
                spentMinor = netExpense,
                remainingMinor = it - netExpense,
                percent = netExpense.toDouble() / it * 100.0,
                over = netExpense > it,
            )
        }

        return StatsResult(
            window = window,
            granularity = input.granularity,
            expense = KpiChange(netExpense, prevNetExpense),
            income = KpiChange(income, prevIncome),
            net = KpiChange(income - netExpense, prevIncome - prevNetExpense),
            averageDailyMinor = averageDaily,
            buckets = StatsDetailBuilders.buildBuckets(
                window = window,
                granularity = input.granularity,
                entries = currentEntries,
                refunds = currentRefunds,
                credit = currentCredit,
                zone = zone,
                weekStartMonday = input.weekStartMonday,
                monthStartDay = input.monthStartDay,
            ),
            categories = categorySlices,
            merchants = StatsDetailBuilders.buildMerchants(currentEntries, currentCredit),
            calendarDays = StatsDetailBuilders.buildCalendar(window, currentEntries + currentRefunds, currentCredit, zone),
            weekdays = StatsDetailBuilders.buildWeekdays(window, currentEntries, currentCredit, zone, input.weekStartMonday),
            hours = StatsDetailBuilders.buildHours(currentEntries, currentCredit, zone),
            insights = StatsDetailBuilders.buildInsights(
                expense = netExpense,
                income = income,
                averageDaily = averageDaily,
                categories = categorySlices,
                previous = prevNetExpense,
                sampleCount = sampleCount,
                unmatchedRefund = unmatchedRefund,
            ),
            refundedMinor = refunded,
            unmatchedRefundMinor = unmatchedRefund,
            sampleCount = sampleCount,
            missingTimeCount = currentEntries.count { !it.timeKnown },
            budget = budget,
            previousCategories = StatsDetailBuilders.buildCategories(previousEntries, previousCredit, categories, incomeMode = false),
            accountSlices = StatsDetailBuilders.buildAccountSlices(currentEntries, currentCredit, input.accountNames),
            tagSlices = StatsDetailBuilders.buildTagSlices(currentEntries, currentCredit, input.entryTags),
        )
    }

    /** 分类视图：支出用冲减退款后的净额；收入按普通收入。 */
    fun categorySlicesForIncome(input: StatsInput): List<CategorySlice> {
        val categories = input.categories.associateBy { it.id }
        val entries = input.entries.filter { inWindow(it.occurredAt, input.window, input.zone) }
        return StatsDetailBuilders.buildCategories(entries, emptyMap(), categories, incomeMode = true)
    }

    private fun inWindow(
        millis: Long,
        window: StatsWindow,
        zone: ZoneId,
        previous: Boolean = false,
    ): Boolean {
        val date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        return if (previous) {
            !date.isBefore(window.previousStart) && !date.isAfter(window.previousEndInclusive)
        } else {
            !date.isBefore(window.start) && !date.isAfter(window.endInclusive)
        }
    }

    private fun sumOf(entries: List<EntryEntity>, type: String): Long =
        entries.filter { it.type == type }.sumOf { it.amountMinor }

    private fun linkedRefundCredit(
        refunds: List<EntryEntity>,
        expenses: Map<String, EntryEntity>,
    ): Map<String, Long> = linkedRefundCreditFor(expenses.values.toList(), refunds)

    /** 退款冲减：只认关联到当前集合内原支出的退款，且累计不超过原额。 */
    fun linkedRefundCreditFor(
        expenses: List<EntryEntity>,
        refunds: List<EntryEntity>,
    ): Map<String, Long> {
        val expenseById = expenses.filter { it.type == EntryType.EXPENSE }.associateBy { it.id }
        val credit = mutableMapOf<String, Long>()
        refunds.filter { it.type == EntryType.REFUND }.forEach { refund ->
            val originalId = refund.linkedEntryId ?: return@forEach
            val original = expenseById[originalId] ?: return@forEach
            val already = credit[originalId] ?: 0L
            val room = (original.amountMinor - already).coerceAtLeast(0)
            if (room > 0) credit[originalId] = already + minOf(room, refund.amountMinor)
        }
        return credit
    }
}
