package com.mochi.ledger.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochi.ledger.core.navigation.StatsDrill
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.AaOffsetSummary
import com.mochi.ledger.domain.CategorySlice
import com.mochi.ledger.domain.CategoryVariance
import com.mochi.ledger.domain.ChannelAttribution
import com.mochi.ledger.domain.ExpenseStructureMetrics
import com.mochi.ledger.domain.FinancialAnalytics
import com.mochi.ledger.domain.FinancialHealthMetrics
import com.mochi.ledger.domain.IncomeComposition
import com.mochi.ledger.domain.Insight
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.OutlierAnalysis
import com.mochi.ledger.domain.PacingPoint
import com.mochi.ledger.domain.QuarterlyRow
import com.mochi.ledger.domain.RecurringPattern
import com.mochi.ledger.domain.SpendingVelocity
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.domain.StatsInput
import com.mochi.ledger.domain.StatsRangeType
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.domain.StatsWindow
import com.mochi.ledger.domain.SubcategorySlice
import com.mochi.ledger.domain.TicketBucket
import com.mochi.ledger.domain.TimeSlotSlice
import com.mochi.ledger.domain.WeekdayWeekendStats
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate

@Immutable
internal data class StatsDerivedData(
    val previousAnalysis: StatsResult?,
    val previousPoints: List<V22TrendPoint>,
    val activeSlices: List<CategorySlice>,
    val healthMetrics: FinancialHealthMetrics?,
    val pacingSeries: List<PacingPoint>,
    val expenseStructure: ExpenseStructureMetrics,
    val categoryVariances: List<CategoryVariance>,
    val subcategorySlices: List<SubcategorySlice>,
    val weekdayWeekend: WeekdayWeekendStats,
    val channelAttribution: ChannelAttribution,
    val topEntries: List<Pair<EntryEntity, Long>>,
    val expenseSampleCount: Int,
    val incomeSampleCount: Int,
    val grossExpenseMinor: Long,
    val refundDeductedMinor: Long,
    val usefulInsights: List<Insight>,
    val ticketBuckets: List<TicketBucket>,
    val timeSlotSlices: List<TimeSlotSlice>,
    val quarterlyRows: List<QuarterlyRow>,
    val spendingVelocity: SpendingVelocity?,
    val rawOutlierAnalysis: OutlierAnalysis,
    val incomeComposition: IncomeComposition,
    val aaOffsetSummary: AaOffsetSummary,
    val recurringPatterns: List<RecurringPattern>,
)

