package com.mochi.ledger.feature.stats

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.core.navigation.StatsDrill
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.domain.StatsRange
import com.mochi.ledger.domain.StatsRangeType
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.mochiPageMotion
import com.mochi.ledger.ui.theme.LocalTones
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

private data class StatsAnalysisParams(
    val sourceSnapshot: StatsSnapshot?,
    val requestKey: Any,
    val ledgerId: String?,
    val range: StatsRange,
    val filter: StatsFilter,
    val filterCategoryIds: Set<String>?,
    val categories: List<CategoryEntity>,
    val accountNames: Map<String, String>,
    val granularity: com.mochi.ledger.domain.Granularity,
    val monthStartDay: Int,
    val weekStartMonday: Boolean,
    val excludeFixed: Boolean,
    val excludeOutliers: Boolean,
    val selectedPointDateText: String?,
    val selectedDayText: String?,
)

private data class StatsAnalysisOutcome(
    val bundle: AnalyzedStatsBundle,
    val requestKey: Any,
    val selectedPoint: Int,
    val selectedDayText: String?,
)

private data class StatsDialogsState(
    val showFilter: Boolean,
    val showNetBreakdown: Boolean,
    val data: StatsResult?,
    val currentSnapshot: StatsSnapshot?,
    val filter: StatsFilter,
    val categories: List<CategoryEntity>,
    val accounts: List<AccountEntity>,
    val excludeFixed: Boolean,
    val excludeOutliers: Boolean,
    val outlierCount: Int,
    val expenseSampleCount: Int,
    val grossExpenseMinor: Long,
    val refundDeductedMinor: Long,
    val drillSpec: DrillSpec,
)

private data class StatsDialogsActions(
    val onApplyFilter: (StatsFilter, Boolean, Boolean) -> Unit,
    val onResetFilter: () -> Unit,
    val onDismissFilter: () -> Unit,
    val onDismissBreakdown: () -> Unit,
    val onDrill: (StatsDrill) -> Unit,
)

@Composable
fun StatsRoute(
    onDrill: (StatsDrill) -> Unit = {},
    backEnabled: Boolean = true,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    StatsScreen(
        state = uiState,
        viewModel = viewModel,
        onDrill = onDrill,
        backEnabled = backEnabled,
    )
}

private class StatsPeriodUi(
    val rangeTypeName: androidx.compose.runtime.MutableState<String>,
    val customStartText: androidx.compose.runtime.MutableState<String>,
    val customEndText: androidx.compose.runtime.MutableState<String>,
    val shiftedStartText: androidx.compose.runtime.MutableState<String?>,
    val shiftedEndText: androidx.compose.runtime.MutableState<String?>,
    val customExpanded: androidx.compose.runtime.MutableState<Boolean>,
    val yearValue: androidx.compose.runtime.MutableIntState,
)

private class StatsToggleUi(
    val metricName: androidx.compose.runtime.MutableState<String>,
    val trendModeName: androidx.compose.runtime.MutableState<String>,
    val lensName: androidx.compose.runtime.MutableState<String>,
    val comparePrevious: androidx.compose.runtime.MutableState<Boolean>,
    val excludeFixed: androidx.compose.runtime.MutableState<Boolean>,
    val excludeOutliers: androidx.compose.runtime.MutableState<Boolean>,
    val categoryLevelSub: androidx.compose.runtime.MutableState<Boolean>,
    val showAllCategories: androidx.compose.runtime.MutableState<Boolean>,
    val filter: androidx.compose.runtime.MutableState<StatsFilter>,
)

private class StatsOverlayUi(
    val detailCategoryId: androidx.compose.runtime.MutableState<String?>,
    val showFilter: androidx.compose.runtime.MutableState<Boolean>,
    val showNetBreakdown: androidx.compose.runtime.MutableState<Boolean>,
    val categoryBudgetMap: androidx.compose.runtime.MutableState<Map<String, Long>>,
    val reportStatusMessage: androidx.compose.runtime.MutableState<String?>,
    val selectedPoint: androidx.compose.runtime.MutableState<Int>,
    val selectedPointDateText: androidx.compose.runtime.MutableState<String?>,
    val selectedDayText: androidx.compose.runtime.MutableState<String?>,
    val reloadNonce: androidx.compose.runtime.MutableIntState,
)

private class StatsUiHolder(
    val period: StatsPeriodUi,
    val toggles: StatsToggleUi,
    val overlay: StatsOverlayUi,
) {
    fun clearScope() {
        toggles.filter.value = StatsFilter()
        toggles.excludeFixed.value = false
        toggles.excludeOutliers.value = false
    }

    fun selectPeriodTab(
        tab: StatsPeriodTab,
        currentRangeType: StatsRangeType,
        currentPeriodTab: StatsPeriodTab,
        today: LocalDate,
    ) {
        period.shiftedStartText.value = null
        period.shiftedEndText.value = null
        when (tab) {
            StatsPeriodTab.RECENT -> {
                if (currentRangeType !in setOf(StatsRangeType.LAST_7, StatsRangeType.LAST_30, StatsRangeType.LAST_90)) {
                    period.rangeTypeName.value = StatsRangeType.LAST_30.name
                }
                toggles.trendModeName.value = TrendViewMode.BAR.name
                toggles.comparePrevious.value = false
                period.customExpanded.value = false
            }
            StatsPeriodTab.WEEK -> {
                period.rangeTypeName.value = StatsRangeType.THIS_WEEK.name
                toggles.trendModeName.value = TrendViewMode.BAR.name
                toggles.comparePrevious.value = true
                period.customExpanded.value = false
            }
            StatsPeriodTab.MONTH -> {
                period.rangeTypeName.value = StatsRangeType.THIS_MONTH.name
                toggles.trendModeName.value = TrendViewMode.BAR.name
                toggles.comparePrevious.value = false
                period.customExpanded.value = false
            }
            StatsPeriodTab.YEAR -> {
                period.rangeTypeName.value = StatsRangeType.THIS_YEAR.name
                period.yearValue.intValue = today.year
                toggles.trendModeName.value = TrendViewMode.CASHFLOW.name
                toggles.comparePrevious.value = false
                period.customExpanded.value = false
            }
            StatsPeriodTab.CUSTOM -> {
                if (currentPeriodTab != StatsPeriodTab.CUSTOM) {
                    period.rangeTypeName.value = StatsRangeType.LAST_HALF_YEAR.name
                }
                period.customExpanded.value = !period.customExpanded.value
            }
        }
    }
}

