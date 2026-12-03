package com.mochi.ledger.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.UpcomingBill
import com.mochi.ledger.domain.Money
import com.mochi.ledger.data.EntryDraftStore
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.QuickEntryParser
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.MonthEntriesSnapshot
import com.mochi.ledger.ui.MonthTotals
import com.mochi.ledger.ui.components.EntryRow
import com.mochi.ledger.ui.components.LedgerPickerDialog
import com.mochi.ledger.ui.components.DayHeader
import com.mochi.ledger.ui.components.MonthSwitcher
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MonthPickerDialog
import com.mochi.ledger.ui.components.SwipeableEntryRow
import com.mochi.ledger.ui.components.TextInputDialog
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth
import kotlin.math.absoluteValue

@Composable
fun HomeScreen(
    vm: MochiViewModel,
    onRecord: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenSearch: () -> Unit = onOpenBills,
    onOpenEntryDraft: (QuickDraft, Boolean) -> Unit,
    onOpenDetail: (String) -> Unit,
    onEditEntry: (String) -> Unit = onOpenDetail,
    onDuplicateEntry: (EntryEntity) -> Unit = {},
    onOpenLedgerManager: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBudget: () -> Unit = {},
    quickSavedNonce: Int = 0,
) {
    val tones = LocalTones.current
    val ledgers by vm.ledgers.collectAsStateWithLifecycle()
    val selectedLedger by vm.selectedLedger.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val monthStartDay by vm.monthStartDay.collectAsStateWithLifecycle()
    val monthSnapshot by vm.monthEntriesSnapshot.collectAsStateWithLifecycle()
    val monthSnapshotForSelection = monthSnapshot?.takeIf {
        it.ledgerId == selectedLedger?.id && it.month == month
    }
    val totals = monthSnapshotForSelection?.totals ?: MonthTotals()
    val monthEntries = monthSnapshotForSelection?.entries.orEmpty()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val statsRevision by vm.statsRevision.collectAsStateWithLifecycle()
    val maskAmounts by vm.maskAmounts.collectAsStateWithLifecycle()

    var showLedgerPicker by rememberSaveable { mutableStateOf(false) }
    var showMonthPicker by rememberSaveable { mutableStateOf(false) }
    var showCreateLedger by rememberSaveable { mutableStateOf(false) }
    var quick by rememberSaveable { mutableStateOf("") }
    var quickHint by rememberSaveable { mutableStateOf("") }
    var consumedQuickSavedNonce by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(quickSavedNonce) {
        if (quickSavedNonce > consumedQuickSavedNonce) {
            consumedQuickSavedNonce = quickSavedNonce
            quick = ""
            quickHint = ""
        }
    }
    var quickMenu by remember { mutableStateOf(false) }
    var upcoming by remember { mutableStateOf<List<UpcomingBill>>(emptyList()) }
    var weekSnapshot by remember { mutableStateOf<HomeWeekSnapshot?>(null) }
    var monthlyBudgetMinor by remember { mutableStateOf<Long?>(null) }
    var budgetExcludedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val todayDate = LocalDate.now()
    val currentBillingMonth = com.mochi.ledger.domain.BillingCycle.currentBillingMonth(todayDate, monthStartDay)
    val isCurrentBillingMonth = month == currentBillingMonth
    val (cycleStart, cycleEnd) = remember(month, monthStartDay) {
        com.mochi.ledger.domain.BillingCycle.monthRange(month, monthStartDay)
    }
    val chartEnd = remember(cycleEnd, isCurrentBillingMonth, todayDate) {
        if (isCurrentBillingMonth) minOf(todayDate, cycleEnd) else cycleEnd
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var savedDrafts by remember { mutableStateOf<List<Pair<String, QuickDraft>>>(emptyList()) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(ready, selectedLedger?.id) {
        if (ready) savedDrafts = EntryDraftStore.loadAll(context)
    }

    LaunchedEffect(selectedLedger?.id, month, ready, statsRevision, monthEntries) {
        if (ready && selectedLedger != null) {
            monthlyBudgetMinor = vm.monthlyBudget(month)?.totalMinor
            budgetExcludedIds = vm.budgetExcludedEntryIds(selectedLedger?.id)
        } else {
            monthlyBudgetMinor = null
            budgetExcludedIds = emptySet()
        }
    }

    LaunchedEffect(selectedLedger?.id) {
        upcoming = vm.upcomingRecurring(withinDays = 30)
    }
    LaunchedEffect(selectedLedger?.id, ready, chartEnd) {
        val ledgerId = selectedLedger?.id ?: return@LaunchedEffect
        if (ready) {
            val entries = vm.entriesForRange(chartEnd.minusDays(6), chartEnd, ledgerId)
            if (vm.selectedLedgerId.value == ledgerId) {
                weekSnapshot = HomeWeekSnapshot(ledgerId, chartEnd, entries)
            }
        }
    }

    val weekEntries = weekSnapshot?.takeIf {
        it.ledgerId == selectedLedger?.id && it.endDate == chartEnd
    }?.entries.orEmpty()

    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val accountNameById = remember(accounts) { accounts.associate { it.account.id to it.account.name } }
    val visibleEntries = remember(monthEntries) { monthEntries.sortedByDescending { it.occurredAt }.take(5) }
    val recentGroups = remember(visibleEntries) { visibleEntries.groupBy { vm.dateOf(it.occurredAt) } }
    val monthCategoryTotals = remember(monthEntries, categories) {
        homeExpenseCategoryTotals(monthEntries, categoryById)
    }
    fun submitQuick() {
        keyboard?.hide()
        if (quick.isBlank()) {
            onRecord()
            return
        }
        val draft = QuickEntryParser.parse(
            raw = quick,
            accounts = accounts.map { it.account },
            categories = categories,
        )
        if (draft.hints.isNotEmpty()) quickHint = draft.hints.joinToString("；")
        onOpenEntryDraft(draft, true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(tones.paper),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        // 顶栏只有一行：标识、账本切换、更多。下面不再叠第二层大标题。
        item(key = "topbar") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SoftArcMark(Modifier.size(24.dp), tones.pine, strokeRatio = .10f)
                Spacer(Modifier.width(9.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showLedgerPicker = true }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        selectedLedger?.name ?: "选择账本",
                        style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        color = tones.ink,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(4.dp))
                    MochiGlyph("chevron-down", tones.muted, Modifier.size(12.dp), 1.9f)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onOpenSearch() }
                        .semantics { contentDescription = "搜索账单" },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("search", tones.inkSoft, Modifier.size(18.dp), strokeWidthDp = 1.75f)
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { vm.setMaskAmounts(!maskAmounts) }
                        .semantics { contentDescription = if (maskAmounts) "显示金额" else "隐藏金额" },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph(
                        key = if (maskAmounts) "eye-off" else "eye",
                        tint = if (maskAmounts) tones.pine else tones.inkSoft,
                        modifier = Modifier.size(18.dp),
                        strokeWidthDp = 1.75f,
                    )
                }
                Box {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { quickMenu = true }
                            .semantics { contentDescription = "更多" },
                        contentAlignment = Alignment.Center,
                    ) {
                        MochiGlyph("more", tones.inkSoft, Modifier.size(19.dp), strokeWidthDp = 1.65f)
                    }
                    DropdownMenu(
                        expanded = quickMenu,
                        onDismissRequest = { quickMenu = false },
                        containerColor = tones.card,
                    ) {
                        DropdownMenuItem(text = { Text("导入账单", style = MochiType.body) }, onClick = { quickMenu = false; onOpenImport() })
                        DropdownMenuItem(text = { Text("新建账本", style = MochiType.body) }, onClick = { quickMenu = false; showCreateLedger = true })
                    }
                }
            }
        }

        // 月份是轻量切换，不再单独占一层大字。
        item(key = "month") {
            MonthSwitcher(
                month = month,
                onPrevious = { vm.previousMonth() },
                onNext = { vm.nextMonth() },
                onClick = { showMonthPicker = true },
                onToday = { vm.goToCurrentMonth() },
                subtitle = com.mochi.ledger.domain.BillingCycle.cycleCaption(month, monthStartDay),
                isCurrentMonth = isCurrentBillingMonth,
            )
        }

        item(key = "summary") {
            val heroRefundDeducted = (totals.expenseMinor - totals.effectiveExpenseMinor).coerceAtLeast(0L)
            MochiCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isCurrentBillingMonth) "本月支出" else "${month.monthValue}月支出",
                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = tones.inkSoft,
                    )
                    if (monthSnapshotForSelection != null && heroRefundDeducted > 0L) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "净支出 · 已扣退款 ${Money.formatMinor(heroRefundDeducted)}",
                            style = MochiType.note.copy(fontSize = 10.5.sp),
                            color = tones.pine,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(tones.pineSoft)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            if (monthSnapshotForSelection != null) {
                                Text("¥", style = MochiType.heroSymbol.copy(fontSize = 19.sp), color = tones.pineDeep)
                            }
                            Spacer(Modifier.width(3.dp))
                            Text(
                                if (monthSnapshotForSelection == null) "—"
                                else Money.formatMinor(totals.effectiveExpenseMinor, withSymbol = false),
                                style = MochiType.heroMoney.copy(fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-1.4).sp),
                                color = tones.pineDeep,
                                maxLines = 1,
                            )
                        }
                        Text(
                            monthProgressLabel(cycleStart, cycleEnd, vm.elapsedDaysInMonth(month), isCurrentBillingMonth),
                            style = MochiType.small.copy(fontSize = 11.5.sp),
                            color = tones.muted,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    if (weekEntries.isNotEmpty()) WeekSparkline(
                        entries = weekEntries,
                        endDate = chartEnd,
                        label = if (isCurrentBillingMonth) "近7天" else "${cycleEnd.monthValue}.${cycleEnd.dayOfMonth}前7天",
                    )
                }
                Spacer(Modifier.height(14.dp))
                if (monthSnapshotForSelection == null) {
                    Text("正在读取本月收支…", style = MochiType.small, color = tones.muted)
                } else if (LocalDensity.current.fontScale >= 1.3f) {
                    Column {
                        SummaryMetricLine("收入", Money.formatMinor(totals.incomeMinor))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
                        SummaryMetricLine("结余", Money.formatMinor(totals.netMinor))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
                        SummaryMetricLine("日均", Money.formatMinor(totals.effectiveExpenseMinor / vm.elapsedDaysInMonth(month).coerceAtLeast(1)))
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SummaryMetric("收入", Money.formatMinor(totals.incomeMinor), Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(30.dp).background(tones.line))
                        SummaryMetric("结余", Money.formatMinor(totals.netMinor), Modifier.weight(1f).padding(start = 14.dp))
                        Box(Modifier.width(1.dp).height(30.dp).background(tones.line))
                        SummaryMetric("日均", Money.formatMinor(totals.effectiveExpenseMinor / vm.elapsedDaysInMonth(month).coerceAtLeast(1)), Modifier.weight(1f).padding(start = 14.dp))
                    }
                }
                val budgetMinor = monthlyBudgetMinor?.takeIf { it > 0L }
                if (budgetMinor != null || monthEntries.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = tones.line.copy(alpha = .55f), thickness = 1.dp)
                    Spacer(Modifier.height(12.dp))
                }
                if (budgetMinor != null) {
                    val budgetSpentMinor = remember(monthEntries, budgetExcludedIds, totals.effectiveExpenseMinor) {
                        if (budgetExcludedIds.isEmpty()) totals.effectiveExpenseMinor
                        else {
                            val includedExpenseIds = monthEntries.asSequence()
                                .filter { it.type == EntryType.EXPENSE && it.id !in budgetExcludedIds }
                                .map { it.id }
                                .toSet()
                            val gross = monthEntries.asSequence()
                                .filter { it.id in includedExpenseIds }
                                .sumOf { it.amountMinor }
                            val linkedRefund = monthEntries.asSequence()
                                .filter { it.type == EntryType.REFUND && it.linkedEntryId in includedExpenseIds }
                                .sumOf { it.amountMinor }
                            (gross - linkedRefund).coerceAtLeast(0L)
                        }
                    }
                    val remaining = budgetMinor - budgetSpentMinor
                    val ratio = (budgetSpentMinor.toFloat() / budgetMinor.toFloat()).coerceIn(0f, 1f)
                    val barColor = when {
                        remaining < 0L -> tones.coral
                        ratio >= 0.8f -> tones.gold
                        else -> tones.pine
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenBudget() }
                            .padding(vertical = 2.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "本月预算 ${Money.formatMinor(budgetMinor)}",
                                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                                color = tones.inkSoft,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (remaining >= 0L) "剩余 ${Money.formatMinor(remaining)}" else "超支 ${Money.formatMinor(-remaining)}",
                                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                color = if (remaining >= 0L) tones.pine else tones.coral,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)).background(tones.soft)) {
                            if (ratio > 0f) {
                                Box(Modifier.fillMaxWidth(ratio).height(5.dp).clip(RoundedCornerShape(4.dp)).background(barColor))
                            }
                        }
                    }
                } else if (monthEntries.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenBudget() }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "设置本月预算",
                            style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = tones.inkSoft,
                            modifier = Modifier.weight(1f),
                        )
                        MochiGlyph("chevron-right", tones.muted, Modifier.size(12.dp), 1.8f)
                    }
                }
            }
        }

        item(key = "actions") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tones.pine)
                    .clickable { onRecord() }
                    .semantics { contentDescription = "记一笔" },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MochiGlyph("plus", tones.card, Modifier.size(16.dp), 2.2f)
                Spacer(Modifier.width(6.dp))
                Text("记一笔", style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold), color = tones.card)
            }
        }

        item(key = "quick") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tones.card)
                            .border(1.dp, tones.line.copy(alpha = .7f), RoundedCornerShape(12.dp))
                            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MochiGlyph("pen", tones.muted, Modifier.size(15.dp))
                        Spacer(Modifier.width(7.dp))
                        Box(Modifier.weight(1f)) {
                            if (quick.isBlank()) {
                                Text(
                                    if (LocalDensity.current.fontScale >= 1.3f) "一句话记账" else "一句话记账：午饭 32，微信支付",
                                    style = MochiType.small.copy(fontSize = 12.sp),
                                    color = tones.muted,
                                    maxLines = 1,
                                )
                            }
                            BasicTextField(
                                value = quick,
                                onValueChange = { quick = it; quickHint = "" },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submitQuick() }),
                                textStyle = MochiType.body.copy(fontSize = 13.sp, color = tones.ink),
                                cursorBrush = SolidColor(tones.pine),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (quick.isNotBlank()) {
                            Text(
                                "预填",
                                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                color = tones.pine,
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable { submitQuick() }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                    Text(
                        "导入账单",
                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tones.card)
                            .border(1.dp, tones.line.copy(alpha = .7f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenImport)
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                    )
                }
                if (quickHint.isNotBlank()) {
                    Text(quickHint, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.coral, modifier = Modifier.padding(start = 8.dp, top = 4.dp))
                }
            }
        }

        val savedDraft = savedDrafts.firstOrNull { it.first == selectedLedger?.id }
            ?: savedDrafts.firstOrNull()
        savedDraft?.let { (draftLedgerId, draft) ->
            val belongsToCurrentLedger = draftLedgerId == selectedLedger?.id
            val draftLedger = ledgers.firstOrNull { it.id == draftLedgerId }
            item(key = "draft") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(tones.pineSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (belongsToCurrentLedger) "有一笔草稿没保存" else "其他账本有未保存草稿",
                            style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                            color = tones.ink,
                        )
                        Text(
                            buildString {
                                if (!belongsToCurrentLedger) append("${draftLedger?.name ?: "原账本不可用"} · ")
                                append(if (draft.amountText.isBlank()) "金额未填" else "¥${draft.amountText}")
                                if (draft.merchant.isNotBlank()) append(" · ${draft.merchant}")
                            },
                            style = MochiType.note.copy(fontSize = 10.sp),
                            color = tones.muted,
                        )
                    }
                    Text(
                        if (belongsToCurrentLedger) "继续" else "切换",
                        style = MochiType.small.copy(fontSize = 11.sp),
                        color = if (belongsToCurrentLedger || draftLedger != null) tones.pine else tones.muted,
                        modifier = Modifier
                            .clickable(enabled = belongsToCurrentLedger || draftLedger != null) {
                                when {
                                    belongsToCurrentLedger -> onOpenEntryDraft(draft, false)
                                    draftLedger != null -> vm.selectLedger(draftLedgerId)
                                }
                            }
                            .padding(7.dp),
                    )
                    Text(
                        "丢弃",
                        style = MochiType.note.copy(fontSize = 10.sp),
                        color = tones.muted,
                        modifier = Modifier.clickable {
                            EntryDraftStore.clear(context, draftLedgerId)
                            savedDrafts = savedDrafts.filterNot { it.first == draftLedgerId }
                        }.padding(horizontal = 8.dp, vertical = 15.dp),
                    )
                }
            }
        }

        item(key = "recentHead") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (visibleEntries.isEmpty()) "最近流水" else "最近 ${visibleEntries.size} 笔",
                    style = MochiType.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.ink,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onOpenBills() }
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "全部账单",
                        style = MochiType.small.copy(fontSize = 11.sp),
                        color = tones.pine,
                    )
                    MochiGlyph("chevron-right", tones.pine, Modifier.size(11.dp), 2f)
                }
            }
        }

        if (monthSnapshotForSelection == null && visibleEntries.isEmpty()) {
            item(key = "recentLoading") {
                Text("正在读取账单…", style = MochiType.small, color = tones.muted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }
        } else if (visibleEntries.isEmpty()) {
            item(key = "recentEmpty") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text("这个月还没有流水", style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                    Text(
                        "可以记一笔日常收支，或导入已有账单。",
                        style = MochiType.small,
                        color = tones.muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        } else {
            recentGroups.forEach { (date, entries) ->
                item(key = "day-$date") {
                    Column {
                        Box(Modifier.padding(horizontal = 20.dp)) {
                            DayHeader(
                                date = date,
                                expenseMinor = 0L,
                                incomeMinor = 0L,
                                count = entries.size,
                            )
                        }
                        entries.forEachIndexed { index, entry ->
                            Column(Modifier.padding(horizontal = 20.dp)) {
                                SwipeableEntryRow(
                                    entry = entry,
                                    category = entry.categoryId?.let { categoryById[it] },
                                    accountName = entry.primaryAccountId?.let { accountNameById[it] },
                                    onClick = { onOpenDetail(entry.id) },
                                    onEdit = { onEditEntry(entry.id) },
                                    onDuplicate = { onDuplicateEntry(entry) },
                                    onDelete = { scope.launch { vm.deleteEntry(entry.id) } },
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

        if (monthCategoryTotals.isNotEmpty()) {
            item(key = "monthCategories") {
                HomeCategorySummary(
                    totals = monthCategoryTotals,
                    categoryById = categoryById,
                    totalMinor = monthCategoryTotals.sumOf { it.second },
                    month = month,
                    isCurrentMonth = isCurrentBillingMonth,
                    onOpenStats = onOpenStats,
                )
            }
        }

        if (upcoming.isNotEmpty()) {
            item(key = "upcoming") {
                val first = upcoming.first()
                val total = upcoming.sumOf { it.rule.amountMinor }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tones.soft)
                        .clickable { onOpenRecurring() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("固定开销 · ${upcoming.size} 笔待扣 ${Money.formatMinor(total)}", style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium), color = tones.ink, maxLines = 1)
                        Text("${first.rule.name} · ${dueLabel(first.dueDate)}${first.rule.accountId?.let { " · ${accountNameById[it]}" } ?: ""}", style = MochiType.small.copy(fontSize = 10.sp), color = tones.muted, maxLines = 1)
                    }
                    MochiGlyph("chevron-right", tones.muted, Modifier.size(15.dp), 1.8f)
                }
            }
        }

        if (!ready) {
            item(key = "loading") {
                Text("正在准备账本…", style = MochiType.small, color = tones.muted, modifier = Modifier.padding(20.dp))
            }
        }
    }

    if (showLedgerPicker) {
        LedgerPickerDialog(
            ledgers = ledgers,
            currentId = selectedLedger?.id,
            onSelect = { vm.selectLedger(it) },
            onCreate = { showLedgerPicker = false; showCreateLedger = true },
            onManage = { showLedgerPicker = false; onOpenLedgerManager() },
            onDismiss = { showLedgerPicker = false },
        )
    }
    if (showMonthPicker) {
        MonthPickerDialog(
            initial = month,
            onPick = { vm.goToMonth(it) },
            onDismiss = { showMonthPicker = false },
        )
    }
    if (showCreateLedger) {
        TextInputDialog(
            title = "新建账本",
            label = "账本名称",
            placeholder = "例如：旅行账本",
            onConfirm = { name -> showCreateLedger = false; vm.createLedger(name) },
            onDismiss = { showCreateLedger = false },
        )
    }
}

private data class HomeWeekSnapshot(
    val ledgerId: String,
    val endDate: LocalDate,
    val entries: List<EntryEntity>,
)

@Composable
private fun WeekSparkline(entries: List<EntryEntity>, endDate: LocalDate, label: String) {
    val tones = LocalTones.current
    val days = remember(entries, endDate) {
        val zone = ZoneId.systemDefault()
        val range = endDate.minusDays(6)..endDate
        val entriesByDay = entries.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
            .filterKeys { it in range }
        val inRange = entriesByDay.values.flatten()
        val credit = com.mochi.ledger.domain.StatsEngine.linkedRefundCreditFor(
            inRange.filter { it.type == EntryType.EXPENSE },
            inRange.filter { it.type == EntryType.REFUND },
        )
        (0L..6L).map { offset ->
            val day = endDate.minusDays(6 - offset)
            val expense = entriesByDay[day].orEmpty().asSequence()
                .filter { it.type == EntryType.EXPENSE }
                .sumOf { (it.amountMinor - (credit[it.id] ?: 0L)).coerceAtLeast(0L) }
            day to expense
        }
    }
    Column(
        modifier = Modifier.width(112.dp).semantics { contentDescription = "近七天消费趋势" },
        horizontalAlignment = Alignment.End,
    ) {
        Text("$label ${Money.formatMinor(days.sumOf { it.second })}", style = MochiType.small.copy(fontSize = 10.sp), color = tones.muted, maxLines = 1)
        Canvas(Modifier.fillMaxWidth().height(34.dp).padding(top = 5.dp)) {
            val maxValue = days.maxOfOrNull { it.second.absoluteValue }?.coerceAtLeast(1L) ?: 1L
            val barWidth = size.width / 11f
            val gap = (size.width - barWidth * days.size) / (days.size - 1).coerceAtLeast(1)
            val hasRefundDays = days.any { it.second < 0L }
            val baseY = if (hasRefundDays) size.height * .68f else size.height - 1.dp.toPx()
            drawLine(tones.line, Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1.dp.toPx())
            days.forEachIndexed { index, (_, amount) ->
                val room = if (amount < 0L) size.height - baseY - 1.dp.toPx() else baseY - 1.dp.toPx()
                val height = if (amount == 0L) 2.dp.toPx() else
                    (room * amount.absoluteValue.toFloat() / maxValue.toFloat())
                        .coerceIn(3.dp.toPx(), room.coerceAtLeast(3.dp.toPx()))
                val x = index * (barWidth + gap)
                drawRoundRect(
                    color = when {
                        amount < 0L -> tones.sage
                        index == days.lastIndex && amount > 0L -> tones.pine
                        amount > 0L -> tones.pine.copy(alpha = .45f)
                        else -> tones.pine.copy(alpha = .12f)
                    },
                    topLeft = Offset(x, if (amount < 0L) baseY else baseY - height),
                    size = Size(barWidth, height),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
        }
    }
}

private fun monthProgressLabel(
    cycleStart: LocalDate,
    cycleEnd: LocalDate,
    elapsedDays: Int,
    isCurrentCycle: Boolean,
): String {
    val totalDays = java.time.temporal.ChronoUnit.DAYS.between(cycleStart, cycleEnd).toInt() + 1
    return when {
        isCurrentCycle -> {
            val remaining = (totalDays - elapsedDays).coerceAtLeast(0)
            if (remaining == 0) "本周期最后一天" else "距本周期末还剩 $remaining 天"
        }
        LocalDate.now().isAfter(cycleEnd) -> "整期 · $totalDays 天"
        else -> "共 $totalDays 天"
    }
}

@Composable
private fun HomeCategorySummary(
    totals: List<Pair<String?, Long>>,
    categoryById: Map<String, com.mochi.ledger.data.CategoryEntity>,
    totalMinor: Long,
    month: YearMonth,
    isCurrentMonth: Boolean,
    onOpenStats: () -> Unit,
) {
    val tones = LocalTones.current
    MochiCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isCurrentMonth) "本月支出分类" else "${month.monthValue}月支出分类",
                style = MochiType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = tones.ink,
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable { onOpenStats() }.padding(start = 7.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("完整分析", style = MochiType.small.copy(fontSize = 11.sp), color = tones.pine)
                MochiGlyph("chevron-right", tones.pine, Modifier.size(11.dp), 1.9f)
            }
        }
        Spacer(Modifier.height(8.dp))
        totals.take(3).forEach { (categoryId, amount) ->
            val category = categoryId?.let { categoryById[it] }
            val tone = categoryTone(category, tones)
            val share = if (totalMinor > 0) (amount.toFloat() / totalMinor).coerceIn(0f, 1f) else 0f
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(tone.fg))
                Spacer(Modifier.width(7.dp))
                Text(
                    category?.name ?: "未分类",
                    style = MochiType.small.copy(fontSize = 11.5.sp),
                    color = tones.inkSoft,
                    maxLines = 1,
                    modifier = Modifier.width(68.dp),
                )
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(4.dp)).background(tones.soft)) {
                    if (share > 0f) Box(Modifier.fillMaxWidth(share).height(5.dp).clip(RoundedCornerShape(4.dp)).background(tone.fg.copy(alpha = .78f)))
                }
                Text(
                    Money.formatMinor(amount),
                    style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                    color = tones.ink,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.width(78.dp),
                )
            }
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    Column(modifier) {
        Text(label, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.muted)
        Text(
            value,
            style = MochiType.subMoney.copy(fontSize = 15.sp),
            color = tones.ink,
            maxLines = 1,
        )
    }
}

private fun homeExpenseCategoryTotals(
    entries: List<EntryEntity>,
    categories: Map<String, com.mochi.ledger.data.CategoryEntity>,
): List<Pair<String?, Long>> {
    val expenses = entries.filter { it.type == EntryType.EXPENSE }
    val expenseIds = expenses.mapTo(mutableSetOf()) { it.id }
    val refundsByEntry = entries.asSequence()
        .filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
        .groupBy { it.linkedEntryId }
        .mapValues { (_, refunds) -> refunds.sumOf { it.amountMinor } }
    val totals = mutableMapOf<String?, Long>()
    expenses.forEach { entry ->
        val net = (entry.amountMinor - (refundsByEntry[entry.id] ?: 0L)).coerceAtLeast(0L)
        val shares = EntryMeta.categoryShares(entry)
        val allocated = allocateHomeNet(shares.map { it.second }, net)
        shares.forEachIndexed { index, (categoryId, _) ->
            val category = categoryId?.let(categories::get)
            val topLevelId = category?.parentId?.takeIf(categories::containsKey) ?: categoryId
            totals[topLevelId] = (totals[topLevelId] ?: 0L) + allocated.getOrElse(index) { 0L }
        }
    }
    return totals.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { it.key to it.value }
}

private fun allocateHomeNet(shares: List<Long>, netTotal: Long): List<Long> {
    if (shares.isEmpty()) return emptyList()
    val shareTotal = shares.sum()
    if (shareTotal <= 0L) return shares.map { 0L }
    if (shares.size == 1) return listOf(netTotal)
    val allocated = shares.map { share ->
        java.math.BigDecimal(share).multiply(java.math.BigDecimal(netTotal))
            .divide(java.math.BigDecimal(shareTotal), 0, java.math.RoundingMode.DOWN)
            .toLong()
    }.toMutableList()
    var remainder = netTotal - allocated.sum()
    var index = allocated.lastIndex
    while (remainder > 0 && index >= 0) {
        allocated[index] += 1
        remainder--
        index--
    }
    return allocated
}

@Composable
private fun SummaryMetricLine(label: String, value: String) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.muted, modifier = Modifier.width(52.dp))
        Text(
            value,
            style = MochiType.subMoney.copy(fontSize = 15.sp),
            color = tones.ink,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SoftArcMark(
    modifier: Modifier = Modifier,
    color: Color = LocalTones.current.pine,
    strokeRatio: Float = .085f,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * .12f, h * .74f)
            cubicTo(w * .16f, h * .38f, w * .27f, h * .24f, w * .39f, h * .40f)
            cubicTo(w * .46f, h * .50f, w * .47f, h * .63f, w * .50f, h * .65f)
            cubicTo(w * .55f, h * .37f, w * .66f, h * .22f, w * .77f, h * .38f)
            cubicTo(w * .87f, h * .51f, w * .86f, h * .65f, w * .88f, h * .75f)
        }
        drawPath(path, color, style = Stroke(width = size.minDimension * strokeRatio, cap = StrokeCap.Round))
    }
}

private fun dueLabel(date: LocalDate): String {
    val today = LocalDate.now()
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, date)
    return when {
        days == 0L -> "今天到期"
        days == 1L -> "明天到期"
        days < 0 -> "已过期 ${-days} 天"
        else -> "${date.monthValue}月${date.dayOfMonth}日"
    }
}