internal fun computeStatsDerivedData(
    data: StatsResult?,
    currentSnapshot: StatsSnapshot?,
    sourceSnapshot: StatsSnapshot?,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    accountNames: Map<String, String>,
    metric: StatsMetric,
    rangeType: StatsRangeType,
    comparePrevious: Boolean,
    today: LocalDate,
): StatsDerivedData {
    val filteredCurrent = currentSnapshot?.current.orEmpty()
    val credit = StatsEngine.linkedRefundCreditFor(filteredCurrent, currentSnapshot?.refunds.orEmpty())
    val previousAnalysis = buildPreviousAnalysis(currentSnapshot, data, categories, accountNames)
    val previousPoints = buildPreviousTrendPoints(comparePrevious, previousAnalysis, data)
    val activeSlices = computeActiveSlices(data, metric, filteredCurrent, categories)
    val previousActiveSlices = computePreviousActiveSlices(data, metric, currentSnapshot, categories)
    val healthMetrics = data?.let { FinancialAnalytics.computeHealth(it, rangeType, previousAnalysis?.buckets.orEmpty(), today) }
    val pacingSeries = if (data == null) emptyList() else FinancialAnalytics.buildPacingSeries(
        data.buckets,
        previousAnalysis?.buckets.orEmpty(),
        data.budget?.totalMinor,
        healthMetrics?.totalPeriodDays ?: data.window.dayCount,
    )
    val expenseStructure = FinancialAnalytics.computeExpenseStructure(filteredCurrent, credit, categories)
    val categoryVariances = FinancialAnalytics.buildCategoryVariances(activeSlices, previousActiveSlices)
    val subcategorySlices = FinancialAnalytics.buildSubcategorySlices(filteredCurrent, credit, categories, metric == StatsMetric.INCOME)
    val weekdayWeekend = FinancialAnalytics.computeWeekdayWeekend(data?.weekdays.orEmpty())
    val channelAttribution = FinancialAnalytics.computeChannelAttribution(data?.accountSlices.orEmpty(), accounts)
    val expenseSampleCount = filteredCurrent.count { it.type == EntryType.EXPENSE }
    val incomeSampleCount = filteredCurrent.count { it.type == EntryType.INCOME }
    val grossExpenseMinor = filteredCurrent.asSequence().filter { it.type == EntryType.EXPENSE }.sumOf { it.amountMinor }
    val refundDeductedMinor = (grossExpenseMinor - (data?.expense?.currentMinor ?: grossExpenseMinor)).coerceAtLeast(0L)
    val usefulInsights = if (data == null || healthMetrics == null) emptyList() else FinancialAnalytics.buildFinancialInsights(
        healthMetrics,
        expenseStructure,
        categoryVariances,
        weekdayWeekend,
        channelAttribution,
        data.insights,
        expenseCount = expenseSampleCount,
    )
    return StatsDerivedData(
        previousAnalysis = previousAnalysis,
        previousPoints = previousPoints,
        activeSlices = activeSlices,
        healthMetrics = healthMetrics,
        pacingSeries = pacingSeries,
        expenseStructure = expenseStructure,
        categoryVariances = categoryVariances,
        subcategorySlices = subcategorySlices,
        weekdayWeekend = weekdayWeekend,
        channelAttribution = channelAttribution,
        topEntries = computeTopEntries(filteredCurrent, credit, metric),
        expenseSampleCount = expenseSampleCount,
        incomeSampleCount = incomeSampleCount,
        grossExpenseMinor = grossExpenseMinor,
        refundDeductedMinor = refundDeductedMinor,
        usefulInsights = usefulInsights,
        ticketBuckets = if (metric == StatsMetric.INCOME) {
            emptyList()
        } else {
            FinancialAnalytics.computeTicketDistribution(filteredCurrent, credit)
        },
        timeSlotSlices = if (metric == StatsMetric.INCOME) {
            emptyList()
        } else {
            FinancialAnalytics.computeTimeSlotBreakdown(filteredCurrent, credit)
        },
        quarterlyRows = if (rangeType == StatsRangeType.THIS_YEAR && data != null) {
            FinancialAnalytics.computeQuarterlySummary(data.buckets)
        } else {
            emptyList()
        },
        spendingVelocity = data?.let { FinancialAnalytics.computeSpendingVelocity(it, expenseStructure, filteredCurrent) },
        rawOutlierAnalysis = computeRawOutliers(sourceSnapshot),
        incomeComposition = FinancialAnalytics.computeIncomeComposition(filteredCurrent, categories),
        aaOffsetSummary = FinancialAnalytics.detectPotentialAaOffsets(filteredCurrent, credit),
        recurringPatterns = FinancialAnalytics.detectRecurringPatterns(filteredCurrent, categories),
    )
}

private fun buildPreviousAnalysis(
    currentSnapshot: StatsSnapshot?,
    data: StatsResult?,
    categories: List<CategoryEntity>,
    accountNames: Map<String, String>,
): StatsResult? {
    if (currentSnapshot == null || data == null) return null
    val prevWin = StatsWindow(
        start = data.window.previousStart,
        endInclusive = data.window.previousEndInclusive,
        previousStart = data.window.previousStart,
        previousEndInclusive = data.window.previousEndInclusive,
        previousCaption = "",
    )
    return StatsEngine.analyze(
        StatsInput(
            window = prevWin,
            granularity = data.granularity,
            entries = currentSnapshot.previous,
            previousEntries = emptyList(),
            refunds = currentSnapshot.refunds,
            categories = categories,
            budgetTotalMinor = null,
            accountNames = accountNames,
            entryTags = emptyMap(),
            knownExpenseIds = currentSnapshot.knownExpenseIds,
        ),
    )
}