@Composable
private fun rememberStatsUiHolder(): StatsUiHolder {
    val period = StatsPeriodUi(
        rangeTypeName = rememberSaveable { mutableStateOf(StatsRangeType.THIS_MONTH.name) },
        customStartText = rememberSaveable { mutableStateOf(LocalDate.now().minusDays(29).toString()) },
        customEndText = rememberSaveable { mutableStateOf(LocalDate.now().toString()) },
        shiftedStartText = rememberSaveable { mutableStateOf<String?>(null) },
        shiftedEndText = rememberSaveable { mutableStateOf<String?>(null) },
        customExpanded = rememberSaveable { mutableStateOf(false) },
        yearValue = rememberSaveable { mutableIntStateOf(LocalDate.now().year) },
    )
    val toggles = StatsToggleUi(
        metricName = rememberSaveable { mutableStateOf(StatsMetric.EXPENSE.name) },
        trendModeName = rememberSaveable { mutableStateOf(TrendViewMode.BAR.name) },
        lensName = rememberSaveable { mutableStateOf(StatsLens.OVERVIEW.name) },
        comparePrevious = rememberSaveable { mutableStateOf(false) },
        excludeFixed = rememberSaveable { mutableStateOf(false) },
        excludeOutliers = rememberSaveable { mutableStateOf(false) },
        categoryLevelSub = rememberSaveable { mutableStateOf(false) },
        showAllCategories = rememberSaveable { mutableStateOf(false) },
        filter = rememberSaveable(stateSaver = StatsFilterSaver) { mutableStateOf(StatsFilter()) },
    )
    val overlay = StatsOverlayUi(
        detailCategoryId = rememberSaveable { mutableStateOf<String?>(null) },
        showFilter = rememberSaveable { mutableStateOf(false) },
        showNetBreakdown = remember { mutableStateOf(false) },
        categoryBudgetMap = remember { mutableStateOf<Map<String, Long>>(emptyMap()) },
        reportStatusMessage = remember { mutableStateOf<String?>(null) },
        selectedPoint = rememberSaveable { mutableStateOf(-1) },
        selectedPointDateText = rememberSaveable { mutableStateOf<String?>(null) },
        selectedDayText = rememberSaveable { mutableStateOf<String?>(null) },
        reloadNonce = remember { mutableIntStateOf(0) },
    )
    return remember { StatsUiHolder(period, toggles, overlay) }
}

private class StatsYearLoadHolder(
    val entries: androidx.compose.runtime.MutableState<List<EntryEntity>>,
    val excludedOutlierIds: androidx.compose.runtime.MutableState<Set<String>>,
    val loadedKey: androidx.compose.runtime.MutableState<Any?>,
    val error: androidx.compose.runtime.MutableState<String?>,
)

private class StatsLoadHolder(
    val snapshot: androidx.compose.runtime.MutableState<StatsSnapshot?>,
    val sourceSnapshot: androidx.compose.runtime.MutableState<StatsSnapshot?>,
    val loadedSourceRequestKey: androidx.compose.runtime.MutableState<Any?>,
    val result: androidx.compose.runtime.MutableState<StatsResult?>,
    val excludedOutlierIds: androidx.compose.runtime.MutableState<Set<String>>,
    val loadedRequestKey: androidx.compose.runtime.MutableState<Any?>,
    val loading: androidx.compose.runtime.MutableState<Boolean>,
    val error: androidx.compose.runtime.MutableState<String?>,
    val errorRequestKey: androidx.compose.runtime.MutableState<Any?>,
    val year: StatsYearLoadHolder,
)

@Composable
private fun rememberStatsLoadHolder(): StatsLoadHolder {
    val year = StatsYearLoadHolder(
        entries = remember { mutableStateOf<List<EntryEntity>>(emptyList()) },
        excludedOutlierIds = remember { mutableStateOf<Set<String>>(emptySet()) },
        loadedKey = remember { mutableStateOf<Any?>(null) },
        error = remember { mutableStateOf<String?>(null) },
    )
    val snapshot = remember { mutableStateOf<StatsSnapshot?>(null) }
    val sourceSnapshot = remember { mutableStateOf<StatsSnapshot?>(null) }
    val loadedSourceRequestKey = remember { mutableStateOf<Any?>(null) }
    val result = remember { mutableStateOf<StatsResult?>(null) }
    val excludedOutlierIds = remember { mutableStateOf<Set<String>>(emptySet()) }
    val loadedRequestKey = remember { mutableStateOf<Any?>(null) }
    val loading = remember { mutableStateOf(true) }
    val error = remember { mutableStateOf<String?>(null) }
    val errorRequestKey = remember { mutableStateOf<Any?>(null) }
    return remember {
        StatsLoadHolder(
            snapshot, sourceSnapshot, loadedSourceRequestKey, result, excludedOutlierIds,
            loadedRequestKey, loading, error, errorRequestKey, year,
        )
    }
}

