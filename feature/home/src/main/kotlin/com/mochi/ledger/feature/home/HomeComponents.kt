package com.mochi.ledger.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.data.MonthTotals
import com.mochi.ledger.data.UpcomingBill
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.absoluteValue

@Composable
internal fun HomeTopBar(
    ledgerName: String?,
    maskAmounts: Boolean,
    quickMenuExpanded: Boolean,
    onOpenLedgerPicker: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleMaskAmounts: () -> Unit,
    onToggleQuickMenu: (Boolean) -> Unit,
    onOpenImport: () -> Unit,
    onCreateLedgerClick: () -> Unit,
) {
    val tones = LocalTones.current
    val searchDesc = stringResource(R.string.home_search_bills)
    val maskDesc = stringResource(if (maskAmounts) R.string.home_show_amounts else R.string.home_hide_amounts)
    val moreDesc = stringResource(R.string.home_more)
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoftArcMark(Modifier.size(24.dp), tones.pine, strokeRatio = .10f)
        Spacer(Modifier.width(9.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenLedgerPicker)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                ledgerName ?: stringResource(R.string.home_select_ledger),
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
                .clickable(onClick = onOpenSearch)
                .semantics { contentDescription = searchDesc },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph("search", tones.inkSoft, Modifier.size(18.dp), strokeWidthDp = 1.75f)
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleMaskAmounts)
                .semantics { contentDescription = maskDesc },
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
                    .clickable { onToggleQuickMenu(true) }
                    .semantics { contentDescription = moreDesc },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("more", tones.inkSoft, Modifier.size(19.dp), strokeWidthDp = 1.65f)
            }
            DropdownMenu(
                expanded = quickMenuExpanded,
                onDismissRequest = { onToggleQuickMenu(false) },
                containerColor = tones.card,
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_import_bills), style = MochiType.body) },
                    onClick = { onToggleQuickMenu(false); onOpenImport() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_create_ledger), style = MochiType.body) },
                    onClick = { onToggleQuickMenu(false); onCreateLedgerClick() },
                )
            }
        }
    }
}

@Composable
internal fun HomeSummaryCard(
    state: HomeUiState,
    isCurrentBillingMonth: Boolean,
    cycleStart: LocalDate,
    cycleEnd: LocalDate,
    chartEnd: LocalDate,
    elapsedDays: Int,
    onOpenBudget: () -> Unit,
) {
    val tones = LocalTones.current
    val totals = state.totals
    val heroRefundDeducted = (totals.expenseMinor - totals.effectiveExpenseMinor).coerceAtLeast(0L)
    MochiCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isCurrentBillingMonth) stringResource(R.string.home_expense_current_month)
                else stringResource(R.string.home_expense_month_format, state.month.monthValue),
                style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = tones.inkSoft,
            )
            if (state.monthEntriesLoaded && heroRefundDeducted > 0L) {
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.home_net_refund_badge_format, Money.formatMinor(heroRefundDeducted)),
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
                    if (state.monthEntriesLoaded) {
                        Text("¥", style = MochiType.heroSymbol.copy(fontSize = 19.sp), color = tones.pineDeep)
                    }
                    Spacer(Modifier.width(3.dp))
                    Text(
                        if (!state.monthEntriesLoaded) "—"
                        else Money.formatMinor(totals.effectiveExpenseMinor, withSymbol = false),
                        style = MochiType.heroMoney.copy(fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-1.4).sp),
                        color = tones.pineDeep,
                        maxLines = 1,
                    )
                }
                Text(
                    monthProgressLabel(cycleStart, cycleEnd, elapsedDays, isCurrentBillingMonth),
                    style = MochiType.small.copy(fontSize = 11.5.sp),
                    color = tones.muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            if (state.weekEntries.isNotEmpty()) {
                val sparkLabel = if (isCurrentBillingMonth) {
                    stringResource(R.string.home_recent_7_days)
                } else {
                    stringResource(R.string.home_before_7_days_format, cycleEnd.monthValue, cycleEnd.dayOfMonth)
                }
                WeekSparkline(entries = state.weekEntries, endDate = chartEnd, label = sparkLabel)
            }
        }
        Spacer(Modifier.height(14.dp))
        HomeSummaryMetrics(monthEntriesLoaded = state.monthEntriesLoaded, totals = totals, elapsedDays = elapsedDays)
        HomeBudgetBar(
            monthlyBudgetMinor = state.monthlyBudgetMinor,
            monthEntries = state.monthEntries,
            budgetExcludedIds = state.budgetExcludedIds,
            effectiveExpenseMinor = totals.effectiveExpenseMinor,
            onOpenBudget = onOpenBudget,
        )
    }
}