private fun buildPreviousTrendPoints(
    comparePrevious: Boolean,
    previousAnalysis: StatsResult?,
    data: StatsResult?,
): List<V22TrendPoint> {
    val hasPrevData = previousAnalysis?.buckets?.any { it.hasData } == true
    if (!comparePrevious || data == null || !hasPrevData) {
        return emptyList()
    }
    val prevBuckets = previousAnalysis?.buckets.orEmpty()
    return prevBuckets.map { b ->
        V22TrendPoint(
            label = b.label,
            startDate = b.start,
            endDateInclusive = bucketEnd(b, data.granularity),
            expenseMinor = b.expenseMinor,
            incomeMinor = b.incomeMinor,
            balanceMinor = b.incomeMinor - b.expenseMinor,
            entryCount = b.count,
        )
    }
}

private fun computeActiveSlices(
    data: StatsResult?,
    metric: StatsMetric,
    filteredCurrent: List<EntryEntity>,
    categories: List<CategoryEntity>,
): List<CategorySlice> {
    if (data == null) return emptyList()
    return if (metric == StatsMetric.INCOME) {
        StatsEngine.categorySlicesForIncome(
            StatsInput(data.window, data.granularity, filteredCurrent, emptyList(), emptyList(), categories),
        )
    } else {
        data.categories
    }
}

private fun computePreviousActiveSlices(
    data: StatsResult?,
    metric: StatsMetric,
    currentSnapshot: StatsSnapshot?,
    categories: List<CategoryEntity>,
): List<CategorySlice> {
    if (data == null || currentSnapshot == null) return emptyList()
    return if (metric == StatsMetric.INCOME) {
        val prevWin = StatsWindow(
            data.window.previousStart,
            data.window.previousEndInclusive,
            data.window.previousStart,
            data.window.previousEndInclusive,
            "",
        )
        StatsEngine.categorySlicesForIncome(
            StatsInput(prevWin, data.granularity, currentSnapshot.previous, emptyList(), emptyList(), categories),
        )
    } else {
        data.previousCategories
    }
}

private fun computeTopEntries(
    filteredCurrent: List<EntryEntity>,
    credit: Map<String, Long>,
    metric: StatsMetric,
): List<Pair<EntryEntity, Long>> {
    val targetType = if (metric == StatsMetric.INCOME) EntryType.INCOME else EntryType.EXPENSE
    return filteredCurrent.asSequence()
        .filter { it.type == targetType }
        .map { entry ->
            val net = if (targetType == EntryType.EXPENSE) {
                (entry.amountMinor - (credit[entry.id] ?: 0L)).coerceAtLeast(0L)
            } else {
                entry.amountMinor
            }
            entry to net
        }
        .filter { it.second > 0L }
        .sortedByDescending { it.second }
        .take(5)
        .toList()
}

private fun computeRawOutliers(sourceSnapshot: StatsSnapshot?): OutlierAnalysis {
    val snap = sourceSnapshot ?: return OutlierAnalysis(emptySet(), 0L, 0L, 0L, 0L)
    val baseCredit = StatsEngine.linkedRefundCreditFor(snap.current, snap.refunds)
    return FinancialAnalytics.analyzeOutliers(snap.current, baseCredit, snap.window.dayCount)
}