private data class StatsComputedScope(
    val rangeType: StatsRangeType,
    val metric: StatsMetric,
    val trendMode: TrendViewMode,
    val trendMetric: StatsMetric,
    val lens: StatsLens,
    val periodTab: StatsPeriodTab,
    val customStart: LocalDate,
    val customEnd: LocalDate,
    val range: StatsRange,
    val today: LocalDate,
    val rangeGranularity: com.mochi.ledger.domain.Granularity,
    val rangeWindow: com.mochi.ledger.domain.StatsWindow,
    val periodTitle: String,
    val shortRangeText: String,
    val canMoveForward: Boolean,
)

private fun computeStatsScope(
    ui: StatsUiHolder,
    monthStartDay: Int,
    weekStartMonday: Boolean,
): StatsComputedScope {
    val rangeType = runCatching { StatsRangeType.valueOf(ui.period.rangeTypeName.value) }.getOrDefault(StatsRangeType.THIS_MONTH)
    val metric = runCatching { StatsMetric.valueOf(ui.toggles.metricName.value) }.getOrDefault(StatsMetric.EXPENSE)
    val trendMode = runCatching { TrendViewMode.valueOf(ui.toggles.trendModeName.value) }.getOrDefault(TrendViewMode.BAR)
    val trendMetric = when (trendMode) {
        TrendViewMode.BAR -> metric
        TrendViewMode.PACING -> StatsMetric.EXPENSE
        TrendViewMode.CASHFLOW -> StatsMetric.NET
    }
    val lens = runCatching { StatsLens.valueOf(ui.toggles.lensName.value) }.getOrDefault(StatsLens.OVERVIEW)
    val customStart = runCatching { LocalDate.parse(ui.period.customStartText.value) }.getOrDefault(LocalDate.now().minusDays(29))
    val customEnd = runCatching { LocalDate.parse(ui.period.customEndText.value) }.getOrDefault(LocalDate.now())
    val range = resolveActiveRange(rangeType, customStart, customEnd, ui.period.shiftedStartText.value, ui.period.shiftedEndText.value)
    val today = LocalDate.now()
    val rangeGranularity = if (rangeType == StatsRangeType.CUSTOM) {
        range.granularity(today, monthStartDay, weekStartMonday)
    } else {
        StatsRange(rangeType).granularity(today, monthStartDay, weekStartMonday)
    }
    val rangeWindow = range.window(today, monthStartDay, weekStartMonday)
    val (periodTitle, shortRangeText) = resolvePeriodLabels(rangeType, rangeWindow, today, weekStartMonday)
    return StatsComputedScope(
        rangeType, metric, trendMode, trendMetric, lens, resolvePeriodTab(rangeType),
        customStart, customEnd, range, today, rangeGranularity, rangeWindow,
        periodTitle, shortRangeText, rangeWindow.endInclusive < today,
    )
}

private data class StatsRequestKeys(
    val currentAccountNames: Map<String, String>,
    val sourceRequestKey: Any,
    val requestKey: Any,
    val yearRequestKey: Any,
    val filterCategoryIds: Set<String>?,
)

private fun buildStatsRequestKeys(state: StatsUiState, ui: StatsUiHolder): StatsRequestKeys {
    val currentAccountNames = state.accounts.associate { it.account.id to it.account.name }
    val sourceRequestKey = listOf(
        ui.period.rangeTypeName.value, ui.period.customStartText.value, ui.period.customEndText.value,
        ui.period.shiftedStartText.value, ui.period.shiftedEndText.value, state.selectedLedgerId,
        ui.overlay.reloadNonce.intValue, state.statsRevision, state.monthStartDay, state.weekStartMonday,
    )
    val requestKey = listOf(
        sourceRequestKey, ui.toggles.filter.value, ui.toggles.excludeFixed.value,
        ui.toggles.excludeOutliers.value, state.categories, currentAccountNames,
    )
    val yearRequestKey = listOf(
        ui.period.yearValue.intValue, state.selectedLedgerId, ui.toggles.filter.value, ui.toggles.excludeFixed.value,
        ui.toggles.excludeOutliers.value, state.categories, state.statsRevision, ui.overlay.reloadNonce.intValue,
    )
    val filterCategoryIds = ui.toggles.filter.value.categoryId?.let { parent ->
        setOf(parent) + state.categories.filter { it.parentId == parent }.map { it.id }
    }
    return StatsRequestKeys(currentAccountNames, sourceRequestKey, requestKey, yearRequestKey, filterCategoryIds)
}

private fun shiftStatsPeriod(
    ui: StatsUiHolder,
    computed: StatsComputedScope,
    monthStartDay: Int,
    weekStartMonday: Boolean,
    direction: Long,
) {
    val shifted = computeShiftedPeriodBounds(
        computed.range, computed.rangeType, direction, computed.today, monthStartDay, weekStartMonday,
    ) ?: return
    ui.period.shiftedStartText.value = shifted.first.toString()
    ui.period.shiftedEndText.value = shifted.second.toString()
    if (computed.rangeType == StatsRangeType.THIS_YEAR) ui.period.yearValue.intValue = shifted.first.year
}

private fun resolveLoadErrorAndBusy(loads: StatsLoadHolder, keys: StatsRequestKeys): Pair<String?, Boolean> {
    val currentError = loads.error.value.takeIf {
        loads.errorRequestKey.value == keys.requestKey || loads.errorRequestKey.value == keys.sourceRequestKey
    }
    val isLoading = currentError == null && (
        loads.loading.value ||
            loads.loadedSourceRequestKey.value != keys.sourceRequestKey ||
            loads.loadedRequestKey.value != keys.requestKey
        )
    return currentError to isLoading
}

