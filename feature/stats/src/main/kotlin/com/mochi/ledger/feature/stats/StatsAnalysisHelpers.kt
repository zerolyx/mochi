package com.mochi.ledger.feature.stats

import androidx.compose.runtime.Immutable
import com.mochi.ledger.core.navigation.StatsDrill
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.FinancialAnalytics
import com.mochi.ledger.domain.Granularity
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.domain.StatsInput
import com.mochi.ledger.domain.StatsRange
import com.mochi.ledger.domain.StatsRangeType
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.domain.StatsWindow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

@Immutable
internal data class AnalyzedStatsBundle(
    val result: StatsResult,
    val snapshot: StatsSnapshot,
    val excludedOutlierIds: Set<String>,
)

internal fun resolvePeriodTab(rangeType: StatsRangeType): StatsPeriodTab = when (rangeType) {
    StatsRangeType.LAST_7, StatsRangeType.LAST_30, StatsRangeType.LAST_90 -> StatsPeriodTab.RECENT
    StatsRangeType.THIS_WEEK -> StatsPeriodTab.WEEK
    StatsRangeType.THIS_MONTH -> StatsPeriodTab.MONTH
    StatsRangeType.THIS_YEAR -> StatsPeriodTab.YEAR
    else -> StatsPeriodTab.CUSTOM
}

internal fun resolveActiveRange(
    rangeType: StatsRangeType,
    customStart: LocalDate,
    customEnd: LocalDate,
    shiftedStartText: String?,
    shiftedEndText: String?,
): StatsRange = if (rangeType != StatsRangeType.CUSTOM && shiftedStartText != null && shiftedEndText != null) {
    val shiftedStart = runCatching { LocalDate.parse(shiftedStartText) }.getOrDefault(customStart)
    val shiftedEnd = runCatching { LocalDate.parse(shiftedEndText) }.getOrDefault(customEnd)
    StatsRange(
        StatsRangeType.CUSTOM,
        shiftedStart,
        if (shiftedEnd.isBefore(shiftedStart)) shiftedStart else shiftedEnd,
        comparisonType = rangeType,
    )
} else {
    StatsRange(
        rangeType,
        customStart,
        if (rangeType == StatsRangeType.CUSTOM && customEnd.isBefore(customStart)) customStart else customEnd,
    )
}

