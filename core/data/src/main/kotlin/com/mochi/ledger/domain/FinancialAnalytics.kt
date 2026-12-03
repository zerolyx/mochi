package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class SavingsGrade {
    STRONG,
    HEALTHY,
    TIGHT,
    DEFICIT,
    NO_INCOME,
}

data class FinancialHealthMetrics(
    val savingsRatePercent: Double?,
    val savingsGrade: SavingsGrade,
    val elapsedDays: Int,
    val totalPeriodDays: Int,
    val remainingDays: Int,
    val isOngoingPeriod: Boolean,
    val projectedExpenseMinor: Long?,
    val projectedNetMinor: Long?,
    val dailyBudgetQuotaMinor: Long?,
    val mtdPreviousExpenseMinor: Long?,
)

data class PacingPoint(
    val label: String,
    val date: LocalDate,
    val currentCumulativeMinor: Long,
    val previousCumulativeMinor: Long?,
    val budgetGuideMinor: Long?,
)

data class ExpenseStructureMetrics(
    val fixedMinor: Long,
    val discretionaryMinor: Long,
    val fixedCount: Int,
    val discretionaryCount: Int,
) {
    val totalMinor: Long get() = fixedMinor + discretionaryMinor
    val fixedShare: Float get() = if (totalMinor <= 0L) 0f else (fixedMinor.toFloat() / totalMinor).coerceIn(0f, 1f)
    val discretionaryShare: Float get() = if (totalMinor <= 0L) 0f else (discretionaryMinor.toFloat() / totalMinor).coerceIn(0f, 1f)
}

data class CategoryVariance(
    val slice: CategorySlice,
    val previousMinor: Long,
    val deltaMinor: Long,
    val deltaPercent: Double?,
)

data class SubcategorySlice(
    val categoryId: String?,
    val parentId: String?,
    val name: String,
    val parentName: String?,
    val iconKey: String?,
    val amountMinor: Long,
    val count: Int,
    val percent: Double,
)

data class WeekdayWeekendStats(
    val weekdayAvgMinor: Long,
    val weekendAvgMinor: Long,
    val weekendDeltaPercent: Double?,
    val peakDayLabel: String?,
    val peakDayAvgMinor: Long,
)

data class ChannelAttribution(
    val assetMinor: Long,
    val creditMinor: Long,
    val unassignedMinor: Long,
    val totalMinor: Long,
    val creditShare: Float,
    val assetShare: Float,
    val topChannelName: String?,
    val topChannelShare: Float,
)

data class TicketBucket(
    val label: String,
    val subLabel: String,
    val minMinor: Long?,
    val maxMinor: Long?,
    val count: Int,
    val totalMinor: Long,
    val amountShare: Float,
    val countShare: Float,
)

data class TimeSlotSlice(
    val label: String,
    val rangeLabel: String,
    val amountMinor: Long,
    val count: Int,
    val averageMinor: Long,
    val share: Float,
)

data class QuarterlyRow(
    val quarter: Int,
    val label: String,
    val incomeMinor: Long,
    val expenseMinor: Long,
    val netMinor: Long,
    val savingsRatePercent: Double?,
    val start: LocalDate,
    val endInclusive: LocalDate,
)

data class SpendingVelocity(
    val activeDays: Int,
    val totalDays: Int,
    val activeDayAvgMinor: Long,
    val discretionaryDailyAvgMinor: Long,
    val avgTicketMinor: Long,
    val peakDay: Pair<LocalDate, Long>?,
)

data class OutlierAnalysis(
    val outlierIds: Set<String>,
    val outlierMinor: Long,
    val regularExpenseMinor: Long,
    val regularDailyAvgMinor: Long,
    val medianTicketMinor: Long,
)

data class IncomeComposition(
    val earnedMinor: Long,
    val allowanceMinor: Long,
    val aaAndGiftMinor: Long,
    val otherMinor: Long,
    val totalMinor: Long,
    val dominantPassiveSupport: Boolean,
)

data class AaOffsetSummary(
    val matchedExpenseCount: Int,
    val estimatedOffsetMinor: Long,
    val estimatedRealExpenseMinor: Long,
    val matchedExpenseIds: Set<String> = emptySet(),
    val matchedIncomeIds: Set<String> = emptySet(),
)

data class RecurringPattern(
    val merchant: String,
    val count: Int,
    val monthCount: Int,
    val totalMinor: Long,
    val avgTicketMinor: Long,
    val estimatedMonthlyMinor: Long,
    val categoryName: String?,
    val isFixedAmount: Boolean = false,
)

/**
 * 专业个人财务分析计算层：纯函数实现，不接触 UI 与数据库。
 * 涵盖储蓄率评级、预算日均配额、累计消耗斜率、固定/弹性结构拆解、
 * 分类环比归因、二级展开、工作日/周末消费差异与支付渠道占比。
 */
object FinancialAnalytics {
    private val FIXED_PARENT_IDS = setOf("cat-home", "cat-sub")
    private val FIXED_CATEGORY_IDS = setOf("cat-home-rent", "cat-home-utility")