@Composable
fun StatsScreen(
    state: StatsUiState,
    viewModel: StatsViewModel,
    onDrill: (StatsDrill) -> Unit = {},
    backEnabled: Boolean = true,
) {
    val ui = rememberStatsUiHolder()
    val loads = rememberStatsLoadHolder()
    val computed = computeStatsScope(ui, state.monthStartDay, state.weekStartMonday)
    LaunchedEffect(computed.rangeType, computed.rangeWindow.start.year) {
        if (computed.rangeType == StatsRangeType.THIS_YEAR) ui.period.yearValue.intValue = computed.rangeWindow.start.year
    }

    val keys = remember(
        state, ui.period.rangeTypeName.value, ui.period.customStartText.value, ui.period.customEndText.value,
        ui.period.shiftedStartText.value, ui.period.shiftedEndText.value, ui.overlay.reloadNonce.intValue,
        ui.toggles.filter.value, ui.toggles.excludeFixed.value, ui.toggles.excludeOutliers.value, ui.period.yearValue.intValue,
    ) {
        buildStatsRequestKeys(state, ui)
    }
    StatsLoadersCoordinator(
        state, viewModel, ui, loads, computed, keys.currentAccountNames,
        keys.sourceRequestKey, keys.requestKey, keys.yearRequestKey, keys.filterCategoryIds,
    )

    val currentSnapshot = loads.snapshot.value.takeIf { loads.loadedRequestKey.value == keys.requestKey }
    val data = loads.result.value.takeIf { loads.loadedRequestKey.value == keys.requestKey }
    val categoryById = remember(state.categories) { state.categories.associateBy { it.id } }
    val accountNameById = remember(state.accounts) { state.accounts.associate { it.account.id to it.account.name } }
    val accountList = remember(state.accounts) { state.accounts.map { it.account } }
    val derived = remember(
        currentSnapshot, loads.sourceSnapshot.value, data, state.categories, accountList,
        keys.currentAccountNames, computed.metric, computed.rangeType, ui.toggles.comparePrevious.value, computed.today,
    ) {
        computeStatsDerivedData(
            data, currentSnapshot, loads.sourceSnapshot.value, state.categories, accountList,
            keys.currentAccountNames, computed.metric, computed.rangeType, ui.toggles.comparePrevious.value, computed.today,
        )
    }

    StatsBudgetLoadEffect(state, viewModel, ui, computed, data)
    val rangeText = buildStatsRangeText(
        data?.window ?: computed.rangeWindow,
        ui.toggles.excludeFixed.value,
        ui.toggles.excludeOutliers.value,
    )
    val reportExportLauncher = rememberReportExportLauncher(state, ui, computed, data, rangeText, derived)
    val drillSpec = DrillSpec(
        activeWindow = data?.window ?: computed.range.window(LocalDate.now()),
        filter = ui.toggles.filter.value,
        excludeFixed = ui.toggles.excludeFixed.value,
        defaultExcludedOutliers = loads.excludedOutlierIds.value,
        filterCategoryIds = keys.filterCategoryIds,
    )

    val detailSlice = ui.overlay.detailCategoryId.value?.let { idKey ->
        derived.activeSlices.firstOrNull { (it.categoryId ?: UNCATEGORIZED_KEY) == idKey }
    }
    if (detailSlice != null && data != null) {
        StatsCategoryDetailHost(
            detailSlice, data, currentSnapshot, rangeText, state.categories, accountNameById,
            computed.metric == StatsMetric.INCOME, backEnabled, drillSpec,
            onDismiss = { ui.overlay.detailCategoryId.value = null },
            onDrill = onDrill,
        )
        return
    }

    val activeFilterCount = remember(ui.toggles.filter.value) { countActiveFilters(ui.toggles.filter.value) }
    val activeScopeCount = activeFilterCount + listOf(ui.toggles.excludeFixed.value, ui.toggles.excludeOutliers.value).count { it }
    val (currentError, isLoading) = resolveLoadErrorAndBusy(loads, keys)
    StatsMainListSection(
        model = StatsMainListModel(
            state = state, viewModel = viewModel, ui = ui, loads = loads, computed = computed,
            data = data, derived = derived, drillSpec = drillSpec, categoryById = categoryById,
            accountNameById = accountNameById, activeFilterCount = activeFilterCount,
            activeScopeCount = activeScopeCount, currentError = currentError,
            isLoadingForRequest = isLoading, yearReady = loads.year.loadedKey.value == keys.yearRequestKey,
        ),
        onShiftPeriod = { dir -> shiftStatsPeriod(ui, computed, state.monthStartDay, state.weekStartMonday, dir) },
        onLaunchExport = {
            data?.let { reportExportLauncher.launch("Mochi统计_${it.window.start}_${it.window.endInclusive}.png") }
        },
        onDrill = onDrill,
    )
    StatsDialogsHost(ui, data, currentSnapshot, state.categories, accountList, derived, drillSpec, onDrill)
}

@Composable
private fun StatsBudgetLoadEffect(
    state: StatsUiState,
    viewModel: StatsViewModel,
    ui: StatsUiHolder,
    computed: StatsComputedScope,
    data: StatsResult?,
) {
    LaunchedEffect(state.selectedLedgerId, data?.window, state.monthStartDay, computed.metric, state.statsRevision) {
        val activeWindow = data?.window ?: computed.rangeWindow
        val billingMonth = BillingCycle.billingMonthForWindow(activeWindow, state.monthStartDay)
        val canLoadBudgets = billingMonth != null && computed.metric != StatsMetric.INCOME && state.selectedLedgerId != null
        ui.overlay.categoryBudgetMap.value = if (canLoadBudgets && billingMonth != null) {
            viewModel.categoryBudgets(billingMonth).associate { it.categoryId to it.limitMinor }
        } else {
            emptyMap()
        }
    }
}