@Composable
private fun HomeSummaryMetrics(
    monthEntriesLoaded: Boolean,
    totals: MonthTotals,
    elapsedDays: Int,
) {
    val tones = LocalTones.current
    val dailyAvg = Money.formatMinor(totals.effectiveExpenseMinor / elapsedDays.coerceAtLeast(1))
    val incomeText = Money.formatMinor(totals.incomeMinor)
    val netText = Money.formatMinor(totals.netMinor)
    if (!monthEntriesLoaded) {
        Text(stringResource(R.string.home_loading_month_summary), style = MochiType.small, color = tones.muted)
    } else if (LocalDensity.current.fontScale >= 1.3f) {
        Column {
            SummaryMetricLine(stringResource(R.string.home_metric_income), incomeText)
            Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
            SummaryMetricLine(stringResource(R.string.home_metric_net), netText)
            Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
            SummaryMetricLine(stringResource(R.string.home_metric_daily_avg), dailyAvg)
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SummaryMetric(stringResource(R.string.home_metric_income), incomeText, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(30.dp).background(tones.line))
            SummaryMetric(stringResource(R.string.home_metric_net), netText, Modifier.weight(1f).padding(start = 14.dp))
            Box(Modifier.width(1.dp).height(30.dp).background(tones.line))
            SummaryMetric(stringResource(R.string.home_metric_daily_avg), dailyAvg, Modifier.weight(1f).padding(start = 14.dp))
        }
    }
}

@Composable
private fun HomeBudgetBar(
    monthlyBudgetMinor: Long?,
    monthEntries: List<EntryEntity>,
    budgetExcludedIds: Set<String>,
    effectiveExpenseMinor: Long,
    onOpenBudget: () -> Unit,
) {
    val tones = LocalTones.current
    val budgetMinor = monthlyBudgetMinor?.takeIf { it > 0L }
    if (budgetMinor == null && monthEntries.isEmpty()) return
    Spacer(Modifier.height(14.dp))
    HorizontalDivider(color = tones.line.copy(alpha = .55f), thickness = 1.dp)
    Spacer(Modifier.height(12.dp))
    if (budgetMinor != null) {
        val budgetSpentMinor = remember(monthEntries, budgetExcludedIds, effectiveExpenseMinor) {
            if (budgetExcludedIds.isEmpty()) effectiveExpenseMinor
            else {
                val includedExpenseIds = monthEntries.asSequence()
                    .filter { it.type == EntryType.EXPENSE && it.id !in budgetExcludedIds }
                    .map { it.id }.toSet()
                val gross = monthEntries.asSequence().filter { it.id in includedExpenseIds }.sumOf { it.amountMinor }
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
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenBudget).padding(vertical = 2.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.home_budget_format, Money.formatMinor(budgetMinor)),
                    style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                    color = tones.inkSoft,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (remaining >= 0L) stringResource(R.string.home_budget_remaining_format, Money.formatMinor(remaining))
                    else stringResource(R.string.home_budget_over_format, Money.formatMinor(-remaining)),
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
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenBudget).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.home_set_month_budget),
                style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = tones.inkSoft,
                modifier = Modifier.weight(1f),
            )
            MochiGlyph("chevron-right", tones.muted, Modifier.size(12.dp), 1.8f)
        }
    }
}

