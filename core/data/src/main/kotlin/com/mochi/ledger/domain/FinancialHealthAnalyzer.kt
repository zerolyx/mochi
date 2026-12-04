package com.mochi.ledger.domain

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToLong

internal object FinancialHealthAnalyzer {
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
        val savingsGrade = gradeForSavingsRate(savingsRatePercent)
        val (totalPeriodDays, periodEnd) = periodExtent(data.window, rangeType)
        val containsToday = !today.isBefore(data.window.start) && !today.isAfter(periodEnd)
        val elapsedDays = data.window.dayCount.coerceIn(1, totalPeriodDays.coerceAtLeast(1))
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
        val dailyBudgetQuotaMinor = computeDailyQuota(isOngoing, remainingDays, data.budget)
        val mtdPreviousExpenseMinor = computeMtdPrevious(isOngoing, previousBuckets, data.buckets)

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

    private fun gradeForSavingsRate(rate: Double?): SavingsGrade = when {
        rate == null -> SavingsGrade.NO_INCOME
        rate < 0.0 -> SavingsGrade.DEFICIT
        rate < 15.0 -> SavingsGrade.TIGHT
        rate < 30.0 -> SavingsGrade.HEALTHY
        else -> SavingsGrade.STRONG
    }

    private fun periodExtent(window: StatsWindow, rangeType: StatsRangeType): Pair<Int, LocalDate> =
        when (rangeType) {
            StatsRangeType.THIS_MONTH -> {
                val ym = YearMonth.from(window.start)
                ym.lengthOfMonth() to ym.atEndOfMonth()
            }
            StatsRangeType.THIS_WEEK -> 7 to window.start.plusDays(6)
            StatsRangeType.THIS_YEAR -> window.start.lengthOfYear() to LocalDate.of(window.start.year, 12, 31)
            else -> window.dayCount.coerceAtLeast(1) to window.endInclusive
        }

    private fun computeDailyQuota(isOngoing: Boolean, remainingDays: Int, budget: BudgetProgress?): Long? {
        if (!isOngoing || remainingDays <= 0) return null
        if (budget == null || budget.over) return null
        return budget.remainingMinor / remainingDays
    }

    private fun computeMtdPrevious(
        isOngoing: Boolean,
        previousBuckets: List<TrendBucket>,
        currentBuckets: List<TrendBucket>,
    ): Long? {
        if (!isOngoing || previousBuckets.isEmpty() || currentBuckets.isEmpty()) return null
        return previousBuckets.take(currentBuckets.size).sumOf { it.expenseMinor }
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
        topDriverInsight(variances)?.let { result += it }
        structureOrSavingsInsight(health, structure)?.let { result += it }
        weekendOrChannelInsight(weekdayWeekend, channel)?.let { result += it }
        appendFilteredBaseInsights(result, baseInsights)
        return result.take(3)
    }

    private fun topDriverInsight(variances: List<CategoryVariance>): Insight? {
        val topDriver = variances.filter { it.previousMinor > 0L && it.deltaMinor > 0L }
            .maxByOrNull { it.deltaMinor }
            ?: return null
        val pct = topDriver.deltaPercent?.takeIf { it >= 15.0 } ?: return null
        return Insight(
            title = "${topDriver.slice.name}较上期 +${Money.formatMinor(topDriver.deltaMinor)}",
            body = "增幅 +${"%.0f".format(pct)}%，为本期增量最大分类。",
        )
    }

    private fun structureOrSavingsInsight(
        health: FinancialHealthMetrics,
        structure: ExpenseStructureMetrics,
    ): Insight? {
        if (structure.totalMinor > 0L && structure.fixedShare >= 0.45f) {
            val fixedPct = (structure.fixedShare * 100f).toInt()
            return Insight(
                title = "固定支出占 $fixedPct%（${Money.formatMinor(structure.fixedMinor)}）",
                body = "其余弹性消费 ${Money.formatMinor(structure.discretionaryMinor)}。",
            )
        }
        val rate = health.savingsRatePercent ?: return null
        return when (health.savingsGrade) {
            SavingsGrade.DEFICIT -> Insight(
                title = "本期净赤字 ${"%.0f".format(abs(rate))}%",
                body = "支出高于同期收入。",
            )
            SavingsGrade.STRONG -> Insight(
                title = "本期储蓄率 ${"%.0f".format(rate)}%",
                body = "高于 30% 稳健线。",
            )
            else -> null
        }
    }

    private fun weekendOrChannelInsight(
        weekdayWeekend: WeekdayWeekendStats,
        channel: ChannelAttribution,
    ): Insight? {
        val weekendDelta = weekdayWeekend.weekendDeltaPercent
        if (weekendDelta != null && weekendDelta >= 25.0 && weekdayWeekend.weekendAvgMinor > 0L) {
            return Insight(
                title = "周末日均 ${Money.formatMinor(weekdayWeekend.weekendAvgMinor)}",
                body = "较工作日日均高出 ${"%.0f".format(weekendDelta)}%。",
            )
        }
        if (channel.totalMinor > 0L && channel.creditShare >= 0.5f) {
            val creditPct = (channel.creditShare * 100f).toInt()
            return Insight(
                title = "信用账户付款占 $creditPct%",
                body = "共 ${Money.formatMinor(channel.creditMinor)} 计入负债账户。",
            )
        }
        return null
    }

    private fun appendFilteredBaseInsights(result: MutableList<Insight>, baseInsights: List<Insight>) {
        val excludedTitles = listOf("样本较少", "本期只有", "日均支出")
        baseInsights
            .filterNot { item ->
                excludedTitles.any { item.title.contains(it) } ||
                    result.any { existing -> existing.title.take(4) == item.title.take(4) }
            }
            .forEach { item ->
                if (result.size < 3) result += item
            }
    }
}