@Composable
private fun rememberReportExportLauncher(
    state: StatsUiState,
    ui: StatsUiHolder,
    computed: StatsComputedScope,
    data: StatsResult?,
    rangeText: String,
    derived: StatsDerivedData,
): androidx.activity.result.ActivityResultLauncher<String> {
    val context = LocalContext.current
    val statsScope = rememberCoroutineScope()
    val currentLedgerName = remember(state.ledgers, state.selectedLedgerId) {
        state.ledgers.firstOrNull { it.id == state.selectedLedgerId }?.name ?: "我的账本"
    }
    return rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val snapData = data ?: return@rememberLauncherForActivityResult
        uri ?: return@rememberLauncherForActivityResult
        statsScope.launch {
            ui.overlay.reportStatusMessage.value = exportStatsReport(
                context, uri, currentLedgerName, computed.periodTitle, rangeText,
                snapData, derived.activeSlices, derived.usefulInsights, computed.metric.label,
            )
        }
    }
}

@Composable
private fun StatsDialogsHost(
    ui: StatsUiHolder,
    data: StatsResult?,
    currentSnapshot: StatsSnapshot?,
    categories: List<CategoryEntity>,
    accountList: List<AccountEntity>,
    derived: StatsDerivedData,
    drillSpec: DrillSpec,
    onDrill: (StatsDrill) -> Unit,
) {
    StatsDialogs(
        state = StatsDialogsState(
            showFilter = ui.overlay.showFilter.value, showNetBreakdown = ui.overlay.showNetBreakdown.value, data = data,
            currentSnapshot = currentSnapshot, filter = ui.toggles.filter.value, categories = categories,
            accounts = accountList, excludeFixed = ui.toggles.excludeFixed.value, excludeOutliers = ui.toggles.excludeOutliers.value,
            outlierCount = derived.rawOutlierAnalysis.outlierIds.size, expenseSampleCount = derived.expenseSampleCount,
            grossExpenseMinor = derived.grossExpenseMinor, refundDeductedMinor = derived.refundDeductedMinor,
            drillSpec = drillSpec,
        ),
        actions = StatsDialogsActions(
            onApplyFilter = { selectedFilter, fixed, outliers ->
                ui.toggles.filter.value = selectedFilter
                ui.toggles.excludeFixed.value = fixed
                ui.toggles.excludeOutliers.value = outliers
                ui.overlay.showFilter.value = false
            },
            onResetFilter = { ui.clearScope(); ui.overlay.showFilter.value = false },
            onDismissFilter = { ui.overlay.showFilter.value = false },
            onDismissBreakdown = { ui.overlay.showNetBreakdown.value = false },
            onDrill = onDrill,
        ),
    )
}

private fun buildStatsRangeText(
    window: com.mochi.ledger.domain.StatsWindow,
    excludeFixed: Boolean,
    excludeOutliers: Boolean,
): String = window.dateRangeText() +
    (if (excludeFixed) " · 不含固定开销" else "") +
    (if (excludeOutliers) " · 不含偶发大额" else "")

private suspend fun exportStatsReport(
    context: android.content.Context,
    uri: android.net.Uri,
    ledgerName: String,
    periodTitle: String,
    rangeText: String,
    snapData: StatsResult,
    activeSlices: List<com.mochi.ledger.domain.CategorySlice>,
    usefulInsights: List<com.mochi.ledger.domain.Insight>,
    metricLabel: String,
): String = runCatching {
    val png = withContext(Dispatchers.Default) {
        StatsReportExporter.renderPng(ledgerName, periodTitle, rangeText, snapData, activeSlices, usefulInsights, metricLabel)
    }
    context.contentResolver.openOutputStream(uri)?.use { it.write(png) } ?: error("无法写入图片文件")
    "已导出统计简报长图"
}.getOrElse { "导出失败：${it.message}" }

@Composable
private fun StatsLoadersCoordinator(
    state: StatsUiState,
    viewModel: StatsViewModel,
    ui: StatsUiHolder,
    loads: StatsLoadHolder,
    computed: StatsComputedScope,
    currentAccountNames: Map<String, String>,
    sourceRequestKey: Any,
    requestKey: Any,
    yearRequestKey: Any,
    filterCategoryIds: Set<String>?,
) {
    StatsSourceLoaderEffect(
        sourceRequestKey = sourceRequestKey,
        invalidCustomRange = computed.rangeType == StatsRangeType.CUSTOM && computed.customEnd.isBefore(computed.customStart),
        loadSource = { viewModel.statsSnapshot(state.selectedLedgerId, computed.range, LocalDate.now()) },
        onStartLoading = {
            loads.loading.value = true
            loads.error.value = null
            loads.errorRequestKey.value = null
            loads.loadedSourceRequestKey.value = null
            loads.loadedRequestKey.value = null
        },
        onSuccess = { loaded ->
            loads.sourceSnapshot.value = loaded
            loads.loadedSourceRequestKey.value = sourceRequestKey
        },
        onFailure = { message ->
            loads.loadedSourceRequestKey.value = null
            loads.error.value = message
            loads.errorRequestKey.value = sourceRequestKey
            loads.loading.value = false
        },
    )

    StatsAnalysisLoaderEffect(
        params = StatsAnalysisParams(
            sourceSnapshot = loads.sourceSnapshot.value.takeIf { loads.loadedSourceRequestKey.value == sourceRequestKey },
            requestKey = requestKey, ledgerId = state.selectedLedgerId, range = computed.range,
            filter = ui.toggles.filter.value, filterCategoryIds = filterCategoryIds, categories = state.categories,
            accountNames = currentAccountNames, granularity = computed.rangeGranularity,
            monthStartDay = state.monthStartDay, weekStartMonday = state.weekStartMonday,
            excludeFixed = ui.toggles.excludeFixed.value, excludeOutliers = ui.toggles.excludeOutliers.value,
            selectedPointDateText = ui.overlay.selectedPointDateText.value,
            selectedDayText = ui.overlay.selectedDayText.value,
        ),
        readCache = viewModel::cachedStatsAnalysis,
        writeCache = viewModel::rememberStatsAnalysis,
        onStartLoading = {
            loads.loading.value = true
            loads.error.value = null
            loads.errorRequestKey.value = null
            loads.loadedRequestKey.value = null
        },
        onSuccess = { outcome ->
            loads.snapshot.value = outcome.bundle.snapshot
            loads.result.value = outcome.bundle.result
            loads.excludedOutlierIds.value = outcome.bundle.excludedOutlierIds
            loads.loadedRequestKey.value = outcome.requestKey
            loads.errorRequestKey.value = null
            ui.overlay.selectedPoint.value = outcome.selectedPoint
            ui.overlay.selectedDayText.value = outcome.selectedDayText
            loads.loading.value = false
        },
        onFailure = { message ->
            loads.loadedRequestKey.value = null
            loads.error.value = message
            loads.errorRequestKey.value = requestKey
            loads.loading.value = false
        },
    )

    StatsYearLoaderEffect(
        enabled = computed.rangeType == StatsRangeType.THIS_YEAR,
        yearRequestKey = yearRequestKey, filter = ui.toggles.filter.value, filterCategoryIds = filterCategoryIds,
        categories = state.categories, excludeFixed = ui.toggles.excludeFixed.value,
        excludeOutliers = ui.toggles.excludeOutliers.value,
        loadYear = { viewModel.entriesForYear(ui.period.yearValue.intValue, state.selectedLedgerId) },
        onReset = {
            loads.year.loadedKey.value = null
            loads.year.error.value = null
        },
        onSuccess = { filteredYear, outlierIds ->
            loads.year.entries.value = filteredYear
            loads.year.excludedOutlierIds.value = outlierIds
            loads.year.loadedKey.value = yearRequestKey
        },
        onFailure = { message -> loads.year.error.value = message },
    )
}

