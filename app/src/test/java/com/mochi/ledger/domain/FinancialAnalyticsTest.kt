package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class FinancialAnalyticsTest {
    private val now = 1_760_000_000_000L

    private val categories = listOf(
        CategoryEntity("cat-food", null, "expense", "餐饮美食", "bowl", 0, false, now),
        CategoryEntity("cat-food-lunch", "cat-food", "expense", "午餐", "bento", 1, false, now),
        CategoryEntity("cat-home", null, "expense", "居住生活", "house", 3, false, now),
        CategoryEntity("cat-home-rent", "cat-home", "expense", "房租", "key", 0, false, now),
        CategoryEntity("cat-sub", null, "expense", "数码订阅", "subscription", 5, false, now),
        CategoryEntity("cat-sub-cloud", "cat-sub", "expense", "云服务", "cloud", 1, false, now),
    )

    private val accounts = listOf(
        AccountEntity("acc-wx", "微信零钱", AccountType.ASSET, AccountType.WALLET, 0, now, sortOrder = 0, createdAt = now),
        AccountEntity("acc-card", "信用卡", AccountType.LIABILITY, AccountType.CREDIT, 0, now, sortOrder = 1, createdAt = now),
    )

    @Test
    fun computeHealthEvaluatesSavingsGradesProjectionAndBudgetQuota() {
        val window = StatsRange(StatsRangeType.THIS_MONTH).window(LocalDate.of(2026, 11, 15))
        val result = StatsResult(
            window = window,
            granularity = Granularity.DAY,
            expense = KpiChange(150_000, 120_000),
            income = KpiChange(300_000, 300_000),
            net = KpiChange(150_000, 180_000),
            averageDailyMinor = 10_000,
            buckets = (1..15).map { day ->
                TrendBucket(LocalDate.of(2026, 11, day), "11/$day", 10_000, 0, 1, true, expenseCount = 1)
            },
            categories = emptyList(),
            merchants = emptyList(),
            calendarDays = emptyList(),
            weekdays = emptyList(),
            hours = emptyList(),
            insights = emptyList(),
            refundedMinor = 0,
            unmatchedRefundMinor = 0,
            sampleCount = 15,
            missingTimeCount = 0,
            budget = BudgetProgress(
                totalMinor = 300_000,
                spentMinor = 150_000,
                remainingMinor = 150_000,
                percent = 50.0,
                over = false,
            ),
        )
        val prevBuckets = (1..15).map { day ->
            TrendBucket(LocalDate.of(2026, 10, day), "10/$day", 8_000, 0, 1, true, expenseCount = 1)
        }

        val health = FinancialAnalytics.computeHealth(
            data = result,
            rangeType = StatsRangeType.THIS_MONTH,
            previousBuckets = prevBuckets,
            today = LocalDate.of(2026, 11, 15),
        )

        assertEquals(SavingsGrade.STRONG, health.savingsGrade)
        assertEquals(50.0, health.savingsRatePercent!!, 0.01)
        assertTrue(health.isOngoingPeriod)
        assertEquals(15, health.remainingDays)
        assertEquals(300_000L, health.projectedExpenseMinor)
        assertEquals(10_000L, health.dailyBudgetQuotaMinor)
        assertEquals(120_000L, health.mtdPreviousExpenseMinor)

        val deficitHealth = FinancialAnalytics.computeHealth(
            data = result.copy(expense = KpiChange(400_000, 100_000)),
            rangeType = StatsRangeType.LAST_MONTH,
            today = LocalDate.of(2026, 11, 15),
        )
        assertEquals(SavingsGrade.DEFICIT, deficitHealth.savingsGrade)
        assertFalse(deficitHealth.isOngoingPeriod)
        assertNull(deficitHealth.projectedExpenseMinor)
    }

    @Test
    fun buildPacingSeriesAccumulatesSpendAndBudgetDiagonal() {
        val current = listOf(
            TrendBucket(LocalDate.of(2026, 11, 1), "11/1", 2_000, 0, 1, true),
            TrendBucket(LocalDate.of(2026, 11, 2), "11/2", 3_000, 0, 1, true),
        )
        val previous = listOf(
            TrendBucket(LocalDate.of(2026, 10, 1), "10/1", 1_500, 0, 1, true),
            TrendBucket(LocalDate.of(2026, 10, 2), "10/2", 2_500, 0, 1, true),
        )

        val series = FinancialAnalytics.buildPacingSeries(
            currentBuckets = current,
            previousBuckets = previous,
            budgetTotalMinor = 30_000,
            totalPeriodDays = 30,
        )

        assertEquals(2, series.size)
        assertEquals(2_000L, series[0].currentCumulativeMinor)
        assertEquals(5_000L, series[1].currentCumulativeMinor)
        assertEquals(1_500L, series[0].previousCumulativeMinor)
        assertEquals(4_000L, series[1].previousCumulativeMinor)
        assertEquals(1_000L, series[0].budgetGuideMinor)
        assertEquals(2_000L, series[1].budgetGuideMinor)
    }

    @Test
    fun pacingOmitsBlankComparisonButKeepsRecordedZero() {
        val current = TrendBucket(LocalDate.of(2026, 11, 1), "11/1", 2_000, 0, 1, true)
        val blank = TrendBucket(LocalDate.of(2026, 10, 1), "10/1", 0, 0, 0, false)
        val recordedZero = blank.copy(count = 1, hasData = true, incomeMinor = 2_000)

        val absent = FinancialAnalytics.buildPacingSeries(listOf(current), listOf(blank), null, 1)
        val recorded = FinancialAnalytics.buildPacingSeries(listOf(current), listOf(recordedZero), null, 1)

        assertNull(absent.single().previousCumulativeMinor)
        assertEquals(0L, recorded.single().previousCumulativeMinor)
    }

    @Test
    fun expenseStructureSeparatesFixedAndDiscretionaryAfterRefunds() {
        val t = LocalDate.of(2026, 11, 5).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val rent = entryRow("e1", 200_000, "cat-home-rent", "acc-wx", t, true, "房东")
        val cloud = entryRow("e2", 5_000, "cat-sub-cloud", "acc-card", t, true, "iCloud", source = EntrySource.RECURRING)
        val lunch = entryRow("e3", 4_000, "cat-food-lunch", "acc-wx", t, true, "小馆")

        val structure = FinancialAnalytics.computeExpenseStructure(
            entries = listOf(rent, cloud, lunch),
            credit = mapOf("e3" to 1_000L),
            categories = categories,
        )

        assertEquals(205_000L, structure.fixedMinor)
        assertEquals(3_000L, structure.discretionaryMinor)
        assertEquals(2, structure.fixedCount)
        assertEquals(1, structure.discretionaryCount)
    }

    private fun entryRow(
        id: String,
        amountMinor: Long,
        categoryId: String,
        accountId: String,
        occurredAt: Long,
        timeKnown: Boolean,
        merchant: String,
        note: String = "",
        type: String = EntryType.EXPENSE,
        source: String = EntrySource.MANUAL,
        affectsAssets: Boolean = true,
    ) = EntryEntity(
        id = id,
        ledgerId = "l1",
        type = type,
        amountMinor = amountMinor,
        categoryId = categoryId,
        primaryAccountId = accountId,
        counterAccountId = null,
        occurredAt = occurredAt,
        timeKnown = timeKnown,
        merchant = merchant,
        note = note,
        source = source,
        createdAt = occurredAt,
        updatedAt = occurredAt,
        affectsAssets = affectsAssets,
    )

    private fun incomeRow(
        id: String,
        amountMinor: Long,
        categoryId: String,
        occurredAt: Long,
        merchant: String,
        source: String = EntrySource.MANUAL,
    ) = entryRow(
        id = id,
        amountMinor = amountMinor,
        categoryId = categoryId,
        accountId = "acc-wx",
        occurredAt = occurredAt,
        timeKnown = true,
        merchant = merchant,
        type = EntryType.INCOME,
        source = source,
    )

    @Test
    fun subcategorySlicesAndVariancesComputeAccurately() {
        val t = LocalDate.of(2026, 11, 5).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val lunch = entryRow("e1", 3_600, "cat-food-lunch", "acc-wx", t, true, "小馆")
        val subs = FinancialAnalytics.buildSubcategorySlices(listOf(lunch), emptyMap(), categories, isIncome = false)

        assertEquals(1, subs.size)
        assertEquals("午餐", subs.first().name)
        assertEquals("餐饮美食", subs.first().parentName)
        assertEquals("bento", subs.first().iconKey)

        val currentSlices = listOf(CategorySlice("cat-food", "餐饮美食", "餐饮美食", 12_000, 3, 1.0, 0))
        val prevSlices = listOf(CategorySlice("cat-food", "餐饮美食", "餐饮美食", 10_000, 2, 1.0, 0))
        val variances = FinancialAnalytics.buildCategoryVariances(currentSlices, prevSlices)
        assertEquals(2_000L, variances.first().deltaMinor)
        assertEquals(20.0, variances.first().deltaPercent!!, 0.01)
    }

    @Test
    fun weekdayWeekendAndChannelAttributionComputeCorrectShares() {
        val weekdays = listOf(
            WeekdayRow(DayOfWeek.MONDAY, "周一", 2_000, 1, 2_000),
            WeekdayRow(DayOfWeek.TUESDAY, "周二", 2_000, 1, 2_000),
            WeekdayRow(DayOfWeek.SATURDAY, "周六", 6_000, 1, 6_000),
        )
        val ww = FinancialAnalytics.computeWeekdayWeekend(weekdays)
        assertEquals(2_000L, ww.weekdayAvgMinor)
        assertEquals(6_000L, ww.weekendAvgMinor)
        assertEquals(200.0, ww.weekendDeltaPercent!!, 0.01)
        assertEquals("周六", ww.peakDayLabel)

        val attribution = FinancialAnalytics.computeChannelAttribution(
            accountSlices = listOf(
                AccountSlice("acc-wx", "微信零钱", 3_000, 2),
                AccountSlice("acc-card", "信用卡", 7_000, 1),
            ),
            accounts = accounts,
        )
        assertEquals(3_000L, attribution.assetMinor)
        assertEquals(7_000L, attribution.creditMinor)
        assertEquals(0.7f, attribution.creditShare, 0.01f)
        assertEquals("信用卡", attribution.topChannelName)
    }

    @Test
    fun ticketDistributionTimeSlotsQuarterlySummaryAndVelocityWork() {
        val zone = ZoneId.of("Asia/Shanghai")
        val morning = LocalDate.of(2026, 3, 10).atTime(8, 30).atZone(zone).toInstant().toEpochMilli()
        val noon = LocalDate.of(2026, 3, 10).atTime(12, 15).atZone(zone).toInstant().toEpochMilli()
        val night = LocalDate.of(2026, 3, 12).atTime(23, 10).atZone(zone).toInstant().toEpochMilli()
        val rentTime = LocalDate.of(2026, 3, 1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        val e1 = entryRow("t1", 1_200, "cat-food-lunch", "acc-wx", morning, true, "早餐店")
        val e2 = entryRow("t2", 4_500, "cat-food-lunch", "acc-wx", noon, true, "快餐")
        val e3 = entryRow("t3", 18_000, "cat-food-lunch", "acc-card", night, true, "夜宵")
        val e4 = entryRow("t4", 200_000, "cat-home-rent", "acc-wx", rentTime, false, "房东")

        val entries = listOf(e1, e2, e3, e4)
        val buckets = FinancialAnalytics.computeTicketDistribution(entries, emptyMap())
        assertEquals(4, buckets.size)
        assertEquals(1, buckets[0].count) // < 20
        assertEquals(1, buckets[1].count) // 20 - 100
        assertEquals(1, buckets[2].count) // 100 - 500
        assertEquals(1, buckets[3].count) // >= 500

        val slots = FinancialAnalytics.computeTimeSlotBreakdown(entries, emptyMap(), zone)
        assertEquals(1_200L, slots.first { it.label == "早" }.amountMinor)
        assertEquals(4_500L, slots.first { it.label == "午" }.amountMinor)
        assertEquals(18_000L, slots.first { it.label == "夜" }.amountMinor)

        val monthBuckets = (1..6).map { m ->
            TrendBucket(LocalDate.of(2026, m, 1), "${m}月", 100_000L, 200_000L, 1, true, expenseCount = 1, incomeCount = 1)
        }
        val quarters = FinancialAnalytics.computeQuarterlySummary(monthBuckets)
        assertEquals(2, quarters.size)
        assertEquals(600_000L, quarters[0].incomeMinor)
        assertEquals(300_000L, quarters[0].expenseMinor)
        assertEquals(300_000L, quarters[0].netMinor)
        assertEquals(50.0, quarters[0].savingsRatePercent!!, 0.01)
    }

    @Test
    fun outliersIncomeCompositionAaOffsetsAndRecurringPatternsWork() {
        val zone = ZoneId.of("Asia/Shanghai")
        val allCats = categories + listOf(
            CategoryEntity("cat-edu", null, "expense", "学习教育", "book-open", 8, false, now),
            CategoryEntity("cat-edu-tuition", "cat-edu", "expense", "学费培训", "book-open", 0, false, now),
            CategoryEntity("cat-salary", null, "income", "工资收入", "banknote", 0, false, now),
            CategoryEntity("cat-salary-part", "cat-salary", "income", "兼职", "briefcase", 1, false, now),
            CategoryEntity("cat-other-income", null, "income", "其他收入", "coin-sprout", 1, false, now),
            CategoryEntity("cat-other-income-allowance", "cat-other-income", "income", "生活费", "heart-hand", 4, false, now),
            CategoryEntity("cat-other-income-aa", "cat-other-income", "income", "AA回款", "swap", 5, false, now),
        )
        fun ts(month: Int, day: Int, hour: Int = 12) =
            LocalDate.of(2026, month, day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

        val expenses = (1..8).map { idx ->
            entryRow("e$idx", 1_500, "cat-food-lunch", "acc-wx", ts(idx.coerceAtMost(8), 5), true, "凯路创新", source = EntrySource.IMPORT)
        } + listOf(
            entryRow("e-tuition", 731_000, "cat-edu-tuition", "acc-wx", ts(8, 23), true, "岭南师范学院", "平台缴费", source = EntrySource.IMPORT),
            entryRow("e-dinner", 14_000, "cat-food-lunch", "acc-wx", ts(9, 10, 18), true, "火锅店", source = EntrySource.IMPORT),
        )
        val incomes = listOf(
            incomeRow("i-fam", 200_000, "cat-other-income-allowance", ts(9, 1), "爸爸", EntrySource.IMPORT),
            incomeRow("i-work", 30_000, "cat-salary-part", ts(9, 2), "课时费", EntrySource.IMPORT),
            incomeRow("i-aa1", 3_500, "cat-other-income-aa", ts(9, 10, 19), "同学A", EntrySource.IMPORT),
            incomeRow("i-aa2", 3_500, "cat-other-income-aa", ts(9, 10, 20), "同学B", EntrySource.IMPORT),
        )

        val outliers = FinancialAnalytics.analyzeOutliers(expenses, emptyMap(), 300)
        assertTrue("e-tuition" in outliers.outlierIds)
        assertEquals(731_000L, outliers.outlierMinor)
        assertEquals(26_000L, outliers.regularExpenseMinor)

        val comp = FinancialAnalytics.computeIncomeComposition(incomes, allCats)
        assertEquals(30_000L, comp.earnedMinor)
        assertEquals(200_000L, comp.allowanceMinor)
        assertEquals(7_000L, comp.aaAndGiftMinor)
        assertTrue(comp.dominantPassiveSupport)

        val aa = FinancialAnalytics.detectPotentialAaOffsets(expenses + incomes, emptyMap(), zone)
        assertEquals(1, aa.matchedExpenseCount)
        assertEquals(7_000L, aa.estimatedOffsetMinor)

        val patterns = FinancialAnalytics.detectRecurringPatterns(expenses, allCats, zone)
        assertEquals(1, patterns.size)
        assertEquals("凯路创新", patterns.first().merchant)
        assertEquals(8, patterns.first().count)
        assertTrue(patterns.first().isFixedAmount)
    }

    @Test
    fun aaAndRecurringFiltersRejectSupermarketRetailNoiseAndSmallUnrelatedTransfers() {
        val zone = ZoneId.of("Asia/Shanghai")
        val allCats = categories + listOf(
            CategoryEntity("cat-shop", null, "expense", "日常购物", "tote", 1, false, now),
            CategoryEntity("cat-shop-supplies", "cat-shop", "expense", "生活用品", "bottle", 0, false, now),
            CategoryEntity("cat-other-income", null, "income", "其他收入", "coin-sprout", 1, false, now),
            CategoryEntity("cat-other-income-aa", "cat-other-income", "income", "AA回款", "swap", 5, false, now),
            CategoryEntity("cat-other-income-gift", "cat-other-income", "income", "礼金", "gift", 1, false, now),
            CategoryEntity("cat-side-income", null, "income", "经营与交易", "store", 2, false, now),
            CategoryEntity("cat-side-income-freelance", "cat-side-income", "income", "自由职业", "briefcase", 1, false, now),
            CategoryEntity("cat-other-income-scholarship", "cat-other-income", "income", "奖学助学金", "grad-cap", 7, false, now),
        )
        fun ts(month: Int, day: Int, hour: Int = 12) =
            LocalDate.of(2026, month, day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

        // 高频但金额浮动大的零售/外卖/超市不应进入周期订阅榜
        val retailNoise = (1..4).flatMap { m ->
            listOf(
                entryRow("mt-$m-1", 1800L * m, "cat-food-lunch", "acc-wx", ts(m, 3), true, "美团", source = EntrySource.IMPORT),
                entryRow("mt-$m-2", 6500L, "cat-food-lunch", "acc-wx", ts(m, 9), true, "美团", source = EntrySource.IMPORT),
                entryRow("sm-$m", 900L * m, "cat-shop-supplies", "acc-wx", ts(m, 14), true, "师苑超市", source = EntrySource.IMPORT),
            )
        }
        val trueSubscription = (1..3).map { m ->
            entryRow("icloud-$m", 2_100L, "cat-sub-cloud", "acc-wx", ts(m, 1), true, "iCloud", source = EntrySource.IMPORT)
        }
        val patterns = FinancialAnalytics.detectRecurringPatterns(retailNoise + trueSubscription, allCats, zone)
        assertEquals(listOf("iCloud"), patterns.map { it.merchant })
        assertTrue(patterns.single().isFixedAmount)

        // 无关的小额零售 + 隔夜随机小额转账/群红包不应误匹配成 AA
        val noiseExpenses = listOf(
            entryRow("shop-12", 1_250L, "cat-shop-supplies", "acc-wx", ts(5, 10, 12), true, "便利店", source = EntrySource.IMPORT),
            entryRow("game-18", 1_800L, "cat-shop-supplies", "acc-wx", ts(5, 10, 15), true, "游戏充值", source = EntrySource.IMPORT),
            entryRow("meal-170", 17_000L, "cat-food-lunch", "acc-wx", ts(5, 11, 18), true, "聚餐火锅", source = EntrySource.IMPORT),
        )
        val noiseIncomes = listOf(
            incomeRow("inc-3", 300L, "cat-other-income-aa", ts(5, 10, 14), "路人", EntrySource.IMPORT),
            incomeRow("inc-gift", 355L, "cat-other-income-gift", ts(5, 10, 16), "群红包", EntrySource.IMPORT),
            incomeRow("inc-aa1", 4_250L, "cat-other-income-aa", ts(5, 11, 19), "室友A", EntrySource.IMPORT),
            incomeRow("inc-aa2", 4_250L, "cat-other-income-aa", ts(5, 11, 20), "室友B", EntrySource.IMPORT),
            incomeRow("inc-freelance", 80_000L, "cat-side-income-freelance", ts(5, 12, 10), "项目外包"),
            incomeRow("inc-scholar", 100_000L, "cat-other-income-scholarship", ts(5, 13, 10), "奖学金"),
        )
        val aa = FinancialAnalytics.detectPotentialAaOffsets(noiseExpenses + noiseIncomes, emptyMap(), zone)
        assertEquals(setOf("meal-170"), aa.matchedExpenseIds)
        assertEquals(8_500L, aa.estimatedOffsetMinor)

        val comp = FinancialAnalytics.computeIncomeComposition(noiseIncomes, allCats)
        assertEquals(80_000L, comp.earnedMinor)
        assertEquals(100_000L, comp.allowanceMinor)
    }

    @Test
    fun smallExpenseSamplePrefersSampleLimitInsightOverFixedShareClaim() {
        val health = FinancialHealthMetrics(
            savingsRatePercent = 40.0,
            savingsGrade = SavingsGrade.STRONG,
            elapsedDays = 10,
            totalPeriodDays = 30,
            remainingDays = 20,
            isOngoingPeriod = true,
            projectedExpenseMinor = null,
            projectedNetMinor = null,
            dailyBudgetQuotaMinor = null,
            mtdPreviousExpenseMinor = null,
        )
        val structure = ExpenseStructureMetrics(
            fixedMinor = 20_000L,
            discretionaryMinor = 14_000L,
            fixedCount = 1,
            discretionaryCount = 2,
        )
        val channel = ChannelAttribution(
            assetMinor = 34_000L,
            creditMinor = 0L,
            unassignedMinor = 0L,
            totalMinor = 34_000L,
            creditShare = 0f,
            assetShare = 1f,
            topChannelName = "支付宝",
            topChannelShare = 1f,
        )
        val weekdayWeekend = WeekdayWeekendStats(3_000L, 2_000L, 0.0, "周六", 3_000L)

        val smallInsights = FinancialAnalytics.buildFinancialInsights(
            health = health,
            structure = structure,
            variances = emptyList(),
            weekdayWeekend = weekdayWeekend,
            channel = channel,
            baseInsights = emptyList(),
            expenseCount = 3,
        )
        assertEquals(1, smallInsights.size)
        assertEquals("样本有限（本期仅 3 笔支出）", smallInsights.single().title)

        val enoughInsights = FinancialAnalytics.buildFinancialInsights(
            health = health,
            structure = structure,
            variances = emptyList(),
            weekdayWeekend = weekdayWeekend,
            channel = channel,
            baseInsights = emptyList(),
            expenseCount = 5,
        )
        assertTrue(enoughInsights.any { it.title.startsWith("固定支出占 58%") || it.title.startsWith("固定支出占 59%") })
    }
}