@Composable
internal fun HomeQuickEntryRow(
    quick: String,
    quickHint: String,
    onQuickChange: (String) -> Unit,
    onSubmitQuick: () -> Unit,
    onOpenImport: () -> Unit,
) {
    val tones = LocalTones.current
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
                            if (LocalDensity.current.fontScale >= 1.3f) stringResource(R.string.home_quick_input_short)
                            else stringResource(R.string.home_quick_input_hint),
                            style = MochiType.small.copy(fontSize = 12.sp),
                            color = tones.muted,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = quick,
                        onValueChange = onQuickChange,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onSubmitQuick() }),
                        textStyle = MochiType.body.copy(fontSize = 13.sp, color = tones.ink),
                        cursorBrush = SolidColor(tones.pine),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (quick.isNotBlank()) {
                    Text(
                        stringResource(R.string.home_quick_prefill),
                        style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.pine,
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(onClick = onSubmitQuick)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }
            Text(
                stringResource(R.string.home_import_bills),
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
            Text(
                quickHint,
                style = MochiType.small.copy(fontSize = 10.5.sp),
                color = tones.coral,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            )
        }
    }
}

@Composable
internal fun HomeSavedDraftCard(
    draftLedgerId: String,
    draft: QuickDraft,
    selectedLedgerId: String?,
    draftLedger: LedgerEntity?,
    onResume: () -> Unit,
    onSwitchLedger: () -> Unit,
    onDiscard: () -> Unit,
) {
    val tones = LocalTones.current
    val belongsToCurrentLedger = draftLedgerId == selectedLedgerId
    val unavailableLedger = stringResource(R.string.home_draft_unavailable_ledger)
    val noAmount = stringResource(R.string.home_draft_no_amount)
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
                stringResource(
                    if (belongsToCurrentLedger) R.string.home_draft_current_title else R.string.home_draft_other_title,
                ),
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = tones.ink,
            )
            Text(
                buildString {
                    if (!belongsToCurrentLedger) append("${draftLedger?.name ?: unavailableLedger} · ")
                    append(if (draft.amountText.isBlank()) noAmount else "¥${draft.amountText}")
                    if (draft.merchant.isNotBlank()) append(" · ${draft.merchant}")
                },
                style = MochiType.note.copy(fontSize = 10.sp),
                color = tones.muted,
            )
        }
        Text(
            stringResource(if (belongsToCurrentLedger) R.string.home_draft_continue else R.string.home_draft_switch_ledger),
            style = MochiType.small.copy(fontSize = 11.sp),
            color = if (belongsToCurrentLedger || draftLedger != null) tones.pine else tones.muted,
            modifier = Modifier
                .clickable(enabled = belongsToCurrentLedger || draftLedger != null) {
                    if (belongsToCurrentLedger) onResume() else if (draftLedger != null) onSwitchLedger()
                }
                .padding(7.dp),
        )
        Text(
            stringResource(R.string.home_draft_discard),
            style = MochiType.note.copy(fontSize = 10.sp),
            color = tones.muted,
            modifier = Modifier.clickable(onClick = onDiscard).padding(horizontal = 8.dp, vertical = 15.dp),
        )
    }
}

