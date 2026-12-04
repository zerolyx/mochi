package com.mochi.ledger.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryDraftStore
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.QuickEntryParser
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.DayHeader
import com.mochi.ledger.ui.components.LedgerPickerDialog
import com.mochi.ledger.ui.components.MonthPickerDialog
import com.mochi.ledger.ui.components.MonthSwitcher
import com.mochi.ledger.ui.components.SwipeableEntryRow
import com.mochi.ledger.ui.components.TextInputDialog
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import java.time.YearMonth

@Suppress("LongParameterList")
@Composable
fun HomeScreen(
    state: HomeUiState,
    callbacks: HomeCallbacks,
    onSelectLedger: (String) -> Unit,
    onCreateLedger: (String) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onGoToMonth: (YearMonth) -> Unit,
    onGoToCurrentMonth: () -> Unit,
    onToggleMaskAmounts: () -> Unit,
    onDeleteEntry: (String) -> Unit,
    dateOf: (Long) -> LocalDate,
    elapsedDaysInMonth: (YearMonth) -> Int,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var dialogState by remember { mutableStateOf(HomeDialogState()) }
    var quick by rememberSaveable { mutableStateOf("") }
    var quickHint by rememberSaveable { mutableStateOf("") }
    var consumedQuickSavedNonce by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.quickSavedNonce) {
        if (state.quickSavedNonce > consumedQuickSavedNonce) {
            consumedQuickSavedNonce = state.quickSavedNonce
            quick = ""
            quickHint = ""
        }
    }
    var quickMenu by remember { mutableStateOf(false) }
    var savedDrafts by remember { mutableStateOf<List<Pair<String, QuickDraft>>>(emptyList()) }
    LaunchedEffect(state.ready, state.selectedLedger?.id) {
        if (state.ready) savedDrafts = EntryDraftStore.loadAll(context)
    }

    val todayDate = LocalDate.now()
    val isCurrentBillingMonth = state.month == BillingCycle.currentBillingMonth(todayDate, state.monthStartDay)
    val (cycleStart, cycleEnd) = remember(state.month, state.monthStartDay) {
        BillingCycle.monthRange(state.month, state.monthStartDay)
    }
    val chartEnd = remember(cycleEnd, isCurrentBillingMonth, todayDate) {
        if (isCurrentBillingMonth) minOf(todayDate, cycleEnd) else cycleEnd
    }
    val categoryById = remember(state.categories) { state.categories.associateBy { it.id } }
    val accountNameById = remember(state.accounts) { state.accounts.associate { it.account.id to it.account.name } }
    val visibleEntries = remember(state.monthEntries) { state.monthEntries.sortedByDescending { it.occurredAt }.take(5) }
    val recentGroups = remember(visibleEntries) { visibleEntries.groupBy { dateOf(it.occurredAt) } }
    val monthCategoryTotals = remember(state.monthEntries, state.categories) {
        homeExpenseCategoryTotals(state.monthEntries, categoryById)
    }
    fun submitQuick() {
        keyboard?.hide()
        if (quick.isBlank()) {
            callbacks.onRecord()
            return
        }
        val draft = QuickEntryParser.parse(quick, state.accounts.map { it.account }, state.categories)
        if (draft.hints.isNotEmpty()) quickHint = draft.hints.joinToString("；")
        callbacks.onOpenEntryDraft(draft, true)
    }

    val recordDesc = stringResource(R.string.home_record_entry)
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(tones.paper),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item(key = "topbar") {
            HomeTopBar(
                ledgerName = state.selectedLedger?.name,
                maskAmounts = state.maskAmounts,
                quickMenuExpanded = quickMenu,
                onOpenLedgerPicker = { dialogState = dialogState.copy(showLedgerPicker = true) },
                onOpenSearch = callbacks.onOpenSearch,
                onToggleMaskAmounts = onToggleMaskAmounts,
                onToggleQuickMenu = { quickMenu = it },
                onOpenImport = callbacks.onOpenImport,
                onCreateLedgerClick = { dialogState = dialogState.copy(showCreateLedger = true) },
            )
        }
        item(key = "month") {
            MonthSwitcher(
                month = state.month,
                onPrevious = onPreviousMonth,
                onNext = onNextMonth,
                onClick = { dialogState = dialogState.copy(showMonthPicker = true) },
                onToday = onGoToCurrentMonth,
                subtitle = BillingCycle.cycleCaption(state.month, state.monthStartDay),
                isCurrentMonth = isCurrentBillingMonth,
            )
        }
        item(key = "summary") {
            HomeSummaryCard(
                state = state,
                isCurrentBillingMonth = isCurrentBillingMonth,
                cycleStart = cycleStart,
                cycleEnd = cycleEnd,
                chartEnd = chartEnd,
                elapsedDays = elapsedDaysInMonth(state.month),
                onOpenBudget = callbacks.onOpenBudget,
            )
        }
        item(key = "actions") { HomeRecordButton(label = recordDesc, onClick = callbacks.onRecord) }
        item(key = "quick") {
            HomeQuickEntryRow(
                quick = quick,
                quickHint = quickHint,
                onQuickChange = { quick = it; quickHint = "" },
                onSubmitQuick = ::submitQuick,
                onOpenImport = callbacks.onOpenImport,
            )
        }
        val savedDraft = savedDrafts.firstOrNull { it.first == state.selectedLedger?.id } ?: savedDrafts.firstOrNull()
        savedDraft?.let { (draftLedgerId, draft) ->
            item(key = "draft") {
                HomeSavedDraftCard(
                    draftLedgerId = draftLedgerId,
                    draft = draft,
                    selectedLedgerId = state.selectedLedger?.id,
                    draftLedger = state.ledgers.firstOrNull { it.id == draftLedgerId },
                    onResume = { callbacks.onOpenEntryDraft(draft, false) },
                    onSwitchLedger = { onSelectLedger(draftLedgerId) },
                    onDiscard = {
                        EntryDraftStore.clear(context, draftLedgerId)
                        savedDrafts = savedDrafts.filterNot { it.first == draftLedgerId }
                    },
                )
            }
        }
        item(key = "recentHead") { HomeRecentHeader(count = visibleEntries.size, onOpenBills = callbacks.onOpenBills) }
        recentEntriesSection(
            monthEntriesLoaded = state.monthEntriesLoaded,
            visibleEntries = visibleEntries,
            recentGroups = recentGroups,
            categoryById = categoryById,
            accountNameById = accountNameById,
            callbacks = callbacks,
            onDeleteEntry = onDeleteEntry,
        )
        homeFooterSections(
            state = state,
            monthCategoryTotals = monthCategoryTotals,
            categoryById = categoryById,
            accountNameById = accountNameById,
            isCurrentBillingMonth = isCurrentBillingMonth,
            callbacks = callbacks,
        )
    }

    HomeDialogs(
        state = state,
        dialogState = dialogState,
        onDialogStateChange = { dialogState = it },
        onSelectLedger = onSelectLedger,
        onCreateLedger = onCreateLedger,
        onGoToMonth = onGoToMonth,
        onOpenLedgerManager = callbacks.onOpenLedgerManager,
    )
}

