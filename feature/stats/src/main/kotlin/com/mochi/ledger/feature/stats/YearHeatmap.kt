package com.mochi.ledger.feature.stats

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val YearTitleStyle = MochiType.section.copy(fontFamily = MochiType.Sans, fontWeight = FontWeight.SemiBold)
private val YearNoteStyle = MochiType.note.copy(fontFamily = MochiType.Sans, fontStyle = FontStyle.Normal, fontSize = 11.5.sp)

data class YearDay(
    val date: LocalDate,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val count: Int,
    val level: Int,
    val future: Boolean,
)

data class YearStats(
    val expenseMinor: Long,
    val incomeMinor: Long,
    val activeDays: Int,
    val maxDayExpense: Long,
    val maxDay: LocalDate?,
    val longestStreak: Int,
    val averagePerActiveDay: Long,
    val averagePerCalendarDay: Long,
)

fun buildYearDays(entries: List<EntryEntity>, year: Int, zone: ZoneId = ZoneId.systemDefault()): List<YearDay> {
    val start = LocalDate.of(year, 1, 1)
    val end = LocalDate.of(year, 12, 31)
    val today = LocalDate.now(zone)
    val byDate = entries.groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
    // 年度同样按「本期退款 + 本期原支出」冲减，图表与明细保持同一口径。
    val credit = com.mochi.ledger.domain.StatsEngine.linkedRefundCreditFor(
        expenses = entries.filter { it.type == EntryType.EXPENSE },
        refunds = entries.filter { it.type == EntryType.REFUND },
    )
    val raw = generateSequence(start) { it.plusDays(1) }
        .takeWhile { !it.isAfter(end) }
        .map { date ->
            val dayEntries = byDate[date].orEmpty()
            YearDay(
                date = date,
                expenseMinor = dayEntries.filter { it.type == EntryType.EXPENSE }
                    .sumOf { (it.amountMinor - (credit[it.id] ?: 0)).coerceAtLeast(0) },
                incomeMinor = dayEntries.filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor },
                count = dayEntries.count { it.type == EntryType.EXPENSE || it.type == EntryType.INCOME },
                level = 0,
                future = date.isAfter(today),
            )
        }
        .toList()
    val max = raw.filterNot { it.future }.maxOfOrNull { it.expenseMinor } ?: 0L
    return raw.map { day ->
        val level = when {
            day.expenseMinor <= 0L || max <= 0L -> 0
            day.expenseMinor * 4 <= max -> 1
            day.expenseMinor * 2 <= max -> 2
            day.expenseMinor * 4 <= max * 3 -> 3
            else -> 4
        }
        day.copy(level = level)
    }
}

fun buildYearStats(days: List<YearDay>): YearStats {
    val elapsed = days.filterNot { it.future }
    val expense = elapsed.sumOf { it.expenseMinor }
    val income = elapsed.sumOf { it.incomeMinor }
    val active = elapsed.filter { it.count > 0 }
    val maxDay = active.maxByOrNull { it.expenseMinor }
    var streak = 0
    var longest = 0
    elapsed.forEach { day ->
        if (day.count > 0) {
            streak++
            if (streak > longest) longest = streak
        } else {
            streak = 0
        }
    }
    return YearStats(
        expenseMinor = expense,
        incomeMinor = income,
        activeDays = active.size,
        maxDayExpense = maxDay?.expenseMinor ?: 0L,
        maxDay = maxDay?.takeIf { it.expenseMinor > 0 }?.date,
        longestStreak = longest,
        averagePerActiveDay = if (active.isEmpty()) 0 else expense / active.size,
        averagePerCalendarDay = if (elapsed.isEmpty()) 0 else expense / elapsed.size,
    )
}