@Composable
private fun StatsCategoryDetailHost(
    detailSlice: com.mochi.ledger.domain.CategorySlice,
    data: StatsResult,
    currentSnapshot: StatsSnapshot?,
    rangeText: String,
    categories: List<CategoryEntity>,
    accountNameById: Map<String, String>,
    isIncome: Boolean,
    backEnabled: Boolean,
    drillSpec: DrillSpec,
    onDismiss: () -> Unit,
    onDrill: (StatsDrill) -> Unit,
) {
    BackHandler(enabled = backEnabled) { onDismiss() }
    val credit = remember(currentSnapshot) {
        StatsEngine.linkedRefundCreditFor(currentSnapshot?.current.orEmpty(), currentSnapshot?.refunds.orEmpty())
    }
    val drillType = if (isIncome) EntryType.INCOME else EntryType.EXPENSE
    CategoryDetailOverlay(
        slice = detailSlice,
        rangeText = rangeText,
        entries = currentSnapshot?.current.orEmpty(),
        credit = credit,
        categories = categories,
        accountNameById = accountNameById,
        isIncome = isIncome,
        onBack = onDismiss,
        onDrill = {
            onDrill(
                buildStatsDrill(
                    drillSpec,
                    data.window.start,
                    data.window.endInclusive,
                    DrillOptions(
                        categoryId = detailSlice.categoryId,
                        typeOverride = drillType,
                        contributionDimension = "CATEGORY",
                        contributionKey = detailSlice.categoryId,
                        uncategorizedOnly = detailSlice.categoryId == null,
                    ),
                ),
            )
        },
        onDrillChild = { childId ->
            onDrill(
                buildStatsDrill(
                    drillSpec,
                    data.window.start,
                    data.window.endInclusive,
                    DrillOptions(
                        categoryId = childId,
                        typeOverride = drillType,
                        contributionDimension = "CATEGORY",
                        contributionKey = childId,
                    ),
                ),
            )
        },
    )
}

private data class StatsMainListModel(
    val state: StatsUiState,
    val viewModel: StatsViewModel,
    val ui: StatsUiHolder,
    val loads: StatsLoadHolder,
    val computed: StatsComputedScope,
    val data: StatsResult?,
    val derived: StatsDerivedData,
    val drillSpec: DrillSpec,
    val categoryById: Map<String, CategoryEntity>,
    val accountNameById: Map<String, String>,
    val activeFilterCount: Int,
    val activeScopeCount: Int,
    val currentError: String?,
    val isLoadingForRequest: Boolean,
    val yearReady: Boolean,
)