@Immutable
internal data class StatsContentContext(
    val data: StatsResult,
    val derived: StatsDerivedData,
    val drillSpec: DrillSpec,
    val metric: StatsMetric,
    val trendMode: TrendViewMode,
    val trendMetric: StatsMetric,
    val rangeType: StatsRangeType,
    val periodTab: StatsPeriodTab,
    val lens: StatsLens,
    val largeText: Boolean,
    val weekStartMonday: Boolean,
    val canMoveForward: Boolean,
    val shiftedPeriodStartText: String?,
    val comparePrevious: Boolean,
    val excludeFixed: Boolean,
    val excludeOutliers: Boolean,
    val activeScopeCount: Int,
    val categoryLevelSub: Boolean,
    val showAllCategories: Boolean,
    val categoryBudgetMap: Map<String, Long>,
    val categories: List<CategoryEntity>,
    val categoryById: Map<String, CategoryEntity>,
    val accountNameById: Map<String, String>,
    val selectedPoint: Int,
    val selectedDayText: String?,
    val yearValue: Int,
    val yearEntries: List<EntryEntity>,
    val yearExcludedOutlierIds: Set<String>,
    val yearReady: Boolean,
    val yearError: String?,
    val filter: StatsFilter,
)

@Immutable
internal data class StatsContentActions(
    val onShiftPeriod: (Long) -> Unit,
    val onShowNetBreakdown: () -> Unit,
    val onSelectLens: (StatsLens) -> Unit,
    val onChangeTrendMode: (TrendViewMode) -> Unit,
    val onToggleCompare: () -> Unit,
    val onSelectPoint: (Int, LocalDate?) -> Unit,
    val onDrill: (StatsDrill) -> Unit,
    val onToggleCategoryLevel: (Boolean) -> Unit,
    val onToggleShowAllCategories: () -> Unit,
    val onOpenCategory: (CategorySlice) -> Unit,
    val onYearChange: (Int) -> Unit,
    val onRetry: () -> Unit,
    val onSelectDay: (LocalDate) -> Unit,
    val dateOf: (Long) -> LocalDate,
)

internal fun LazyListScope.addStatsLoadingOrEmptyItems(
    isLoading: Boolean,
    currentError: String?,
    data: StatsResult?,
    rangeType: StatsRangeType,
    shortRangeText: String,
    activeScopeCount: Int,
    onRetry: () -> Unit,
    onShiftLastWeek: () -> Unit,
    onSelectLast7: () -> Unit,
    onClearScope: () -> Unit,
): Boolean {
    if (isLoading) {
        item(key = "loading") {
            val tones = LocalTones.current
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(16.dp)).background(tones.soft.copy(alpha = 0.72f)))
                Box(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(16.dp)).background(tones.soft.copy(alpha = 0.55f)))
            }
        }
        return true
    }
    if (currentError != null) {
        item(key = "error") {
            val tones = LocalTones.current
            MochiCard {
                Text(currentError, style = MochiType.small, color = tones.coral)
                Spacer(Modifier.height(10.dp))
                MochiButton(stringResource(R.string.stats_retry), onRetry, primary = false)
            }
        }
        return true
    }
    if (data == null) return true
    if (!data.hasData && rangeType == StatsRangeType.THIS_WEEK && activeScopeCount == 0) {
        item(key = "empty_week") {
            val tones = LocalTones.current
            MochiCard {
                Text("本周暂无记录", style = MochiType.section, color = tones.ink)
                Spacer(Modifier.height(4.dp))
                Text("本周（$shortRangeText）还没有普通收支；可以回看上周或近 7 天滚动统计。", style = MochiType.small, color = tones.muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochiButton("看上周", onShiftLastWeek, Modifier.weight(1f))
                    MochiButton("看近7天", onSelectLast7, Modifier.weight(1f), primary = false)
                }
            }
        }
        return true
    }
    if (!data.hasData && rangeType != StatsRangeType.THIS_YEAR) {
        item(key = "empty") {
            MochiCard {
                EmptyState(
                    symbol = "≈",
                    title = if (activeScopeCount > 0) "当前范围没有账单" else "这段时间还没有账单",
                    body = if (activeScopeCount > 0) "清除筛选后可以查看这段时间的全部统计" else "记下几笔日常开销，这里会自动生成趋势与分类图",
                    actionLabel = if (activeScopeCount > 0) "清除筛选" else null,
                    onAction = onClearScope.takeIf { activeScopeCount > 0 },
                )
            }
        }
        return true
    }
    return false
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.addStatsBodyItems(
    ctx: StatsContentContext,
    actions: StatsContentActions,
    chartStateHolder: SaveableStateHolder,
) {
    if (ctx.lens == StatsLens.OVERVIEW) {
        item(key = "summary") { StatsOverviewLeadItem(ctx, actions) }
    }
    item(key = "lens_switch") {
        if (ctx.largeText) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatsLens.entries.forEach { option ->
                    Pill(option.label, selected = option == ctx.lens, onClick = { actions.onSelectLens(option) })
                }
            }
        } else {
            MochiSegmentedControl(
                options = StatsLens.entries.map { it to it.label },
                selected = ctx.lens,
                onSelect = actions.onSelectLens,
            )
        }
    }
    when (ctx.lens) {
        StatsLens.OVERVIEW -> addStatsOverviewItems(ctx, actions, chartStateHolder)
        StatsLens.BEHAVIOR -> addStatsBehaviorItems(ctx, actions)
        StatsLens.ATTRIBUTION -> addStatsAttributionItems(ctx, actions)
    }
}

