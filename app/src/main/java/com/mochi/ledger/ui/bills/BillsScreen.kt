package com.mochi.ledger.ui.bills

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.BuiltInCategoryCatalog
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.DayHeader
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.EntryRow
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.MonthPickerDialog
import com.mochi.ledger.ui.components.MonthSwitcher
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.SwipeableEntryRow
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.flow.flowOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun categoryPath(category: CategoryEntity, categories: Map<String, CategoryEntity>): String =
    listOfNotNull(category.parentId?.let(categories::get)?.name, category.name).joinToString(" / ")

data class BillsFilter(
    val type: String = "all",
    val query: String = "",
    val categoryId: String? = null,
    val accountId: String? = null,
    val source: String? = null,
    val amountMinMinor: Long? = null,
    val amountMaxMinor: Long? = null,
    val tagId: String? = null,
    val allTime: Boolean = false,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
)

private val BillsFilterSaver = androidx.compose.runtime.saveable.listSaver<BillsFilter, String>(
    save = { filter ->
        listOf(
            filter.type,
            filter.query,
            filter.categoryId.orEmpty(),
            filter.accountId.orEmpty(),
            filter.source.orEmpty(),
            filter.amountMinMinor?.toString().orEmpty(),
            filter.amountMaxMinor?.toString().orEmpty(),
            filter.tagId.orEmpty(),
            filter.allTime.toString(),
            filter.startDate?.toString().orEmpty(),
            filter.endDate?.toString().orEmpty(),
        )
    },
    restore = { values ->
        fun nullable(index: Int): String? = values.getOrNull(index)?.takeIf(String::isNotEmpty)
        BillsFilter(
            type = values.getOrNull(0)?.takeIf(String::isNotEmpty) ?: "all",
            query = values.getOrNull(1).orEmpty(),
            categoryId = nullable(2),
            accountId = nullable(3),
            source = nullable(4),
            amountMinMinor = nullable(5)?.toLongOrNull(),
            amountMaxMinor = nullable(6)?.toLongOrNull(),
            tagId = nullable(7),
            allTime = values.getOrNull(8)?.toBooleanStrictOrNull() ?: false,
            startDate = nullable(9)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            endDate = nullable(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillsScreen(
    vm: MochiViewModel,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenEntry: () -> Unit,
    onOpenEntryAt: (Long) -> Unit = {},
    batchId: String? = null,
    autoFocusSearch: Boolean = false,
    onEditEntry: (String) -> Unit = onOpenDetail,
    onDuplicateEntry: (EntryEntity) -> Unit = {},
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(autoFocusSearch) {
        if (autoFocusSearch) {
            kotlinx.coroutines.delay(80)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }
    val month by vm.month.collectAsStateWithLifecycle()
    val monthStartDay by vm.monthStartDay.collectAsStateWithLifecycle()
    val weekStartMonday by vm.weekStartMonday.collectAsStateWithLifecycle()
    var sortOrder by rememberSaveable { mutableStateOf("time_desc") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var viewMode by rememberSaveable { mutableStateOf("list") }
    var calendarSelectedDateText by rememberSaveable(month, monthStartDay) { mutableStateOf<String?>(null) }
    val selectedLedger by vm.selectedLedger.collectAsStateWithLifecycle()
    val monthSnapshot by vm.monthEntriesSnapshot.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    var filter by rememberSaveable(stateSaver = BillsFilterSaver) { mutableStateOf(BillsFilter()) }
    val todayDate = LocalDate.now()
    val currentBillingMonth = BillingCycle.currentBillingMonth(todayDate, monthStartDay)
    val isCurrentBillingMonth = month == currentBillingMonth
    val (cycleStart, cycleEnd) = remember(month, monthStartDay) {
        BillingCycle.monthRange(month, monthStartDay)
    }
    val defaultBackfillDate = remember(cycleStart, cycleEnd, todayDate) {
        if (!cycleStart.isAfter(todayDate)) maxOf(cycleStart, minOf(cycleEnd, todayDate)) else cycleStart
    }
    var backfillDate by remember(month, monthStartDay) { mutableStateOf(defaultBackfillDate) }
    var showBackfillDialog by remember { mutableStateOf(false) }
    var settledQuery by rememberSaveable { mutableStateOf(filter.query) }
    LaunchedEffect(filter.query) {
        delay(220)
        settledQuery = filter.query
    }
    var selectedBatchId by rememberSaveable(batchId) { mutableStateOf(batchId) }
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var showMonthPicker by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember(
        month, monthStartDay, selectedLedger?.id, filter, settledQuery, selectedBatchId,
        viewMode, sortOrder, calendarSelectedDateText,
    ) { mutableStateOf<Set<String>>(emptySet()) }
    var visibleLimit by rememberSaveable(month.toString(), filter) { mutableIntStateOf(200) }
    val listState = rememberLazyListState()
    var showCategoryPick by remember { mutableStateOf(false) }
    var showTagPick by remember { mutableStateOf(false) }
    var showBatchEdit by remember { mutableStateOf(false) }
    var batchResult by remember { mutableStateOf<MochiRepository.BatchCorrectionOutcome?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val accountName = remember(accounts) { accounts.associate { it.account.id to it.account.name } }
    var exportMessage by remember { mutableStateOf<String?>(null) }

    val unfiltered = filter == BillsFilter() && selectedBatchId == null
    val calendarAllowed = !filter.allTime && filter.startDate == null && filter.endDate == null && selectedBatchId == null
    val calendarActive = viewMode == "calendar" && calendarAllowed
    val activeCalendarDay = calendarSelectedDateText
        ?.takeIf { calendarActive }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val fullSnap = monthSnapshot?.takeIf {
        unfiltered && it.ledgerId == selectedLedger?.id && it.month == month
    }
    // 日历和排序复用完整月快照，默认流水仅查询当前分页窗口。
    val usesFullWindow = unfiltered && (calendarActive || sortOrder != "time_desc")
    val windowFlow = remember(unfiltered, usesFullWindow, visibleLimit) {
        if (unfiltered && !usesFullWindow) vm.entryWindow(visibleLimit + 1) else flowOf(null)
    }
    val windowRaw = key(month, monthStartDay, selectedLedger?.id) {
        windowFlow.collectAsStateWithLifecycle(initialValue = null).value
    }
    val windowRows = windowRaw.orEmpty()
    val windowEntries = remember(windowRaw, visibleLimit) { windowRows.take(visibleLimit) }
    val isHistoricalMonth = !filter.allTime && filter.startDate == null && filter.endDate == null &&
        selectedBatchId == null && !isCurrentBillingMonth
    fun openEntryForContext() {
        if (isHistoricalMonth) {
            backfillDate = defaultBackfillDate
            showBackfillDialog = true
        } else {
            onOpenEntry()
        }
    }
    val searchFlow = remember(
        month,
        filter.type,
        filter.categoryId,
        filter.accountId,
        filter.source,
        filter.amountMinMinor,
        filter.amountMaxMinor,
        filter.tagId,
        filter.allTime,
        filter.startDate,
        filter.endDate,
        settledQuery,
        selectedBatchId,
        unfiltered,
    ) {
        if (unfiltered) return@remember flowOf(null)
        vm.billsEntries(
            type = filter.type,
            categoryId = filter.categoryId,
            accountId = filter.accountId,
            source = filter.source,
            minMinor = filter.amountMinMinor,
            maxMinor = filter.amountMaxMinor,
            query = settledQuery,
            tagId = filter.tagId,
            allTime = filter.allTime,
            customStart = filter.startDate,
            customEnd = filter.endDate,
            importBatchId = selectedBatchId,
        )
    }
    val searchEntries = key(searchFlow, monthStartDay, selectedLedger?.id) {
        searchFlow.collectAsStateWithLifecycle(initialValue = null).value
    }
    val searchPending = when {
        usesFullWindow -> fullSnap == null
        unfiltered -> windowRaw == null
        else -> settledQuery != filter.query || searchEntries == null
    }
    val sourceEntries = when {
        usesFullWindow -> fullSnap?.entries.orEmpty()
        unfiltered -> windowEntries
        searchPending -> emptyList()
        else -> searchEntries.orEmpty()
    }
    val monthEmpty = unfiltered && !searchPending && sourceEntries.isEmpty()

    val childIds = remember(categories, filter.categoryId) {
        val parent = filter.categoryId ?: return@remember emptySet()
        categories.filter { it.parentId == parent }.map { it.id }.toSet() + parent
    }
    val filtered = remember(sourceEntries, filter, settledQuery, categoryById, accountName, childIds, selectedBatchId, unfiltered) {
        if (unfiltered) return@remember sourceEntries
        sourceEntries.filter { entry ->
            val shares = EntryMeta.categoryShares(entry)
            val path = shares.mapNotNull { (id, _) -> categoryById[id]?.let { categoryPath(it, categoryById) } }.joinToString(" ")
            // 搜索匹配永远用真实金额文本；遮罩只影响展示，不能把搜索能力一起藏掉。
            val amountText = Money.formatMinor(entry.amountMinor, withSymbol = false, mask = false)
                .replace(",", "")
            val amountQuery = settledQuery.replace(",", "")
            val matchesQuery = settledQuery.isBlank() || listOf(
                entry.merchant, entry.note, path, entry.type,
                entry.primaryAccountId?.let { accountName[it] }.orEmpty(),
                entry.counterAccountId?.let { accountName[it] }.orEmpty(),
            ).any { it.contains(settledQuery, ignoreCase = true) } ||
                amountText.contains(amountQuery, ignoreCase = true)
            val matchesType = when (filter.type) {
                "all" -> true
                "special" -> entry.type in EntryType.special
                else -> entry.type == filter.type
            }
            val matchesCategory = filter.categoryId == null || shares.any { (id, _) -> id in childIds }
            val matchesAccount = filter.accountId == null ||
                entry.primaryAccountId == filter.accountId || entry.counterAccountId == filter.accountId
            val matchesSource = filter.source == null || entry.source == filter.source
            val minMinor = filter.amountMinMinor
            val maxMinor = filter.amountMaxMinor
            val matchesAmount = (minMinor == null || entry.amountMinor >= minMinor) &&
                (maxMinor == null || entry.amountMinor <= maxMinor)
            val matchesBatch = selectedBatchId == null || entry.importBatchId == selectedBatchId
            matchesQuery && matchesType && matchesCategory && matchesAccount && matchesSource && matchesAmount && matchesBatch
        }
    }
    val sortedFiltered = remember(filtered, sortOrder) {
        when (sortOrder) {
            "time_asc" -> filtered.sortedBy { it.occurredAt }
            "amount_desc" -> filtered.sortedByDescending { it.amountMinor }
            "amount_asc" -> filtered.sortedBy { it.amountMinor }
            else -> filtered.sortedByDescending { it.occurredAt }
        }
    }
    val scopedRows = remember(sortedFiltered, activeCalendarDay) {
        activeCalendarDay?.let { day -> sortedFiltered.filter { toDay(it) == DayKey(day) } } ?: sortedFiltered
    }
    val displayListRows = remember(scopedRows, usesFullWindow, visibleLimit) {
        if (usesFullWindow) scopedRows.take(visibleLimit) else scopedRows
    }
    val hasMore = unfiltered && if (usesFullWindow) scopedRows.size > visibleLimit else windowRows.size > visibleLimit
    val displayedIds = remember(displayListRows) { displayListRows.mapTo(mutableSetOf()) { it.id } }
    val scopedSelection = remember(selected, displayedIds) { selected intersect displayedIds }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                exportMessage = runCatching {
                    val csv = if (unfiltered && activeCalendarDay == null) {
                        vm.exportCurrentMonthCsv()
                    } else {
                        vm.exportEntriesCsv(scopedRows)
                    }
                    if (csv == null) return@runCatching "当前筛选没有可导出的记录"
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error("无法写入文件")
                    "已导出当前筛选"
                }.getOrElse { "导出失败：${it.message}" }
            }
        }
    }
    // 已关联的退款要冲减支出，否则列表合计会比首页/统计的净支出多出一笔退款。
    // 退款行本身可能被类型筛选（如只看「支出」）排除，所以单独取同一时间窗的全部退款再按原单匹配。
    val refundRows by remember(month, filter.allTime, filter.startDate, filter.endDate, selectedBatchId) {
        vm.billsRefunds(filter.allTime || selectedBatchId != null, filter.startDate, filter.endDate)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val expenseEntries = filtered.filter { it.type == EntryType.EXPENSE }
    val originalCredits = remember(expenseEntries, refundRows) { StatsEngine.linkedRefundCreditFor(expenseEntries, refundRows) }
    val amountsById = remember(filtered, originalCredits, childIds, categories) {
        filtered.associate { entry ->
            val credit = originalCredits[entry.id] ?: 0L
            val amounts = if (childIds.isEmpty()) {
                entry.amountMinor to (entry.amountMinor - credit)
            } else {
                val selected = StatsEngine.categoryBreakdown(entry, credit, categories).filterKeys { it in childIds }.values
                selected.sumOf { it.first } to selected.sumOf { it.second }
            }
            entry.id to amounts
        }
    }
    val expense = expenseEntries.sumOf { amountsById.getValue(it.id).second }
    val grossExpense = expenseEntries.sumOf { amountsById.getValue(it.id).first }
    val income = filtered.filter { it.type == EntryType.INCOME }.sumOf { amountsById.getValue(it.id).first }
    val daySummaries = remember(filtered, amountsById) {
        filtered.groupBy { toDay(it) }.mapValues { (_, entries) ->
            val dailyExpenseEntries = entries.filter { it.type == EntryType.EXPENSE }
            val dailyGrossExpense = dailyExpenseEntries.sumOf { amountsById.getValue(it.id).first }
            val dailyNetExpense = dailyExpenseEntries.sumOf { amountsById.getValue(it.id).second }
            DaySummary(
                expenseMinor = dailyGrossExpense,
                refundMinor = dailyGrossExpense - dailyNetExpense,
                incomeMinor = entries.asSequence().filter { it.type == EntryType.INCOME }.sumOf { amountsById.getValue(it.id).first },
                count = entries.size,
            )
        }
    }
    val selectedDaySummary = activeCalendarDay?.let { daySummaries[DayKey(it)] }
    val displayCount = if (activeCalendarDay != null) scopedRows.size else fullSnap?.entries?.size ?: filtered.size
    val displayGrossExpense = if (activeCalendarDay != null) selectedDaySummary?.expenseMinor ?: 0L
        else fullSnap?.totals?.expenseMinor ?: grossExpense
    val displayExpense = if (activeCalendarDay != null) displayGrossExpense - (selectedDaySummary?.refundMinor ?: 0L)
        else fullSnap?.totals?.effectiveExpenseMinor ?: expense
    val displayRefundDeducted = (displayGrossExpense - displayExpense).coerceAtLeast(0L)
    val displayIncome = if (activeCalendarDay != null) selectedDaySummary?.incomeMinor ?: 0L else fullSnap?.totals?.incomeMinor ?: income
    val activeFilterCount = listOfNotNull(
        filter.categoryId,
        filter.accountId,
        filter.source,
        filter.tagId,
    ).size +
        (if (filter.type != "all") 1 else 0) +
        (if (filter.amountMinMinor != null || filter.amountMaxMinor != null) 1 else 0) +
        (if (filter.allTime || filter.startDate != null || filter.endDate != null) 1 else 0) +
        (if (selectedBatchId != null) 1 else 0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .statusBarsPadding()
            .imePadding(),
    ) {
        var billsMenu by remember { mutableStateOf(false) }
        MochiTopBar(
            title = "全部账单",
            onBack = onBack,
            actions = {
                if (!selecting) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(onClick = ::openEntryForContext)
                            .semantics { contentDescription = "记一笔" },
                        contentAlignment = Alignment.Center,
                    ) {
                        MochiGlyph("plus", tones.pine, Modifier.size(18.dp))
                    }
                }
                Text(
                    if (selecting) "完成" else "选择",
                    style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = tones.pine,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                            selecting = !selecting
                            if (!selecting) selected = emptySet()
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                )
                Box {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { billsMenu = true }
                            .semantics { contentDescription = "更多" },
                        contentAlignment = Alignment.Center,
                    ) {
                        MochiGlyph("more", tones.inkSoft, Modifier.size(19.dp), strokeWidthDp = 1.65f)
                    }
                    DropdownMenu(
                        expanded = billsMenu,
                        onDismissRequest = { billsMenu = false },
                        containerColor = tones.card,
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (activeCalendarDay == null) "导出当前筛选" else "导出当天账单", style = MochiType.body) },
                            enabled = !searchPending && scopedRows.isNotEmpty(),
                            onClick = { billsMenu = false; exportLauncher.launch("mochi-bills.csv") },
                        )
                    }
                }
            },
        )
        if (selectedBatchId != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(
                    if (searchPending) "正在读取本批导入账单…" else "本次导入 · ${filtered.size} 笔",
                    style = MochiType.note,
                    color = tones.pine,
                )
            }
        } else if (!filter.allTime) {
            MonthSwitcher(
                month = month,
                subtitle = BillingCycle.cycleCaption(month, monthStartDay),
                isCurrentMonth = isCurrentBillingMonth,
                onPrevious = { vm.previousMonth() },
                onNext = { vm.nextMonth() },
                onClick = { showMonthPicker = true },
            )
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(
                    if (filter.startDate != null || filter.endDate != null) {
                        "${filter.startDate ?: "最早"} — ${filter.endDate ?: "今天"} · 跨月搜索"
                    } else {
                        "全部时间 · 跨月搜索"
                    },
                    style = MochiType.note,
                    color = tones.pine,
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = if (selecting) 12.dp else 80.dp),
        ) {
            item(key = "search") {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MochiTextField(
                            value = filter.query,
                            onValueChange = { filter = filter.copy(query = it) },
                            placeholder = "搜索账单",
                            leading = {
                                MochiGlyph(
                                    key = "search",
                                    tint = tones.muted,
                                    modifier = Modifier.size(17.dp),
                                    strokeWidthDp = 1.7f,
                                )
                            },
                            modifier = Modifier.weight(1f),
                            inputModifier = Modifier.focusRequester(searchFocusRequester),
                        )
                        Row(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (activeFilterCount > 0) tones.pineSoft else tones.card)
                                .border(
                                    1.dp,
                                    if (activeFilterCount > 0) tones.pine.copy(alpha = .35f) else tones.line.copy(alpha = .7f),
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable { showFilterSheet = true }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MochiGlyph(
                                key = "filter",
                                tint = tones.pine,
                                modifier = Modifier.size(15.dp),
                                strokeWidthDp = 1.85f,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (activeFilterCount > 0) "筛选 $activeFilterCount" else "筛选",
                                style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                color = tones.pine,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    if (selectedBatchId == null && (filter.query.isNotBlank() || filter.allTime)) {
                        Row(
                            Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Pill("当前月", !filter.allTime, { filter = filter.copy(allTime = false, startDate = null, endDate = null) }, small = true)
                            Pill("全部时间", filter.allTime && filter.startDate == null && filter.endDate == null, {
                                filter = filter.copy(allTime = true, startDate = null, endDate = null)
                            }, small = true)
                            if (filter.startDate != null || filter.endDate != null) {
                                Pill("自定义日期", true, { showFilterSheet = true }, small = true)
                            }
                        }
                    }
                    if (exportMessage != null) {
                        Text(
                            exportMessage!!,
                            style = MochiType.note.copy(fontSize = 11.sp),
                            color = tones.pine,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clipToBounds()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(
                            "all" to "所有类型",
                            EntryType.EXPENSE to "支出",
                            EntryType.INCOME to "收入",
                            EntryType.TRANSFER to "转账",
                            EntryType.REIMBURSEMENT to "报销到账",
                        ).forEach { (value, label) ->
                            Pill(label, filter.type == value, { filter = filter.copy(type = value) }, small = true)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            val sortTitle = when (sortOrder) {
                                "time_asc" -> "时间旧→新"
                                "amount_desc" -> "金额高→低"
                                "amount_asc" -> "金额低→高"
                                else -> "时间新→旧"
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sortOrder != "time_desc") tones.pineSoft else tones.card)
                                    .border(
                                        1.dp,
                                        if (sortOrder != "time_desc") tones.pine.copy(alpha = 0.35f) else tones.line.copy(alpha = 0.6f),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { sortMenuExpanded = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                MochiGlyph("sort", if (sortOrder != "time_desc") tones.pine else tones.inkSoft, Modifier.size(13.dp), 1.8f)
                                Text(
                                    sortTitle,
                                    style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                                    color = if (sortOrder != "time_desc") tones.pine else tones.inkSoft,
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                containerColor = tones.card,
                            ) {
                                listOf(
                                    "time_desc" to "时间新→旧",
                                    "time_asc" to "时间旧→新",
                                    "amount_desc" to "金额高→低",
                                    "amount_asc" to "金额低→高",
                                ).forEach { (key, label) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                label,
                                                style = MochiType.small.copy(fontWeight = if (sortOrder == key) FontWeight.SemiBold else FontWeight.Normal),
                                                color = if (sortOrder == key) tones.pine else tones.ink,
                                            )
                                        },
                                        onClick = {
                                            sortOrder = key
                                            sortMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (calendarAllowed) {
                            Pill(
                                text = "列表",
                                selected = viewMode == "list",
                                onClick = {
                                    viewMode = "list"
                                    calendarSelectedDateText = null
                                },
                                small = true,
                            )
                            Pill(
                                text = "日历",
                                selected = viewMode == "calendar",
                                onClick = { viewMode = "calendar" },
                                small = true,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(tones.soft)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            when {
                                searchPending -> "正在搜索…"
                                hasMore && fullSnap != null -> "已加载 ${displayListRows.size} / $displayCount 笔"
                                hasMore -> "已加载 ${displayListRows.size} 笔"
                                activeCalendarDay != null -> "当天 $displayCount 笔"
                                else -> "$displayCount 笔"
                            },
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontFeatureSettings = "tnum"),
                            color = tones.inkSoft,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${if (displayRefundDeducted > 0L) "净支出" else "支出"} ${Money.formatMinor(displayExpense)}",
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                            color = tones.ink,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "收入 ${Money.formatMinor(displayIncome)}",
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                            color = tones.sage,
                        )
                    }
                    if (activeFilterCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            filter.categoryId?.let { id ->
                                Pill(
                                    "分类：${categoryById[id]?.name ?: "已选"} ×",
                                    selected = true,
                                    onClick = { filter = filter.copy(categoryId = null) },
                                    small = true,
                                )
                            }
                            filter.accountId?.let { id ->
                                Pill(
                                    "账户：${accountName[id] ?: "已选"} ×",
                                    selected = true,
                                    onClick = { filter = filter.copy(accountId = null) },
                                    small = true,
                                )
                            }
                            filter.source?.let { value ->
                                Pill(
                                    "来源：${sourceLabel(value)} ×",
                                    selected = true,
                                    onClick = { filter = filter.copy(source = null) },
                                    small = true,
                                )
                            }
                            if (filter.amountMinMinor != null || filter.amountMaxMinor != null) {
                                Pill("金额区间 ×", selected = true, onClick = {
                                    filter = filter.copy(amountMinMinor = null, amountMaxMinor = null)
                                }, small = true)
                            }
                            filter.tagId?.let { id ->
                                val tagName = tags.firstOrNull { it.id == id }?.name ?: "已选"
                                Pill(
                                    "标签：$tagName ×",
                                    selected = true,
                                    onClick = { filter = filter.copy(tagId = null) },
                                    small = true,
                                )
                            }
                            if (filter.allTime || filter.startDate != null || filter.endDate != null) {
                                val label = if (filter.startDate == null && filter.endDate == null) {
                                    "全部时间 ×"
                                } else {
                                    "日期：${filter.startDate ?: "最早"}–${filter.endDate ?: "今天"} ×"
                                }
                                Pill(
                                    label,
                                    selected = true,
                                    onClick = {
                                        filter = filter.copy(allTime = false, startDate = null, endDate = null)
                                    },
                                    small = true,
                                )
                            }
                        }
                    }
                    if (selectedBatchId != null) {
                        Row(
                            modifier = Modifier.padding(top = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Pill("仅本批导入 ×", selected = true, onClick = { selectedBatchId = null }, small = true)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            if (calendarActive) {
                item(key = "calendar_grid") {
                    BillsMonthCalendarCard(
                        cycleStart = cycleStart,
                        cycleEnd = cycleEnd,
                        weekStartMonday = weekStartMonday,
                        daySummaries = daySummaries,
                        selectedDate = activeCalendarDay,
                        onSelectDate = { clicked ->
                            calendarSelectedDateText = if (activeCalendarDay == clicked) null else clicked.toString()
                        },
                    )
                }
            }

            if (searchPending) {
                item(key = "searching") {
                    Text(
                        "正在匹配账单…",
                        style = MochiType.note,
                        color = tones.muted,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    )
                }
            } else if (displayListRows.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        symbol = "∅",
                        title = when {
                            activeCalendarDay != null -> "${activeCalendarDay.monthValue}月${activeCalendarDay.dayOfMonth}日没有账单"
                            monthEmpty && isHistoricalMonth -> "${month.monthValue} 月还没有记录"
                            monthEmpty -> "这个月还没有记录"
                            else -> "没有找到记录"
                        },
                        body = when {
                            activeCalendarDay != null -> "可以点击上方日历其他日期，或为这一天补记一笔。"
                            monthEmpty && isHistoricalMonth -> "当前正在查看 ${month.year} 年 ${month.monthValue} 月历史账单，可选择周期内日期补记。"
                            monthEmpty -> "记一笔，或换个日期范围看看。"
                            else -> "当前筛选下没有账单，可以调整范围后再试。"
                        },
                        actionLabel = when {
                            activeCalendarDay != null -> "补记这一天"
                            monthEmpty && isHistoricalMonth -> "为 ${month.monthValue} 月补记"
                            monthEmpty -> "记一笔"
                            !filter.allTime && filter.query.isNotBlank() && selectedBatchId == null -> "搜全部时间"
                            else -> "清除筛选"
                        },
                        onAction = {
                            when {
                                activeCalendarDay != null -> onOpenEntryAt(
                                    activeCalendarDay.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                                )
                                monthEmpty -> openEntryForContext()
                                !filter.allTime && filter.query.isNotBlank() && selectedBatchId == null -> filter = filter.copy(allTime = true)
                                else -> filter = BillsFilter()
                            }
                        },
                    )
                }
            } else {
                val groupByDay = sortOrder == "time_desc" || sortOrder == "time_asc"
                itemsIndexed(displayListRows, key = { _, entry -> "entry-${entry.id}" }) { index, entry ->
                    val day = toDay(entry)
                    val previousDay = displayListRows.getOrNull(index - 1)?.let(::toDay)
                    val nextDay = displayListRows.getOrNull(index + 1)?.let(::toDay)
                    val startsDay = groupByDay && previousDay != day
                    val summary = daySummaries.getValue(day)
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        if (startsDay) {
                            DayHeader(
                                day.value,
                                (summary.expenseMinor - summary.refundMinor).coerceAtLeast(0L),
                                summary.incomeMinor,
                                summary.count,
                                onAdd = {
                                    onOpenEntryAt(
                                        day.value.atStartOfDay(java.time.ZoneId.systemDefault())
                                            .toInstant().toEpochMilli(),
                                    )
                                },
                                expenseLabel = if (summary.refundMinor > 0) "净支出" else "支出",
                                addLabel = "补记",
                            )
                        }
                        val checked = entry.id in scopedSelection
                        val entryAccName = if (entry.type == EntryType.TRANSFER) {
                            listOfNotNull(accountName[entry.primaryAccountId], accountName[entry.counterAccountId])
                                .joinToString(" → ")
                                .ifBlank { null }
                        } else {
                            accountName[entry.primaryAccountId]
                        }
                        if (selecting) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            selected = if (checked) scopedSelection - entry.id else scopedSelection + entry.id
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (checked) tones.pine else tones.soft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (checked) {
                                            MochiGlyph(
                                                key = "check",
                                                tint = tones.card,
                                                modifier = Modifier.size(13.dp).semantics { contentDescription = "已选" },
                                                strokeWidthDp = 2f,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                EntryRow(
                                    entry = entry,
                                    category = entry.categoryId?.let { categoryById[it] },
                                    accountName = entryAccName,
                                    showDate = !groupByDay,
                                    onClick = {
                                        selected = if (checked) scopedSelection - entry.id else scopedSelection + entry.id
                                    },
                                    onLongClick = {
                                        selecting = true
                                        selected = scopedSelection + entry.id
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            SwipeableEntryRow(
                                entry = entry,
                                category = entry.categoryId?.let { categoryById[it] },
                                accountName = entryAccName,
                                showDate = !groupByDay,
                                onClick = {
                                    focusManager.clearFocus()
                                    keyboard?.hide()
                                    onOpenDetail(entry.id)
                                },
                                onLongClick = {
                                    selecting = true
                                    selected = scopedSelection + entry.id
                                },
                                onEdit = { onEditEntry(entry.id) },
                                onDuplicate = { onDuplicateEntry(entry) },
                                onDelete = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch { vm.deleteEntry(entry.id) }
                                },
                            )
                        }
                        val rangeAmount = amountsById.getValue(entry.id).first
                        if (filter.categoryId != null && rangeAmount != entry.amountMinor) {
                            Text(
                                "该分类计入 ${Money.formatMinor(amountsById.getValue(entry.id).second)}",
                                style = MochiType.note,
                                color = tones.muted,
                                modifier = Modifier.padding(start = 50.dp, bottom = 8.dp),
                            )
                        }
                        if (!groupByDay || nextDay == day) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line.copy(alpha = .6f)))
                        }
                    }
                }
                if (hasMore) {
                    item(key = "more") {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                            MochiButton(
                                if (fullSnap != null) "加载更多（已加载 ${displayListRows.size} / $displayCount 笔）"
                                else "加载更多（已加载 ${displayListRows.size} 笔）",
                                onClick = { visibleLimit += 200 },
                                primary = false,
                            )
                            Text(
                                "每次加载 200 笔。",
                                style = MochiType.small,
                                color = tones.muted,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        if (selecting) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .background(tones.card)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("已选 ${scopedSelection.size} 笔", style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (activeCalendarDay != null) "全选当天已加载" else "全选已加载",
                        style = MochiType.small.copy(fontSize = 11.sp),
                        color = tones.pine,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            selected = displayedIds
                        }.padding(horizontal = 8.dp, vertical = 15.dp),
                    )
                    Text(
                        "反选",
                        style = MochiType.small.copy(fontSize = 11.sp),
                        color = tones.pine,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            selected = displayedIds - scopedSelection
                        }.padding(horizontal = 8.dp, vertical = 15.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    MochiButton("改分类", { showCategoryPick = true }, primary = false, enabled = scopedSelection.isNotEmpty())
                    MochiButton("标签", { showTagPick = true }, primary = false, enabled = scopedSelection.isNotEmpty() && tags.isNotEmpty())
                    MochiButton("更多修正", { showBatchEdit = true }, primary = false, enabled = scopedSelection.isNotEmpty())
                    MochiButton("删除", { confirmDelete = true }, primary = false, enabled = scopedSelection.isNotEmpty())
                }
            }
        }
        }
    }

    if (showMonthPicker) {
        MonthPickerDialog(initial = month, onPick = { vm.goToMonth(it) }, onDismiss = { showMonthPicker = false })
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = tones.card,
        ) {
            BillsFilterSheet(
                filter = filter,
                inImportBatch = selectedBatchId != null,
                categories = categories,
                accounts = accounts.map { it.account },
                tags = tags,
                onApply = { filter = it; showFilterSheet = false },
                onReset = { filter = BillsFilter(); showFilterSheet = false },
            )
        }
    }

    if (showBatchEdit && scopedSelection.isNotEmpty()) {
        BatchEditDialog(
            count = scopedSelection.size,
            accounts = accounts.map { it.account },
            onDismiss = { showBatchEdit = false },
            onApply = { accountId, date, merchant, note ->
                scope.launch {
                    val result = vm.batchCorrect(scopedSelection, accountId, date, merchant, note)
                    batchResult = result.getOrNull()
                    showBatchEdit = false
                    selecting = false
                    selected = emptySet()
                }
            },
        )
    }

    batchResult?.let { outcome ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { batchResult = null },
            containerColor = tones.card,
            title = { Text("批量修正结果", style = MochiType.section, color = tones.ink) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text("成功 ${outcome.changed} 笔 · 跳过 ${outcome.skipped} 笔 · 失败 ${outcome.failed} 笔", style = MochiType.body.copy(fontSize = 13.sp), color = tones.ink)
                    outcome.reasons.forEach { reason ->
                        Text("· $reason", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 3.dp))
                    }
                    if (outcome.reasons.isEmpty()) {
                        Text("所有选中记录都已按规则处理。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            },
            confirmButton = {
                Text("关闭", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable { batchResult = null }.padding(8.dp))
            },
        )
    }

    if (showCategoryPick && scopedSelection.isNotEmpty()) {
        BatchCategoryDialog(
            categories = categories,
            selectedTypes = displayListRows.filter { it.id in scopedSelection }.map { it.type }.toSet(),
            onPick = { categoryId ->
                val ids = scopedSelection
                showCategoryPick = false
                scope.launch { vm.batchSetCategory(ids, categoryId) }
            },
            onDismiss = { showCategoryPick = false },
        )
    }

    if (showTagPick && scopedSelection.isNotEmpty()) {
        BatchTagDialog(
            tags = tags,
            onApply = { addTagIds, removeTagIds ->
                val ids = scopedSelection
                showTagPick = false
                scope.launch {
                    if (addTagIds.isNotEmpty()) vm.changeTags(ids, addTagIds.toList(), add = true)
                    if (removeTagIds.isNotEmpty()) vm.changeTags(ids, removeTagIds.toList(), add = false)
                }
            },
            onDismiss = { showTagPick = false },
        )
    }

    if (confirmDelete && scopedSelection.isNotEmpty()) {
        val ids = scopedSelection
        com.mochi.ledger.ui.components.MochiAlertDialog(
            title = "把选中的 ${ids.size} 笔移入回收站？",
            text = "有退款/报销/导入/固定开销或分期关联的流水会保留；移入后可在回收站恢复，彻底删除才不可撤销。",
            confirmLabel = "移入回收站",
            danger = true,
            onConfirm = {
                confirmDelete = false
                selected = emptySet()
                selecting = false
                scope.launch { vm.batchDelete(ids) }
            },
            onDismiss = { confirmDelete = false },
        )
    }

    if (showBackfillDialog) {
        val zone = ZoneId.systemDefault()
        val maxAllowedDate = if (!cycleStart.isAfter(todayDate)) minOf(cycleEnd, todayDate) else cycleEnd
        val safeDate = minOf(maxAllowedDate, maxOf(cycleStart, backfillDate))
        androidx.compose.ui.window.Dialog(onDismissRequest = { showBackfillDialog = false }) {
            Column(
                modifier = Modifier
                    .width(330.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(tones.card)
                    .padding(20.dp),
            ) {
                Text("为 ${month.monthValue} 月补记", style = MochiType.section, color = tones.ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    "周期 ${cycleStart.format(DateTimeFormatter.ofPattern("M.d"))}–${cycleEnd.format(DateTimeFormatter.ofPattern("M.d"))}，将记在 ${safeDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))}。",
                    style = MochiType.small,
                    color = tones.inkSoft,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "取消",
                        style = MochiType.small.copy(fontSize = 12.sp),
                        color = tones.muted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { showBackfillDialog = false }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "更换日期",
                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(tones.pineSoft)
                            .clickable {
                                val picker = android.app.DatePickerDialog(
                                    context,
                                    { _, year, m, dayOfMonth ->
                                        backfillDate = LocalDate.of(year, m + 1, dayOfMonth)
                                    },
                                    safeDate.year,
                                    safeDate.monthValue - 1,
                                    safeDate.dayOfMonth,
                                )
                                picker.datePicker.minDate = cycleStart.atStartOfDay(zone).toInstant().toEpochMilli()
                                picker.datePicker.maxDate = maxAllowedDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
                                picker.show()
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "去记一笔",
                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.card,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(tones.pine)
                            .clickable {
                                showBackfillDialog = false
                                onOpenEntryAt(safeDate.atStartOfDay(zone).toInstant().toEpochMilli())
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
        }
    }
}

private fun sourceLabel(source: String): String = when (source) {
    "manual" -> "手动"
    "import" -> "导入"
    "recurring" -> "周期"
    "ocr" -> "识别"
    "transfer_fee" -> "手续费"
    else -> source
}

private data class DayKey(val value: LocalDate)

@Composable
private fun BillsMonthCalendarCard(
    cycleStart: LocalDate,
    cycleEnd: LocalDate,
    weekStartMonday: Boolean,
    daySummaries: Map<DayKey, DaySummary>,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
) {
    val tones = LocalTones.current
    val firstDow = if (weekStartMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    val headers = if (weekStartMonday) {
        listOf("一", "二", "三", "四", "五", "六", "日")
    } else {
        listOf("日", "一", "二", "三", "四", "五", "六")
    }
    val days = remember(cycleStart, cycleEnd) {
        buildList {
            var cur = cycleStart
            while (!cur.isAfter(cycleEnd)) {
                add(cur)
                cur = cur.plusDays(1)
            }
        }
    }
    val leadingBlanks = ((cycleStart.dayOfWeek.value - firstDow.value) + 7) % 7
    val cells: List<LocalDate?> = remember(days, leadingBlanks) {
        List(leadingBlanks) { null } + days
    }
    val weeks = remember(cells) { cells.chunked(7) }

    MochiCard(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("账单日历", style = MochiType.small.copy(fontWeight = FontWeight.SemiBold), color = tones.ink, modifier = Modifier.weight(1f))
            if (selectedDate != null) {
                Text(
                    "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 · 点此看全期",
                    style = MochiType.note,
                    color = tones.pine,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onSelectDate(selectedDate) }.padding(4.dp),
                )
            } else {
                Text("点击日期筛选当日流水", style = MochiType.note, color = tones.muted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            headers.forEach { h ->
                Text(h, style = MochiType.note, color = tones.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        weeks.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until 7) {
                    val date = row.getOrNull(i)
                    if (date == null) {
                        Spacer(Modifier.weight(1f).height(46.dp))
                    } else {
                        val summary = daySummaries[DayKey(date)]
                        val netExp = summary?.let { (it.expenseMinor - it.refundMinor).coerceAtLeast(0L) } ?: 0L
                        val inc = summary?.incomeMinor ?: 0L
                        val isSelected = selectedDate == date
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) tones.pineSoft else tones.soft.copy(alpha = 0.45f))
                                .border(
                                    width = if (isSelected) 1.dp else 0.dp,
                                    color = if (isSelected) tones.pine else tones.paper,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clickable { onSelectDate(date) }
                                .padding(horizontal = 2.dp, vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                date.dayOfMonth.toString(),
                                style = MochiType.small.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (isSelected) tones.pineDeep else tones.ink,
                            )
                            if (netExp > 0L) {
                                Text(
                                    "-${Money.formatMinor(netExp, withSymbol = false)}",
                                    style = MochiType.note.copy(fontSize = 8.5.sp),
                                    color = tones.coral,
                                    maxLines = 1,
                                )
                            } else if (inc > 0L) {
                                Text(
                                    "+${Money.formatMinor(inc, withSymbol = false)}",
                                    style = MochiType.note.copy(fontSize = 8.5.sp),
                                    color = tones.sage,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private data class DaySummary(
    val expenseMinor: Long,
    val refundMinor: Long,
    val incomeMinor: Long,
    val count: Int,
)

private fun toDay(entry: EntryEntity): DayKey =
    DayKey(java.time.Instant.ofEpochMilli(entry.occurredAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate())

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BillsFilterSheet(
    filter: BillsFilter,
    inImportBatch: Boolean,
    categories: List<CategoryEntity>,
    accounts: List<com.mochi.ledger.data.AccountEntity>,
    tags: List<com.mochi.ledger.data.TagEntity> = emptyList(),
    onApply: (BillsFilter) -> Unit,
    onReset: () -> Unit,
) {
    val tones = LocalTones.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var local by remember { mutableStateOf(filter) }
    var minText by remember { mutableStateOf(filter.amountMinMinor?.let { Money.inputText(it) } ?: "") }
    var maxText by remember { mutableStateOf(filter.amountMaxMinor?.let { Money.inputText(it) } ?: "") }
    var editCategory by remember { mutableStateOf(false) }
    var categoryQuery by remember { mutableStateOf("") }
    val categoryNames = remember(categories) { categories.associateBy { it.id } }
    val selectedCategory = categoryNames[local.categoryId]
    val maxHeight = (LocalConfiguration.current.screenHeightDp * .86f).dp
    Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("筛选账单", style = MochiType.section, color = tones.ink)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(12.dp))
            Text("分类", style = MochiType.label, color = tones.muted)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(
                    selectedCategory?.let { categoryPath(it, categoryNames) } ?: "选择分类",
                    selectedCategory != null,
                    { editCategory = !editCategory },
                    small = true,
                )
                if (selectedCategory != null) {
                    Pill("清除分类", false, { local = local.copy(categoryId = null) }, small = true)
                }
            }
            if (editCategory) {
                Spacer(Modifier.height(6.dp))
                MochiTextField(
                    categoryQuery,
                    { categoryQuery = it },
                    placeholder = "搜索一级或二级分类",
                    modifier = Modifier.testTag("bill_filter_category_search"),
                )
                val search = categoryQuery.trim()
                val activeParent = selectedCategory?.let { it.parentId ?: it.id }
                val active = categories.filterNot { it.archived }
                val choices = if (search.isEmpty()) active.filter { it.parentId == null } else active.filter { category ->
                    categoryPath(category, categoryNames).contains(search, ignoreCase = true) ||
                        BuiltInCategoryCatalog.aliasesByCategoryId[category.id].orEmpty().any { it.contains(search, ignoreCase = true) }
                }
                if (choices.isEmpty()) {
                    Text("没有找到分类", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 6.dp))
                }
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    choices.forEach { category ->
                        Pill(
                            if (search.isEmpty()) category.name else categoryPath(category, categoryNames),
                            category.id == local.categoryId || search.isEmpty() && category.id == activeParent,
                            {
                                local = local.copy(categoryId = category.id)
                                if (category.parentId != null) {
                                    editCategory = false
                                    categoryQuery = ""
                                }
                            },
                            small = true,
                        )
                    }
                }
                if (search.isEmpty() && activeParent != null) {
                    androidx.compose.foundation.layout.FlowRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        active.filter { it.parentId == activeParent }.forEach { child ->
                            Pill(child.name, child.id == local.categoryId, {
                                local = local.copy(categoryId = child.id)
                                editCategory = false
                            }, small = true)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("账户", style = MochiType.label, color = tones.muted)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                accounts.forEach { account ->
                    Pill(
                        account.name,
                        local.accountId == account.id,
                        { local = local.copy(accountId = if (local.accountId == account.id) null else account.id) },
                        small = true,
                    )
                }
            }
            Spacer(Modifier.height(9.dp))
            Text("来源", style = MochiType.label, color = tones.muted)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                listOf(
                    null to "全部",
                    "manual" to "手动",
                    "import" to "导入",
                    "recurring" to "周期",
                    "ocr" to "识别",
                    "transfer_fee" to "手续费",
                ).forEach { (value, label) ->
                    Pill(label, local.source == value, { local = local.copy(source = value) }, small = true)
                }
            }
            Spacer(Modifier.height(9.dp))
            if (tags.isNotEmpty()) {
                Text("标签", style = MochiType.label, color = tones.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    tags.forEach { tag ->
                        Pill(
                            tag.name,
                            local.tagId == tag.id,
                            { local = local.copy(tagId = if (local.tagId == tag.id) null else tag.id) },
                            small = true,
                        )
                    }
                }
                Spacer(Modifier.height(9.dp))
            }
            Text("日期范围", style = MochiType.label, color = tones.muted)
            Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(if (inImportBatch) "整批" else "当前月", !local.allTime, {
                    local = local.copy(allTime = false, startDate = null, endDate = null)
                }, small = true)
                Pill(
                    if (inImportBatch) "按日期筛选" else "全部时间",
                    local.allTime,
                    { local = local.copy(allTime = true, startDate = null, endDate = null) },
                    small = true,
                )
            }
            if (local.allTime) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    @Composable fun pick(label: String, current: LocalDate?, set: (LocalDate?) -> Unit) {
                        Text(
                            "$label ${current?.toString() ?: "不限"}",
                            style = MochiType.note.copy(fontSize = 10.sp),
                            color = tones.pine,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(tones.soft)
                                .clickable {
                                    val base = current ?: LocalDate.now()
                                    android.app.DatePickerDialog(
                                        context,
                                        { _, y, m, d -> set(LocalDate.of(y, m + 1, d)) },
                                        base.year,
                                        base.monthValue - 1,
                                        base.dayOfMonth,
                                    ).show()
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    pick("开始", local.startDate) { local = local.copy(startDate = it, endDate = local.endDate) }
                    pick("结束", local.endDate) { local = local.copy(endDate = it, startDate = local.startDate) }
                }
            }
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiTextField(
                    value = minText,
                    onValueChange = { minText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = "最低金额",
                    placeholder = "0.00",
                    modifier = Modifier.weight(1f),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                )
                MochiTextField(
                    value = maxText,
                    onValueChange = { maxText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = "最高金额",
                    placeholder = "不限",
                    modifier = Modifier.weight(1f),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                )
            }
            if (minText.isNotBlank() && maxText.isNotBlank()) {
                val min = Money.parsePositiveMinor(minText)
                val max = Money.parsePositiveMinor(maxText)
                if (min != null && max != null && min > max) {
                    Text("最低金额不能高于最高金额", style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
        val startDate = local.startDate
        val endDate = local.endDate
        val validDates = startDate == null || endDate == null || startDate <= endDate
        if (!validDates) {
            Text("开始日期不能晚于结束日期", style = MochiType.note, color = tones.coral)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MochiButton("应用筛选", {
                val min = Money.parsePositiveMinor(minText)
                val max = Money.parsePositiveMinor(maxText)
                val valid = min == null || max == null || min <= max
                if (valid && validDates) onApply(local.copy(amountMinMinor = min, amountMaxMinor = max))
            })
            MochiButton("重置", onReset, primary = false)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun BatchEditDialog(
    count: Int,
    accounts: List<com.mochi.ledger.data.AccountEntity>,
    onDismiss: () -> Unit,
    onApply: (String?, Long?, String?, String?) -> Unit,
) {
    val tones = LocalTones.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var accountId by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val canApply = accountId != null || date != null || merchant.isNotBlank() || note.isNotBlank()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("批量修正 $count 笔", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text("只改你填写的字段；有资金流水或关联关系的记录会跳过并说明原因。", style = MochiType.note, color = tones.muted)
                if (!canApply) {
                    Text("先选择或填写至少一项，再应用批量修正。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text("账户引用", style = MochiType.label, color = tones.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    accounts.filter { !it.archived }.forEach { account ->
                        Pill(account.name, accountId == account.id, {
                            accountId = if (accountId == account.id) null else account.id
                        }, small = true)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("日期", style = MochiType.label, color = tones.muted)
                Text(
                    date?.toString() ?: "不改日期",
                    style = MochiType.small,
                    color = tones.pine,
                    modifier = Modifier.clickable {
                        val base = date ?: java.time.LocalDate.now()
                        android.app.DatePickerDialog(
                            context,
                            { _, y, m, d -> date = java.time.LocalDate.of(y, m + 1, d) },
                            base.year,
                            base.monthValue - 1,
                            base.dayOfMonth,
                        ).show()
                    }.padding(vertical = 6.dp),
                )
                Spacer(Modifier.height(6.dp))
                MochiTextField(merchant, { merchant = it }, label = "商户（留空不改）")
                Spacer(Modifier.height(6.dp))
                MochiTextField(note, { note = it }, label = "备注（留空不改）")
            }
        },
        confirmButton = {
            Text("应用", style = MochiType.small, color = if (canApply) tones.pine else tones.muted, modifier = Modifier.clickable(enabled = canApply) {
                onApply(
                    accountId,
                    date?.atStartOfDay(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
                    merchant.ifBlank { null },
                    note.ifBlank { null },
                )
            }.padding(8.dp))
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@Composable
private fun BatchCategoryDialog(
    categories: List<CategoryEntity>,
    selectedTypes: Set<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val allowExpense = selectedTypes.contains(EntryType.EXPENSE)
    val allowIncome = selectedTypes.contains(EntryType.INCOME)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("批量改分类", style = MochiType.section, color = tones.ink) },
        text = {
            Column {
                Text(
                    if (!allowExpense && !allowIncome) {
                        "所选记录均为转账、退款或其他特殊流水，不能批量改分类。"
                    } else {
                        "只改普通收支；转账、退款等特殊记录会保留原分类。灰色分类与所选流水类型不匹配。"
                    },
                    style = MochiType.note,
                    color = tones.muted,
                )
                Spacer(Modifier.height(8.dp))
                Column(Modifier.height(300.dp).fillMaxWidth()) {
                    androidx.compose.foundation.lazy.LazyColumn {
                        items(categories.filter { it.parentId == null && !it.archived }) { category ->
                            val enabled = (category.entryType == "expense" && allowExpense) ||
                                (category.entryType == "income" && allowIncome)
                            Text(
                                category.name,
                                style = MochiType.body,
                                color = if (enabled) tones.ink else tones.muted.copy(alpha = .4f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = enabled) { onPick(category.id) }
                                    .padding(vertical = 11.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text(
                "取消",
                style = MochiType.small,
                color = tones.muted,
                modifier = Modifier.clickable { onDismiss() }.padding(8.dp),
            )
        },
    )
}

@Composable
private fun BatchTagDialog(
    tags: List<TagEntity>,
    onApply: (Set<String>, Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var addIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var removeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val hasChanges = addIds.isNotEmpty() || removeIds.isNotEmpty()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("批量标签", style = MochiType.section, color = tones.ink) },
        text = {
            Column {
                Text("添加或移除勾选流水的标签；不会改动金额、分类或账户。", style = MochiType.note, color = tones.muted)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.height(300.dp).fillMaxWidth()) {
                    androidx.compose.foundation.lazy.LazyColumn {
                        items(tags) { tag ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                                Text(tag.name, style = MochiType.body, color = tones.ink, modifier = Modifier.weight(1f))
                                Pill(
                                    "添加",
                                    selected = tag.id in addIds,
                                    onClick = {
                                        addIds = if (tag.id in addIds) addIds - tag.id else addIds + tag.id
                                        removeIds = removeIds - tag.id
                                    },
                                    small = true,
                                )
                                Pill(
                                    "移除",
                                    selected = tag.id in removeIds,
                                    onClick = {
                                        removeIds = if (tag.id in removeIds) removeIds - tag.id else removeIds + tag.id
                                        addIds = addIds - tag.id
                                    },
                                    small = true,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text(
                "应用",
                style = MochiType.small,
                color = if (hasChanges) tones.pine else tones.muted,
                modifier = Modifier.clickable(enabled = hasChanges) { onApply(addIds, removeIds) }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}
