package com.mochi.ledger.feature.bills

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.ui.components.DayHeader
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.EntryRow
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.MonthPickerDialog
import com.mochi.ledger.ui.components.MonthSwitcher
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.SwipeableEntryRow
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@Composable
fun BillsRoute(
    initialBatchId: String? = null,
    initialMode: String = "list",
    initialSelectedDayIso: String? = null,
    callbacks: BillsCallbacks,
    viewModel: BillsViewModel = hiltViewModel(),
) {
    BillsScreen(
        viewModel = viewModel,
        initialBatchId = initialBatchId,
        initialMode = initialMode,
        initialSelectedDayIso = initialSelectedDayIso,
        callbacks = callbacks,
    )
}

@Composable
fun BillsScreen(
    viewModel: BillsViewModel,
    initialBatchId: String? = null,
    initialMode: String = "list",
    initialSelectedDayIso: String? = null,
    callbacks: BillsCallbacks,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    var mode by rememberSaveable(initialMode) { mutableStateOf(initialMode) }
    var filter by rememberSaveable(stateSaver = BillsFilterSaver) { mutableStateOf(BillsFilter()) }
    var selectedBatchId by rememberSaveable(initialBatchId) { mutableStateOf(initialBatchId) }
    var visibleLimit by rememberSaveable { mutableIntStateOf(60) }
    var selectedDayIso by rememberSaveable(initialSelectedDayIso) {
        mutableStateOf(initialSelectedDayIso ?: LocalDate.now(zone).toString())
    }
    var selectMode by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var activeDialog by remember { mutableStateOf(BillsDialogMode.NONE) }

    val selectedDay = remember(selectedDayIso, state.month) {
        val parsed = runCatching { LocalDate.parse(selectedDayIso) }.getOrElse { state.month.atDay(1) }
        if (YearMonth.from(parsed) == state.month) parsed else state.month.atDay(1)
    }
    LaunchedEffect(state.month) {
        if (YearMonth.from(runCatching { LocalDate.parse(selectedDayIso) }.getOrElse { state.month.atDay(1) }) != state.month) {
            selectedDayIso = state.month.atDay(1).toString()
            selectedIds = emptyList()
        }
    }

    val model = rememberBillsDisplayModel(state, viewModel, filter, selectedBatchId, visibleLimit, mode, selectedDay, zone)
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val csv = if (!filter.hasNarrowingFilters(selectedBatchId) && mode != "calendar") {
                viewModel.exportCurrentMonthCsv()
            } else {
                viewModel.exportEntriesCsv(model.scopedRows)
            }
            if (!csv.isNullOrEmpty()) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            }
        }
    }

    BillsScaffold(
        state = state,
        model = model,
        viewModel = viewModel,
        ui = BillsUiControls(
            mode = mode,
            filter = filter,
            selectedDay = selectedDay,
            selectMode = selectMode,
            selectedIds = selectedIds.toSet(),
            selectedBatchId = selectedBatchId,
        ),
        actions = BillsScreenActions(
            onModeChange = { mode = it; selectedIds = emptyList() },
            onFilterChange = { filter = it; selectedIds = emptyList() },
            onSelectDay = { day -> selectedDayIso = day.toString(); selectedIds = emptyList() },
            onToggleSelectMode = {
                selectMode = !selectMode
                if (!selectMode) selectedIds = emptyList()
            },
            onSetSelectedIds = { selectedIds = it.toList() },
            onLoadMore = { visibleLimit += 60 },
            onOpenDialog = { activeDialog = it },
            onExportCsv = {
                val baseName = state.selectedLedger?.name ?: "账本"
                exportLauncher.launch("mochi_${baseName}_${state.month}.csv")
            },
            callbacks = callbacks,
        ),
    )

    BillsDialogsHost(
        state = state,
        activeDialog = activeDialog,
        filter = filter,
        selectedBatchId = selectedBatchId,
        selectedIds = selectedIds.toSet(),
        viewModel = viewModel,
        onDismiss = { activeDialog = BillsDialogMode.NONE },
        onApplyFilter = { nextFilter, nextBatch ->
            filter = nextFilter
            selectedBatchId = nextBatch
            activeDialog = BillsDialogMode.NONE
        },
        onClearSelection = {
            selectedIds = emptyList()
            selectMode = false
            activeDialog = BillsDialogMode.NONE
        },
    )
}