@Composable
private fun StatsMainListSection(
    model: StatsMainListModel,
    onShiftPeriod: (Long) -> Unit,
    onLaunchExport: () -> Unit,
    onDrill: (StatsDrill) -> Unit,
) {
    val state = model.state
    val viewModel = model.viewModel
    val ui = model.ui
    val loads = model.loads
    val computed = model.computed
    val data = model.data
    val tones = LocalTones.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val chartStateHolder = rememberSaveableStateHolder()
    val statsListState = rememberLazyListState()
    StatsScrollRestoreEffect(statsListState, model.isLoadingForRequest, data)

    LazyColumn(
        state = statsListState,
        modifier = Modifier.fillMaxSize().background(tones.paper).mochiPageMotion(computed.lens, vertical = 4.dp).testTag("stats_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            StatsHeaderSection(
                header = StatsHeaderState(
                    computed.metric, computed.rangeType, computed.periodTab, computed.periodTitle, computed.shortRangeText,
                    largeText, computed.canMoveForward, ui.period.shiftedStartText.value != null, data?.hasData == true,
                    ui.period.customExpanded.value, computed.customStart, computed.customEnd, ui.toggles.filter.value,
                    model.activeFilterCount, model.activeScopeCount, ui.overlay.reportStatusMessage.value,
                    model.categoryById, model.accountNameById,
                ),
                actions = StatsHeaderActions(
                    onSelectMetric = { ui.toggles.metricName.value = it.name },
                    onLaunchExport = onLaunchExport,
                    onOpenFilter = { ui.overlay.showFilter.value = true },
                    onSelectPeriodTab = { tab ->
                        ui.selectPeriodTab(tab, computed.rangeType, computed.periodTab, computed.today)
                    },
                    onShiftPeriod = onShiftPeriod,
                    onResetPeriod = {
                        ui.period.shiftedStartText.value = null
                        ui.period.shiftedEndText.value = null
                        if (computed.rangeType == StatsRangeType.THIS_YEAR) {
                            ui.period.yearValue.intValue = computed.today.year
                        }
                    },
                    onToggleCustomExpanded = { ui.period.customExpanded.value = !ui.period.customExpanded.value },
                    onSelectPresetRange = { preset ->
                        ui.period.rangeTypeName.value = preset.name
                        ui.period.shiftedStartText.value = null
                        ui.period.shiftedEndText.value = null
                    },
                    onCustomStartChange = { ui.period.customStartText.value = it.toString() },
                    onCustomEndChange = { ui.period.customEndText.value = it.toString() },
                    onClearFilter = { ui.toggles.filter.value = StatsFilter() },
                ),
            )
        }

        val handledEmpty = addStatsLoadingOrEmptyItems(
            model.isLoadingForRequest, model.currentError, data, computed.rangeType, computed.shortRangeText,
            model.activeScopeCount,
            onRetry = { ui.overlay.reloadNonce.intValue++ },
            onShiftLastWeek = { onShiftPeriod(-1) },
            onSelectLast7 = {
                ui.period.shiftedStartText.value = null
                ui.period.shiftedEndText.value = null
                ui.period.rangeTypeName.value = StatsRangeType.LAST_7.name
                ui.period.customExpanded.value = false
            },
            onClearScope = { ui.clearScope() },
        )
        if (!handledEmpty && data != null) {
            addStatsBodyItems(
                ctx = StatsContentContext(
                    data, model.derived, model.drillSpec, computed.metric, computed.trendMode, computed.trendMetric,
                    computed.rangeType, computed.periodTab, computed.lens, largeText, state.weekStartMonday,
                    computed.canMoveForward, ui.period.shiftedStartText.value, ui.toggles.comparePrevious.value,
                    ui.toggles.excludeFixed.value, ui.toggles.excludeOutliers.value, model.activeScopeCount,
                    ui.toggles.categoryLevelSub.value, ui.toggles.showAllCategories.value,
                    ui.overlay.categoryBudgetMap.value, state.categories, model.categoryById, model.accountNameById,
                    ui.overlay.selectedPoint.value, ui.overlay.selectedDayText.value, ui.period.yearValue.intValue,
                    loads.year.entries.value, loads.year.excludedOutlierIds.value, model.yearReady,
                    loads.year.error.value, ui.toggles.filter.value,
                ),
                actions = StatsContentActions(
                    onShiftPeriod = onShiftPeriod,
                    onShowNetBreakdown = { ui.overlay.showNetBreakdown.value = true },
                    onSelectLens = { ui.toggles.lensName.value = it.name },
                    onChangeTrendMode = { ui.toggles.trendModeName.value = it.name },
                    onToggleCompare = { ui.toggles.comparePrevious.value = !ui.toggles.comparePrevious.value },
                    onSelectPoint = { idx, date ->
                        ui.overlay.selectedPoint.value = idx
                        ui.overlay.selectedPointDateText.value = date?.toString()
                    },
                    onDrill = onDrill,
                    onToggleCategoryLevel = { ui.toggles.categoryLevelSub.value = it },
                    onToggleShowAllCategories = {
                        ui.toggles.showAllCategories.value = !ui.toggles.showAllCategories.value
                    },
                    onOpenCategory = { slice ->
                        ui.overlay.detailCategoryId.value = slice.categoryId ?: UNCATEGORIZED_KEY
                    },
                    onYearChange = { ui.period.yearValue.intValue = it },
                    onRetry = { ui.overlay.reloadNonce.intValue++ },
                    onSelectDay = { ui.overlay.selectedDayText.value = it.toString() },
                    dateOf = viewModel::dateOf,
                ),
                chartStateHolder = chartStateHolder,
            )
        }
    }
}

@Composable
private fun StatsSourceLoaderEffect(
    sourceRequestKey: Any,
    invalidCustomRange: Boolean,
    loadSource: suspend () -> StatsSnapshot,
    onStartLoading: () -> Unit,
    onSuccess: (StatsSnapshot) -> Unit,
    onFailure: (String) -> Unit,
) {
    LaunchedEffect(sourceRequestKey) {
        if (invalidCustomRange) {
            onFailure("结束日期不能早于开始日期")
            return@LaunchedEffect
        }
        onStartLoading()
        runCatching { loadSource() }
            .onSuccess(onSuccess)
            .onFailure { failure ->
                if (failure is CancellationException) throw failure
                onFailure(failure.message ?: "统计读取失败")
            }
    }
}