private fun resolveDefaultYearMonth(days: List<YearDay>, year: Int, currentMonth: YearMonth): Int {
    val latestDate = days.lastOrNull { !it.future && it.count > 0 }?.date
    return latestDate?.monthValue ?: if (year == currentMonth.year) currentMonth.monthValue else 1
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YearHeatmapCard(
    entries: List<EntryEntity>,
    categories: List<CategoryEntity>,
    year: Int,
    onYearChange: (Int) -> Unit,
    onDrill: (LocalDate, LocalDate) -> Unit,
    filterSummary: String = "",
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val zone = ZoneId.systemDefault()
    val currentMonth = YearMonth.now(zone)
    val days = remember(entries, year) { buildYearDays(entries, year, zone) }
    val stats = remember(days) { buildYearStats(days) }
    val credit = remember(entries) {
        com.mochi.ledger.domain.StatsEngine.linkedRefundCreditFor(
            expenses = entries.filter { it.type == EntryType.EXPENSE },
            refunds = entries.filter { it.type == EntryType.REFUND },
        )
    }
    var selectedMonthNumber by rememberSaveable(year) { mutableStateOf<Int?>(null) }
    val month = YearMonth.of(year, selectedMonthNumber ?: resolveDefaultYearMonth(days, year, currentMonth))
    val monthDays = remember(days, month) { days.filter { it.date.monthValue == month.monthValue } }
    var selectedDateText by rememberSaveable(year) { mutableStateOf<String?>(null) }
    val selectedDate = selectedDateText?.let(LocalDate::parse) ?: monthDays.lastOrNull { !it.future && it.count > 0 }?.date
    val monthRequester = remember { BringIntoViewRequester() }
    val dayRequester = remember { BringIntoViewRequester() }
    var revealDay by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(selectedDate, revealDay) {
        if (revealDay) {
            dayRequester.bringIntoView()
            revealDay = false
        }
    }
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val selectedEntries = remember(entries, selectedDate) {
        entries.filter { selectedDate != null && Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() == selectedDate }
    }

    BoxWithConstraints(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val compact = maxWidth < 354.dp || largeText
        val dayColumns = if (maxWidth < 270.dp || largeText) 4 else 5
        val annualCellSize = ((maxWidth - 81.dp) / 31).coerceIn(8.dp, 14.dp)
        Column {
            YearHeatmapHeader(year, currentMonth.year, largeText, filterSummary, stats, onYearChange)
            Spacer(Modifier.height(10.dp))
            if (compact) {
                YearHeatmapCompactBody(
                    days, monthDays, month, currentMonth, dayColumns, largeText, selectedDate, monthRequester,
                    onSelectMonth = { newMonth ->
                        selectedMonthNumber = newMonth.monthValue
                        selectedDateText = null
                        scope.launch { monthRequester.bringIntoView() }
                    },
                    onSelectDay = { date ->
                        selectedDateText = date.toString()
                        revealDay = true
                    },
                    onDrill = onDrill,
                )
            } else {
                YearGrid(days, selectedDate, tones, annualCellSize) { date ->
                    selectedMonthNumber = date.monthValue
                    selectedDateText = date.toString()
                }
                Spacer(Modifier.height(6.dp))
                HeatLegend(showMonthLabel = true)
                Spacer(Modifier.height(6.dp))
                MonthBars(days, tones) { chosenMonth ->
                    onDrill(chosenMonth.atDay(1), chosenMonth.atEndOfMonth())
                }
            }

            val day = selectedDate?.let { date -> days.firstOrNull { it.date == date } }
            if (day != null) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.bringIntoViewRequester(dayRequester)) {
                    DayPanel(day, selectedEntries, credit, categoryById, onDrill)
                }
            }
            HorizontalDivider(Modifier.padding(top = 12.dp), color = tones.line.copy(alpha = .8f))
        }
    }
}