private enum class BillsDialogMode { NONE, MONTH_PICKER, FILTER, BATCH_CATEGORY, BATCH_EDIT, BATCH_TAG, BATCH_DELETE }

private data class BillsUiControls(
    val mode: String,
    val filter: BillsFilter,
    val selectedDay: LocalDate,
    val selectMode: Boolean,
    val selectedIds: Set<String>,
    val selectedBatchId: String?,
)

private data class BillsScreenActions(
    val onModeChange: (String) -> Unit,
    val onFilterChange: (BillsFilter) -> Unit,
    val onSelectDay: (LocalDate) -> Unit,
    val onToggleSelectMode: () -> Unit,
    val onSetSelectedIds: (Set<String>) -> Unit,
    val onLoadMore: () -> Unit,
    val onOpenDialog: (BillsDialogMode) -> Unit,
    val onExportCsv: () -> Unit,
    val callbacks: BillsCallbacks,
)

private data class BillsDisplayModel(
    val scopedRows: List<EntryEntity>,
    val dayFilteredRows: List<EntryEntity>,
    val monthCalendarRows: List<EntryEntity>,
    val groups: Map<LocalDate, List<EntryEntity>>,
    val expenseNetTotalMinor: Long,
    val incomeTotalMinor: Long,
    val hasMoreWindow: Boolean,
    val categoryById: Map<String, CategoryEntity>,
    val accountById: Map<String, AccountEntity>,
)

@Composable
private fun rememberBillsDisplayModel(
    state: BillsUiState,
    viewModel: BillsViewModel,
    filter: BillsFilter,
    selectedBatchId: String?,
    visibleLimit: Int,
    mode: String,
    selectedDay: LocalDate,
    zone: ZoneId,
): BillsDisplayModel {
    val (cappedRows, hasMoreWindow, refundRows) = rememberBillsWindowedInputs(
        viewModel = viewModel,
        filter = filter,
        selectedBatchId = selectedBatchId,
        visibleLimit = visibleLimit,
        usesFullWindow = mode == "calendar",
    )
    val expandedCatIds = remember(filter.categoryId, state.categories) {
        expandSelectedCategoryIds(filter.categoryId, state.categories)
    }
    val categoryMatchedRows = remember(cappedRows, expandedCatIds) { filterRowsByCategory(cappedRows, expandedCatIds) }
    val monthCalendarRows = remember(state.monthEntriesSnapshot, categoryMatchedRows, mode) {
        if (mode == "calendar" && state.monthEntriesSnapshot != null) state.monthEntriesSnapshot.entries else categoryMatchedRows
    }
    val dayFilteredRows = remember(categoryMatchedRows, mode, selectedDay, zone) {
        if (mode != "calendar") {
            categoryMatchedRows
        } else {
            categoryMatchedRows.filter { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() == selectedDay }
        }
    }
    return buildBillsDisplayModel(
        state = state,
        categoryMatchedRows = categoryMatchedRows,
        dayFilteredRows = dayFilteredRows,
        monthCalendarRows = monthCalendarRows,
        refundRows = refundRows,
        expandedCatIds = expandedCatIds,
        hasMoreWindow = hasMoreWindow,
        zone = zone,
    )
}