@Composable
private fun StatsOverviewLeadItem(ctx: StatsContentContext, actions: StatsContentActions) {
    val swipeCardThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    val derived = ctx.derived
    Box(
        Modifier.pointerInput(ctx.periodTab, ctx.canMoveForward, ctx.shiftedPeriodStartText, ctx.yearValue, ctx.rangeType) {
            var dragTotal = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragTotal = 0f },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    dragTotal += dragAmount
                },
                onDragEnd = {
                    if (dragTotal > swipeCardThresholdPx) actions.onShiftPeriod(-1)
                    else if (dragTotal < -swipeCardThresholdPx && ctx.canMoveForward) actions.onShiftPeriod(1)
                },
            )
        },
    ) {
        StatsLeadCard(
            data = ctx.data,
            metric = ctx.metric,
            insight = if (ctx.metric == StatsMetric.EXPENSE) {
                derived.usefulInsights.firstOrNull { !it.title.contains("储蓄率") && !it.title.contains("赤字") }
            } else null,
            hasPreviousRecords = derived.previousAnalysis?.buckets?.any { it.hasData } == true,
            scopeDescription = buildList {
                when (ctx.metric) {
                    StatsMetric.EXPENSE -> {
                        add("${derived.expenseSampleCount} 笔支出")
                        if (derived.refundDeductedMinor > 0L) add("已扣退款 ${Money.formatMinor(derived.refundDeductedMinor)}")
                    }
                    StatsMetric.INCOME -> add("${derived.incomeSampleCount} 笔收入")
                    StatsMetric.NET -> add("${derived.expenseSampleCount} 笔支出 · ${derived.incomeSampleCount} 笔收入")
                }
                if (ctx.excludeFixed) add("不含固定开销")
                if (ctx.excludeOutliers) add("不含偶发大额")
            }.joinToString(" · "),
            onInspectNetExpense = actions.onShowNetBreakdown.takeIf { ctx.metric == StatsMetric.EXPENSE },
        )
    }
}

