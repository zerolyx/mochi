package com.mochi.ledger.ui.stats

import com.mochi.ledger.ui.mochiPageMotion

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.FinancialAnalytics
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.OutlierAnalysis
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.domain.StatsInput
import com.mochi.ledger.domain.StatsRange
import com.mochi.ledger.domain.StatsRangeType
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.domain.StatsWindow
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.CachedStatsAnalysis
import com.mochi.ledger.ui.StatsAnalysisCacheKey
import com.mochi.ledger.ui.StatsSnapshot
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.InfoIconButton
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    vm: MochiViewModel,
    onDrill: (StatsDrill) -> Unit = {},
    backEnabled: Boolean = true,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val chartStateHolder = rememberSaveableStateHolder()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val ledgerId by vm.selectedLedgerId.collectAsStateWithLifecycle()
    val statsRevision by vm.statsRevision.collectAsStateWithLifecycle()
    val monthStartDay by vm.monthStartDay.collectAsStateWithLifecycle()
    val weekStartMonday by vm.weekStartMonday.collectAsStateWithLifecycle()

    var rangeTypeName by rememberSaveable { mutableStateOf(StatsRangeType.THIS_MONTH.name) }
    var customStartText by rememberSaveable { mutableStateOf(LocalDate.now().minusDays(29).toString()) }
    var customEndText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var shiftedPeriodStartText by rememberSaveable { mutableStateOf<String?>(null) }
    var shiftedPeriodEndText by rememberSaveable { mutableStateOf<String?>(null) }
    var customExpanded by rememberSaveable { mutableStateOf(false) }
    var metricName by rememberSaveable { mutableStateOf(StatsMetric.EXPENSE.name) }
    var trendModeName by rememberSaveable { mutableStateOf(TrendViewMode.BAR.name) }
    var lensName by rememberSaveable { mutableStateOf(StatsLens.OVERVIEW.name) }
    var showMetricMenu by remember { mutableStateOf(false) }
    var comparePrevious by rememberSaveable { mutableStateOf(false) }
    var excludeFixed by rememberSaveable { mutableStateOf(false) }
    var excludeOutliers by rememberSaveable { mutableStateOf(false) }
    var categoryLevelSub by rememberSaveable { mutableStateOf(false) }
    var showAllCategories by rememberSaveable { mutableStateOf(false) }
    var detailCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable(stateSaver = StatsFilterSaver) { mutableStateOf(StatsFilter()) }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var showNetBreakdown by remember { mutableStateOf(false) }
    var categoryBudgetMap by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var reportStatusMessage by remember { mutableStateOf<String?>(null) }
    val statsScope = rememberCoroutineScope()
    val ledgers by vm.ledgers.collectAsStateWithLifecycle()

    var snapshot by remember { mutableStateOf<StatsSnapshot?>(null) }
    var sourceSnapshot by remember { mutableStateOf<StatsSnapshot?>(null) }
    var loadedSourceRequestKey by remember { mutableStateOf<Any?>(null) }
    var result by remember { mutableStateOf<StatsResult?>(null) }
    var loadedRequestKey by remember { mutableStateOf<Any?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var errorRequestKey by remember { mutableStateOf<Any?>(null) }
    var selectedPoint by rememberSaveable { mutableStateOf(-1) }
    var selectedPointDateText by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDayText by rememberSaveable { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var yearValue by rememberSaveable { mutableStateOf(LocalDate.now().year) }
    var yearEntries by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var yearExcludedOutlierIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var currentExcludedOutlierIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loadedYearKey by remember { mutableStateOf<Any?>(null) }
    var yearError by remember { mutableStateOf<String?>(null) }

    val rangeType = runCatching { StatsRangeType.valueOf(rangeTypeName) }.getOrDefault(StatsRangeType.THIS_MONTH)
    val metric = runCatching { StatsMetric.valueOf(metricName) }.getOrDefault(StatsMetric.EXPENSE)
    val lens = runCatching { StatsLens.valueOf(lensName) }.getOrDefault(StatsLens.OVERVIEW)
    val periodTab = when (rangeType) {
        StatsRangeType.LAST_7, StatsRangeType.LAST_30, StatsRangeType.LAST_90 -> StatsPeriodTab.RECENT
        StatsRangeType.THIS_WEEK -> StatsPeriodTab.WEEK
        StatsRangeType.THIS_MONTH -> StatsPeriodTab.MONTH
        StatsRangeType.THIS_YEAR -> StatsPeriodTab.YEAR
        else -> StatsPeriodTab.CUSTOM
    }

    val customStart = runCatching { LocalDate.parse(customStartText) }.getOrDefault(LocalDate.now().minusDays(29))
    val customEnd = runCatching { LocalDate.parse(customEndText) }.getOrDefault(LocalDate.now())
    val range = if (rangeType != StatsRangeType.CUSTOM && shiftedPeriodStartText != null && shiftedPeriodEndText != null) {
        val shiftedStart = runCatching { LocalDate.parse(shiftedPeriodStartText) }.getOrDefault(customStart)
        val shiftedEnd = runCatching { LocalDate.parse(shiftedPeriodEndText) }.getOrDefault(customEnd)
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
    val today = LocalDate.now()
    val rangeGranularity = if (rangeType == StatsRangeType.CUSTOM) {
        range.granularity(today, monthStartDay, weekStartMonday)
    } else {
        StatsRange(rangeType).granularity(today, monthStartDay, weekStartMonday)
    }
    val rangeWindow = range.window(today, monthStartDay, weekStartMonday)
    val firstDayOfWeek = if (weekStartMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    val currentWeekStart = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(firstDayOfWeek))
    val periodTitle = when (rangeType) {
        StatsRangeType.THIS_WEEK -> when (rangeWindow.start) {
            currentWeekStart -> "本周"
            currentWeekStart.minusWeeks(1) -> "上周"
            else -> "${rangeWindow.start.monthValue}/${rangeWindow.start.dayOfMonth}–${rangeWindow.endInclusive.monthValue}/${rangeWindow.endInclusive.dayOfMonth}"
        }
        StatsRangeType.THIS_MONTH, StatsRangeType.LAST_MONTH -> YearMonth.from(rangeWindow.start).let { "${it.year}年${it.monthValue}月" }
        StatsRangeType.THIS_YEAR -> "${rangeWindow.start.year}年"
        else -> rangeType.label
    }
    val shortRangeText = if (rangeWindow.start.year == rangeWindow.endInclusive.year) {
        "${rangeWindow.start.monthValue}.${rangeWindow.start.dayOfMonth}–${rangeWindow.endInclusive.monthValue}.${rangeWindow.endInclusive.dayOfMonth}"
    } else {
        rangeWindow.dateRangeText()
    }
    val canMoveForward = rangeWindow.endInclusive < today

    fun shiftPeriod(direction: Long) {
        val window = range.window(today, monthStartDay, weekStartMonday)
        val shifted = when (rangeType) {
            StatsRangeType.THIS_WEEK, StatsRangeType.LAST_7 -> {
                val start = window.start.plusWeeks(direction)
                start to minOf(start.plusDays(6), today)
            }
            StatsRangeType.THIS_MONTH, StatsRangeType.LAST_MONTH -> {
                val targetMonth = YearMonth.from(window.start).plusMonths(direction)
                val (start, end) = com.mochi.ledger.domain.BillingCycle.monthRange(targetMonth, monthStartDay)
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
        if (shifted.first.isAfter(today)) return
        shiftedPeriodStartText = shifted.first.toString()
        shiftedPeriodEndText = minOf(shifted.second, today).toString()
        if (rangeType == StatsRangeType.THIS_YEAR) {
            yearValue = shifted.first.year
        }
    }

    LaunchedEffect(rangeType, rangeWindow.start.year) {
        if (rangeType == StatsRangeType.THIS_YEAR) {
            yearValue = rangeWindow.start.year
        }
    }

    val currentAccountNames = remember(accounts) { accounts.associate { it.account.id to it.account.name } }
    val sourceRequestKey = listOf(
        rangeTypeName, customStartText, customEndText, shiftedPeriodStartText, shiftedPeriodEndText,
        ledgerId, reloadNonce, statsRevision, monthStartDay, weekStartMonday,
    )
    val requestKey = listOf(sourceRequestKey, filter, excludeFixed, excludeOutliers, categories, currentAccountNames)
    val yearRequestKey = listOf(yearValue, ledgerId, filter, excludeFixed, excludeOutliers, categories, statsRevision, reloadNonce)
    val filterCategoryIds = remember(filter.categoryId, categories) {
        filter.categoryId?.let { parent -> setOf(parent) + categories.filter { it.parentId == parent }.map { it.id } }
    }

    LaunchedEffect(sourceRequestKey) {
        if (rangeType == StatsRangeType.CUSTOM && customEnd.isBefore(customStart)) {
            loadedSourceRequestKey = null
            loadedRequestKey = null
            error = "结束日期不能早于开始日期"
            errorRequestKey = sourceRequestKey
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        errorRequestKey = null
        loadedSourceRequestKey = null
        loadedRequestKey = null
        try {
            sourceSnapshot = vm.statsSnapshot(ledgerId, range, LocalDate.now())
            loadedSourceRequestKey = sourceRequestKey
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            loadedSourceRequestKey = null
            error = failure.message ?: "统计读取失败"
            errorRequestKey = sourceRequestKey
            loading = false
        }
    }

    val currentSourceSnapshot = sourceSnapshot.takeIf { loadedSourceRequestKey == sourceRequestKey }
    LaunchedEffect(currentSourceSnapshot, requestKey) {
        val snap = currentSourceSnapshot ?: return@LaunchedEffect
        loading = true
        error = null
        errorRequestKey = null
        loadedRequestKey = null
        val activeFilter = filter
        val activeExcludeFixed = excludeFixed
        val activeExcludeOutliers = excludeOutliers
        val activeCategoryIds = filterCategoryIds
        val activeCategories = categories
        val activeCatById = activeCategories.associateBy { it.id }
        val activeAccountNames = currentAccountNames
        try {
            val sourceForAnalysis = snap.copy(categories = activeCategories, accountNames = activeAccountNames)
            val analysisKey = StatsAnalysisCacheKey(
                ledgerId = ledgerId,
                range = range,
                zoneId = ZoneId.systemDefault().id,
                sourceSnapshot = sourceForAnalysis,
                type = activeFilter.type,
                categoryId = activeFilter.categoryId,
                accountId = activeFilter.accountId,
                source = activeFilter.source,
                amountMinMinor = activeFilter.amountMinMinor,
                amountMaxMinor = activeFilter.amountMaxMinor,
                monthStartDay = monthStartDay,
                weekStartMonday = weekStartMonday,
            )
            val cached = if (!activeExcludeFixed && !activeExcludeOutliers) {
                withContext(Dispatchers.Default) { vm.cachedStatsAnalysis(analysisKey) }
            } else null
            if (cached != null) {
                snapshot = cached.snapshot
                result = cached.result
                currentExcludedOutlierIds = emptySet()
                loadedRequestKey = requestKey
                errorRequestKey = null
                selectedPoint = cached.result.buckets.indexOfFirst { it.start.toString() == selectedPointDateText }
                selectedDayText = selectedDayText?.takeIf { day ->
                    runCatching { LocalDate.parse(day) }.getOrNull()
                        ?.let { it in cached.result.window.start..cached.result.window.endInclusive } == true
                } ?: cached.result.calendarDays.lastOrNull { it.inRange && it.expenseMinor > 0 }?.date?.toString()
                    ?: cached.result.calendarDays.lastOrNull { it.inRange }?.date?.toString()
                loading = false
                return@LaunchedEffect
            }
            val (analyzed, analyzedSnapshot, excludedOutlierIds) = withContext(Dispatchers.Default) {
                val baseCredit = StatsEngine.linkedRefundCreditFor(snap.current, snap.refunds)
                val basePrevCredit = StatsEngine.linkedRefundCreditFor(snap.previous, snap.refunds)
                val currentOutlierIds = if (activeExcludeOutliers) {
                    FinancialAnalytics.analyzeOutliers(snap.current, baseCredit, snap.window.dayCount).outlierIds
                } else emptySet()
                val prevOutlierIds = if (activeExcludeOutliers) {
                    FinancialAnalytics.analyzeOutliers(snap.previous, basePrevCredit, snap.window.dayCount).outlierIds
                } else emptySet()
                fun keepEntry(entry: EntryEntity, outlierIds: Set<String>): Boolean {
                    if (!matchesStatsFilter(entry, activeFilter, activeCategoryIds)) return false
                    if (activeExcludeFixed && entry.type == EntryType.EXPENSE &&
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
                    scopedCurrent, scopedRefunds.filter { it.occurredAt >= startMillis }, activeCategoryIds, activeCategories,
                )
                val (previousEntries, previousRefunds) = projectStatsCategory(
                    scopedPrevious, scopedRefunds.filter { it.occurredAt < startMillis }, activeCategoryIds, activeCategories,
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
                Triple(
                    StatsEngine.analyze(input),
                    snap.copy(
                        current = currentEntries,
                        previous = previousEntries,
                        refunds = refunds,
                        categories = activeCategories,
                        accountNames = activeAccountNames,
                    ),
                    currentOutlierIds,
                )
            }
            snapshot = analyzedSnapshot
            result = analyzed
            currentExcludedOutlierIds = excludedOutlierIds
            if (!activeExcludeFixed && !activeExcludeOutliers) {
                vm.rememberStatsAnalysis(analysisKey, CachedStatsAnalysis(analyzedSnapshot, analyzed))
            }
            loadedRequestKey = requestKey
            errorRequestKey = null
            selectedPoint = analyzed.buckets.indexOfFirst { it.start.toString() == selectedPointDateText }
            selectedDayText = selectedDayText?.takeIf { day ->
                runCatching { LocalDate.parse(day) }.getOrNull()
                    ?.let { it in analyzed.window.start..analyzed.window.endInclusive } == true
            } ?: analyzed.calendarDays.lastOrNull { it.inRange && it.expenseMinor > 0 }?.date?.toString()
                ?: analyzed.calendarDays.lastOrNull { it.inRange }?.date?.toString()
            loading = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            loadedRequestKey = null
            error = failure.message ?: "统计读取失败"
            errorRequestKey = requestKey
            loading = false
        }
    }

    LaunchedEffect(rangeType, yearRequestKey) {
        if (rangeType == StatsRangeType.THIS_YEAR) {
            loadedYearKey = null
            yearError = null
            val activeFilter = filter
            val activeCategoryIds = filterCategoryIds
            val excludeYearFixed = excludeFixed
            val excludeYearOutliers = excludeOutliers
            val yearCategories = categories.associateBy { it.id }
            var loadError: String? = null
            val raw = try {
                vm.entriesForYear(yearValue, ledgerId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                loadError = failure.message ?: "年度记录读取失败"
                emptyList()
            }
            if (loadError != null) {
                yearError = loadError
                return@LaunchedEffect
            }
            val (filteredYear, excludedOutlierIds) = withContext(Dispatchers.Default) {
                val yearRefunds = raw.filter { it.type == EntryType.REFUND }
                val yearCredit = StatsEngine.linkedRefundCreditFor(raw, yearRefunds)
                val fixedIds = if (excludeYearFixed) {
                    raw.asSequence().filter {
                        it.type == EntryType.EXPENSE && FinancialAnalytics.isFixedExpenseCategory(yearCategories[it.categoryId], it.source)
                    }.map { it.id }.toSet()
                } else emptySet()
                val outlierIds = if (excludeYearOutliers) {
                    FinancialAnalytics.analyzeOutliers(raw, yearCredit, 365).outlierIds
                } else emptySet()
                val excludedIds = fixedIds + outlierIds
                val scoped = raw.filterNot { it.id in excludedIds || (it.type == EntryType.REFUND && it.linkedEntryId in excludedIds) }
                val filtered = scoped.filter { matchesStatsFilter(it, activeFilter, activeCategoryIds) }
                val visibleIds = filtered.asSequence().map { it.id }.toSet()
                val refunds = scoped.filter { it.type == EntryType.REFUND && (it.id in visibleIds || it.linkedEntryId in visibleIds) }
                val (selectedEntries, selectedRefunds) = projectStatsCategory(filtered, refunds, activeCategoryIds, yearCategories.values.toList())
                (selectedEntries + selectedRefunds).distinctBy { it.id } to outlierIds
            }
            yearEntries = filteredYear
            yearExcludedOutlierIds = excludedOutlierIds
            loadedYearKey = yearRequestKey
        }
    }

    val currentSnapshot = snapshot.takeIf { loadedRequestKey == requestKey }
    val data = result.takeIf { loadedRequestKey == requestKey }
    val filteredCurrent = currentSnapshot?.current.orEmpty()
    val filteredRefunds = currentSnapshot?.refunds.orEmpty()
    val currentCredit = remember(filteredCurrent, filteredRefunds) {
        StatsEngine.linkedRefundCreditFor(filteredCurrent, filteredRefunds)
    }
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val accountNameById = remember(accounts) { accounts.associate { it.account.id to it.account.name } }
    val accountList = remember(accounts) { accounts.map { it.account } }
    val trendMode = runCatching { TrendViewMode.valueOf(trendModeName) }.getOrDefault(TrendViewMode.BAR)
    val trendMetric = when (trendMode) {
        TrendViewMode.BAR -> metric
        TrendViewMode.PACING -> StatsMetric.EXPENSE
        TrendViewMode.CASHFLOW -> StatsMetric.NET
    }

    val previousAnalysis = remember(currentSnapshot, data, categories, currentAccountNames) {
        if (currentSnapshot == null || data == null) null
        else {
            val prevWin = StatsWindow(
                start = data.window.previousStart,
                endInclusive = data.window.previousEndInclusive,
                previousStart = data.window.previousStart,
                previousEndInclusive = data.window.previousEndInclusive,
                previousCaption = "",
            )
            StatsEngine.analyze(
                StatsInput(
                    window = prevWin,
                    granularity = data.granularity,
                    entries = currentSnapshot.previous,
                    previousEntries = emptyList(),
                    refunds = currentSnapshot.refunds,
                    categories = categories,
                    budgetTotalMinor = null,
                    accountNames = currentAccountNames,
                    entryTags = emptyMap(),
                    knownExpenseIds = currentSnapshot.knownExpenseIds,
                ),
            )
        }
    }
    val previousPoints = remember(comparePrevious, previousAnalysis, data) {
        if (!comparePrevious || previousAnalysis == null || data == null || previousAnalysis.buckets.none { it.hasData }) {
            emptyList()
        } else {
            previousAnalysis.buckets.map { b ->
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
    }

    val activeFilterCount = remember(filter) { countActiveFilters(filter) }
    val activeScopeCount = activeFilterCount + (if (excludeFixed) 1 else 0) + (if (excludeOutliers) 1 else 0)
    val clearScope = {
        filter = StatsFilter()
        excludeFixed = false
        excludeOutliers = false
    }
    val rangeText = (data?.window ?: rangeWindow).dateRangeText() +
        (if (excludeFixed) " · 不含固定开销" else "") +
        (if (excludeOutliers) " · 不含偶发大额" else "")
    val currentError = error.takeIf { errorRequestKey == requestKey || errorRequestKey == sourceRequestKey }
    val isLoadingForRequest = currentError == null &&
        (loading || loadedSourceRequestKey != sourceRequestKey || loadedRequestKey != requestKey)

    val statsListState = rememberLazyListState()
    val isLoadingState by rememberUpdatedState(isLoadingForRequest)
    var savedScrollIndex by rememberSaveable { mutableIntStateOf(0) }
    var savedScrollOffset by rememberSaveable { mutableIntStateOf(0) }
    var restoreScrollWhenReady by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(statsListState) {
        snapshotFlow { statsListState.firstVisibleItemIndex to statsListState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                if (!isLoadingState) {
                    savedScrollIndex = index
                    savedScrollOffset = offset
                }
            }
    }
    LaunchedEffect(isLoadingForRequest, data) {
        if (isLoadingForRequest) {
            restoreScrollWhenReady = true
        } else if (restoreScrollWhenReady && data != null) {
            withFrameNanos { }
            val lastIndex = statsListState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                statsListState.scrollToItem(savedScrollIndex.coerceAtMost(lastIndex), savedScrollOffset)
            }
            restoreScrollWhenReady = false
        }
    }

    fun drillOf(
        start: LocalDate,
        end: LocalDate,
        categoryId: String? = null,
        merchant: String? = null,
        typeOverride: String? = null,
        contributionDimension: String? = null,
        contributionKey: String? = null,
        uncategorizedOnly: Boolean = false,
        clampToWindow: Boolean = true,
        refundWindow: Pair<LocalDate, LocalDate>? = null,
        includeChildren: Boolean = true,
        excludedOutlierExpenseIds: Set<String> = currentExcludedOutlierIds,
        includeEntryIds: Set<String>? = null,
    ): StatsDrill {
        val activeWindow = data?.window ?: range.window(LocalDate.now())
        val clampedStart = if (clampToWindow) maxOf(start, activeWindow.start) else start
        val clampedEnd = if (clampToWindow) minOf(end, activeWindow.endInclusive) else end
        return StatsDrill(
            start = clampedStart,
            endInclusive = clampedEnd,
            categoryId = categoryId ?: filter.categoryId,
            merchant = merchant,
            accountId = filter.accountId,
            source = filter.source,
            type = typeOverride ?: filter.type,
            contributionDimension = contributionDimension,
            contributionKey = contributionKey,
            uncategorizedOnly = uncategorizedOnly,
            refundWindowStart = refundWindow?.first ?: activeWindow.start,
            refundWindowEndInclusive = refundWindow?.second ?: activeWindow.endInclusive,
            amountMinMinor = filter.amountMinMinor,
            amountMaxMinor = filter.amountMaxMinor,
            includeChildren = includeChildren,
            excludeFixed = excludeFixed,
            excludedOutlierExpenseIds = excludedOutlierExpenseIds,
            categoryScopeIds = filterCategoryIds,
            includeEntryIds = includeEntryIds,
        )
    }

    val activeSlices = remember(data, metric, filteredCurrent, categories) {
        if (data == null) emptyList()
        else if (metric == StatsMetric.INCOME) {
            StatsEngine.categorySlicesForIncome(
                StatsInput(data.window, data.granularity, filteredCurrent, emptyList(), emptyList(), categories),
            )
        } else {
            data.categories
        }
    }
    val previousActiveSlices = remember(data, metric, currentSnapshot, categories) {
        if (data == null || currentSnapshot == null) emptyList()
        else if (metric == StatsMetric.INCOME) {
            val prevWin = StatsWindow(
                data.window.previousStart, data.window.previousEndInclusive,
                data.window.previousStart, data.window.previousEndInclusive, "",
            )
            StatsEngine.categorySlicesForIncome(
                StatsInput(prevWin, data.granularity, currentSnapshot.previous, emptyList(), emptyList(), categories),
            )
        } else {
            data.previousCategories
        }
    }
    val healthMetrics = remember(data, rangeType, previousAnalysis, today) {
        data?.let {
            FinancialAnalytics.computeHealth(it, rangeType, previousAnalysis?.buckets.orEmpty(), today)
        }
    }
    val pacingSeries = remember(data, previousAnalysis, healthMetrics) {
        if (data == null) emptyList()
        else FinancialAnalytics.buildPacingSeries(
            data.buckets,
            previousAnalysis?.buckets.orEmpty(),
            data.budget?.totalMinor,
            healthMetrics?.totalPeriodDays ?: data.window.dayCount,
        )
    }
    val expenseStructure = remember(filteredCurrent, currentCredit, categories) {
        FinancialAnalytics.computeExpenseStructure(filteredCurrent, currentCredit, categories)
    }
    val categoryVariances = remember(activeSlices, previousActiveSlices) {
        FinancialAnalytics.buildCategoryVariances(activeSlices, previousActiveSlices)
    }
    val subcategorySlices = remember(filteredCurrent, currentCredit, categories, metric) {
        FinancialAnalytics.buildSubcategorySlices(filteredCurrent, currentCredit, categories, metric == StatsMetric.INCOME)
    }
    val weekdayWeekend = remember(data) { FinancialAnalytics.computeWeekdayWeekend(data?.weekdays.orEmpty()) }
    val channelAttribution = remember(data, accountList) {
        FinancialAnalytics.computeChannelAttribution(data?.accountSlices.orEmpty(), accountList)
    }
    val topEntries = remember(filteredCurrent, currentCredit, metric) {
        val targetType = if (metric == StatsMetric.INCOME) EntryType.INCOME else EntryType.EXPENSE
        filteredCurrent.asSequence()
            .filter { it.type == targetType }
            .map { entry ->
                val net = if (targetType == EntryType.EXPENSE) {
                    (entry.amountMinor - (currentCredit[entry.id] ?: 0L)).coerceAtLeast(0L)
                } else entry.amountMinor
                entry to net
            }
            .filter { it.second > 0L }
            .sortedByDescending { it.second }
            .take(5)
            .toList()
    }
    val expenseSampleCount = remember(filteredCurrent) {
        filteredCurrent.count { it.type == EntryType.EXPENSE }
    }
    val incomeSampleCount = remember(filteredCurrent) {
        filteredCurrent.count { it.type == EntryType.INCOME }
    }
    val grossExpenseMinor = remember(filteredCurrent) {
        filteredCurrent.asSequence().filter { it.type == EntryType.EXPENSE }.sumOf { it.amountMinor }
    }
    val refundDeductedMinor = remember(grossExpenseMinor, data) {
        (grossExpenseMinor - (data?.expense?.currentMinor ?: grossExpenseMinor)).coerceAtLeast(0L)
    }
    val usefulInsights = remember(data, healthMetrics, expenseStructure, categoryVariances, weekdayWeekend, channelAttribution, expenseSampleCount) {
        if (data == null || healthMetrics == null) emptyList()
        else FinancialAnalytics.buildFinancialInsights(
            healthMetrics,
            expenseStructure,
            categoryVariances,
            weekdayWeekend,
            channelAttribution,
            data.insights,
            expenseCount = expenseSampleCount,
        )
    }
    LaunchedEffect(ledgerId, data?.window, monthStartDay, metric, statsRevision) {
        val activeWindow = data?.window ?: rangeWindow
        val billingMonth = com.mochi.ledger.domain.BillingCycle.billingMonthForWindow(activeWindow, monthStartDay)
        categoryBudgetMap = if (billingMonth != null && metric != StatsMetric.INCOME && ledgerId != null) {
            vm.categoryBudgets(billingMonth).associate { it.categoryId to it.limitMinor }
        } else {
            emptyMap()
        }
    }
    val currentLedgerName = remember(ledgers, ledgerId) {
        ledgers.firstOrNull { it.id == ledgerId }?.name ?: "我的账本"
    }
    val reportExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        val snapData = data ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        statsScope.launch {
            reportStatusMessage = runCatching {
                val png = withContext(Dispatchers.Default) {
                    StatsReportExporter.renderPng(
                        ledgerName = currentLedgerName,
                        periodTitle = periodTitle,
                        rangeText = rangeText,
                        data = snapData,
                        slices = activeSlices,
                        insights = usefulInsights,
                        metricLabel = metric.label,
                    )
                }
                context.contentResolver.openOutputStream(uri)?.use { it.write(png) }
                    ?: error("无法写入图片文件")
                "已导出统计简报长图"
            }.getOrElse { "导出失败：${it.message}" }
        }
    }
    val ticketBuckets = remember(filteredCurrent, currentCredit, metric) {
        if (metric == StatsMetric.INCOME) emptyList()
        else FinancialAnalytics.computeTicketDistribution(filteredCurrent, currentCredit)
    }
    val timeSlotSlices = remember(filteredCurrent, currentCredit, metric) {
        if (metric == StatsMetric.INCOME) emptyList()
        else FinancialAnalytics.computeTimeSlotBreakdown(filteredCurrent, currentCredit)
    }
    val quarterlyRows = remember(data, rangeType) {
        if (rangeType == StatsRangeType.THIS_YEAR && data != null) {
            FinancialAnalytics.computeQuarterlySummary(data.buckets)
        } else emptyList()
    }
    val spendingVelocity = remember(data, expenseStructure, filteredCurrent) {
        data?.let { FinancialAnalytics.computeSpendingVelocity(it, expenseStructure, filteredCurrent) }
    }
    val rawOutlierAnalysis = remember(sourceSnapshot) {
        val snap = sourceSnapshot
        if (snap == null) OutlierAnalysis(emptySet(), 0L, 0L, 0L, 0L)
        else {
            val baseCredit = StatsEngine.linkedRefundCreditFor(snap.current, snap.refunds)
            FinancialAnalytics.analyzeOutliers(snap.current, baseCredit, snap.window.dayCount)
        }
    }
    val incomeComposition = remember(filteredCurrent, categories) {
        FinancialAnalytics.computeIncomeComposition(filteredCurrent, categories)
    }
    val aaOffsetSummary = remember(filteredCurrent, currentCredit) {
        FinancialAnalytics.detectPotentialAaOffsets(filteredCurrent, currentCredit)
    }
    val recurringPatterns = remember(filteredCurrent, categories) {
        FinancialAnalytics.detectRecurringPatterns(filteredCurrent, categories)
    }

    val detailSlice = detailCategoryId?.let { idKey ->
        activeSlices.firstOrNull { (it.categoryId ?: UNCATEGORIZED_KEY) == idKey }
    }
    if (detailSlice != null && data != null) {
        BackHandler(enabled = backEnabled) { detailCategoryId = null }
        CategoryDetailOverlay(
            slice = detailSlice,
            rangeText = rangeText,
            entries = filteredCurrent,
            credit = currentCredit,
            categories = categories,
            accountNameById = accountNameById,
            isIncome = metric == StatsMetric.INCOME,
            dateOf = { vm.dateOf(it) },
            onBack = { detailCategoryId = null },
            onDrill = {
                onDrill(
                    drillOf(
                        data.window.start, data.window.endInclusive,
                        categoryId = detailSlice.categoryId,
                        typeOverride = if (metric == StatsMetric.INCOME) EntryType.INCOME else EntryType.EXPENSE,
                        contributionDimension = "CATEGORY",
                        contributionKey = detailSlice.categoryId,
                        uncategorizedOnly = detailSlice.categoryId == null,
                    ),
                )
            },
            onDrillChild = { childId ->
                onDrill(
                    drillOf(
                        data.window.start, data.window.endInclusive,
                        categoryId = childId,
                        typeOverride = if (metric == StatsMetric.INCOME) EntryType.INCOME else EntryType.EXPENSE,
                        contributionDimension = "CATEGORY",
                        contributionKey = childId,
                    ),
                )
            },
        )
        return
    }

    LazyColumn(
        state = statsListState,
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .mochiPageMotion(lens, vertical = 4.dp)
            .testTag("stats_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("统计", style = MochiType.title, color = tones.ink)
                    Spacer(Modifier.width(4.dp))
                    InfoIconButton(
                        title = "统计口径说明",
                        message = "统计计入普通收支；转账、借贷本金与报销到账不计入收支；统计范围内的关联退款会自动冲减原支出。",
                    )
                    Spacer(Modifier.weight(1f))
                    Box {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tones.soft)
                                .clickable { showMetricMenu = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                metric.label,
                                style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                color = tones.pine,
                            )
                            MochiGlyph("chevron-down", tones.pine, Modifier.size(12.dp), 1.9f)
                        }
                        DropdownMenu(
                            expanded = showMetricMenu,
                            onDismissRequest = { showMetricMenu = false },
                            containerColor = tones.card,
                        ) {
                            StatsMetric.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            option.label,
                                            style = MochiType.body.copy(
                                                fontWeight = if (option == metric) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = if (option == metric) tones.pine else tones.ink,
                                        )
                                    },
                                    onClick = {
                                        metricName = option.name
                                        showMetricMenu = false
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (data != null && data.hasData) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(tones.soft)
                                .clickable {
                                    reportExportLauncher.launch("Mochi统计_${data.window.start}_${data.window.endInclusive}.png")
                                }
                                .semantics { contentDescription = "导出统计长图" },
                            contentAlignment = Alignment.Center,
                        ) {
                            MochiGlyph("share", tones.inkSoft, Modifier.size(17.dp), 1.85f)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (activeScopeCount > 0) tones.pineSoft else tones.soft)
                            .clickable { showFilter = true }
                            .semantics { contentDescription = "筛选" },
                        contentAlignment = Alignment.Center,
                    ) {
                        MochiGlyph(
                            key = "filter",
                            tint = if (activeScopeCount > 0) tones.pine else tones.inkSoft,
                            modifier = Modifier.size(17.dp),
                            strokeWidthDp = 1.85f,
                        )
                        if (activeScopeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .background(tones.pine),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$activeScopeCount",
                                    style = MochiType.small.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = tones.card,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                val selectPeriod: (StatsPeriodTab) -> Unit = { tab ->
                    shiftedPeriodStartText = null
                    shiftedPeriodEndText = null
                    when (tab) {
                        StatsPeriodTab.RECENT -> {
                            if (rangeType !in setOf(StatsRangeType.LAST_7, StatsRangeType.LAST_30, StatsRangeType.LAST_90)) {
                                rangeTypeName = StatsRangeType.LAST_30.name
                            }
                            trendModeName = TrendViewMode.BAR.name
                            comparePrevious = false
                            customExpanded = false
                        }
                        StatsPeriodTab.WEEK -> {
                            rangeTypeName = StatsRangeType.THIS_WEEK.name
                            trendModeName = TrendViewMode.BAR.name
                            comparePrevious = true
                            customExpanded = false
                        }
                        StatsPeriodTab.MONTH -> {
                            rangeTypeName = StatsRangeType.THIS_MONTH.name
                            trendModeName = TrendViewMode.BAR.name
                            comparePrevious = false
                            customExpanded = false
                        }
                        StatsPeriodTab.YEAR -> {
                            rangeTypeName = StatsRangeType.THIS_YEAR.name
                            yearValue = today.year
                            trendModeName = TrendViewMode.CASHFLOW.name
                            comparePrevious = false
                            customExpanded = false
                        }
                        StatsPeriodTab.CUSTOM -> {
                            if (periodTab != StatsPeriodTab.CUSTOM) {
                                rangeTypeName = StatsRangeType.LAST_HALF_YEAR.name
                            }
                            customExpanded = !customExpanded
                        }
                    }
                }
                if (largeText) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatsPeriodTab.entries.forEach { tab ->
                            Pill(text = tab.label, selected = periodTab == tab, onClick = { selectPeriod(tab) }, small = true)
                        }
                    }
                } else {
                    MochiSegmentedControl(
                        options = StatsPeriodTab.entries.map { it to it.label },
                        selected = periodTab,
                        onSelect = selectPeriod,
                    )
                }

                Spacer(Modifier.height(8.dp))
                val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(periodTab, canMoveForward, shiftedPeriodStartText, yearValue, rangeType) {
                            var dragTotal = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dragTotal = 0f },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragTotal += dragAmount
                                },
                                onDragEnd = {
                                    if (dragTotal > swipeThresholdPx) {
                                        shiftPeriod(-1)
                                    } else if (dragTotal < -swipeThresholdPx && canMoveForward) {
                                        shiftPeriod(1)
                                    }
                                },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable { shiftPeriod(-1) }
                            .semantics { contentDescription = "上一周期" },
                        contentAlignment = Alignment.Center,
                    ) {
                        MochiGlyph("chevron-left", tones.inkSoft, Modifier.size(16.dp), 1.8f)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = periodTab == StatsPeriodTab.CUSTOM) { customExpanded = !customExpanded }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            if (largeText) periodTitle else "$periodTitle · $shortRangeText",
                            style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            textAlign = TextAlign.Center,
                        )
                        if (largeText) {
                            Text(shortRangeText, style = MochiType.note, color = tones.muted, textAlign = TextAlign.Center)
                        }
                    }
                    if (shiftedPeriodStartText != null) {
                        Text(
                            "回今期",
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                            color = tones.pine,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    shiftedPeriodStartText = null
                                    shiftedPeriodEndText = null
                                    if (rangeType == StatsRangeType.THIS_YEAR) yearValue = today.year
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canMoveForward) { shiftPeriod(1) }
                            .semantics {
                                contentDescription = "下一周期"
                                if (!canMoveForward) disabled()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        MochiGlyph(
                            "chevron-right",
                            if (canMoveForward) tones.inkSoft else tones.muted.copy(alpha = 0.45f),
                            Modifier.size(16.dp),
                            1.8f,
                        )
                    }
                }

                if (periodTab == StatsPeriodTab.RECENT) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        listOf(StatsRangeType.LAST_7, StatsRangeType.LAST_30, StatsRangeType.LAST_90).forEach { preset ->
                            Pill(
                                text = preset.label,
                                selected = rangeType == preset,
                                onClick = {
                                    rangeTypeName = preset.name
                                    shiftedPeriodStartText = null
                                    shiftedPeriodEndText = null
                                },
                                small = true,
                            )
                        }
                    }
                }
                reportStatusMessage?.let { msg ->
                    Text(
                        msg,
                        style = MochiType.note,
                        color = if (msg.startsWith("导出失败")) tones.coral else tones.pine,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                if (periodTab == StatsPeriodTab.CUSTOM && customExpanded) {
                    Spacer(Modifier.height(8.dp))
                    MochiCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                StatsRangeType.LAST_MONTH,
                                StatsRangeType.THIS_HALF_YEAR,
                                StatsRangeType.LAST_HALF_YEAR,
                                StatsRangeType.CUSTOM,
                            ).forEach { preset ->
                                Pill(
                                    text = if (preset == StatsRangeType.CUSTOM) "自选日期" else preset.label,
                                    selected = rangeType == preset,
                                    onClick = {
                                        rangeTypeName = preset.name
                                        shiftedPeriodStartText = null
                                        shiftedPeriodEndText = null
                                    },
                                    small = true,
                                )
                            }
                        }
                        if (rangeType == StatsRangeType.CUSTOM) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DateButton(customStart, "开始日期", Modifier.weight(1f)) {
                                    DatePickerDialog(
                                        context,
                                        { _, y, m, d -> customStartText = LocalDate.of(y, m + 1, d).toString() },
                                        customStart.year,
                                        customStart.monthValue - 1,
                                        customStart.dayOfMonth,
                                    ).show()
                                }
                                DateButton(customEnd, "结束日期", Modifier.weight(1f)) {
                                    DatePickerDialog(
                                        context,
                                        { _, y, m, d -> customEndText = LocalDate.of(y, m + 1, d).toString() },
                                        customEnd.year,
                                        customEnd.monthValue - 1,
                                        customEnd.dayOfMonth,
                                    ).show()
                                }
                            }
                        }
                    }
                }

                if (activeFilterCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(tones.pineSoft)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val filterDesc = buildList {
                            if (filter.type != "all") add(EntryType.label(filter.type))
                            filter.categoryId?.let { id -> categoryById[id]?.name?.let { add(it) } }
                            filter.accountId?.let { id -> accountNameById[id]?.let { add(it) } }
                            filter.source?.let { add("来源:$it") }
                            if (filter.amountMinMinor != null || filter.amountMaxMinor != null) add("金额范围")
                        }.joinToString(" · ")
                        Text(
                            "已筛选：$filterDesc",
                            style = MochiType.small,
                            color = tones.pine,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "清除",
                            style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                            color = tones.pine,
                            modifier = Modifier.clickable { filter = StatsFilter() }.padding(start = 8.dp),
                        )
                    }
                }
            }
        }

        if (isLoadingForRequest) {
            item(key = "loading") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(16.dp)).background(tones.soft.copy(alpha = 0.72f)))
                    Box(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(16.dp)).background(tones.soft.copy(alpha = 0.55f)))
                }
            }
        } else if (currentError != null) {
            item(key = "error") {
                MochiCard {
                    Text(currentError, style = MochiType.small, color = tones.coral)
                    Spacer(Modifier.height(10.dp))
                    MochiButton("重试", { reloadNonce++ }, primary = false)
                }
            }
        } else if (data != null) {
            if (!data.hasData && rangeType == StatsRangeType.THIS_WEEK && activeScopeCount == 0) {
                item(key = "empty_week") {
                    MochiCard {
                        Text("本周暂无记录", style = MochiType.section, color = tones.ink)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "本周（$shortRangeText）还没有普通收支；可以回看上周或近 7 天滚动统计。",
                            style = MochiType.small,
                            color = tones.muted,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MochiButton("看上周", { shiftPeriod(-1) }, Modifier.weight(1f))
                            MochiButton(
                                "看近7天",
                                {
                                    shiftedPeriodStartText = null
                                    shiftedPeriodEndText = null
                                    rangeTypeName = StatsRangeType.LAST_7.name
                                    customExpanded = false
                                },
                                Modifier.weight(1f),
                                primary = false,
                            )
                        }
                    }
                }
            } else if (!data.hasData && rangeType != StatsRangeType.THIS_YEAR) {
                item(key = "empty") {
                    MochiCard {
                        EmptyState(
                            symbol = "≈",
                            title = if (activeScopeCount > 0) "当前范围没有账单" else "这段时间还没有账单",
                            body = if (activeScopeCount > 0) "清除筛选后可以查看这段时间的全部统计"
                                else "记下几笔日常开销，这里会自动生成趋势与分类图",
                            actionLabel = if (activeScopeCount > 0) "清除筛选" else null,
                            onAction = clearScope.takeIf { activeScopeCount > 0 },
                        )
                    }
                }
            } else {
                if (lens == StatsLens.OVERVIEW) {
                    item(key = "summary") {
                        val swipeCardThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
                        Box(
                            Modifier.pointerInput(periodTab, canMoveForward, shiftedPeriodStartText, yearValue, rangeType) {
                                var dragTotal = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { dragTotal = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        dragTotal += dragAmount
                                    },
                                    onDragEnd = {
                                        if (dragTotal > swipeCardThresholdPx) shiftPeriod(-1)
                                        else if (dragTotal < -swipeCardThresholdPx && canMoveForward) shiftPeriod(1)
                                    },
                                )
                            },
                        ) {
                            StatsLeadCard(
                                data = data,
                                metric = metric,
                                insight = if (metric == StatsMetric.EXPENSE) {
                                    usefulInsights.firstOrNull { !it.title.contains("储蓄率") && !it.title.contains("赤字") }
                                } else null,
                                hasPreviousRecords = previousAnalysis?.buckets?.any { it.hasData } == true,
                                scopeDescription = buildList {
                                    when (metric) {
                                        StatsMetric.EXPENSE -> {
                                            add("$expenseSampleCount 笔支出")
                                            if (refundDeductedMinor > 0L) add("已扣退款 ${Money.formatMinor(refundDeductedMinor)}")
                                        }
                                        StatsMetric.INCOME -> add("$incomeSampleCount 笔收入")
                                        StatsMetric.NET -> add("$expenseSampleCount 笔支出 · $incomeSampleCount 笔收入")
                                    }
                                    if (excludeFixed) add("不含固定开销")
                                    if (excludeOutliers) add("不含偶发大额")
                                }.joinToString(" · "),
                                onInspectNetExpense = { showNetBreakdown = true }.takeIf { metric == StatsMetric.EXPENSE },
                            )
                        }
                    }
                }

                item(key = "lens_switch") {
                    if (largeText) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatsLens.entries.forEach { option ->
                                Pill(option.label, selected = option == lens, onClick = { lensName = option.name })
                            }
                        }
                    } else {
                        MochiSegmentedControl(
                            options = StatsLens.entries.map { it to it.label },
                            selected = lens,
                            onSelect = { lensName = it.name },
                        )
                    }
                }

                when (lens) {
                    StatsLens.OVERVIEW -> {
                        item(key = "trend") {
                            chartStateHolder.SaveableStateProvider("mainTrend") {
                                TrendCard(
                                    data = data,
                                    metric = metric,
                                    trendMode = trendMode,
                                    onChangeTrendMode = { trendModeName = it.name },
                                    comparePrevious = comparePrevious,
                                    onToggleCompare = { comparePrevious = !comparePrevious },
                                    previousPoints = previousPoints,
                                    pacingSeries = pacingSeries,
                                    selectedIndex = selectedPoint,
                                    onSelect = {
                                        selectedPoint = it
                                        selectedPointDateText = data.buckets.getOrNull(it)?.start?.toString()
                                    },
                                    onDrill = {
                                        data.buckets.getOrNull(selectedPoint)?.let { bucket ->
                                            onDrill(
                                                drillOf(
                                                    bucket.start,
                                                    bucketEnd(bucket, data.granularity),
                                                    typeOverride = metricTypeOverride(trendMetric),
                                                    contributionDimension = "OVERALL",
                                                ),
                                            )
                                        }
                                    },
                                    onAllEntries = {
                                        onDrill(
                                            drillOf(
                                                data.window.start,
                                                data.window.endInclusive,
                                                typeOverride = metricTypeOverride(trendMetric),
                                                contributionDimension = "OVERALL",
                                            ),
                                        )
                                    },
                                )
                            }
                        }

                        if (rangeType == StatsRangeType.THIS_YEAR && quarterlyRows.isNotEmpty()) {
                            item(key = "quarterly") {
                                QuarterlyPnlCard(
                                    rows = quarterlyRows,
                                    onDrillQuarter = { row ->
                                        onDrill(
                                            drillOf(
                                                row.start,
                                                row.endInclusive,
                                                typeOverride = "all",
                                                contributionDimension = "OVERALL",
                                            ),
                                        )
                                    },
                                )
                            }
                        }

                        if (usefulInsights.isNotEmpty()) {
                            item(key = "insights") {
                                InsightsCard(usefulInsights)
                            }
                        }

                        item(key = "categories") {
                            CategoryBreakdownCard(
                                slices = activeSlices,
                                variances = categoryVariances,
                                subcategories = subcategorySlices,
                                expenseStructure = expenseStructure,
                                total = if (metric == StatsMetric.INCOME) data.income.currentMinor else data.expense.currentMinor,
                                isIncome = metric == StatsMetric.INCOME,
                                categoryById = categoryById,
                                showSubLevel = categoryLevelSub,
                                onToggleLevel = { categoryLevelSub = it },
                                showAll = showAllCategories,
                                onToggleShowAll = { showAllCategories = !showAllCategories },
                                categoryBudgetByParentId = categoryBudgetMap,
                                onOpenCategory = { slice ->
                                    detailCategoryId = slice.categoryId ?: UNCATEGORIZED_KEY
                                },
                                onOpenSubcategory = { sub ->
                                    onDrill(
                                        drillOf(
                                            data.window.start,
                                            data.window.endInclusive,
                                            categoryId = sub.categoryId,
                                            typeOverride = if (metric == StatsMetric.INCOME) EntryType.INCOME else EntryType.EXPENSE,
                                            contributionDimension = "CATEGORY",
                                            contributionKey = sub.categoryId,
                                            uncategorizedOnly = sub.categoryId == null,
                                            includeChildren = false,
                                        ),
                                    )
                                },
                            )
                        }

                        if (rangeType == StatsRangeType.THIS_YEAR) {
                            item(key = "year_heatmap") {
                                val filterSummary = buildList {
                                    if (excludeFixed) add("不含固定开销")
                                    if (excludeOutliers) add("不含偶发大额")
                                    filter.categoryId?.let { id -> add(categoryById[id]?.name ?: "分类") }
                                    filter.accountId?.let { id -> add(accountNameById[id] ?: "账户") }
                                    filter.source?.let { add("来源 $it") }
                                    filter.amountMinMinor?.let { add("≥ ${Money.formatMinor(it)}") }
                                    filter.amountMaxMinor?.let { add("≤ ${Money.formatMinor(it)}") }
                                }.joinToString(" · ")
                                MochiCard {
                                    if (yearError != null) {
                                        Text("年度记录读取失败：${yearError!!}", style = MochiType.small, color = tones.coral)
                                        Spacer(Modifier.height(8.dp))
                                        MochiButton("重试", { reloadNonce++ }, primary = false)
                                    } else if (loadedYearKey == yearRequestKey) {
                                        YearHeatmapCard(
                                            entries = yearEntries,
                                            categories = categories,
                                            year = yearValue,
                                            onYearChange = { yearValue = it },
                                            onDrill = { start, end ->
                                                onDrill(
                                                    drillOf(
                                                        start,
                                                        end,
                                                        clampToWindow = false,
                                                        refundWindow = LocalDate.of(yearValue, 1, 1) to LocalDate.of(yearValue, 12, 31),
                                                        excludedOutlierExpenseIds = yearExcludedOutlierIds,
                                                    ),
                                                )
                                            },
                                            filterSummary = filterSummary,
                                        )
                                    } else {
                                        YearHeatmapLoading(yearValue) { yearValue = it }
                                    }
                                }
                            }
                        } else {
                            item(key = "calendar") {
                                CalendarCard(
                                    data = data,
                                    weekdayWeekend = weekdayWeekend,
                                    selected = selectedDayText?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                                    onSelect = { selectedDayText = it.toString() },
                                    onDrill = { day -> onDrill(drillOf(day, day)) },
                                    weekStartMonday = weekStartMonday,
                                )
                            }
                        }
                    }

                    StatsLens.BEHAVIOR -> {
                        item(key = "behavior_summary") {
                            SummaryCard(
                                data = data,
                                metric = metric,
                                periodTab = periodTab,
                                health = healthMetrics,
                                velocity = spendingVelocity,
                                expenseStructure = expenseStructure,
                                hasPreviousRecords = previousAnalysis?.buckets?.any { it.hasData } == true,
                                excludeFixed = excludeFixed,
                                showBudget = rangeType == StatsRangeType.THIS_MONTH && activeScopeCount == 0,
                                dominantPassiveSupport = incomeComposition.dominantPassiveSupport,
                                aaOffsetSummary = aaOffsetSummary,
                                onInspectAaOffsets = {
                                    val ids = aaOffsetSummary.matchedExpenseIds + aaOffsetSummary.matchedIncomeIds
                                    if (ids.isNotEmpty()) {
                                        onDrill(drillOf(data.window.start, data.window.endInclusive, typeOverride = "all", includeEntryIds = ids))
                                    }
                                },
                                onInspectNetExpense = { showNetBreakdown = true }.takeIf { metric == StatsMetric.EXPENSE },
                            )
                        }
                        val slotsToShow = if (rangeType == StatsRangeType.THIS_YEAR) emptyList() else timeSlotSlices
                        if (ticketBuckets.isNotEmpty() || slotsToShow.isNotEmpty()) {
                            item(key = "deep_breakdown") {
                                DeepBreakdownSection(
                                    ticketBuckets = ticketBuckets,
                                    timeSlotSlices = slotsToShow,
                                    onDrillBucket = { bucket ->
                                        onDrill(
                                            drillOf(
                                                data.window.start,
                                                data.window.endInclusive,
                                                typeOverride = EntryType.EXPENSE,
                                            ).copy(
                                                amountMinMinor = bucket.minMinor,
                                                amountMaxMinor = bucket.maxMinor,
                                            ),
                                        )
                                    },
                                )
                            }
                        }

                        if (incomeComposition.totalMinor > 0L) {
                            item(key = "income_composition") {
                                IncomeCompositionCard(incomeComposition)
                            }
                        }

                        if (ticketBuckets.isEmpty() && slotsToShow.isEmpty() && incomeComposition.totalMinor <= 0L) {
                            item(key = "behavior_empty") {
                                MochiCard {
                                    EmptyState(
                                        symbol = "◔",
                                        title = "暂无习惯分布数据",
                                        body = "当前视角暂无可统计的支出分档、消费时段或收入来源记录。",
                                    )
                                }
                            }
                        }
                    }

                    StatsLens.ATTRIBUTION -> {
                        if (topEntries.isNotEmpty()) {
                            item(key = "top_entries") {
                                TopEntriesCard(
                                    entries = topEntries,
                                    isIncome = metric == StatsMetric.INCOME,
                                    categoryById = categoryById,
                                    accountNameById = accountNameById,
                                    dateOf = { vm.dateOf(it) },
                                    onClickEntry = { entry ->
                                        val d = vm.dateOf(entry.occurredAt)
                                        onDrill(drillOf(d, d, typeOverride = entry.type))
                                    },
                                )
                            }
                        }

                        if (data.merchants.isNotEmpty() || data.accountSlices.isNotEmpty()) {
                            item(key = "merchant_account") {
                                MerchantAndAccountCard(
                                    data = data,
                                    channelAttribution = channelAttribution,
                                    onDrillMerchant = { merchant ->
                                        onDrill(
                                            drillOf(
                                                data.window.start,
                                                data.window.endInclusive,
                                                merchant = merchant,
                                                typeOverride = EntryType.EXPENSE,
                                                contributionDimension = "MERCHANT",
                                                contributionKey = merchant,
                                            ),
                                        )
                                    },
                                )
                            }
                        }

                        if (metric != StatsMetric.INCOME && recurringPatterns.isNotEmpty() &&
                            rangeType in setOf(
                                StatsRangeType.THIS_YEAR,
                                StatsRangeType.LAST_90,
                                StatsRangeType.THIS_HALF_YEAR,
                                StatsRangeType.LAST_HALF_YEAR,
                                StatsRangeType.THIS_MONTH,
                                StatsRangeType.CUSTOM,
                            )
                        ) {
                            item(key = "recurring_patterns") {
                                RecurringPatternsCard(
                                    patterns = recurringPatterns,
                                    onDrillMerchant = { merchant ->
                                        onDrill(
                                            drillOf(
                                                data.window.start,
                                                data.window.endInclusive,
                                                merchant = merchant,
                                                typeOverride = EntryType.EXPENSE,
                                                contributionDimension = "MERCHANT",
                                                contributionKey = merchant,
                                            ),
                                        )
                                    },
                                )
                            }
                        }

                        if (metric != StatsMetric.INCOME && aaOffsetSummary.estimatedOffsetMinor > 0L) {
                            item(key = "aa_audit") {
                                AaOffsetAuditCard(
                                    summary = aaOffsetSummary,
                                    onDrillAa = {
                                        val ids = aaOffsetSummary.matchedExpenseIds + aaOffsetSummary.matchedIncomeIds
                                        onDrill(
                                            drillOf(
                                                data.window.start,
                                                data.window.endInclusive,
                                                typeOverride = "all",
                                                includeEntryIds = ids.takeIf { it.isNotEmpty() },
                                            ),
                                        )
                                    },
                                )
                            }
                        }

                        if (topEntries.isEmpty() && data.merchants.isEmpty() && data.accountSlices.isEmpty() &&
                            recurringPatterns.isEmpty() && aaOffsetSummary.estimatedOffsetMinor <= 0L
                        ) {
                            item(key = "attribution_empty") {
                                MochiCard {
                                    EmptyState(
                                        symbol = "◎",
                                        title = "暂无排行与周期账单",
                                        body = "当期有消费记录或跨月固定扣款后，会自动整理商户排行与周期特征。",
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilter) {
        ModalBottomSheet(
            onDismissRequest = { showFilter = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = tones.card,
        ) {
            StatsFilterSheet(
                filter = filter,
                categories = categories,
                accounts = accounts.map { it.account },
                excludeFixed = excludeFixed,
                excludeOutliers = excludeOutliers,
                outlierCount = rawOutlierAnalysis.outlierIds.size,
                onApply = { selectedFilter, fixed, outliers ->
                    filter = selectedFilter
                    excludeFixed = fixed
                    excludeOutliers = outliers
                    showFilter = false
                },
                onReset = {
                    clearScope()
                    showFilter = false
                },
            )
        }
    }

    if (showNetBreakdown && data != null) {
        MochiAlertDialog(
            title = "净支出构成",
            text = buildString {
                append("原始支出：$expenseSampleCount 笔，合计 ${Money.formatMinor(grossExpenseMinor)}\n")
                if (refundDeductedMinor > 0L) {
                    append("已冲减退款：-${Money.formatMinor(refundDeductedMinor)}\n")
                } else {
                    append("已冲减退款：¥0.00（本期暂无关联退款冲减）\n")
                }
                append("当前净支出：${Money.formatMinor(data.expense.currentMinor)}")
            },
            confirmLabel = "查看对应流水",
            dismissLabel = "关闭",
            onConfirm = {
                val expenseIds = filteredCurrent
                    .asSequence()
                    .filter { it.type == EntryType.EXPENSE }
                    .map { it.id }
                    .toSet()
                val linkedRefundIds = currentSnapshot?.refunds.orEmpty()
                    .asSequence()
                    .filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
                    .map { it.id }
                    .toSet()
                val targetIds = expenseIds + linkedRefundIds
                showNetBreakdown = false
                if (targetIds.isNotEmpty()) {
                    onDrill(
                        drillOf(
                            data.window.start,
                            data.window.endInclusive,
                            typeOverride = if (linkedRefundIds.isNotEmpty()) "all" else EntryType.EXPENSE,
                            includeEntryIds = targetIds,
                        ),
                    )
                }
            },
            onDismiss = { showNetBreakdown = false },
        )
    }
}