@Composable
private fun StatsAnalysisLoaderEffect(
    params: StatsAnalysisParams,
    readCache: (StatsAnalysisCacheKey) -> CachedStatsAnalysis?,
    writeCache: (StatsAnalysisCacheKey, CachedStatsAnalysis) -> Unit,
    onStartLoading: () -> Unit,
    onSuccess: (StatsAnalysisOutcome) -> Unit,
    onFailure: (String) -> Unit,
) {
    LaunchedEffect(params.sourceSnapshot, params.requestKey) {
        val snap = params.sourceSnapshot ?: return@LaunchedEffect
        onStartLoading()
        runCatching {
            val sourceForAnalysis = snap.copy(categories = params.categories, accountNames = params.accountNames)
            val analysisKey = StatsAnalysisCacheKey(
                ledgerId = params.ledgerId,
                range = params.range,
                zoneId = ZoneId.systemDefault().id,
                sourceSnapshot = sourceForAnalysis,
                type = params.filter.type,
                categoryId = params.filter.categoryId,
                accountId = params.filter.accountId,
                source = params.filter.source,
                amountMinMinor = params.filter.amountMinMinor,
                amountMaxMinor = params.filter.amountMaxMinor,
                monthStartDay = params.monthStartDay,
                weekStartMonday = params.weekStartMonday,
            )
            val useCache = !params.excludeFixed && !params.excludeOutliers
            val cached = if (useCache) withContext(Dispatchers.Default) { readCache(analysisKey) } else null
            val bundle = if (cached != null) {
                AnalyzedStatsBundle(cached.result, cached.snapshot, emptySet())
            } else {
                withContext(Dispatchers.Default) {
                    runStatsAnalysis(
                        snap, params.filter, params.filterCategoryIds, params.categories, params.accountNames,
                        params.granularity, params.monthStartDay, params.weekStartMonday,
                        params.excludeFixed, params.excludeOutliers,
                    )
                }.also {
                    if (useCache) writeCache(analysisKey, CachedStatsAnalysis(it.snapshot, it.result))
                }
            }
            val nextPoint = bundle.result.buckets.indexOfFirst { it.start.toString() == params.selectedPointDateText }
            val nextDayText = params.selectedDayText?.takeIf { day ->
                val parsed = runCatching { LocalDate.parse(day) }.getOrNull()
                parsed != null && parsed in bundle.result.window.start..bundle.result.window.endInclusive
            } ?: bundle.result.calendarDays.lastOrNull { it.inRange && it.expenseMinor > 0 }?.date?.toString()
                ?: bundle.result.calendarDays.lastOrNull { it.inRange }?.date?.toString()
            StatsAnalysisOutcome(bundle, params.requestKey, nextPoint, nextDayText)
        }.onSuccess(onSuccess)
            .onFailure { failure ->
                if (failure is CancellationException) throw failure
                onFailure(failure.message ?: "统计读取失败")
            }
    }
}

@Composable
private fun StatsYearLoaderEffect(
    enabled: Boolean,
    yearRequestKey: Any,
    filter: StatsFilter,
    filterCategoryIds: Set<String>?,
    categories: List<CategoryEntity>,
    excludeFixed: Boolean,
    excludeOutliers: Boolean,
    loadYear: suspend () -> List<EntryEntity>,
    onReset: () -> Unit,
    onSuccess: (List<EntryEntity>, Set<String>) -> Unit,
    onFailure: (String) -> Unit,
) {
    LaunchedEffect(enabled, yearRequestKey) {
        if (!enabled) return@LaunchedEffect
        onReset()
        val rawResult = runCatching { loadYear() }
            .onFailure { if (it is CancellationException) throw it }
        val raw = rawResult.getOrElse { failure ->
            onFailure(failure.message ?: "年度记录读取失败")
            return@LaunchedEffect
        }
        val (filteredYear, outlierIds) = withContext(Dispatchers.Default) {
            filterYearEntries(raw, filter, filterCategoryIds, categories, excludeFixed, excludeOutliers)
        }
        onSuccess(filteredYear, outlierIds)
    }
}

@Composable
private fun StatsScrollRestoreEffect(
    statsListState: androidx.compose.foundation.lazy.LazyListState,
    isLoadingForRequest: Boolean,
    data: StatsResult?,
) {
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
            if (lastIndex >= 0) statsListState.scrollToItem(savedScrollIndex.coerceAtMost(lastIndex), savedScrollOffset)
            restoreScrollWhenReady = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatsDialogs(
    state: StatsDialogsState,
    actions: StatsDialogsActions,
) {
    val tones = LocalTones.current
    if (state.showFilter) {
        ModalBottomSheet(
            onDismissRequest = actions.onDismissFilter,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = tones.card,
        ) {
            StatsFilterSheet(
                filter = state.filter,
                categories = state.categories,
                accounts = state.accounts,
                excludeFixed = state.excludeFixed,
                excludeOutliers = state.excludeOutliers,
                outlierCount = state.outlierCount,
                onApply = actions.onApplyFilter,
                onReset = actions.onResetFilter,
            )
        }
    }
    val data = state.data
    if (state.showNetBreakdown && data != null) {
        MochiAlertDialog(
            title = "净支出构成",
            text = buildString {
                append("原始支出：${state.expenseSampleCount} 笔，合计 ${Money.formatMinor(state.grossExpenseMinor)}\n")
                if (state.refundDeductedMinor > 0L) append("已冲减退款：-${Money.formatMinor(state.refundDeductedMinor)}\n")
                else append("已冲减退款：¥0.00（本期暂无关联退款冲减）\n")
                append("当前净支出：${Money.formatMinor(data.expense.currentMinor)}")
            },
            confirmLabel = "查看对应流水",
            dismissLabel = "关闭",
            onConfirm = {
                val filteredCurrent = state.currentSnapshot?.current.orEmpty()
                val expenseIds = filteredCurrent.asSequence().filter { it.type == EntryType.EXPENSE }.map { it.id }.toSet()
                val linkedRefundIds = state.currentSnapshot?.refunds.orEmpty().asSequence()
                    .filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
                    .map { it.id }.toSet()
                val targetIds = expenseIds + linkedRefundIds
                actions.onDismissBreakdown()
                if (targetIds.isNotEmpty()) {
                    actions.onDrill(
                        buildStatsDrill(
                            state.drillSpec,
                            data.window.start,
                            data.window.endInclusive,
                            DrillOptions(
                                typeOverride = if (linkedRefundIds.isNotEmpty()) "all" else EntryType.EXPENSE,
                                includeEntryIds = targetIds,
                            ),
                        ),
                    )
                }
            },
            onDismiss = actions.onDismissBreakdown,
        )
    }
}