private fun LazyListScope.addStatsOverviewItems(
    ctx: StatsContentContext,
    actions: StatsContentActions,
    chartStateHolder: SaveableStateHolder,
) {
    val data = ctx.data
    val derived = ctx.derived
    item(key = "trend") {
        chartStateHolder.SaveableStateProvider("mainTrend") {
            TrendCard(
                model = TrendCardModel(
                    data = data,
                    metric = ctx.metric,
                    trendMode = ctx.trendMode,
                    comparePrevious = ctx.comparePrevious,
                    previousPoints = derived.previousPoints,
                    pacingSeries = derived.pacingSeries,
                    selectedIndex = ctx.selectedPoint,
                ),
                actions = TrendCardActions(
                    onChangeTrendMode = actions.onChangeTrendMode,
                    onToggleCompare = actions.onToggleCompare,
                    onSelect = { idx -> actions.onSelectPoint(idx, data.buckets.getOrNull(idx)?.start) },
                    onDrill = {
                        data.buckets.getOrNull(ctx.selectedPoint)?.let { bucket ->
                            actions.onDrill(
                                buildStatsDrill(
                                    ctx.drillSpec,
                                    bucket.start,
                                    bucketEnd(bucket, data.granularity),
                                    DrillOptions(
                                        typeOverride = metricTypeOverride(ctx.trendMetric),
                                        contributionDimension = "OVERALL",
                                    ),
                                ),
                            )
                        }
                    },
                    onAllEntries = {
                        actions.onDrill(
                            buildStatsDrill(
                                ctx.drillSpec,
                                data.window.start,
                                data.window.endInclusive,
                                DrillOptions(
                                    typeOverride = metricTypeOverride(ctx.trendMetric),
                                    contributionDimension = "OVERALL",
                                ),
                            ),
                        )
                    },
                ),
            )
        }
    }
    if (ctx.rangeType == StatsRangeType.THIS_YEAR && derived.quarterlyRows.isNotEmpty()) {
        item(key = "quarterly") {
            QuarterlyPnlCard(derived.quarterlyRows) { row ->
                actions.onDrill(
                    buildStatsDrill(
                        ctx.drillSpec,
                        row.start,
                        row.endInclusive,
                        DrillOptions(typeOverride = "all", contributionDimension = "OVERALL"),
                    ),
                )
            }
        }
    }
    if (derived.usefulInsights.isNotEmpty()) {
        item(key = "insights") { InsightsCard(derived.usefulInsights) }
    }
    item(key = "categories") {
        CategoryBreakdownCard(
            model = CategoryBreakdownModel(
                slices = derived.activeSlices,
                variances = derived.categoryVariances,
                subcategories = derived.subcategorySlices,
                expenseStructure = derived.expenseStructure,
                total = if (ctx.metric == StatsMetric.INCOME) data.income.currentMinor else data.expense.currentMinor,
                isIncome = ctx.metric == StatsMetric.INCOME,
                categoryById = ctx.categoryById,
                showSubLevel = ctx.categoryLevelSub,
                showAll = ctx.showAllCategories,
                categoryBudgetByParentId = ctx.categoryBudgetMap,
            ),
            actions = CategoryBreakdownActions(
                onToggleLevel = actions.onToggleCategoryLevel,
                onToggleShowAll = actions.onToggleShowAllCategories,
                onOpenCategory = actions.onOpenCategory,
                onOpenSubcategory = { sub ->
                    actions.onDrill(
                        buildStatsDrill(
                            ctx.drillSpec,
                            data.window.start,
                            data.window.endInclusive,
                            DrillOptions(
                                categoryId = sub.categoryId,
                                typeOverride = if (ctx.metric == StatsMetric.INCOME) EntryType.INCOME else EntryType.EXPENSE,
                                contributionDimension = "CATEGORY",
                                contributionKey = sub.categoryId,
                                uncategorizedOnly = sub.categoryId == null,
                                includeChildren = false,
                            ),
                        ),
                    )
                },
            ),
        )
    }
    if (ctx.rangeType == StatsRangeType.THIS_YEAR) {
        item(key = "year_heatmap") { StatsYearHeatmapItem(ctx, actions) }
    } else {
        item(key = "calendar") {
            CalendarCard(
                data = data,
                weekdayWeekend = derived.weekdayWeekend,
                selected = ctx.selectedDayText?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                onSelect = actions.onSelectDay,
                onDrill = { day -> actions.onDrill(buildStatsDrill(ctx.drillSpec, day, day)) },
                weekStartMonday = ctx.weekStartMonday,
            )
        }
    }
}