@Composable
private fun rememberBillsWindowedInputs(
    viewModel: BillsViewModel,
    filter: BillsFilter,
    selectedBatchId: String?,
    visibleLimit: Int,
    usesFullWindow: Boolean,
): Triple<List<EntryEntity>, Boolean, List<EntryEntity>> {
    val unfiltered = !filter.hasNarrowingFilters(selectedBatchId)
    val windowedFlow = remember(unfiltered, usesFullWindow, visibleLimit, filter, selectedBatchId) {
        if (unfiltered && !usesFullWindow) viewModel.entryWindow(visibleLimit + 1) else flowOf(null)
    }
    val searchedFlow = remember(unfiltered, usesFullWindow, filter, selectedBatchId) {
        if (unfiltered && !usesFullWindow) flowOf(emptyList()) else viewModel.billsEntries(filter, selectedBatchId)
    }
    val refundFlow = remember(filter.allTime, selectedBatchId, filter.startDate, filter.endDate) {
        viewModel.billsRefunds(filter.allTime || selectedBatchId != null, filter.startDate, filter.endDate)
    }
    val windowedEntries by windowedFlow.collectAsStateWithLifecycle(initialValue = null)
    val searchedEntries by searchedFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val refundRows by refundFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val rawRows = if (unfiltered && !usesFullWindow) windowedEntries.orEmpty() else searchedEntries
    val hasMoreWindow = unfiltered && !usesFullWindow && rawRows.size > visibleLimit
    val cappedRows = if (hasMoreWindow) rawRows.take(visibleLimit) else rawRows
    return Triple(cappedRows, hasMoreWindow, refundRows)
}

@Composable
private fun buildBillsDisplayModel(
    state: BillsUiState,
    categoryMatchedRows: List<EntryEntity>,
    dayFilteredRows: List<EntryEntity>,
    monthCalendarRows: List<EntryEntity>,
    refundRows: List<EntryEntity>,
    expandedCatIds: Set<String>?,
    hasMoreWindow: Boolean,
    zone: ZoneId,
): BillsDisplayModel {
    val categoryById = remember(state.categories) { state.categories.associateBy { it.id } }
    val accountById = remember(state.accounts) { state.accounts.associate { it.account.id to it.account } }
    val credits = remember(dayFilteredRows, refundRows) { StatsEngine.linkedRefundCreditFor(dayFilteredRows, refundRows) }
    val expenseNet = remember(dayFilteredRows, credits, state.categories, expandedCatIds) {
        sumBillsExpenseNetMinor(dayFilteredRows, credits, state.categories, expandedCatIds)
    }
    val incomeTotal = remember(dayFilteredRows) { dayFilteredRows.filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor } }
    val groups = remember(dayFilteredRows, zone) {
        dayFilteredRows.sortedByDescending { it.occurredAt }.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
    }
    return BillsDisplayModel(
        scopedRows = categoryMatchedRows,
        dayFilteredRows = dayFilteredRows,
        monthCalendarRows = monthCalendarRows,
        groups = groups,
        expenseNetTotalMinor = expenseNet,
        incomeTotalMinor = incomeTotal,
        hasMoreWindow = hasMoreWindow,
        categoryById = categoryById,
        accountById = accountById,
    )
}

private fun sumBillsExpenseNetMinor(
    rows: List<EntryEntity>,
    credits: Map<String, Long>,
    categories: List<CategoryEntity>,
    expandedCatIds: Set<String>?,
): Long = rows.filter { it.type == EntryType.EXPENSE }.sumOf { entry ->
    val credit = credits[entry.id] ?: 0L
    if (expandedCatIds == null) {
        (entry.amountMinor - credit).coerceAtLeast(0L)
    } else {
        StatsEngine.categoryBreakdown(entry, credit, categories).filterKeys { it in expandedCatIds }.values.sumOf { it.second }
    }
}

private fun filterRowsByCategory(
    rows: List<EntryEntity>,
    expandedCatIds: Set<String>?,
): List<EntryEntity> {
    expandedCatIds ?: return rows
    return rows.filter { entry ->
        entry.categoryId in expandedCatIds || EntryMeta.categoryShares(entry).any { it.first in expandedCatIds }
    }
}