@Composable
private fun YearHeatmapHeader(
    year: Int,
    currentYear: Int,
    largeText: Boolean,
    filterSummary: String,
    stats: YearStats,
    onYearChange: (Int) -> Unit,
) {
    val tones = LocalTones.current
    if (largeText) Text("年度热力图", style = YearTitleStyle, color = tones.ink)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!largeText) Text("年度热力图", style = YearTitleStyle, color = tones.ink, modifier = Modifier.weight(1f))
        else Spacer(Modifier.weight(1f))
        YearArrow("chevron-left", "上一年") { onYearChange(year - 1) }
        Spacer(Modifier.width(6.dp))
        Text("$year", style = MochiType.subMoney.copy(fontSize = 15.sp, fontFamily = MochiType.Sans), color = tones.ink)
        Spacer(Modifier.width(6.dp))
        YearArrow("chevron-right", "下一年", enabled = year < currentYear) { onYearChange(year + 1) }
        if (largeText) Spacer(Modifier.weight(1f))
    }
    if (filterSummary.isNotBlank()) {
        Text(
            "已继承统计筛选：$filterSummary",
            style = MochiType.small.copy(fontSize = 10.sp),
            color = tones.pine,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        YearMetric("年度支出", Money.formatMinor(stats.expenseMinor), Modifier.weight(1f))
        YearMetric("年度收入", Money.formatMinor(stats.incomeMinor), Modifier.weight(1f))
    }
    Spacer(Modifier.height(7.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        YearMetric("记账天数", "${stats.activeDays} 天", Modifier.weight(1f))
        YearMetric("最长连续", "${stats.longestStreak} 天", Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    Text(
        buildString {
            append("自然日日均 ${Money.formatMinor(stats.averagePerCalendarDay)}")
            append(" · 记账日日均 ${Money.formatMinor(stats.averagePerActiveDay)}")
            stats.maxDay?.let { append("\n最大单日 ${Money.formatMinor(stats.maxDayExpense)} · ${it.monthValue}月${it.dayOfMonth}日") }
        },
        style = MochiType.small.copy(fontSize = 10.5.sp),
        color = tones.muted,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YearHeatmapCompactBody(
    days: List<YearDay>,
    monthDays: List<YearDay>,
    month: YearMonth,
    currentMonth: YearMonth,
    dayColumns: Int,
    largeText: Boolean,
    selectedDate: LocalDate?,
    monthRequester: BringIntoViewRequester,
    onSelectMonth: (YearMonth) -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onDrill: (LocalDate, LocalDate) -> Unit,
) {
    val tones = LocalTones.current
    CompactMonthOverview(days, month, currentMonth, if (largeText) 3 else 4, onSelectMonth)
    Spacer(Modifier.height(14.dp))
    Text("${month.monthValue} 月每日支出", style = YearTitleStyle, color = tones.ink, modifier = Modifier.bringIntoViewRequester(monthRequester))
    Spacer(Modifier.height(5.dp))
    HeatLegend()
    Spacer(Modifier.height(8.dp))
    CompactDayGrid(monthDays, selectedDate, dayColumns, onSelectDay)
    Spacer(Modifier.height(8.dp))
    MochiButton("查看本月流水", { onDrill(month.atDay(1), month.atEndOfMonth()) }, primary = false)
}

@Composable
private fun YearArrow(key: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val tones = LocalTones.current
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled) { onClick() }
            .semantics { contentDescription = label; if (!enabled) disabled() },
        contentAlignment = Alignment.Center,
    ) {
        MochiGlyph(key, if (enabled) tones.inkSoft else tones.muted.copy(alpha = .5f), Modifier.size(16.dp), strokeWidthDp = 1.6f)
    }
}

@Composable
private fun YearMetric(label: String, value: String, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    Column(modifier = modifier.semantics(mergeDescendants = true) { }.padding(horizontal = 4.dp, vertical = 4.dp)) {
        Text(label, style = MochiType.small.copy(fontSize = 9.5.sp), color = tones.muted)
        Text(
            value,
            style = MochiType.subMoney.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = MochiType.Sans),
            color = tones.ink,
        )
    }
}

private fun heatColor(level: Int, tones: MochiTones): Color = when (level) {
    0 -> tones.soft
    1 -> tones.pineSoft
    2 -> Color(0xFFB8CBBD)
    3 -> Color(0xFF789A85)
    else -> tones.pine
}

@Composable
private fun HeatLegend(showMonthLabel: Boolean = false) {
    val tones = LocalTones.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("支出少", style = YearNoteStyle, color = tones.muted)
        Spacer(Modifier.width(5.dp))
        for (level in 0..4) {
            Box(Modifier.padding(horizontal = 2.dp).size(8.dp).clip(RoundedCornerShape(2.dp)).background(heatColor(level, tones)))
        }
        Spacer(Modifier.width(5.dp))
        Text("多", style = YearNoteStyle, color = tones.muted)
        if (showMonthLabel) {
            Spacer(Modifier.weight(1f))
            Text("月支出", style = YearNoteStyle, color = tones.muted)
        }
    }
}

@Composable
private fun CompactMonthOverview(
    days: List<YearDay>,
    month: YearMonth,
    currentMonth: YearMonth,
    columns: Int,
    onSelect: (YearMonth) -> Unit,
) {
    val tones = LocalTones.current
    val totals = remember(days) {
        days.filterNot { it.future }.groupBy { it.date.monthValue }
            .mapValues { (_, dates) -> dates.sumOf { it.expenseMinor } }
    }
    val maximum = totals.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Text("各月支出", style = YearTitleStyle, color = tones.ink)
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in (1..12).toList().chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { number ->
                    val item = YearMonth.of(month.year, number)
                    val enabled = item <= currentMonth
                    val active = item == month
                    val amount = totals[number] ?: 0L
                    val shape = RoundedCornerShape(9.dp)
                    Column(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                            .background(if (active) tones.pineSoft else tones.soft.copy(alpha = if (enabled) 1f else .45f))
                            .then(if (active) Modifier.border(1.dp, tones.pine, shape) else Modifier)
                            .clickable(enabled = enabled, role = Role.Button) { onSelect(item) }
                            .testTag("year_month_$number")
                            .semantics {
                                contentDescription = if (enabled) "${number}月支出 ${Money.formatMinor(amount)}" else "${number}月，未来月份"
                                selected = active
                            }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                    ) {
                        Text(
                            "${number}月",
                            style = YearNoteStyle.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (active) tones.pineDeep else if (enabled) tones.inkSoft else tones.muted.copy(alpha = .6f),
                        )
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(tones.line)) {
                            if (amount > 0L) {
                                val barFraction = (amount.toFloat() / maximum).coerceIn(.08f, 1f)
                                Box(Modifier.fillMaxWidth(barFraction).height(3.dp).background(tones.pine))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactDayGrid(days: List<YearDay>, selectedDate: LocalDate?, columns: Int, onSelect: (LocalDate) -> Unit) {
    val tones = LocalTones.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        days.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { day ->
                    val active = day.date == selectedDate
                    val shape = RoundedCornerShape(8.dp)
                    val foreground = when {
                        day.future -> tones.muted.copy(alpha = .6f)
                        day.level == 4 -> tones.card
                        day.level == 2 || day.level == 3 -> Color(0xFF202B24)
                        else -> tones.ink
                    }
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                            .background(if (day.future) tones.soft.copy(alpha = .35f) else heatColor(day.level, tones))
                            .then(if (active) Modifier.border(2.dp, tones.coral, shape) else Modifier)
                            .clickable(enabled = !day.future, role = Role.Button) { onSelect(day.date) }
                            .testTag("year_day_${day.date}")
                            .semantics {
                                contentDescription = dayDescription(day)
                                selected = active
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${day.date.dayOfMonth}日",
                            style = YearNoteStyle.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                            color = foreground,
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun dayDescription(day: YearDay): String = buildString {
    append("${day.date.year}年${day.date.monthValue}月${day.date.dayOfMonth}日")
    if (day.future) append("，未来日期，不可查看")
    else append("，支出 ${Money.formatMinor(day.expenseMinor)}，收入 ${Money.formatMinor(day.incomeMinor)}，${day.count} 笔")
}

@Composable
private fun YearGrid(
    days: List<YearDay>,
    selected: LocalDate?,
    tones: MochiTones,
    cellSize: Dp,
    onSelect: (LocalDate) -> Unit,
) {
    val byMonth = remember(days) { days.groupBy { it.date.monthValue } }
    val dateSize = if (cellSize >= 12.dp) 9.sp else 6.5.sp
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("日", style = MochiType.small.copy(fontSize = dateSize), color = tones.muted, modifier = Modifier.width(36.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                for (dayOfMonth in 1..31) {
                    Box(Modifier.size(cellSize), contentAlignment = Alignment.Center) {
                        if (dayOfMonth in setOf(1, 7, 14, 21, 28)) {
                            Text("$dayOfMonth", style = MochiType.small.copy(fontSize = dateSize), color = tones.muted, maxLines = 1)
                        }
                    }
                }
            }
        }
        for (month in 1..12) {
            val monthDays = byMonth[month].orEmpty()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${month}月",
                    style = MochiType.small.copy(fontSize = 8.5.sp),
                    color = tones.muted,
                    modifier = Modifier.width(36.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                    for (dayOfMonth in 1..31) {
                        val day = monthDays.firstOrNull { it.date.dayOfMonth == dayOfMonth }
                        val color = if (day == null || day.future) Color.Transparent else heatColor(day.level, tones)
                        val isSelected = day != null && selected == day.date
                        Box(
                            Modifier
                                .size(cellSize)
                                .clip(RoundedCornerShape(2.dp))
                                .background(color)
                                .then(
                                    if (day != null && !day.future) Modifier.clickable { onSelect(day.date) } else Modifier,
                                )
                                .then(if (isSelected) Modifier.border(1.5.dp, tones.coral, RoundedCornerShape(2.dp)) else Modifier)
                                .then(
                                    if (day == null) Modifier else Modifier.semantics {
                                        contentDescription = dayDescription(day)
                                        role = Role.Button
                                        this.selected = isSelected
                                        if (day.future) disabled()
                                    },
                                ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthBars(days: List<YearDay>, tones: MochiTones, onOpenMonth: (YearMonth) -> Unit) {
    val byMonth = remember(days) { days.groupBy { it.date.monthValue } }
    val totals = (1..12).map { month -> byMonth[month].orEmpty().filterNot { it.future }.sumOf { it.expenseMinor } }
    val max = totals.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val currentMonth = YearMonth.now()
    Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        totals.forEachIndexed { index, total ->
            val month = YearMonth.of(days.firstOrNull()?.date?.year ?: LocalDate.now().year, index + 1)
            val enabled = month <= currentMonth
            Column(
                modifier = Modifier.weight(1f).clickable(enabled = enabled) { onOpenMonth(month) }
                    .semantics { contentDescription = "${month.monthValue}月支出"; if (!enabled) disabled() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((6 + 30 * (total.toFloat() / max)).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (!enabled) tones.soft.copy(alpha = .45f) else if (total > 0) tones.pine else tones.soft),
                )
                Text(
                    "${index + 1}",
                    style = MochiType.small.copy(fontSize = 7.5.sp),
                    color = if (enabled) tones.muted else tones.muted.copy(alpha = .5f),
                )
            }
        }
    }
}

@Composable
private fun DayPanel(
    day: YearDay,
    entries: List<EntryEntity>,
    credit: Map<String, Long>,
    categoryById: Map<String, CategoryEntity>,
    onDrill: (LocalDate, LocalDate) -> Unit,
) {
    val tones = LocalTones.current
    fun netMinor(entry: EntryEntity): Long =
        (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
    val expenses = entries.filter { it.type == EntryType.EXPENSE && netMinor(it) > 0 }
    val categories = expenses.groupBy { it.categoryId }
        .map { (id, list) -> (categoryById[id]?.name ?: "未分类") to list.sumOf { netMinor(it) } }
        .sortedByDescending { it.second }
        .take(3)
    val merchants = expenses.filter { it.merchant.isNotBlank() }
        .groupBy { it.merchant }
        .map { (name, list) -> name to list.sumOf { netMinor(it) } }
        .sortedByDescending { it.second }
        .take(3)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tones.soft)
            .padding(12.dp),
    ) {
        val summary: @Composable () -> Unit = {
            Text(
                "${day.date.monthValue}月${day.date.dayOfMonth}日 · ${weekday(day.date)}",
                style = MochiType.body.copy(fontWeight = FontWeight.SemiBold),
                color = tones.ink,
            )
            Text(
                "支出 ${Money.formatMinor(day.expenseMinor)} · 收入 ${Money.formatMinor(day.incomeMinor)} · ${day.count}\u00a0笔",
                style = MochiType.small.copy(fontSize = 10.5.sp),
                color = tones.muted,
            )
        }
        val openDay = { onDrill(day.date, day.date) }
        if (LocalDensity.current.fontScale >= 1.3f) {
            summary()
            Spacer(Modifier.height(6.dp))
            MochiButton("查看流水", openDay, primary = false)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { summary() }
                Spacer(Modifier.width(8.dp))
                MochiButton("查看流水", openDay, primary = false)
            }
        }
        if (categories.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("分类", style = MochiType.label, color = tones.muted)
            categories.forEach { (name, amount) ->
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.inkSoft, modifier = Modifier.weight(1f))
                    Text(Money.formatMinor(amount), style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.ink)
                }
            }
        }
        if (merchants.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("商户", style = MochiType.label, color = tones.muted)
            merchants.forEach { (name, amount) ->
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        style = MochiType.small.copy(fontSize = 10.5.sp),
                        color = tones.inkSoft,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(Money.formatMinor(amount), style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.ink)
                }
            }
        }
    }
}

private fun weekday(date: LocalDate): String =
    listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[date.dayOfWeek.value - 1]