@Composable
private fun StatsYearHeatmapItem(ctx: StatsContentContext, actions: StatsContentActions) {
    val tones = LocalTones.current
    val filterSummary = buildList {
        if (ctx.excludeFixed) add("不含固定开销")
        if (ctx.excludeOutliers) add("不含偶发大额")
        ctx.filter.categoryId?.let { id -> add(ctx.categoryById[id]?.name ?: "分类") }
        ctx.filter.accountId?.let { id -> add(ctx.accountNameById[id] ?: "账户") }
        ctx.filter.source?.let { add("来源 $it") }
        ctx.filter.amountMinMinor?.let { add("≥ ${Money.formatMinor(it)}") }
        ctx.filter.amountMaxMinor?.let { add("≤ ${Money.formatMinor(it)}") }
    }.joinToString(" · ")
    MochiCard {
        if (ctx.yearError != null) {
            Text("年度记录读取失败：${ctx.yearError}", style = MochiType.small, color = tones.coral)
            Spacer(Modifier.height(8.dp))
            MochiButton(stringResource(R.string.stats_retry), actions.onRetry, primary = false)
        } else if (ctx.yearReady) {
            YearHeatmapCard(
                entries = ctx.yearEntries,
                categories = ctx.categories,
                year = ctx.yearValue,
                onYearChange = actions.onYearChange,
                onDrill = { start, end ->
                    actions.onDrill(
                        buildStatsDrill(
                            ctx.drillSpec,
                            start,
                            end,
                            DrillOptions(
                                clampToWindow = false,
                                refundWindow = LocalDate.of(ctx.yearValue, 1, 1) to LocalDate.of(ctx.yearValue, 12, 31),
                                excludedOutlierExpenseIds = ctx.yearExcludedOutlierIds,
                            ),
                        ),
                    )
                },
                filterSummary = filterSummary,
            )
        } else {
            YearHeatmapLoading(ctx.yearValue, actions.onYearChange)
        }
    }
}

private fun LazyListScope.addStatsBehaviorItems(ctx: StatsContentContext, actions: StatsContentActions) {
    val data = ctx.data
    val derived = ctx.derived
    item(key = "behavior_summary") {
        SummaryCard(
            model = SummaryCardModel(
                data = data,
                metric = ctx.metric,
                periodTab = ctx.periodTab,
                health = derived.healthMetrics,
                velocity = derived.spendingVelocity,
                expenseStructure = derived.expenseStructure,
                hasPreviousRecords = derived.previousAnalysis?.buckets?.any { it.hasData } == true,
                excludeFixed = ctx.excludeFixed,
                showBudget = ctx.rangeType == StatsRangeType.THIS_MONTH && ctx.activeScopeCount == 0,
                dominantPassiveSupport = derived.incomeComposition.dominantPassiveSupport,
                aaOffsetSummary = derived.aaOffsetSummary,
            ),
            onInspectAaOffsets = {
                val ids = derived.aaOffsetSummary.matchedExpenseIds + derived.aaOffsetSummary.matchedIncomeIds
                if (ids.isNotEmpty()) {
                    actions.onDrill(
                        buildStatsDrill(
                            ctx.drillSpec,
                            data.window.start,
                            data.window.endInclusive,
                            DrillOptions(typeOverride = "all", includeEntryIds = ids),
                        ),
                    )
                }
            },
            onInspectNetExpense = actions.onShowNetBreakdown.takeIf { ctx.metric == StatsMetric.EXPENSE },
        )
    }
    val slotsToShow = if (ctx.rangeType == StatsRangeType.THIS_YEAR) emptyList() else derived.timeSlotSlices
    if (derived.ticketBuckets.isNotEmpty() || slotsToShow.isNotEmpty()) {
        item(key = "deep_breakdown") {
            DeepBreakdownSection(derived.ticketBuckets, slotsToShow) { bucket ->
                actions.onDrill(
                    buildStatsDrill(
                        ctx.drillSpec,
                        data.window.start,
                        data.window.endInclusive,
                        DrillOptions(typeOverride = EntryType.EXPENSE),
                    ).copy(amountMinMinor = bucket.minMinor, amountMaxMinor = bucket.maxMinor),
                )
            }
        }
    }
    if (derived.incomeComposition.totalMinor > 0L) {
        item(key = "income_composition") { IncomeCompositionCard(derived.incomeComposition) }
    }
    if (derived.ticketBuckets.isEmpty() && slotsToShow.isEmpty() && derived.incomeComposition.totalMinor <= 0L) {
        item(key = "behavior_empty") {
            MochiCard { EmptyState("◔", "暂无习惯分布数据", "当前视角暂无可统计的支出分档、消费时段或收入来源记录。") }
        }
    }
}