internal fun resolvePeriodLabels(
    rangeType: StatsRangeType,
    rangeWindow: StatsWindow,
    today: LocalDate,
    weekStartMonday: Boolean,
): Pair<String, String> {
    val firstDayOfWeek = if (weekStartMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    val currentWeekStart = today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    val title = when (rangeType) {
        StatsRangeType.THIS_WEEK -> when (rangeWindow.start) {
            currentWeekStart -> "本周"
            currentWeekStart.minusWeeks(1) -> "上周"
            else -> "${rangeWindow.start.monthValue}/${rangeWindow.start.dayOfMonth}–" +
                "${rangeWindow.endInclusive.monthValue}/${rangeWindow.endInclusive.dayOfMonth}"
        }
        StatsRangeType.THIS_MONTH, StatsRangeType.LAST_MONTH ->
            YearMonth.from(rangeWindow.start).let { "${it.year}年${it.monthValue}月" }
        StatsRangeType.THIS_YEAR -> "${rangeWindow.start.year}年"
        else -> rangeType.label
    }
    val shortRange = if (rangeWindow.start.year == rangeWindow.endInclusive.year) {
        "${rangeWindow.start.monthValue}.${rangeWindow.start.dayOfMonth}–" +
            "${rangeWindow.endInclusive.monthValue}.${rangeWindow.endInclusive.dayOfMonth}"
    } else {
        rangeWindow.dateRangeText()
    }
    return title to shortRange
}

internal fun computeShiftedPeriodBounds(
    range: StatsRange,
    rangeType: StatsRangeType,
    direction: Long,
    today: LocalDate,
    monthStartDay: Int,
    weekStartMonday: Boolean,
): Pair<LocalDate, LocalDate>? {
    val window = range.window(today, monthStartDay, weekStartMonday)
    val shifted = when (rangeType) {
        StatsRangeType.THIS_WEEK, StatsRangeType.LAST_7 -> {
            val start = window.start.plusWeeks(direction)
            start to minOf(start.plusDays(6), today)
        }
        StatsRangeType.THIS_MONTH, StatsRangeType.LAST_MONTH -> {
            val targetMonth = YearMonth.from(window.start).plusMonths(direction)
            val (start, end) = BillingCycle.monthRange(targetMonth, monthStartDay)
            start to minOf(end, today)
        }
        StatsRangeType.THIS_YEAR -> {
            val year = window.start.year + direction.toInt()
            LocalDate.of(year, 1, 1) to minOf(LocalDate.of(year, 12, 31), today)
        }
        StatsRangeType.THIS_HALF_YEAR -> {
            val start = window.start.plusMonths(6 * direction)
            start to minOf(start.plusMonths(6).minusDays(1), today)
        }
        else -> window.start.plusDays(window.dayCount.toLong() * direction) to
            minOf(window.endInclusive.plusDays(window.dayCount.toLong() * direction), today)
    }
    if (shifted.first.isAfter(today)) return null
    return shifted.first to minOf(shifted.second, today)
}

internal fun runStatsAnalysis(
    snap: StatsSnapshot,
    activeFilter: StatsFilter,
    activeCategoryIds: Set<String>?,
    activeCategories: List<CategoryEntity>,
    activeAccountNames: Map<String, String>,
    rangeGranularity: Granularity,
    monthStartDay: Int,
    weekStartMonday: Boolean,
    excludeFixed: Boolean,
    excludeOutliers: Boolean,
): AnalyzedStatsBundle {
    val activeCatById = activeCategories.associateBy { it.id }
    val baseCredit = StatsEngine.linkedRefundCreditFor(snap.current, snap.refunds)
    val basePrevCredit = StatsEngine.linkedRefundCreditFor(snap.previous, snap.refunds)
    val currentOutlierIds = if (excludeOutliers) {
        FinancialAnalytics.analyzeOutliers(snap.current, baseCredit, snap.window.dayCount).outlierIds
    } else emptySet()
    val prevOutlierIds = if (excludeOutliers) {
        FinancialAnalytics.analyzeOutliers(snap.previous, basePrevCredit, snap.window.dayCount).outlierIds
    } else emptySet()

    fun keepEntry(entry: EntryEntity, outlierIds: Set<String>): Boolean {
        if (!matchesStatsFilter(entry, activeFilter, activeCategoryIds)) return false
        if (excludeFixed && entry.type == EntryType.EXPENSE &&
            FinancialAnalytics.isFixedExpenseCategory(activeCatById[entry.categoryId], entry.source)
        ) return false
        return entry.id !in outlierIds
    }

    val scopedCurrent = snap.current.filter { keepEntry(it, currentOutlierIds) }
    val scopedPrevious = snap.previous.filter { keepEntry(it, prevOutlierIds) }
    val visibleIds = (scopedCurrent.asSequence() + scopedPrevious.asSequence()).map { it.id }.toSet()
    val scopedRefunds = snap.refunds.filter { refund ->
        refund.linkedEntryId !in currentOutlierIds && refund.linkedEntryId !in prevOutlierIds &&
            (keepEntry(refund, emptySet()) || refund.linkedEntryId in visibleIds)
    }
    val startMillis = snap.window.startMillis(ZoneId.systemDefault())
    val (currentEntries, currentRefunds) = projectStatsCategory(
        scopedCurrent,
        scopedRefunds.filter { it.occurredAt >= startMillis },
        activeCategoryIds,
        activeCategories,
    )
    val (previousEntries, previousRefunds) = projectStatsCategory(
        scopedPrevious,
        scopedRefunds.filter { it.occurredAt < startMillis },
        activeCategoryIds,
        activeCategories,
    )
    val refunds = previousRefunds + currentRefunds
    val input = StatsInput(
        window = snap.window,
        granularity = rangeGranularity,
        entries = currentEntries,
        previousEntries = previousEntries,
        refunds = refunds,
        categories = activeCategories,
        budgetTotalMinor = snap.budgetTotalMinor,
        accountNames = activeAccountNames,
        entryTags = snap.entryTags,
        knownExpenseIds = snap.knownExpenseIds,
        weekStartMonday = weekStartMonday,
        monthStartDay = monthStartDay,
    )
    return AnalyzedStatsBundle(
        result = StatsEngine.analyze(input),
        snapshot = snap.copy(
            current = currentEntries,
            previous = previousEntries,
            refunds = refunds,
            categories = activeCategories,
            accountNames = activeAccountNames,
        ),
        excludedOutlierIds = currentOutlierIds,
    )
}

internal fun filterYearEntries(
    raw: List<EntryEntity>,
    activeFilter: StatsFilter,
    activeCategoryIds: Set<String>?,
    categories: List<CategoryEntity>,
    excludeFixed: Boolean,
    excludeOutliers: Boolean,
): Pair<List<EntryEntity>, Set<String>> {
    val categoryMap = categories.associateBy { it.id }
    val yearRefunds = raw.filter { it.type == EntryType.REFUND }
    val yearCredit = StatsEngine.linkedRefundCreditFor(raw, yearRefunds)
    val fixedIds = if (excludeFixed) {
        raw.asSequence()
            .filter { it.type == EntryType.EXPENSE && FinancialAnalytics.isFixedExpenseCategory(categoryMap[it.categoryId], it.source) }
            .map { it.id }
            .toSet()
    } else emptySet()
    val outlierIds = if (excludeOutliers) FinancialAnalytics.analyzeOutliers(raw, yearCredit, 365).outlierIds else emptySet()
    val excludedIds = fixedIds + outlierIds
    val scoped = raw.filterNot { it.id in excludedIds || (it.type == EntryType.REFUND && it.linkedEntryId in excludedIds) }
    val filtered = scoped.filter { matchesStatsFilter(it, activeFilter, activeCategoryIds) }
    val visibleIds = filtered.asSequence().map { it.id }.toSet()
    val refunds = scoped.filter { it.type == EntryType.REFUND && (it.id in visibleIds || it.linkedEntryId in visibleIds) }
    val (selectedEntries, selectedRefunds) = projectStatsCategory(filtered, refunds, activeCategoryIds, categories)
    return (selectedEntries + selectedRefunds).distinctBy { it.id } to outlierIds
}

@Immutable
internal data class DrillSpec(
    val activeWindow: StatsWindow,
    val filter: StatsFilter,
    val excludeFixed: Boolean,
    val defaultExcludedOutliers: Set<String>,
    val filterCategoryIds: Set<String>?,
)

@Immutable
internal data class DrillOptions(
    val categoryId: String? = null,
    val merchant: String? = null,
    val typeOverride: String? = null,
    val contributionDimension: String? = null,
    val contributionKey: String? = null,
    val uncategorizedOnly: Boolean = false,
    val clampToWindow: Boolean = true,
    val refundWindow: Pair<LocalDate, LocalDate>? = null,
    val includeChildren: Boolean = true,
    val excludedOutlierExpenseIds: Set<String>? = null,
    val includeEntryIds: Set<String>? = null,
)

internal fun buildStatsDrill(
    spec: DrillSpec,
    start: LocalDate,
    end: LocalDate,
    options: DrillOptions = DrillOptions(),
): StatsDrill {
    val clampedStart = if (options.clampToWindow) maxOf(start, spec.activeWindow.start) else start
    val clampedEnd = if (options.clampToWindow) minOf(end, spec.activeWindow.endInclusive) else end
    return StatsDrill(
        start = clampedStart,
        endInclusive = clampedEnd,
        categoryId = options.categoryId ?: spec.filter.categoryId,
        merchant = options.merchant,
        accountId = spec.filter.accountId,
        source = spec.filter.source,
        type = options.typeOverride ?: spec.filter.type,
        contributionDimension = options.contributionDimension,
        contributionKey = options.contributionKey,
        uncategorizedOnly = options.uncategorizedOnly,
        refundWindowStart = options.refundWindow?.first ?: spec.activeWindow.start,
        refundWindowEndInclusive = options.refundWindow?.second ?: spec.activeWindow.endInclusive,
        amountMinMinor = spec.filter.amountMinMinor,
        amountMaxMinor = spec.filter.amountMaxMinor,
        includeChildren = options.includeChildren,
        excludeFixed = spec.excludeFixed,
        excludedOutlierExpenseIds = options.excludedOutlierExpenseIds ?: spec.defaultExcludedOutliers,
        categoryScopeIds = spec.filterCategoryIds,
        includeEntryIds = options.includeEntryIds,
    )
}
