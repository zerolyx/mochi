package com.mochi.ledger.domain

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StatsEngineTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 10, 31)
    private val window = StatsRange(StatsRangeType.THIS_MONTH).window(today)

    private val categories = listOf(
        CategoryEntity("cat-food", null, "expense", "餐饮美食", "food", 0, false, 0),
        CategoryEntity("cat-food-lunch", "cat-food", "expense", "午餐", null, 0, false, 0),
        CategoryEntity("cat-shop", null, "expense", "日常购物", "shop", 1, false, 0),
        CategoryEntity("cat-salary", null, "income", "工资收入", "salary", 0, false, 0),
    )

    private fun entry(
        id: String,
        type: String,
        amount: Long,
        date: LocalDate,
        categoryId: String? = null,
        merchant: String = "",
        linked: String? = null,
        hour: Int = 12,
    ) = EntryEntity(
        id = id,
        ledgerId = "l1",
        type = type,
        amountMinor = amount,
        categoryId = categoryId,
        occurredAt = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
        merchant = merchant,
        linkedEntryId = linked,
        createdAt = 0,
        updatedAt = 0,
    )

    private fun input(
        entries: List<EntryEntity> = currentEntries(),
        previous: List<EntryEntity> = previousEntries(),
        refunds: List<EntryEntity> = currentRefunds() + previousRefunds(),
        budget: Long? = 20_000,
    ) = StatsInput(
        window = window,
        granularity = Granularity.DAY,
        entries = entries,
        previousEntries = previous,
        refunds = refunds,
        categories = categories,
        budgetTotalMinor = budget,
        zone = zone,
    )

    private fun currentEntries() = listOf(
        entry("e1", EntryType.EXPENSE, 10_000, LocalDate.of(2026, 10, 5), "cat-food-lunch", "食堂"),
        entry("e2", EntryType.EXPENSE, 5_000, LocalDate.of(2026, 10, 6), "cat-shop", "便利店"),
        entry("e3", EntryType.INCOME, 50_000, LocalDate.of(2026, 10, 7), "cat-salary", "单位"),
        entry("e4", EntryType.TRANSFER, 30_000, LocalDate.of(2026, 10, 8), null, "转账"),
        entry("e5", EntryType.LOAN_OUT, 20_000, LocalDate.of(2026, 10, 9), null, "借出"),
        entry("e6", EntryType.REIMBURSEMENT, 8_000, LocalDate.of(2026, 10, 10), null, "报销"),
    )

    private fun previousEntries() = listOf(
        entry("p1", EntryType.EXPENSE, 8_000, LocalDate.of(2026, 9, 10), "cat-shop", "便利店"),
        entry("p2", EntryType.INCOME, 40_000, LocalDate.of(2026, 9, 11), "cat-salary", "单位"),
    )

    private fun currentRefunds() = listOf(
        entry("r1", EntryType.REFUND, 3_000, LocalDate.of(2026, 10, 20), "cat-food-lunch", "食堂", "e1"),
        entry("r2", EntryType.REFUND, 2_000, LocalDate.of(2026, 10, 21), null, "未关联"),
    )

    private fun previousRefunds() = listOf(
        entry("pr1", EntryType.REFUND, 1_000, LocalDate.of(2026, 9, 20), "cat-shop", "便利店", "p1"),
    )

    @Test
    fun cashflowExcludesTransfersLoansAndReimbursements() {
        val result = StatsEngine.analyze(input())
        assertEquals(12_000L, result.expense.currentMinor)
        assertEquals(50_000L, result.income.currentMinor)
        assertEquals(38_000L, result.net.currentMinor)
        assertEquals(7_000L, result.expense.previousMinor)
        assertEquals(40_000L, result.income.previousMinor)
        assertEquals(3_000L, result.refundedMinor)
        assertEquals(2_000L, result.unmatchedRefundMinor)
        assertEquals(3, result.sampleCount)
        assertTrue(result.hasData)
    }

    @Test
    fun bucketsCategoriesAndMerchantsSumToKpi() {
        val result = StatsEngine.analyze(input())
        assertEquals(31, result.buckets.size)
        assertEquals(result.expense.currentMinor, result.buckets.sumOf { it.expenseMinor })
        assertEquals(result.income.currentMinor, result.buckets.sumOf { it.incomeMinor })
        assertEquals(result.expense.currentMinor, result.categories.sumOf { it.amountMinor })
        assertEquals(result.expense.currentMinor, result.merchants.sumOf { it.amountMinor })
        assertEquals(7_000L, result.categories.first { it.categoryId == "cat-food" }.amountMinor)
        assertEquals(5_000L, result.categories.first { it.categoryId == "cat-shop" }.amountMinor)
        assertEquals(7_000L, result.merchants.first { it.merchant == "食堂" }.amountMinor)
    }

    @Test
    fun calendarShowsNetRefundDayAndKeepsRecordedFlag() {
        val result = StatsEngine.analyze(input())
        val day5 = result.calendarDays.first { it.date.dayOfMonth == 5 }
        assertEquals(7_000L, day5.expenseMinor)
        assertTrue(day5.recorded)
        val day20 = result.calendarDays.first { it.date.dayOfMonth == 20 }
        assertEquals(0L, day20.expenseMinor)
        assertTrue(day20.recorded)
        assertEquals(0, day20.level)
    }

    @Test
    fun weekdayAndHourTotalsMatchExpense() {
        val result = StatsEngine.analyze(input())
        assertEquals(result.expense.currentMinor, result.weekdays.sumOf { it.totalMinor })
        assertEquals(result.expense.currentMinor, result.hours.sumOf { it.amountMinor })
        assertEquals(0, result.missingTimeCount)
    }

    @Test
    fun budgetProgressIsComputedFromNetExpense() {
        val result = StatsEngine.analyze(input())
        val budget = result.budget!!
        assertEquals(20_000L, budget.totalMinor)
        assertEquals(12_000L, budget.spentMinor)
        assertEquals(8_000L, budget.remainingMinor)
        assertFalse(budget.over)
        assertEquals(60.0, budget.percent, 0.01)
    }

    @Test
    fun incomeModeUsesIncomeCategories() {
        val slices = StatsEngine.categorySlicesForIncome(input())
        assertEquals(1, slices.size)
        assertEquals("cat-salary", slices.first().categoryId)
        assertEquals(50_000L, slices.first().amountMinor)
    }

    @Test
    fun emptyRangeDoesNotFabricateData() {
        val empty = input(entries = emptyList(), previous = emptyList(), refunds = emptyList(), budget = null)
        val result = StatsEngine.analyze(empty)
        assertFalse(result.hasData)
        assertEquals(0, result.sampleCount)
        assertEquals(0L, result.expense.currentMinor)
        assertTrue(result.categories.isEmpty())
        assertTrue(result.merchants.isEmpty())
        assertTrue(result.insights.isEmpty())
        assertEquals(31, result.calendarDays.size)
    }

    @Test
    fun previousPeriodRefundDoesNotSilentlyReduceCurrentMonth() {
        val result = StatsEngine.analyze(input())
        // 上一期 8,000 - 1,000 = 7,000；不能拿 9 月退款冲减 10 月支出。
        assertEquals(7_000L, result.expense.previousMinor)
        assertEquals(12_000L, result.expense.currentMinor)
    }

    @Test
    fun missingTimeRowsAreReported() {
        val entries = listOf(
            entry("e1", EntryType.EXPENSE, 1_000, LocalDate.of(2026, 10, 5), "cat-food-lunch", "食堂").copy(timeKnown = false),
        )
        val result = StatsEngine.analyze(input(entries = entries, previous = emptyList(), refunds = emptyList(), budget = null))
        assertEquals(1, result.missingTimeCount)
        assertEquals(0L, result.hours.sumOf { it.amountMinor })
        assertEquals(1_000L, result.expense.currentMinor)
    }

    @Test
    fun calendarCoversEveryMonthInRangeAndMarksOutsideDays() {
        val custom = StatsWindow(
            start = LocalDate.of(2026, 9, 2),
            endInclusive = LocalDate.of(2026, 10, 31),
            previousStart = LocalDate.of(2026, 8, 3),
            previousEndInclusive = LocalDate.of(2026, 9, 1),
            previousCaption = "上一等长周期",
        )
        val result = StatsEngine.analyze(
            StatsInput(
                window = custom,
                granularity = Granularity.DAY,
                entries = currentEntries(),
                previousEntries = emptyList(),
                refunds = currentRefunds(),
                categories = categories,
                zone = zone,
            ),
        )
        assertEquals(61, result.calendarDays.size)
        assertEquals(LocalDate.of(2026, 9, 1), result.calendarDays.first().date)
        assertFalse(result.calendarDays.first().inRange)
        assertTrue(result.calendarDays.first { it.date == LocalDate.of(2026, 9, 2) }.inRange)
        assertTrue(result.calendarDays.last().inRange)
        assertEquals(12_000L, result.calendarDays.filter { it.inRange }.sumOf { it.expenseMinor })
    }

    @Test
    fun blankMerchantKeepsDisplayNameAndMatchesRawEmptyValue() {
        val entries = listOf(
            entry("e1", EntryType.EXPENSE, 3_000, LocalDate.of(2026, 10, 5), "cat-food-lunch", ""),
        )
        val result = StatsEngine.analyze(input(entries = entries, previous = emptyList(), refunds = emptyList(), budget = null))
        assertEquals("", result.merchants.single().merchant)
        assertEquals("未填写商户", result.merchants.single().displayName)
    }

    @Test
    fun merchantRankingKeepsFullCandidateSetForEverySortMetric() {
        val entries = listOf(
            entry("e1", EntryType.EXPENSE, 1_000, LocalDate.of(2026, 10, 5), "cat-food-lunch", "小额高频"),
            entry("e2", EntryType.EXPENSE, 1_000, LocalDate.of(2026, 10, 6), "cat-food-lunch", "小额高频"),
            entry("e3", EntryType.EXPENSE, 1_000, LocalDate.of(2026, 10, 7), "cat-food-lunch", "小额高频"),
            entry("e4", EntryType.EXPENSE, 50_000, LocalDate.of(2026, 10, 8), "cat-shop", "大额低频"),
        )
        val result = StatsEngine.analyze(input(entries = entries, previous = emptyList(), refunds = emptyList(), budget = null))
        assertEquals(2, result.merchants.size)
        assertEquals("大额低频", result.merchants.maxByOrNull { it.amountMinor }?.merchant)
        assertEquals("小额高频", result.merchants.maxByOrNull { it.count }?.merchant)
        assertEquals("大额低频", result.merchants.maxByOrNull { it.averageMinor }?.merchant)
    }

    @Test
    fun categoryCountsCountBillsOnceAndContributionsReconcileSplitRefundsAndPayments() {
        val split = entry(
            "split",
            EntryType.EXPENSE,
            10_000,
            LocalDate.of(2026, 10, 5),
            "cat-food-lunch",
        ).copy(
            splitsJson = """[{"categoryId":"cat-food-lunch","amountMinor":6000},{"categoryId":"cat-shop","amountMinor":4000}]""",
            paymentsJson = """[{"accountId":"wallet","amountMinor":7000},{"accountId":"bank","amountMinor":3000}]""",
        )
        val refund = entry("refund", EntryType.REFUND, 2_000, LocalDate.of(2026, 10, 8), linked = "split")
        val result = StatsEngine.analyze(
            input(entries = listOf(split), previous = emptyList(), refunds = listOf(refund), budget = null),
        )

        assertEquals(1, result.categories.first { it.categoryId == "cat-food" }.count)
        val contributions = StatsEngine.contributions(listOf(split), listOf(refund), categories)
        val categoryRows = contributions.filter { it.dimension == ContributionDimension.CATEGORY }
        assertEquals(4_800L, categoryRows.first { it.key == "cat-food" }.netMinor)
        assertEquals(3_200L, categoryRows.first { it.key == "cat-shop" }.netMinor)
        assertEquals(8_000L, categoryRows.sumOf { it.netMinor })
        val accountRows = contributions.filter { it.dimension == ContributionDimension.ACCOUNT }
        assertEquals(5_600L, accountRows.first { it.key == "wallet" }.netMinor)
        assertEquals(2_400L, accountRows.first { it.key == "bank" }.netMinor)
        assertEquals(8_000L, accountRows.sumOf { it.netMinor })
        assertEquals(8_000L, contributions.single { it.dimension == ContributionDimension.OVERALL }.netMinor)
    }

    @Test
    fun repeatedCategoryPartsKeepAllTheirGrossAndNetAmounts() {
        val splitJson = """[{"categoryId":"cat-food-lunch","amountMinor":3000},""" +
            """{"categoryId":"cat-food-lunch","amountMinor":2000},""" +
            """{"categoryId":"cat-shop","amountMinor":5000}]"""
        val split = entry("split-repeat", EntryType.EXPENSE, 10_000, LocalDate.of(2026, 10, 5), "cat-food-lunch")
            .copy(splitsJson = splitJson)
        val breakdown = StatsEngine.categoryBreakdown(split, 2_000, categories)
        assertEquals(5_000L to 4_000L, breakdown["cat-food-lunch"])
        assertEquals(5_000L to 4_000L, breakdown["cat-shop"])
    }

    @Test
    fun refundForEarlierBillIsNotReportedAsUnmatched() {
        val oldExpense = entry("old", EntryType.EXPENSE, 10_000, LocalDate.of(2026, 9, 20), "cat-shop")
        val refund = entry("refund", EntryType.REFUND, 2_000, LocalDate.of(2026, 10, 20), linked = "old")
        val result = StatsEngine.analyze(
        input(entries = emptyList(), previous = emptyList(), refunds = listOf(refund), budget = null)
            .copy(knownExpenseIds = setOf(oldExpense.id)),
        )
        assertEquals(0L, result.unmatchedRefundMinor)
    }
}