private fun LazyListScope.addStatsAttributionItems(ctx: StatsContentContext, actions: StatsContentActions) {
    val data = ctx.data
    val derived = ctx.derived
    if (derived.topEntries.isNotEmpty()) {
        item(key = "top_entries") {
            TopEntriesCard(
                entries = derived.topEntries,
                isIncome = ctx.metric == StatsMetric.INCOME,
                categoryById = ctx.categoryById,
                accountNameById = ctx.accountNameById,
                onClickEntry = { entry ->
                    val d = actions.dateOf(entry.occurredAt)
                    actions.onDrill(buildStatsDrill(ctx.drillSpec, d, d, DrillOptions(typeOverride = entry.type)))
                },
            )
        }
    }
    if (data.merchants.isNotEmpty() || data.accountSlices.isNotEmpty()) {
        item(key = "merchant_account") {
            MerchantAndAccountCard(data, derived.channelAttribution) { merchant ->
                actions.onDrill(
                    buildStatsDrill(
                        ctx.drillSpec,
                        data.window.start,
                        data.window.endInclusive,
                        DrillOptions(
                            merchant = merchant,
                            typeOverride = EntryType.EXPENSE,
                            contributionDimension = "MERCHANT",
                            contributionKey = merchant,
                        ),
                    ),
                )
            }
        }
    }
    val showRecurring = ctx.metric != StatsMetric.INCOME && derived.recurringPatterns.isNotEmpty() &&
        ctx.rangeType in setOf(
            StatsRangeType.THIS_YEAR, StatsRangeType.LAST_90, StatsRangeType.THIS_HALF_YEAR,
            StatsRangeType.LAST_HALF_YEAR, StatsRangeType.THIS_MONTH, StatsRangeType.CUSTOM,
        )
    if (showRecurring) {
        item(key = "recurring_patterns") {
            RecurringPatternsCard(derived.recurringPatterns) { merchant ->
                actions.onDrill(
                    buildStatsDrill(
                        ctx.drillSpec,
                        data.window.start,
                        data.window.endInclusive,
                        DrillOptions(
                            merchant = merchant,
                            typeOverride = EntryType.EXPENSE,
                            contributionDimension = "MERCHANT",
                            contributionKey = merchant,
                        ),
                    ),
                )
            }
        }
    }
    if (ctx.metric != StatsMetric.INCOME && derived.aaOffsetSummary.estimatedOffsetMinor > 0L) {
        item(key = "aa_audit") {
            AaOffsetAuditCard(derived.aaOffsetSummary) {
                val ids = derived.aaOffsetSummary.matchedExpenseIds + derived.aaOffsetSummary.matchedIncomeIds
                actions.onDrill(
                    buildStatsDrill(
                        ctx.drillSpec,
                        data.window.start,
                        data.window.endInclusive,
                        DrillOptions(typeOverride = "all", includeEntryIds = ids.takeIf { it.isNotEmpty() }),
                    ),
                )
            }
        }
    }
    val attributionEmpty = derived.topEntries.isEmpty() && data.merchants.isEmpty() &&
        data.accountSlices.isEmpty() && derived.recurringPatterns.isEmpty() &&
        derived.aaOffsetSummary.estimatedOffsetMinor <= 0L
    if (attributionEmpty) {
        item(key = "attribution_empty") {
            MochiCard { EmptyState("◎", "暂无排行与周期账单", "当期有消费记录或跨月固定扣款后，会自动整理商户排行与周期特征。") }
        }
    }
}