    fun isFixedExpenseCategory(category: CategoryEntity?, source: String): Boolean {
        if (source == EntrySource.RECURRING) return true
        if (category == null) return false
        return category.id in FIXED_CATEGORY_IDS ||
            category.id in FIXED_PARENT_IDS ||
            category.parentId in FIXED_PARENT_IDS
    }

    fun computeHealth(
        data: StatsResult,
        rangeType: StatsRangeType,
        previousBuckets: List<TrendBucket> = emptyList(),
        today: LocalDate = LocalDate.now(),
    ): FinancialHealthMetrics {
        val income = data.income.currentMinor
        val expense = data.expense.currentMinor
        val savingsRatePercent = if (income > 0L) {
            (income - expense).toDouble() / income.toDouble() * 100.0
        } else {
            null
        }
        val savingsGrade = when {
            savingsRatePercent == null -> SavingsGrade.NO_INCOME
            savingsRatePercent < 0.0 -> SavingsGrade.DEFICIT
            savingsRatePercent < 15.0 -> SavingsGrade.TIGHT
            savingsRatePercent < 30.0 -> SavingsGrade.HEALTHY
            else -> SavingsGrade.STRONG
        }

        val window = data.window
        val totalPeriodDays = when (rangeType) {
            StatsRangeType.THIS_MONTH -> YearMonth.from(window.start).lengthOfMonth()
            StatsRangeType.THIS_WEEK -> 7
            StatsRangeType.THIS_YEAR -> window.start.lengthOfYear()
            else -> window.dayCount.coerceAtLeast(1)
        }
        val periodEnd = when (rangeType) {
            StatsRangeType.THIS_MONTH -> YearMonth.from(window.start).atEndOfMonth()
            StatsRangeType.THIS_WEEK -> window.start.plusDays(6)
            StatsRangeType.THIS_YEAR -> LocalDate.of(window.start.year, 12, 31)
            else -> window.endInclusive
        }
        val containsToday = !today.isBefore(window.start) && !today.isAfter(periodEnd)
        val elapsedDays = window.dayCount.coerceIn(1, totalPeriodDays.coerceAtLeast(1))
        val remainingDays = if (containsToday) (totalPeriodDays - elapsedDays).coerceAtLeast(0) else 0
        val isOngoing = containsToday && remainingDays > 0

        val projectedExpenseMinor = if (isOngoing && expense > 0L) {
            (expense.toDouble() / elapsedDays.toDouble() * totalPeriodDays.toDouble()).roundToLong()
        } else {
            null
        }
        val projectedNetMinor = if (projectedExpenseMinor != null && income > 0L) {
            income - projectedExpenseMinor
        } else {
            null
        }
        val dailyBudgetQuotaMinor = if (isOngoing && remainingDays > 0 && data.budget != null && !data.budget.over) {
            data.budget.remainingMinor / remainingDays
        } else {
            null
        }
        val mtdPreviousExpenseMinor = if (isOngoing && previousBuckets.isNotEmpty() && data.buckets.isNotEmpty()) {
            previousBuckets.take(data.buckets.size).sumOf { it.expenseMinor }
        } else {
            null
        }

        return FinancialHealthMetrics(
            savingsRatePercent = savingsRatePercent,
            savingsGrade = savingsGrade,
            elapsedDays = elapsedDays,
            totalPeriodDays = totalPeriodDays,
            remainingDays = remainingDays,
            isOngoingPeriod = isOngoing,
            projectedExpenseMinor = projectedExpenseMinor,
            projectedNetMinor = projectedNetMinor,
            dailyBudgetQuotaMinor = dailyBudgetQuotaMinor,
            mtdPreviousExpenseMinor = mtdPreviousExpenseMinor,
        )
    }

    fun buildPacingSeries(
        currentBuckets: List<TrendBucket>,
        previousBuckets: List<TrendBucket>,
        budgetTotalMinor: Long?,
        totalPeriodDays: Int,
    ): List<PacingPoint> {
        if (currentBuckets.isEmpty()) return emptyList()
        val totalSteps = maxOf(
            currentBuckets.size,
            if (totalPeriodDays > 0 && currentBuckets.size <= totalPeriodDays) totalPeriodDays else currentBuckets.size,
        ).coerceAtLeast(1)
        val hasPrevious = previousBuckets.any { it.hasData }
        var currentSum = 0L
        var prevSum = 0L
        return currentBuckets.mapIndexed { index, bucket ->
            currentSum += bucket.expenseMinor
            val prevCum = if (hasPrevious) {
                previousBuckets.getOrNull(index)?.let { prevSum += it.expenseMinor }
                prevSum
            } else {
                null
            }
            val budgetGuide = if (budgetTotalMinor != null && budgetTotalMinor > 0L) {
                (budgetTotalMinor.toDouble() * (index + 1).toDouble() / totalSteps.toDouble()).roundToLong()
            } else {
                null
            }
            PacingPoint(
                label = bucket.label,
                date = bucket.start,
                currentCumulativeMinor = currentSum,
                previousCumulativeMinor = prevCum,
                budgetGuideMinor = budgetGuide,
            )
        }
    }