private data class HomeDialogState(
    val showLedgerPicker: Boolean = false,
    val showMonthPicker: Boolean = false,
    val showCreateLedger: Boolean = false,
)

private fun LazyListScope.homeFooterSections(
    state: HomeUiState,
    monthCategoryTotals: List<Pair<String?, Long>>,
    categoryById: Map<String, CategoryEntity>,
    accountNameById: Map<String, String>,
    isCurrentBillingMonth: Boolean,
    callbacks: HomeCallbacks,
) {
    if (monthCategoryTotals.isNotEmpty()) {
        item(key = "monthCategories") {
            HomeCategorySummary(
                totals = monthCategoryTotals,
                categoryById = categoryById,
                totalMinor = monthCategoryTotals.sumOf { it.second },
                month = state.month,
                isCurrentMonth = isCurrentBillingMonth,
                onOpenStats = callbacks.onOpenStats,
            )
        }
    }
    if (state.upcoming.isNotEmpty()) {
        item(key = "upcoming") {
            HomeUpcomingRecurringCard(state.upcoming, accountNameById, callbacks.onOpenRecurring)
        }
    }
    if (!state.ready) {
        item(key = "loading") {
            Text(
                stringResource(R.string.home_preparing_ledger),
                style = MochiType.small,
                color = LocalTones.current.muted,
                modifier = Modifier.padding(20.dp),
            )
        }
    }
}

