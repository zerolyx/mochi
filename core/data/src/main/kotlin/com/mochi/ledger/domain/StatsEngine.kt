package com.mochi.ledger.domain

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.math.BigDecimal
import kotlin.math.abs
import kotlin.math.roundToInt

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
                allocateNet(categoryShares.map { it.second }, net).forEachIndexed { index, amount ->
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
                    allocateNet(paymentShares.map { it.amountMinor }, net).forEachIndexed { index, amount ->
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
        categories: List<CategoryEntity>,
    ): Map<String?, Pair<Long, Long>> {
        val shares = EntryMeta.categoryShares(entry)
        if (shares.isEmpty()) return emptyMap()
        val netShares = if (entry.type == EntryType.EXPENSE) {
            allocateNet(shares.map { it.second }, (entry.amountMinor - refundCreditMinor).coerceAtLeast(0))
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

        val currentExpenseById = currentEntries
            .filter { it.type == EntryType.EXPENSE }
            .associateBy { it.id }
        val previousExpenseById = previousEntries
            .filter { it.type == EntryType.EXPENSE }
            .associateBy { it.id }

        val currentCredit = linkedRefundCredit(currentRefunds, currentExpenseById)
        val previousCredit = linkedRefundCredit(previousRefunds, previousExpenseById)

        val grossExpense = sumOf(currentEntries, EntryType.EXPENSE)
        val income = sumOf(currentEntries, EntryType.INCOME)
        val refunded = currentCredit.values.sum()
        val netExpense = (grossExpense - refunded).coerceAtLeast(0)

        val prevGrossExpense = sumOf(previousEntries, EntryType.EXPENSE)
        val prevIncome = sumOf(previousEntries, EntryType.INCOME)
        val prevRefunded = previousCredit.values.sum()
        val prevNetExpense = (prevGrossExpense - prevRefunded).coerceAtLeast(0)

        val unmatchedRefund = currentRefunds
            .filter {
                it.linkedEntryId == null ||
                    (it.linkedEntryId !in currentExpenseById && it.linkedEntryId !in input.knownExpenseIds)
            }
            .sumOf { it.amountMinor }

        val expenseKpi = KpiChange(netExpense, prevNetExpense)
        val incomeKpi = KpiChange(income, prevIncome)
        val netKpi = KpiChange(income - netExpense, prevIncome - prevNetExpense)
        val averageDaily = if (window.dayCount == 0) 0 else netExpense / window.dayCount

        val bucketList = buildBuckets(
            window = window,
            granularity = input.granularity,
            entries = currentEntries,
            refunds = currentRefunds,
            credit = currentCredit,
            zone = zone,
            weekStartMonday = input.weekStartMonday,
            monthStartDay = input.monthStartDay,
        )
        val categorySlices = buildCategories(
            entries = currentEntries,
            credit = currentCredit,
            categories = categories,
            incomeMode = false,
        )
        val merchantRows = buildMerchants(currentEntries, currentCredit)
        val previousCategorySlices = buildCategories(previousEntries, previousCredit, categories, incomeMode = false)
        val accountSlices = buildAccountSlices(currentEntries, currentCredit, input.accountNames)
        val tagSlices = buildTagSlices(currentEntries, currentCredit, input.entryTags)
        val calendar = buildCalendar(window, currentEntries + currentRefunds, currentCredit, zone)
        val weekdays = buildWeekdays(window, currentEntries, currentCredit, zone, input.weekStartMonday)
        val hours = buildHours(currentEntries, currentCredit, zone)
        val missingTime = currentEntries.count { !it.timeKnown }

        val sampleCount = currentEntries.count { it.type in EntryType.normal }
        val budget = input.budgetTotalMinor?.takeIf { it > 0 }?.let {
            BudgetProgress(
                totalMinor = it,
                spentMinor = netExpense,
                remainingMinor = it - netExpense,
                percent = if (it == 0L) 0.0 else netExpense.toDouble() / it * 100.0,
                over = netExpense > it,
            )
        }

        val insights = buildInsights(
            expense = netExpense,
            income = income,
            averageDaily = averageDaily,
            categories = categorySlices,
            previous = prevNetExpense,
            sampleCount = sampleCount,
            unmatchedRefund = unmatchedRefund,
        )

        return StatsResult(
            window = window,
            granularity = input.granularity,
            expense = expenseKpi,
            income = incomeKpi,
            net = netKpi,
            averageDailyMinor = averageDaily,
            buckets = bucketList,
            categories = categorySlices,
            merchants = merchantRows,
            calendarDays = calendar,
            weekdays = weekdays,
            hours = hours,
            insights = insights,
            refundedMinor = refunded,
            unmatchedRefundMinor = unmatchedRefund,
            sampleCount = sampleCount,
            missingTimeCount = missingTime,
            budget = budget,
            previousCategories = previousCategorySlices,
            accountSlices = accountSlices,
            tagSlices = tagSlices,
        )
    }

    /** 分类视图：支出用冲减退款后的净额；收入按普通收入。 */
    fun categorySlicesForIncome(input: StatsInput): List<CategorySlice> {
        val categories = input.categories.associateBy { it.id }
        val entries = input.entries.filter { inWindow(it.occurredAt, input.window, input.zone) }
        return buildCategories(entries, emptyMap(), categories, incomeMode = true)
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

    private fun buildBuckets(
        window: StatsWindow,
        granularity: Granularity,
        entries: List<EntryEntity>,
        refunds: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
        weekStartMonday: Boolean = true,
        monthStartDay: Int = 1,
    ): List<TrendBucket> {
        val starts = mutableListOf<LocalDate>()
        var cursor = window.start.bucketStart(granularity, weekStartMonday, monthStartDay)
        val last = window.endInclusive.bucketStart(granularity, weekStartMonday, monthStartDay)
        while (!cursor.isAfter(last)) {
            starts += cursor
            cursor = when (granularity) {
                Granularity.DAY -> cursor.plusDays(1)
                Granularity.WEEK -> cursor.plusWeeks(1)
                Granularity.MONTH -> cursor.plusMonths(1)
            }
        }
        val expense = mutableMapOf<LocalDate, Long>()
        val income = mutableMapOf<LocalDate, Long>()
        val expenseCounts = mutableMapOf<LocalDate, Int>()
        val incomeCounts = mutableMapOf<LocalDate, Int>()
        val refundCounts = mutableMapOf<LocalDate, Int>()
        entries.forEach { entry ->
            val date = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
            val key = date.bucketStart(granularity, weekStartMonday, monthStartDay)
            when (entry.type) {
                EntryType.EXPENSE -> {
                    expense[key] = (expense[key] ?: 0) + entry.amountMinor - (credit[entry.id] ?: 0)
                    expenseCounts[key] = (expenseCounts[key] ?: 0) + 1
                }
                EntryType.INCOME -> {
                    income[key] = (income[key] ?: 0) + entry.amountMinor
                    incomeCounts[key] = (incomeCounts[key] ?: 0) + 1
                }
                else -> Unit
            }
        }
        refunds.forEach { refund ->
            if (refund.type != EntryType.REFUND) return@forEach
            val date = Instant.ofEpochMilli(refund.occurredAt).atZone(zone).toLocalDate()
            val key = date.bucketStart(granularity, weekStartMonday, monthStartDay)
            refundCounts[key] = (refundCounts[key] ?: 0) + 1
        }
        return starts.map { start ->
            val key = start.bucketStart(granularity, weekStartMonday, monthStartDay)
            val e = (expense[key] ?: 0).coerceAtLeast(0)
            val i = income[key] ?: 0
            val expenseCount = expenseCounts[key] ?: 0
            val incomeCount = incomeCounts[key] ?: 0
            val refundCount = refundCounts[key] ?: 0
            TrendBucket(
                start = start,
                label = bucketLabel(start, granularity, window),
                expenseMinor = e,
                incomeMinor = i,
                count = expenseCount + incomeCount + refundCount,
                hasData = expenseCount + incomeCount + refundCount > 0,
                expenseCount = expenseCount,
                incomeCount = incomeCount,
                refundCount = refundCount,
            )
        }
    }

    private fun bucketLabel(start: LocalDate, granularity: Granularity, window: StatsWindow): String {
        val spansYears = window.start.year != window.endInclusive.year
        return when (granularity) {
            Granularity.DAY -> if (spansYears) "${start.year}/${start.monthValue}/${start.dayOfMonth}" else "${start.monthValue}/${start.dayOfMonth}"
            Granularity.WEEK -> {
                val visibleStart = maxOf(start, window.start)
                val visibleEnd = minOf(start.plusDays(6), window.endInclusive)
                val startLabel = if (spansYears) "${visibleStart.year}/${visibleStart.monthValue}/${visibleStart.dayOfMonth}"
                else "${visibleStart.monthValue}/${visibleStart.dayOfMonth}"
                if (visibleStart == visibleEnd) startLabel else {
                    val endLabel = if (spansYears || visibleStart.month != visibleEnd.month) {
                        "${visibleEnd.year}/${visibleEnd.monthValue}/${visibleEnd.dayOfMonth}"
                    } else "${visibleEnd.monthValue}/${visibleEnd.dayOfMonth}"
                    "$startLabel–$endLabel"
                }
            }
            Granularity.MONTH -> if (spansYears) "${start.year}/${start.monthValue}" else "${start.monthValue}月"
        }
    }

    private fun buildCategories(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        categories: Map<String, CategoryEntity>,
        incomeMode: Boolean,
    ): List<CategorySlice> {
        val targetType = if (incomeMode) EntryType.INCOME else EntryType.EXPENSE
        // 一级汇总：子分类金额并入父分类，明细层仍可按 id 下钻。
        fun topLevelId(id: String?): String? {
            if (id == null) return null
            val category = categories[id] ?: return id
            return category.parentId?.takeIf { categories.containsKey(it) } ?: id
        }
        val totals = mutableMapOf<String?, Long>()
        val entryIds = mutableMapOf<String?, MutableSet<String>>()
        entries.filter { it.type == targetType }.forEach { entry ->
            val netTotal = if (incomeMode) entry.amountMinor else (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (netTotal <= 0) return@forEach
            // 一单多分类：按拆分子项分配净额；退款同时按比例冲减各子项。
            val shares = EntryMeta.categoryShares(entry)
            val netShares = allocateNet(shares.map { it.second }, netTotal)
            shares.forEachIndexed { index, share ->
                val amount = netShares[index]
                if (amount <= 0) return@forEachIndexed
                val topId = topLevelId(share.first)
                totals[topId] = (totals[topId] ?: 0) + amount
                entryIds.getOrPut(topId) { mutableSetOf() } += entry.id
            }
        }
        val total = totals.values.sum()
        if (total <= 0) return emptyList()
        return totals.entries
            .sortedByDescending { it.value }
            .mapIndexed { index, (id, amount) ->
                val category = id?.let { categories[it] }
                val children = categories.values.count { it.parentId == id }
                val name = category?.name ?: "未分类"
                CategorySlice(
                    categoryId = id,
                    name = name,
                    path = if (children > 0) "$name · $children 个子类" else name,
                    amountMinor = amount,
                    count = entryIds[id]?.size ?: 0,
                    percent = amount.toDouble() / total,
                    colorIndex = index,
                )
            }
    }

    /** 把净额按原分摊比例分配，尾差给最后一项，保证合计精确等于 netTotal。 */
    private fun allocateNet(shares: List<Long>, netTotal: Long): List<Long> {
        if (shares.isEmpty()) return emptyList()
        val sum = shares.sum()
        if (sum <= 0) return shares.map { 0L }
        if (shares.size == 1) return listOf(netTotal)
        val allocated = shares.map { share ->
            BigDecimal(share).multiply(BigDecimal(netTotal))
                .divide(BigDecimal(sum), 0, java.math.RoundingMode.DOWN)
                .toLong()
        }.toMutableList()
        var remainder = netTotal - allocated.sum()
        var index = allocated.lastIndex
        while (remainder > 0 && index >= 0) {
            allocated[index] += 1
            remainder--
            index--
        }
        return allocated
    }

    private fun buildAccountSlices(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        accountNames: Map<String, String>,
    ): List<AccountSlice> {
        val totals = mutableMapOf<String?, Long>()
        val counts = mutableMapOf<String?, Int>()
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val net = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (net <= 0) return@forEach
            val payments = EntryMeta.payments(entry.paymentsJson)
            if (payments.isNotEmpty()) {
                // 合付：按原分摊比例把净额分回各账户，保证账户切片合计 = 支出 KPI（直接加毛额会虚高）。
                allocateNet(payments.map { it.amountMinor }, net).forEachIndexed { index, amount ->
                    val accountId = payments[index].accountId
                    if (amount <= 0) return@forEachIndexed
                    totals[accountId] = (totals[accountId] ?: 0) + amount
                    counts[accountId] = (counts[accountId] ?: 0) + 1
                }
            } else {
                totals[entry.primaryAccountId] = (totals[entry.primaryAccountId] ?: 0) + net
                counts[entry.primaryAccountId] = (counts[entry.primaryAccountId] ?: 0) + 1
            }
        }
        return totals.entries.sortedByDescending { it.value }.map { (id, amount) ->
            AccountSlice(id, id?.let { accountNames[it] } ?: "未指定账户", amount, counts[id] ?: 0)
        }
    }

    private fun buildTagSlices(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        entryTags: Map<String, List<String>>,
    ): List<TagSlice> {
        val totals = mutableMapOf<String, Long>()
        val counts = mutableMapOf<String, Int>()
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val net = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (net <= 0) return@forEach
            val tags = entryTags[entry.id].orEmpty().filter { it.isNotBlank() }.distinct()
            if (tags.isEmpty()) return@forEach
            val share = net / tags.size
            var remainder = net - share * tags.size
            tags.forEach { tag ->
                val amount = share + if (remainder > 0) 1 else 0
                if (remainder > 0) remainder--
                totals[tag] = (totals[tag] ?: 0) + amount
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        return totals.entries.sortedByDescending { it.value }
            .map { (name, amount) -> TagSlice(name, amount, counts[name] ?: 0) }
    }

    private fun buildMerchants(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
    ): List<MerchantRow> {        val totals = mutableMapOf<String, Long>()
        val counts = mutableMapOf<String, Int>()
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val amount = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (amount <= 0) return@forEach
            val key = entry.merchant
            totals[key] = (totals[key] ?: 0) + amount
            counts[key] = (counts[key] ?: 0) + 1
        }
        // 先保留完整候选集，排序交给界面选择的指标；未填写商户用展示名，但匹配键仍为空串。
        return totals.entries
            .sortedByDescending { it.value }
            .map { (merchant, amount) ->
                val count = counts[merchant] ?: 1
                MerchantRow(
                    merchant = merchant,
                    displayName = merchant.ifBlank { "未填写商户" },
                    amountMinor = amount,
                    count = count,
                    averageMinor = amount / count,
                )
            }
    }

    private fun buildCalendar(
        window: StatsWindow,
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
    ): List<CalendarDay> {
        // 覆盖范围内涉及的每一个自然月；范围之外的格子保留但标记 inRange=false。
        val firstMonth = YearMonth.from(window.start)
        val lastMonth = YearMonth.from(window.endInclusive)
        val firstDay = firstMonth.atDay(1)
        val lastDay = lastMonth.atEndOfMonth()
        val byDate = mutableMapOf<LocalDate, Pair<Long, Long>>()
        val counts = mutableMapOf<LocalDate, Int>()
        val recorded = mutableSetOf<LocalDate>()
        entries.forEach { entry ->
            val date = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
            if (date.isBefore(firstDay) || date.isAfter(lastDay)) return@forEach
            if (date.isBefore(window.start) || date.isAfter(window.endInclusive)) return@forEach
            recorded += date
            when (entry.type) {
                EntryType.EXPENSE -> {
                    val (e, i) = byDate[date] ?: (0L to 0L)
                    byDate[date] = (e + entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0) to i
                    counts[date] = (counts[date] ?: 0) + 1
                }
                EntryType.INCOME -> {
                    val (e, i) = byDate[date] ?: (0L to 0L)
                    byDate[date] = e to (i + entry.amountMinor)
                    counts[date] = (counts[date] ?: 0) + 1
                }
                else -> Unit
            }
        }
        val max = byDate.values.maxOfOrNull { it.first } ?: 0L
        return generateSequence(firstDay) { it.plusDays(1) }
            .takeWhile { !it.isAfter(lastDay) }
            .map { date ->
                val inRange = !date.isBefore(window.start) && !date.isAfter(window.endInclusive)
                val (expense, income) = byDate[date] ?: (0L to 0L)
                val level = when {
                    expense <= 0 -> 0
                    max <= 0 -> 0
                    else -> {
                        val ratio = expense.toDouble() / max
                        when {
                            ratio <= 0.25 -> 1
                            ratio <= 0.5 -> 2
                            ratio <= 0.75 -> 3
                            else -> 4
                        }
                    }
                }
                CalendarDay(
                    date = date,
                    expenseMinor = if (inRange) expense else 0L,
                    incomeMinor = if (inRange) income else 0L,
                    count = if (inRange) counts[date] ?: 0 else 0,
                    recorded = inRange && date in recorded,
                    level = level,
                    inRange = inRange,
                )
            }
            .toList()
    }

    private fun buildWeekdays(
        window: StatsWindow,
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
        weekStartMonday: Boolean = true,
    ): List<WeekdayRow> {
        val totals = mutableMapOf<DayOfWeek, Long>()
        var cursor = window.start
        val days = mutableMapOf<DayOfWeek, Int>()
        while (!cursor.isAfter(window.endInclusive)) {
            days[cursor.dayOfWeek] = (days[cursor.dayOfWeek] ?: 0) + 1
            cursor = cursor.plusDays(1)
        }
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val date = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
            val amount = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (amount > 0) totals[date.dayOfWeek] = (totals[date.dayOfWeek] ?: 0) + amount
        }
        val order = if (weekStartMonday) {
            listOf(
                DayOfWeek.MONDAY to "周一",
                DayOfWeek.TUESDAY to "周二",
                DayOfWeek.WEDNESDAY to "周三",
                DayOfWeek.THURSDAY to "周四",
                DayOfWeek.FRIDAY to "周五",
                DayOfWeek.SATURDAY to "周六",
                DayOfWeek.SUNDAY to "周日",
            )
        } else {
            listOf(
                DayOfWeek.SUNDAY to "周日",
                DayOfWeek.MONDAY to "周一",
                DayOfWeek.TUESDAY to "周二",
                DayOfWeek.WEDNESDAY to "周三",
                DayOfWeek.THURSDAY to "周四",
                DayOfWeek.FRIDAY to "周五",
                DayOfWeek.SATURDAY to "周六",
            )
        }
        return order.map { (day, label) ->
            val total = totals[day] ?: 0
            val count = (days[day] ?: 0).coerceAtLeast(1)
            WeekdayRow(day, label, total, days[day] ?: 0, total / count)
        }
    }

    private fun buildHours(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
    ): List<HourRow> {
        val amounts = LongArray(24)
        val counts = IntArray(24)
        entries.filter { it.type == EntryType.EXPENSE && it.timeKnown }.forEach { entry ->
            val hour = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).hour
            if (hour in 0..23) {
                amounts[hour] += (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
                counts[hour] += 1
            }
        }
        return (0..23).map { HourRow(it, amounts[it], counts[it]) }
    }

    private fun buildInsights(
        expense: Long,
        income: Long,
        averageDaily: Long,
        categories: List<CategorySlice>,
        previous: Long,
        sampleCount: Int,
        unmatchedRefund: Long,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        val top = categories.firstOrNull()
        if (top != null) {
            out += Insight(
                title = "${top.name}是主要支出项",
                body = "占本期支出的 ${(top.percent * 100).roundToInt()}%，合计 ${Money.formatMinor(top.amountMinor)}。",
            )
        }
        if (expense > 0 || income > 0) {
            out += Insight(
                title = "日均支出 ${Money.formatMinor(averageDaily)}",
                body = "按所选范围的自然日计算；本期收入 ${Money.formatMinor(income)}，结余 ${Money.formatMinor(income - expense)}。",
            )
        }
        if (categories.size >= 3) {
            val top3 = categories.take(3).sumOf { it.amountMinor }
            if (expense > 0) {
                out += Insight(
                    title = "Top 3 类别占 ${(top3 * 100.0 / expense).roundToInt()}%",
                    body = "先看高频类别，再决定预算要不要挪额度。",
                )
            }
        }
        if (previous > 0) {
            val diff = expense - previous
            val pct = diff * 100.0 / previous
            out += Insight(
                title = if (diff >= 0) "支出比上一周期增加" else "支出比上一周期减少",
                body = "变化约 ${Money.formatMinor(abs(diff))}（${"%+.1f".format(pct)}%）。正式口径按同长度周期比较。",
            )
        }
        if (unmatchedRefund > 0) {
            out += Insight(
                title = "有 ${Money.formatMinor(unmatchedRefund)} 退款待匹配",
                body = "这笔退款没有关联本期原支出，未被静默冲减；可在交易详情里关联原单。",
            )
        }
        if (sampleCount in 1..4) {
            out += Insight(
                title = "本期只有 $sampleCount 笔记录",
                body = "样本较少，趋势和占比可能不稳定；继续记账后再看更可靠。",
            )
        }
        return out
    }
}