@Composable
private fun BillsScaffold(
    state: BillsUiState,
    model: BillsDisplayModel,
    viewModel: BillsViewModel,
    ui: BillsUiControls,
    actions: BillsScreenActions,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val todayDate = LocalDate.now(zone)
    val isCurrentMonth = state.month == BillingCycle.currentBillingMonth(todayDate, state.monthStartDay)

    Column(Modifier.fillMaxSize().background(tones.paper).statusBarsPadding().navigationBarsPadding()) {
        MochiTopBar(
            title = stringResource(R.string.bills_all_title),
            onBack = actions.callbacks.onBack,
            actions = {
                BillsTopBarActions(
                    mode = ui.mode,
                    selectMode = ui.selectMode,
                    onToggleMode = { actions.onModeChange(if (ui.mode == "calendar") "list" else "calendar") },
                    onToggleSelect = actions.onToggleSelectMode,
                    onExport = actions.onExportCsv,
                )
            },
        )
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!ui.filter.allTime && ui.selectedBatchId == null) {
                item(key = "month") {
                    MonthSwitcher(
                        month = state.month,
                        onPrevious = viewModel::previousMonth,
                        onNext = viewModel::nextMonth,
                        onClick = { actions.onOpenDialog(BillsDialogMode.MONTH_PICKER) },
                        onToday = viewModel::goToCurrentMonth,
                        subtitle = BillingCycle.cycleCaption(state.month, state.monthStartDay),
                        isCurrentMonth = isCurrentMonth,
                    )
                }
            }
            item(key = "controls") { BillsSearchAndTypeRow(ui.filter, ui.selectedBatchId != null, actions) }
            item(key = "summary") { BillsSummaryStrip(model.dayFilteredRows.size, model.expenseNetTotalMinor, model.incomeTotalMinor) }
            if (ui.mode == "calendar") {
                item(key = "calendar") {
                    BillsCalendarCard(
                        month = state.month,
                        monthEntries = model.monthCalendarRows,
                        selectedDay = ui.selectedDay,
                        weekStartMonday = state.weekStartMonday,
                        zone = zone,
                        onSelectDay = actions.onSelectDay,
                    )
                }
            }
            billsEntryListItems(
                model = model,
                selectMode = ui.selectMode,
                selectedIds = ui.selectedIds,
                onToggleSelection = { id ->
                    val next = if (id in ui.selectedIds) ui.selectedIds - id else ui.selectedIds + id
                    actions.onSetSelectedIds(next)
                },
                onDeleteEntry = { id -> scope.launch { viewModel.deleteEntry(id) } },
                onLoadMore = actions.onLoadMore,
                callbacks = actions.callbacks,
            )
        }
        if (ui.selectMode) {
            BillsSelectionActionBar(
                calendarMode = ui.mode == "calendar",
                selectedCount = ui.selectedIds.size,
                visibleIds = model.dayFilteredRows.map { it.id },
                selectedIds = ui.selectedIds,
                onSetSelectedIds = actions.onSetSelectedIds,
                onOpenDialog = actions.onOpenDialog,
            )
        }
    }
}

@Composable
private fun BillsTopBarActions(
    mode: String,
    selectMode: Boolean,
    onToggleMode: () -> Unit,
    onToggleSelect: () -> Unit,
    onExport: () -> Unit,
) {
    val tones = LocalTones.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (mode == "calendar") stringResource(R.string.bills_mode_list) else stringResource(R.string.bills_mode_calendar),
            style = MochiType.small,
            color = tones.pine,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleMode)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
        Text(
            if (selectMode) stringResource(R.string.bills_exit_select) else stringResource(R.string.bills_select),
            style = MochiType.small,
            color = if (selectMode) tones.coral else tones.inkSoft,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleSelect)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
        Text(
            stringResource(R.string.bills_export),
            style = MochiType.small,
            color = tones.inkSoft,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onExport)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun BillsSearchAndTypeRow(filter: BillsFilter, hasBatchFilter: Boolean, actions: BillsScreenActions) {
    val tones = LocalTones.current
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MochiTextField(
                value = filter.query,
                onValueChange = { actions.onFilterChange(filter.copy(query = it)) },
                placeholder = stringResource(R.string.bills_search_placeholder),
                modifier = Modifier.weight(1f),
            )
            Pill(
                text = stringResource(R.string.bills_filter),
                selected = filter.hasNarrowingFilters(if (hasBatchFilter) "batch" else null),
                onClick = { actions.onOpenDialog(BillsDialogMode.FILTER) },
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "all" to R.string.bills_type_all,
                EntryType.EXPENSE to R.string.bills_type_expense,
                EntryType.INCOME to R.string.bills_type_income,
                EntryType.TRANSFER to R.string.bills_type_transfer,
                EntryType.REFUND to R.string.bills_type_refund,
            ).forEach { (typeValue, labelRes) ->
                Pill(
                    text = stringResource(labelRes),
                    selected = filter.type == typeValue,
                    onClick = { actions.onFilterChange(filter.copy(type = typeValue)) },
                    small = true,
                )
            }
        }
        if (filter.hasNarrowingFilters(null)) {
            Text(
                "清除筛选",
                style = MochiType.note,
                color = tones.coral,
                modifier = Modifier.clickable { actions.onFilterChange(BillsFilter()) }.padding(2.dp),
            )
        }
    }
}