@Composable
private fun HomeRecordButton(label: String, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tones.pine)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiGlyph("plus", tones.card, Modifier.size(16.dp), 2.2f)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold), color = tones.card)
    }
}

private fun LazyListScope.recentEntriesSection(
    monthEntriesLoaded: Boolean,
    visibleEntries: List<EntryEntity>,
    recentGroups: Map<LocalDate, List<EntryEntity>>,
    categoryById: Map<String, CategoryEntity>,
    accountNameById: Map<String, String>,
    callbacks: HomeCallbacks,
    onDeleteEntry: (String) -> Unit,
) {
    if (!monthEntriesLoaded && visibleEntries.isEmpty()) {
        item(key = "recentLoading") {
            Text(
                stringResource(R.string.home_loading_entries),
                style = MochiType.small,
                color = LocalTones.current.muted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
        return
    }
    if (visibleEntries.isEmpty()) {
        item(key = "recentEmpty") {
            val tones = LocalTones.current
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(
                    stringResource(R.string.home_empty_month_title),
                    style = MochiType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = tones.ink,
                )
                Text(
                    stringResource(R.string.home_empty_month_subtitle),
                    style = MochiType.small,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        return
    }
    recentGroups.forEach { (date, entries) ->
        item(key = "day-$date") {
            val tones = LocalTones.current
            Column {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    DayHeader(date = date, expenseMinor = 0L, incomeMinor = 0L, count = entries.size)
                }
                entries.forEachIndexed { index, entry ->
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        SwipeableEntryRow(
                            entry = entry,
                            category = entry.categoryId?.let { categoryById[it] },
                            accountName = entry.primaryAccountId?.let { accountNameById[it] },
                            onClick = { callbacks.onOpenDetail(entry.id) },
                            onEdit = { callbacks.onEditEntry(entry.id) },
                            onDuplicate = { callbacks.onDuplicateEntry(entry) },
                            onDelete = { onDeleteEntry(entry.id) },
                        )
                        if (index != entries.lastIndex) {
                            HorizontalDivider(color = tones.line.copy(alpha = .6f), thickness = 1.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDialogs(
    state: HomeUiState,
    dialogState: HomeDialogState,
    onDialogStateChange: (HomeDialogState) -> Unit,
    onSelectLedger: (String) -> Unit,
    onCreateLedger: (String) -> Unit,
    onGoToMonth: (YearMonth) -> Unit,
    onOpenLedgerManager: () -> Unit,
) {
    if (dialogState.showLedgerPicker) {
        LedgerPickerDialog(
            ledgers = state.ledgers,
            currentId = state.selectedLedger?.id,
            onSelect = onSelectLedger,
            onCreate = { onDialogStateChange(dialogState.copy(showLedgerPicker = false, showCreateLedger = true)) },
            onManage = {
                onDialogStateChange(dialogState.copy(showLedgerPicker = false))
                onOpenLedgerManager()
            },
            onDismiss = { onDialogStateChange(dialogState.copy(showLedgerPicker = false)) },
        )
    }
    if (dialogState.showMonthPicker) {
        MonthPickerDialog(
            initial = state.month,
            onPick = onGoToMonth,
            onDismiss = { onDialogStateChange(dialogState.copy(showMonthPicker = false)) },
        )
    }
    if (dialogState.showCreateLedger) {
        TextInputDialog(
            title = stringResource(R.string.home_create_ledger),
            label = stringResource(R.string.home_create_ledger_label),
            placeholder = stringResource(R.string.home_create_ledger_placeholder),
            onConfirm = { name ->
                onDialogStateChange(dialogState.copy(showCreateLedger = false))
                onCreateLedger(name)
            },
            onDismiss = { onDialogStateChange(dialogState.copy(showCreateLedger = false)) },
        )
    }
}

@Composable
private fun HomeRecentHeader(count: Int, onOpenBills: () -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (count == 0) stringResource(R.string.home_recent_entries_empty_title)
            else stringResource(R.string.home_recent_entries_count_format, count),
            style = MochiType.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            color = tones.ink,
            modifier = Modifier.weight(1f),
        )
        Row(
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onOpenBills).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(stringResource(R.string.home_all_bills), style = MochiType.small.copy(fontSize = 11.sp), color = tones.pine)
            MochiGlyph("chevron-right", tones.pine, Modifier.size(11.dp), 2f)
        }
    }
}