    fun computeExpenseStructure(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        categories: List<CategoryEntity>,
    ): ExpenseStructureMetrics {
        val categoryById = categories.associateBy { it.id }
        var fixedMinor = 0L
        var discretionaryMinor = 0L
        var fixedCount = 0
        var discretionaryCount = 0

        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val breakdown = StatsEngine.categoryBreakdown(entry, credit[entry.id] ?: 0L, categories)
            if (breakdown.isEmpty()) return@forEach
            var hasFixed = false
            var hasDiscretionary = false
            breakdown.forEach { (catId, shares) ->
                val net = shares.second
                if (net <= 0L) return@forEach
                val cat = catId?.let(categoryById::get)
                if (isFixedExpenseCategory(cat, entry.source)) {
                    fixedMinor += net
                    hasFixed = true
                } else {
                    discretionaryMinor += net
                    hasDiscretionary = true
                }
            }
            if (hasFixed) fixedCount++
            if (hasDiscretionary) discretionaryCount++
        }

        return ExpenseStructureMetrics(
            fixedMinor = fixedMinor,
            discretionaryMinor = discretionaryMinor,
            fixedCount = fixedCount,
            discretionaryCount = discretionaryCount,
        )
    }

    fun buildCategoryVariances(
        current: List<CategorySlice>,
        previous: List<CategorySlice>,
    ): List<CategoryVariance> {
        val prevById = previous.associateBy { it.categoryId }
        return current.map { slice ->
            val prevMinor = prevById[slice.categoryId]?.amountMinor ?: 0L
            val delta = slice.amountMinor - prevMinor
            val pct = if (prevMinor > 0L) delta.toDouble() / prevMinor.toDouble() * 100.0 else null
            CategoryVariance(
                slice = slice,
                previousMinor = prevMinor,
                deltaMinor = delta,
                deltaPercent = pct,
            )
        }
    }

    fun buildSubcategorySlices(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        categories: List<CategoryEntity>,
        isIncome: Boolean,
    ): List<SubcategorySlice> {
        val targetType = if (isIncome) EntryType.INCOME else EntryType.EXPENSE
        val categoryById = categories.associateBy { it.id }
        val totals = mutableMapOf<String?, Long>()
        val counts = mutableMapOf<String?, Int>()

        entries.filter { it.type == targetType }.forEach { entry ->
            val breakdown = StatsEngine.categoryBreakdown(entry, credit[entry.id] ?: 0L, categories)
            val seenInEntry = mutableSetOf<String?>()
            breakdown.forEach { (catId, shares) ->
                val net = shares.second
                if (net <= 0L) return@forEach
                totals[catId] = (totals[catId] ?: 0L) + net
                if (seenInEntry.add(catId)) {
                    counts[catId] = (counts[catId] ?: 0) + 1
                }
            }
        }

        val grandTotal = totals.values.sum().coerceAtLeast(1L)
        return totals.entries
            .filter { it.value > 0L }
            .map { (catId, amount) ->
                val cat = catId?.let(categoryById::get)
                val parent = cat?.parentId?.let(categoryById::get)
                SubcategorySlice(
                    categoryId = catId,
                    parentId = parent?.id,
                    name = cat?.name ?: "未分类",
                    parentName = parent?.name,
                    iconKey = cat?.iconKey ?: parent?.iconKey,
                    amountMinor = amount,
                    count = counts[catId] ?: 0,
                    percent = amount.toDouble() / grandTotal.toDouble(),
                )
            }
            .sortedByDescending { it.amountMinor }
    }

    fun computeWeekdayWeekend(weekdays: List<WeekdayRow>): WeekdayWeekendStats {
        val activeWeekdays = weekdays.filter {
            it.day !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) && it.days > 0 && it.totalMinor > 0L
        }
        val activeWeekends = weekdays.filter {
            it.day in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) && it.days > 0 && it.totalMinor > 0L
        }
        val weekdayAvg = if (activeWeekdays.isEmpty()) 0L else {
            val total = activeWeekdays.sumOf { it.totalMinor }
            val days = activeWeekdays.sumOf { it.days }.coerceAtLeast(1)
            total / days
        }
        val weekendAvg = if (activeWeekends.isEmpty()) 0L else {
            val total = activeWeekends.sumOf { it.totalMinor }
            val days = activeWeekends.sumOf { it.days }.coerceAtLeast(1)
            total / days
        }
        val deltaPercent = if (weekdayAvg > 0L && weekendAvg > 0L) {
            (weekendAvg - weekdayAvg).toDouble() / weekdayAvg.toDouble() * 100.0
        } else {
            null
        }
        val peak = weekdays.filter { it.averageMinor > 0L }.maxByOrNull { it.averageMinor }
        return WeekdayWeekendStats(
            weekdayAvgMinor = weekdayAvg,
            weekendAvgMinor = weekendAvg,
            weekendDeltaPercent = deltaPercent,
            peakDayLabel = peak?.label,
            peakDayAvgMinor = peak?.averageMinor ?: 0L,
        )
    }

    fun computeChannelAttribution(
        accountSlices: List<AccountSlice>,
        accounts: List<AccountEntity>,
    ): ChannelAttribution {
        val byId = accounts.associateBy { it.id }
        var assetMinor = 0L
        var creditMinor = 0L
        var unassignedMinor = 0L

        accountSlices.forEach { slice ->
            val account = slice.accountId?.let(byId::get)
            when (account?.type) {
                AccountType.LIABILITY -> creditMinor += slice.amountMinor
                AccountType.ASSET -> assetMinor += slice.amountMinor
                else -> unassignedMinor += slice.amountMinor
            }
        }
        val total = (assetMinor + creditMinor + unassignedMinor).coerceAtLeast(0L)
        val topSlice = accountSlices.maxByOrNull { it.amountMinor }
        return ChannelAttribution(
            assetMinor = assetMinor,
            creditMinor = creditMinor,
            unassignedMinor = unassignedMinor,
            totalMinor = total,
            creditShare = if (total == 0L) 0f else (creditMinor.toFloat() / total).coerceIn(0f, 1f),
            assetShare = if (total == 0L) 0f else (assetMinor.toFloat() / total).coerceIn(0f, 1f),
            topChannelName = topSlice?.name,
            topChannelShare = if (total == 0L || topSlice == null) 0f else (topSlice.amountMinor.toFloat() / total).coerceIn(0f, 1f),
        )
    }

    fun buildFinancialInsights(
        health: FinancialHealthMetrics,
        structure: ExpenseStructureMetrics,
        variances: List<CategoryVariance>,
        weekdayWeekend: WeekdayWeekendStats,
        channel: ChannelAttribution,
        baseInsights: List<Insight>,
        expenseCount: Int = Int.MAX_VALUE,
    ): List<Insight> {
        if (expenseCount in 1..4) {
            return listOf(
                Insight(
                    title = "样本有限（本期仅 $expenseCount 笔支出）",
                    body = "记录满 5 笔支出后，占比与趋势结论更有参考价值。",
                ),
            )
        }
        val result = mutableListOf<Insight>()

        val topDriver = variances.filter { it.previousMinor > 0L && it.deltaMinor > 0L }
            .maxByOrNull { it.deltaMinor }
        if (topDriver != null && topDriver.deltaPercent != null && topDriver.deltaPercent >= 15.0) {
            val pct = "%.0f".format(topDriver.deltaPercent)
            result += Insight(
                title = "${topDriver.slice.name}较上期 +${Money.formatMinor(topDriver.deltaMinor)}",
                body = "增幅 +$pct%，为本期增量最大分类。",
            )
        }

        if (structure.totalMinor > 0L && structure.fixedShare >= 0.45f) {
            val fixedPct = (structure.fixedShare * 100f).toInt()
            result += Insight(
                title = "固定支出占 $fixedPct%（${Money.formatMinor(structure.fixedMinor)}）",
                body = "其余弹性消费 ${Money.formatMinor(structure.discretionaryMinor)}。",
            )
        } else if (health.savingsGrade == SavingsGrade.DEFICIT && health.savingsRatePercent != null) {
            result += Insight(
                title = "本期净赤字 ${"%.0f".format(abs(health.savingsRatePercent))}%",
                body = "支出高于同期收入。",
            )
        } else if (health.savingsGrade == SavingsGrade.STRONG && health.savingsRatePercent != null) {
            val ratePct = "%.0f".format(health.savingsRatePercent)
            result += Insight(
                title = "本期储蓄率 $ratePct%",
                body = "高于 30% 稳健线。",
            )
        }

        val weekendDelta = weekdayWeekend.weekendDeltaPercent
        if (weekendDelta != null && weekendDelta >= 25.0 && weekdayWeekend.weekendAvgMinor > 0L) {
            result += Insight(
                title = "周末日均 ${Money.formatMinor(weekdayWeekend.weekendAvgMinor)}",
                body = "较工作日日均高出 ${"%.0f".format(weekendDelta)}%。",
            )
        } else if (channel.totalMinor > 0L && channel.creditShare >= 0.5f) {
            val creditPct = (channel.creditShare * 100f).toInt()
            result += Insight(
                title = "信用账户付款占 $creditPct%",
                body = "共 ${Money.formatMinor(channel.creditMinor)} 计入负债账户。",
            )
        }

        baseInsights
            .filterNot { item ->
                item.title.contains("样本较少") ||
                    item.title.contains("本期只有") ||
                    item.title.contains("日均支出") ||
                    result.any { existing -> existing.title.take(4) == item.title.take(4) }
            }
            .forEach { item ->
                if (result.size < 3) result += item
            }
        return result.take(3)
    }

    fun computeTicketDistribution(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
    ): List<TicketBucket> {
        data class Def(val label: String, val subLabel: String, val minMinor: Long?, val maxMinor: Long?)
        val defs = listOf(
            Def("< ¥20", "小额高频", null, 1_999L),
            Def("¥20 – 100", "日常消费", 2_000L, 9_999L),
            Def("¥100 – 500", "中额支出", 10_000L, 49_999L),
            Def("≥ ¥500", "大额支出", 50_000L, null),
        )
        val nets = entries
            .asSequence()
            .filter { it.type == EntryType.EXPENSE }
            .map { (it.amountMinor - (credit[it.id] ?: 0L)).coerceAtLeast(0L) }
            .filter { it > 0L }
            .toList()
        if (nets.isEmpty()) return emptyList()
        val totalAmt = nets.sum().coerceAtLeast(1L)
        val totalCnt = nets.size.coerceAtLeast(1)
        return defs.map { def ->
            val matched = nets.filter { amt ->
                val minOk = def.minMinor == null || amt >= def.minMinor
                val maxOk = def.maxMinor == null || amt <= def.maxMinor
                minOk && maxOk
            }
            val sum = matched.sum()
            TicketBucket(
                label = def.label,
                subLabel = def.subLabel,
                minMinor = def.minMinor,
                maxMinor = def.maxMinor,
                count = matched.size,
                totalMinor = sum,
                amountShare = (sum.toFloat() / totalAmt.toFloat()).coerceIn(0f, 1f),
                countShare = (matched.size.toFloat() / totalCnt.toFloat()).coerceIn(0f, 1f),
            )
        }
    }

    fun computeTimeSlotBreakdown(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<TimeSlotSlice> {
        data class SlotDef(val label: String, val rangeLabel: String, val match: (Int) -> Boolean)
        val defs = listOf(
            SlotDef("早", "05–10点") { it in 5..10 },
            SlotDef("午", "11–14点") { it in 11..14 },
            SlotDef("晚", "15–21点") { it in 15..21 },
            SlotDef("夜", "22–04点") { it >= 22 || it <= 4 },
        )
        val known = entries
            .asSequence()
            .filter { it.type == EntryType.EXPENSE && it.timeKnown }
            .mapNotNull { entry ->
                val net = (entry.amountMinor - (credit[entry.id] ?: 0L)).coerceAtLeast(0L)
                if (net <= 0L) null
                else Instant.ofEpochMilli(entry.occurredAt).atZone(zone).hour to net
            }
            .toList()
        if (known.isEmpty()) return emptyList()
        val totalAmt = known.sumOf { it.second }.coerceAtLeast(1L)
        return defs.map { def ->
            val matched = known.filter { def.match(it.first) }
            val sum = matched.sumOf { it.second }
            val cnt = matched.size
            TimeSlotSlice(
                label = def.label,
                rangeLabel = def.rangeLabel,
                amountMinor = sum,
                count = cnt,
                averageMinor = if (cnt == 0) 0L else sum / cnt,
                share = (sum.toFloat() / totalAmt.toFloat()).coerceIn(0f, 1f),
            )
        }
    }

    fun computeQuarterlySummary(buckets: List<TrendBucket>): List<QuarterlyRow> {
        if (buckets.isEmpty()) return emptyList()
        val year = buckets.first().start.year
        return (1..4).mapNotNull { q ->
            val startMonth = (q - 1) * 3 + 1
            val endMonth = q * 3
            val qBuckets = buckets.filter { it.start.year == year && it.start.monthValue in startMonth..endMonth }
            if (qBuckets.isEmpty()) return@mapNotNull null
            val income = qBuckets.sumOf { it.incomeMinor }
            val expense = qBuckets.sumOf { it.expenseMinor }
            val net = income - expense
            val rate = if (income > 0L) net.toDouble() / income.toDouble() * 100.0 else null
            QuarterlyRow(
                quarter = q,
                label = "Q$q（${startMonth}–${endMonth}月）",
                incomeMinor = income,
                expenseMinor = expense,
                netMinor = net,
                savingsRatePercent = rate,
                start = LocalDate.of(year, startMonth, 1),
                endInclusive = YearMonth.of(year, endMonth).atEndOfMonth(),
            )
        }
    }

    fun computeSpendingVelocity(
        data: StatsResult,
        structure: ExpenseStructureMetrics,
        entries: List<EntryEntity>,
    ): SpendingVelocity {
        val activeCalDays = data.calendarDays.filter { it.inRange && it.expenseMinor > 0L }
        val activeDays = activeCalDays.size
        val totalDays = data.window.dayCount.coerceAtLeast(1)
        val totalNetExpense = data.expense.currentMinor
        val activeDayAvg = if (activeDays > 0) totalNetExpense / activeDays else 0L
        val discretionaryDailyAvg = structure.discretionaryMinor / totalDays
        val expenseCount = entries.count { it.type == EntryType.EXPENSE }
        val avgTicket = if (expenseCount > 0) totalNetExpense / expenseCount else 0L
        val peak = activeCalDays.maxByOrNull { it.expenseMinor }?.let { it.date to it.expenseMinor }
        return SpendingVelocity(
            activeDays = activeDays,
            totalDays = totalDays,
            activeDayAvgMinor = activeDayAvg,
            discretionaryDailyAvgMinor = discretionaryDailyAvg,
            avgTicketMinor = avgTicket,
            peakDay = peak,
        )
    }

    /**
     * 识别拉偏均值的偶发大额消费（如学费、大件数码、集中差旅）：
     * 以样本中位数 8 倍与 ¥500 的较大者为动态阈值，或单笔 ≥ ¥300 且占本期总支出 15% 以上。
     */
    fun analyzeOutliers(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        totalDays: Int,
    ): OutlierAnalysis {
        val expenseNets = entries
            .asSequence()
            .filter { it.type == EntryType.EXPENSE }
            .map { it.id to (it.amountMinor - (credit[it.id] ?: 0L)).coerceAtLeast(0L) }
            .filter { it.second > 0L }
            .toList()
        if (expenseNets.isEmpty()) {
            return OutlierAnalysis(emptySet(), 0L, 0L, 0L, 0L)
        }
        val sortedAmounts = expenseNets.map { it.second }.sorted()
        val mid = sortedAmounts.size / 2
        val median = if (sortedAmounts.size % 2 == 1) {
            sortedAmounts[mid]
        } else {
            (sortedAmounts[mid - 1] + sortedAmounts[mid]) / 2L
        }
        val totalNet = sortedAmounts.sum()
        val outlierIds = if (expenseNets.size < 8) {
            emptySet()
        } else {
            val threshold = maxOf(50_000L, median * 8L)
            expenseNets.filter { (_, net) ->
                net >= threshold || (net >= 30_000L && totalNet > 0L && net.toDouble() / totalNet.toDouble() >= 0.15)
            }.map { it.first }.toSet()
        }
        val outlierMinor = expenseNets.filter { it.first in outlierIds }.sumOf { it.second }
        val regularMinor = (totalNet - outlierMinor).coerceAtLeast(0L)
        val safeDays = totalDays.coerceAtLeast(1)
        return OutlierAnalysis(
            outlierIds = outlierIds,
            outlierMinor = outlierMinor,
            regularExpenseMinor = regularMinor,
            regularDailyAvgMinor = regularMinor / safeDays,
            medianTicketMinor = median,
        )
    }

    /**
     * 收入性质拆解：区分主动劳动收入、生活费/补贴、AA回款/礼金、理财及其他，
     * 防止外部补给与往来回款把“储蓄率”误导成虚假盈余。
     */
    fun computeIncomeComposition(
        entries: List<EntryEntity>,
        categories: List<CategoryEntity>,
    ): IncomeComposition {
        val byId = categories.associateBy { it.id }
        var earned = 0L
        var allowance = 0L
        var aaAndGift = 0L
        var other = 0L
        entries.filter { it.type == EntryType.INCOME && it.amountMinor > 0L }.forEach { entry ->
            val catId = entry.categoryId
            val cat = catId?.let(byId::get)
            val parentId = cat?.parentId ?: catId
            when {
                parentId == "cat-salary" ||
                    parentId == "cat-side-income" ||
                    catId == "cat-other-income-prize" -> earned += entry.amountMinor
                catId == "cat-other-income-allowance" ||
                    catId == "cat-other-income-subsidy" ||
                    catId == "cat-other-income-family-support" ||
                    catId == "cat-other-income-scholarship" -> allowance += entry.amountMinor
                catId == "cat-other-income-aa" ||
                    catId == "cat-other-income-gift" -> aaAndGift += entry.amountMinor
                else -> other += entry.amountMinor
            }
        }
        val total = earned + allowance + aaAndGift + other
        val passiveRatio = if (total <= 0L) 0f else (allowance + aaAndGift).toFloat() / total.toFloat()
        return IncomeComposition(
            earnedMinor = earned,
            allowanceMinor = allowance,
            aaAndGiftMinor = aaAndGift,
            otherMinor = other,
            totalMinor = total,
            dominantPassiveSupport = passiveRatio >= 0.6f,
        )
    }

    private val aaExcludedFixedParents = setOf("cat-sub", "cat-edu", "cat-finance-cost")
    private val aaExcludedFixedCats = setOf(
        "cat-home-rent", "cat-home-utility", "cat-home-telecom", "cat-home-laundry",
        "cat-home-property", "cat-home-gas",
    )
    private val aaSocialParents = setOf("cat-food", "cat-transport", "cat-fun", "cat-social", "cat-shop")
    private val giftSocialParents = setOf("cat-food", "cat-fun", "cat-transport", "cat-social")
    private val retailNoiseKeywords = listOf(
        "超市", "便利店", "百货", "打车", "出行", "专车", "顺风车",
        "古茗", "茶百道", "蜜雪", "瑞幸", "星巴克", "喜茶", "霸王茶姬", "库迪", "奈雪",
    )

    private fun rootCategoryIdOf(catId: String?): String? {
        if (catId == null) return null
        val parts = catId.split("-")
        return if (parts.size >= 2 && parts[0] == "cat") {
            when {
                parts.size >= 3 && parts[1] == "other" -> "cat-other-${parts[2]}"
                parts.size >= 3 && parts[1] == "finance" && parts[2] == "cost" -> "cat-finance-cost"
                parts.size >= 3 && parts[1] == "side" && parts[2] == "income" -> "cat-side-income"
                else -> "cat-${parts[1]}"
            }
        } else catId
    }

    /**
     * 探测疑似 AA 拼单 / 垫付回款：按「紧邻时间 + 常见均摊比例 + 群收款/多人均摊」
     * 给出多档信心度匹配，优先绑定时间最近且比例最贴合的原消费，避免无条件粘连无关小额转账。
     */
    fun detectPotentialAaOffsets(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        @Suppress("UNUSED_PARAMETER") zone: ZoneId = ZoneId.systemDefault(),
    ): AaOffsetSummary {
        val expenses = entries
            .asSequence()
            .filter { it.type == EntryType.EXPENSE }
            .map { it to (it.amountMinor - (credit[it.id] ?: 0L)).coerceAtLeast(0L) }
            .filter { it.second > 0L }
            .sortedBy { it.first.occurredAt }
            .toList()
        val totalExpenseMinor = expenses.sumOf { it.second }
        if (expenses.isEmpty()) return AaOffsetSummary(0, 0L, 0L)

        val candidateIncomes = entries.filter {
            it.type == EntryType.INCOME &&
                it.amountMinor > 0L &&
                it.categoryId != "cat-salary" &&
                it.categoryId != "cat-salary-base" &&
                it.categoryId != "cat-salary-part" &&
                it.categoryId != "cat-salary-bonus" &&
                it.categoryId != "cat-salary-overtime" &&
                it.categoryId != "cat-salary-commission" &&
                it.categoryId != "cat-salary-internship" &&
                it.categoryId != "cat-other-income-allowance" &&
                it.categoryId != "cat-other-income-family-support" &&
                it.categoryId != "cat-other-income-subsidy" &&
                it.categoryId != "cat-other-income-scholarship" &&
                it.categoryId != "cat-other-income-interest" &&
                it.categoryId != "cat-other-income-invest" &&
                rootCategoryIdOf(it.categoryId) != "cat-side-income"
        }.sortedBy { it.occurredAt }
        val strongFractions = listOf(0.5, 1.0 / 3.0, 0.25, 0.2, 2.0 / 3.0, 0.75, 0.4, 0.6, 0.8)
        val giftFractions = listOf(0.5, 1.0 / 3.0, 0.25, 2.0 / 3.0, 0.75)
        val groupSplitTargets = buildList {
            for (n in 2..6) {
                for (k in 1 until n) {
                    add(k.toDouble() / n.toDouble())
                }
            }
        }
        val windowBeforeMs = 15L * 60_000L
        val window24hMs = 24L * 3_600_000L
        val window12hMs = 12L * 3_600_000L
        val window6hMs = 6L * 3_600_000L

        data class PairMatch(
            val expense: EntryEntity,
            val net: Long,
            val incomes: List<EntryEntity>,
            val score: Int,
            val distanceMs: Long,
        )

        val pairs = mutableListOf<PairMatch>()
        var windowStart = 0
        var windowEnd = 0
        val incomeCount = candidateIncomes.size
        for ((expense, net) in expenses) {
            if (net < 1_000L) continue
            val rootCat = rootCategoryIdOf(expense.categoryId)
            val isExcludedPersonalFixed = expense.categoryId in aaExcludedFixedCats || rootCat in aaExcludedFixedParents
            val maxTime = expense.occurredAt + window24hMs
            val minTime = expense.occurredAt - windowBeforeMs
            while (windowEnd < incomeCount && candidateIncomes[windowEnd].occurredAt <= maxTime) windowEnd++
            while (windowStart < windowEnd && candidateIncomes[windowStart].occurredAt < minTime) windowStart++
            val eligibleIn24h = if (windowStart >= windowEnd) {
                emptyList()
            } else {
                (windowStart until windowEnd).asSequence()
                    .map { candidateIncomes[it] }
                    .filter { it.amountMinor < net }
                    .toList()
            }
            if (eligibleIn24h.isEmpty()) continue

            // 1. 多笔近邻同额（或近额）AA 转账聚合成群组拼单
            val aaIn24h = eligibleIn24h.filter { it.categoryId == "cat-other-income-aa" }
            if (aaIn24h.size >= 2 && !isExcludedPersonalFixed && net >= 2_000L) {
                val bySimilarAmount = aaIn24h.groupBy { inc -> (inc.amountMinor + 50L) / 100L }
                for ((_, group) in bySimilarAmount) {
                    if (group.size < 2) continue
                    val sumAmt = group.sumOf { it.amountMinor }
                    if (sumAmt <= (net * 85L) / 100L) {
                        val groupRatio = sumAmt.toDouble() / net.toDouble()
                        if (groupSplitTargets.any { abs(groupRatio - it) <= 0.02 }) {
                            val avgDist = group.map { abs(it.occurredAt - expense.occurredAt) }.average().toLong()
                            pairs += PairMatch(expense, net, group, score = 100, distanceMs = avgDist)
                        }
                    }
                }
            }

            // 2. 单笔匹配打分
            for (inc in eligibleIn24h) {
                val delta = inc.occurredAt - expense.occurredAt
                val absDist = abs(delta)
                val ratio = inc.amountMinor.toDouble() / net.toDouble()
                val exactTolerance = if (isExcludedPersonalFixed || net < 2_000L) 0.01 else 0.015
                val bestStrongError = strongFractions.minOf { abs(ratio - it) }

                val score = when {
                    inc.categoryId == "cat-other-income-aa" && bestStrongError <= exactTolerance &&
                        (net >= 2_000L || bestStrongError <= 0.012) -> {
                        95 - (bestStrongError * 500).toInt().coerceAtMost(10)
                    }
                    inc.categoryId == "cat-other-income-aa" && !isExcludedPersonalFixed &&
                        net >= 2_000L && absDist <= window6hMs && delta >= -windowBeforeMs &&
                        rootCat in aaSocialParents && ratio in 0.18..0.85 -> {
                        65
                    }
                    inc.categoryId == "cat-other-income-gift" && !isExcludedPersonalFixed &&
                        net >= 2_000L && inc.amountMinor >= 500L && absDist <= window12hMs &&
                        rootCat in giftSocialParents && expense.categoryId != "cat-fun-game" &&
                        giftFractions.any { abs(ratio - it) <= 0.01 } -> {
                        78
                    }
                    else -> 0
                }
                if (score > 0) {
                    pairs += PairMatch(expense, net, listOf(inc), score = score, distanceMs = absDist)
                }
            }
        }

        val sortedPairs = pairs.sortedWith(
            compareByDescending<PairMatch> { it.score }
                .thenByDescending { it.incomes.size }
                .thenBy { it.distanceMs },
        )
        val usedIncomeIds = HashSet<String>()
        val usedOffsetByExpense = HashMap<String, Long>()
        val matchedExpenseIds = HashSet<String>()

        for (pair in sortedPairs) {
            if (pair.incomes.any { it.id in usedIncomeIds }) continue
            val already = usedOffsetByExpense[pair.expense.id] ?: 0L
            val maxOffset = (pair.net * 85L) / 100L
            val addSum = pair.incomes.sumOf { it.amountMinor }
            if (already + addSum <= maxOffset) {
                usedOffsetByExpense[pair.expense.id] = already + addSum
                pair.incomes.forEach { usedIncomeIds += it.id }
                matchedExpenseIds += pair.expense.id
            }
        }
        val offsetMinor = usedOffsetByExpense.values.sum()
        return AaOffsetSummary(
            matchedExpenseCount = matchedExpenseIds.size,
            estimatedOffsetMinor = offsetMinor,
            estimatedRealExpenseMinor = (totalExpenseMinor - offsetMinor).coerceAtLeast(0L),
            matchedExpenseIds = matchedExpenseIds,
            matchedIncomeIds = usedIncomeIds,
        )
    }

    /**
     * 从导入/手动流水中自动发现真正的跨月周期订阅与固定账单（如房租、话费、水电、会员、云服务、定额公用服务）。
     * 通过排除聚合电商/外卖/超市打车等零售高频噪声，并结合金额变异系数与月度频率过滤得出结果。
     */
    fun detectRecurringPatterns(
        entries: List<EntryEntity>,
        categories: List<CategoryEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<RecurringPattern> {
        val catById = categories.associateBy { it.id }
        val fixedSubParentIds = setOf("cat-home", "cat-sub", "cat-car", "cat-finance-cost")
        val grouped = entries
            .filter {
                it.type == EntryType.EXPENSE &&
                    it.amountMinor > 0L &&
                    it.merchant.isNotBlank() &&
                    it.merchant != "未填写商户" &&
                    it.merchant != "转账"
            }
            .groupBy { it.merchant.trim() }

        return grouped.mapNotNull { (merchant, list) ->
            val months = list.map { Instant.ofEpochMilli(it.occurredAt).atZone(zone).let { z -> YearMonth.from(z) } }.toSet()
            if (months.size < 2 || list.size < 2) return@mapNotNull null

            val topCatId = list.mapNotNull { it.categoryId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            val topCat = topCatId?.let { catById[it] }
            val hasFixedCategory = list.any { entry ->
                val c = entry.categoryId?.let(catById::get)
                isFixedExpenseCategory(c, entry.source) ||
                    c?.parentId in fixedSubParentIds ||
                    c?.id in fixedSubParentIds
            }
            val isAggregator = com.mochi.ledger.data.bill.BillCategoryClassifier.isAggregatorMerchant(merchant)
            val isRetailNoise = retailNoiseKeywords.any { merchant.contains(it, ignoreCase = true) }
            if ((isAggregator || isRetailNoise) && !hasFixedCategory) return@mapNotNull null

            val amounts = list.map { it.amountMinor.toDouble() }.sorted()
            val total = list.sumOf { it.amountMinor }
            val mean = total.toDouble() / list.size.toDouble()
            if (mean <= 0.0) return@mapNotNull null
            val variance = amounts.sumOf { (it - mean) * (it - mean) } / amounts.size.toDouble()
            val cv = kotlin.math.sqrt(variance) / mean
            val median = amounts[amounts.size / 2]
            val nearMedianRatio = amounts.count { kotlin.math.abs(it - median) <= median * 0.15 }.toDouble() / amounts.size.toDouble()
            val txPerMonth = list.size.toDouble() / months.size.toDouble()

            val qualifiesFixedBill = txPerMonth <= 2.2 &&
                (cv <= 0.25 || nearMedianRatio >= 0.70 || (hasFixedCategory && cv <= 0.45))
            val qualifiesStableUtility = months.size >= 3 && list.size >= 3 &&
                (cv <= 0.30 || nearMedianRatio >= 0.75)

            if (!qualifiesFixedBill && !qualifiesStableUtility) return@mapNotNull null
            val fixedAmount = cv <= 0.15 || nearMedianRatio >= 0.80

            RecurringPattern(
                merchant = merchant,
                count = list.size,
                monthCount = months.size,
                totalMinor = total,
                avgTicketMinor = total / list.size,
                estimatedMonthlyMinor = total / months.size,
                categoryName = topCat?.name,
                isFixedAmount = fixedAmount,
            )
        }.sortedWith(
            compareByDescending<RecurringPattern> { it.isFixedAmount }
                .thenByDescending { it.monthCount }
                .thenByDescending { it.totalMinor },
        ).take(6)
    }
}