@Composable
private fun BillsSummaryStrip(count: Int, expenseNetMinor: Long, incomeMinor: Long) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("共 $count 笔", style = MochiType.note, color = tones.muted)
        Text(
            "净支出 ${Money.formatMinor(expenseNetMinor)} · 收入 ${Money.formatMinor(incomeMinor)}",
            style = MochiType.note,
            color = tones.inkSoft,
        )
    }
}

private fun LazyListScope.billsEntryListItems(
    model: BillsDisplayModel,
    selectMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelection: (String) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onLoadMore: () -> Unit,
    callbacks: BillsCallbacks,
) {
    if (model.dayFilteredRows.isEmpty()) {
        item(key = "empty") {
            Box(Modifier.padding(16.dp)) {
                EmptyState(
                    symbol = "∅",
                    title = "当前条件下还没有账单",
                    body = "调整筛选条件，或记一笔新流水。",
                    actionLabel = "记一笔",
                    onAction = callbacks.onOpenEntry,
                )
            }
        }
        return
    }
    model.groups.forEach { (day, entries) ->
        item(key = "day-$day") {
            val tones = LocalTones.current
            val dayExp = entries.filter { it.type == EntryType.EXPENSE }.sumOf { it.amountMinor }
            val dayInc = entries.filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                DayHeader(date = day, expenseMinor = dayExp, incomeMinor = dayInc, count = entries.size)
                entries.forEachIndexed { index, entry ->
                    if (selectMode) {
                        SelectableBillRow(
                            entry = entry,
                            category = entry.categoryId?.let { model.categoryById[it] },
                            accountName = entry.primaryAccountId?.let { model.accountById[it]?.name },
                            selected = entry.id in selectedIds,
                            onClick = { onToggleSelection(entry.id) },
                        )
                    } else {
                        SwipeableEntryRow(
                            entry = entry,
                            category = entry.categoryId?.let { model.categoryById[it] },
                            accountName = entry.primaryAccountId?.let { model.accountById[it]?.name },
                            onClick = { callbacks.onOpenDetail(entry.id) },
                            onEdit = { callbacks.onEditEntry(entry.id) },
                            onDuplicate = { callbacks.onDuplicateEntry(entry) },
                            onDelete = { onDeleteEntry(entry.id) },
                        )
                    }
                    if (index != entries.lastIndex) {
                        HorizontalDivider(color = tones.line.copy(alpha = .5f), thickness = 1.dp)
                    }
                }
            }
        }
    }
    if (model.hasMoreWindow) {
        item(key = "loadMore") {
            Box(Modifier.fillMaxWidth().clickable(onClick = onLoadMore).padding(16.dp), contentAlignment = Alignment.Center) {
                Text("加载更多记录", style = MochiType.small, color = LocalTones.current.pine)
            }
        }
    }
}

@Composable
private fun SelectableBillRow(
    entry: EntryEntity,
    category: CategoryEntity?,
    accountName: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) tones.pineSoft else tones.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "✓" else "○",
            style = MochiType.small,
            color = if (selected) tones.pine else tones.muted,
            modifier = Modifier.padding(end = 6.dp),
        )
        Box(Modifier.weight(1f)) {
            EntryRow(entry = entry, category = category, accountName = accountName, onClick = onClick)
        }
    }
}