@Composable
internal fun WeekSparkline(entries: List<EntryEntity>, endDate: LocalDate, label: String) {
    val tones = LocalTones.current
    val sparkCd = stringResource(R.string.home_week_sparkline_cd)
    val days = remember(entries, endDate) {
        val zone = ZoneId.systemDefault()
        val range = endDate.minusDays(6)..endDate
        val entriesByDay = entries.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
            .filterKeys { it in range }
        val inRange = entriesByDay.values.flatten()
        val credit = StatsEngine.linkedRefundCreditFor(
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
        modifier = Modifier.width(112.dp).semantics { contentDescription = sparkCd },
        horizontalAlignment = Alignment.End,
    ) {
        Text(
            "$label ${Money.formatMinor(days.sumOf { it.second })}",
            style = MochiType.small.copy(fontSize = 10.sp),
            color = tones.muted,
            maxLines = 1,
        )
        Canvas(Modifier.fillMaxWidth().height(34.dp).padding(top = 5.dp)) {
            val maxValue = days.maxOfOrNull { it.second.absoluteValue }?.coerceAtLeast(1L) ?: 1L
            val barWidth = size.width / 11f
            val gap = (size.width - barWidth * days.size) / (days.size - 1).coerceAtLeast(1)
            val hasRefundDays = days.any { it.second < 0L }
            val baseY = if (hasRefundDays) size.height * .68f else size.height - 1.dp.toPx()
            drawLine(tones.line, Offset(0f, baseY), Offset(size.width, baseY), strokeWidth = 1.dp.toPx())
            days.forEachIndexed { index, (_, amount) ->
                val room = if (amount < 0L) size.height - baseY - 1.dp.toPx() else baseY - 1.dp.toPx()
                val height = if (amount == 0L) 2.dp.toPx() else {
                    (room * amount.absoluteValue.toFloat() / maxValue.toFloat())
                        .coerceIn(3.dp.toPx(), room.coerceAtLeast(3.dp.toPx()))
                }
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

@Composable
internal fun HomeCategorySummary(
    totals: List<Pair<String?, Long>>,
    categoryById: Map<String, CategoryEntity>,
    totalMinor: Long,
    month: YearMonth,
    isCurrentMonth: Boolean,
    onOpenStats: () -> Unit,
) {
    val tones = LocalTones.current
    MochiCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isCurrentMonth) stringResource(R.string.home_category_current_month)
                else stringResource(R.string.home_category_month_format, month.monthValue),
                style = MochiType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = tones.ink,
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.clip(RoundedCornerShape(7.dp))
                    .clickable(onClick = onOpenStats)
                    .padding(start = 7.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.home_full_analysis), style = MochiType.small.copy(fontSize = 11.sp), color = tones.pine)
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
                    category?.name ?: stringResource(R.string.home_uncategorized),
                    style = MochiType.small.copy(fontSize = 11.5.sp),
                    color = tones.inkSoft,
                    maxLines = 1,
                    modifier = Modifier.width(68.dp),
                )
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(4.dp)).background(tones.soft)) {
                    if (share > 0f) {
                        Box(Modifier.fillMaxWidth(share).height(5.dp).clip(RoundedCornerShape(4.dp)).background(tone.fg.copy(alpha = .78f)))
                    }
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
internal fun HomeUpcomingRecurringCard(
    upcoming: List<UpcomingBill>,
    accountNameById: Map<String, String>,
    onOpenRecurring: () -> Unit,
) {
    val tones = LocalTones.current
    val first = upcoming.first()
    val total = upcoming.sumOf { it.rule.amountMinor }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tones.soft)
            .clickable(onClick = onOpenRecurring)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.home_recurring_summary_format, upcoming.size, Money.formatMinor(total)),
                style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                color = tones.ink,
                maxLines = 1,
            )
            Text(
                "${first.rule.name} · ${dueLabel(first.dueDate)}${first.rule.accountId?.let { " · ${accountNameById[it]}" } ?: ""}",
                style = MochiType.small.copy(fontSize = 10.sp),
                color = tones.muted,
                maxLines = 1,
            )
        }
        MochiGlyph("chevron-right", tones.muted, Modifier.size(15.dp), 1.8f)
    }
}

@Composable
private fun monthProgressLabel(
    cycleStart: LocalDate,
    cycleEnd: LocalDate,
    elapsedDays: Int,
    isCurrentCycle: Boolean,
): String {
    val totalDays = ChronoUnit.DAYS.between(cycleStart, cycleEnd).toInt() + 1
    return when {
        isCurrentCycle -> {
            val remaining = (totalDays - elapsedDays).coerceAtLeast(0)
            if (remaining == 0) stringResource(R.string.home_cycle_last_day)
            else stringResource(R.string.home_cycle_remaining_days_format, remaining)
        }
        LocalDate.now().isAfter(cycleEnd) -> stringResource(R.string.home_cycle_full_period_format, totalDays)
        else -> stringResource(R.string.home_cycle_total_days_format, totalDays)
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    Column(modifier) {
        Text(label, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.muted)
        Text(value, style = MochiType.subMoney.copy(fontSize = 15.sp), color = tones.ink, maxLines = 1)
    }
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

@Composable
private fun dueLabel(date: LocalDate): String {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), date)
    return when {
        days == 0L -> stringResource(R.string.home_due_today)
        days == 1L -> stringResource(R.string.home_due_tomorrow)
        days < 0 -> stringResource(R.string.home_due_overdue_format, -days)
        else -> stringResource(R.string.home_due_date_format, date.monthValue, date.dayOfMonth)
    }
}

internal fun homeExpenseCategoryTotals(
    entries: List<EntryEntity>,
    categories: Map<String, CategoryEntity>,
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
        BigDecimal(share).multiply(BigDecimal(netTotal))
            .divide(BigDecimal(shareTotal), 0, RoundingMode.DOWN)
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