@Composable
private fun BillsSelectionActionBar(
    calendarMode: Boolean,
    selectedCount: Int,
    visibleIds: List<String>,
    selectedIds: Set<String>,
    onSetSelectedIds: (Set<String>) -> Unit,
    onOpenDialog: (BillsDialogMode) -> Unit,
) {
    val tones = LocalTones.current
    val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }
    val toggleLabel = when {
        allSelected -> stringResource(R.string.bills_deselect_all)
        calendarMode -> stringResource(R.string.bills_select_day_loaded)
        else -> stringResource(R.string.bills_select_all_loaded)
    }
    Column(Modifier.fillMaxWidth().background(tones.card).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.bills_selected_count_format, selectedCount), style = MochiType.small, color = tones.ink)
            Text(
                toggleLabel,
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    onSetSelectedIds(if (allSelected) emptySet() else visibleIds.toSet())
                }.padding(4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                R.string.bills_batch_category to BillsDialogMode.BATCH_CATEGORY,
                R.string.bills_batch_edit to BillsDialogMode.BATCH_EDIT,
                R.string.bills_batch_tag to BillsDialogMode.BATCH_TAG,
            ).forEach { (resId, dialog) ->
                Pill(
                    text = stringResource(resId),
                    selected = false,
                    onClick = { if (selectedIds.isNotEmpty()) onOpenDialog(dialog) },
                    small = true,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.bills_delete),
                style = MochiType.small,
                color = if (selectedIds.isEmpty()) tones.muted else tones.coral,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(enabled = selectedIds.isNotEmpty()) {
                    onOpenDialog(BillsDialogMode.BATCH_DELETE)
                }.padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun BillsDialogsHost(
    state: BillsUiState,
    activeDialog: BillsDialogMode,
    filter: BillsFilter,
    selectedBatchId: String?,
    selectedIds: Set<String>,
    viewModel: BillsViewModel,
    onDismiss: () -> Unit,
    onApplyFilter: (BillsFilter, String?) -> Unit,
    onClearSelection: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    when (activeDialog) {
        BillsDialogMode.MONTH_PICKER -> MonthPickerDialog(
            initial = state.month,
            onPick = { viewModel.goToMonth(it); onDismiss() },
            onDismiss = onDismiss,
        )
        BillsDialogMode.FILTER -> BillFilterSheet(
            initialFilter = filter,
            categories = state.categories,
            accounts = state.accounts.map { it.account },
            tags = state.tags,
            importBatches = state.importBatches,
            initialBatchId = selectedBatchId,
            onApply = onApplyFilter,
            onDismiss = onDismiss,
        )
        BillsDialogMode.BATCH_CATEGORY -> BatchCategoryDialog(
            categories = state.categories,
            onConfirm = { catId -> scope.launch { viewModel.batchSetCategory(selectedIds, catId); onClearSelection() } },
            onDismiss = onDismiss,
        )
        BillsDialogMode.BATCH_EDIT -> BatchEditDialog(
            accounts = state.accounts.map { it.account },
            onConfirm = { accId, dateMillis, merchant, note ->
                scope.launch { viewModel.batchCorrect(selectedIds, accId, dateMillis, merchant, note); onClearSelection() }
            },
            onDismiss = onDismiss,
        )
        BillsDialogMode.BATCH_TAG -> BatchTagDialog(
            tags = state.tags,
            onConfirm = { addIds, removeIds ->
                scope.launch {
                    if (addIds.isNotEmpty()) viewModel.changeTags(selectedIds, addIds, add = true)
                    if (removeIds.isNotEmpty()) viewModel.changeTags(selectedIds, removeIds, add = false)
                    onClearSelection()
                }
            },
            onDismiss = onDismiss,
        )
        BillsDialogMode.BATCH_DELETE -> BatchDeleteConfirmDialog(
            count = selectedIds.size,
            onConfirm = { scope.launch { viewModel.batchDelete(selectedIds); onClearSelection() } },
            onDismiss = onDismiss,
        )
        BillsDialogMode.NONE -> Unit
    }
}
