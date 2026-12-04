package com.mochi.ledger.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.domain.Granularity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.PacingPoint
import com.mochi.ledger.domain.QuarterlyRow
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.domain.TrendBucket
import com.mochi.ledger.domain.WeekdayWeekendStats
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

@Immutable
internal data class TrendCardModel(
    val data: StatsResult,
    val metric: StatsMetric,
    val trendMode: TrendViewMode,
    val comparePrevious: Boolean,
    val previousPoints: List<V22TrendPoint>,
    val pacingSeries: List<PacingPoint>,
    val selectedIndex: Int,
)

@Immutable
internal data class TrendCardActions(
    val onChangeTrendMode: (TrendViewMode) -> Unit,
    val onToggleCompare: () -> Unit,
    val onSelect: (Int) -> Unit,
    val onDrill: () -> Unit,
    val onAllEntries: () -> Unit,
)

@Composable
internal fun TrendCard(
    model: TrendCardModel,
    actions: TrendCardActions,
) {
    val cardTitle = resolveTrendCardTitle(model.data.granularity, model.metric, model.trendMode)
    val points = remember(model.data.buckets, model.data.granularity, model.metric) {
        model.data.buckets.map { bucket ->
            V22TrendPoint(
                label = bucket.label,
                startDate = bucket.start,
                endDateInclusive = bucketEnd(bucket, model.data.granularity),
                expenseMinor = bucket.expenseMinor,
                incomeMinor = bucket.incomeMinor,
                balanceMinor = bucket.incomeMinor - bucket.expenseMinor,
                entryCount = bucketCountForMetric(bucket, model.metric),
            )
        }
    }

    MochiCard {
        TrendCardHeader(
            cardTitle = cardTitle,
            trendMode = model.trendMode,
            comparePrevious = model.comparePrevious,
            onToggleCompare = actions.onToggleCompare,
            onAllEntries = actions.onAllEntries,
        )
        Spacer(Modifier.height(8.dp))
        TrendModeSelectorRow(
            selectedMode = model.trendMode,
            onChangeTrendMode = actions.onChangeTrendMode,
        )
        Spacer(Modifier.height(10.dp))
        TrendChartSection(model = model, points = points, onSelect = actions.onSelect)
        val bucket = model.data.buckets.getOrNull(model.selectedIndex)
        if (bucket != null) {
            Spacer(Modifier.height(10.dp))
            TrendSelectedBucketBanner(
                summaryText = buildTrendBucketSummary(model, bucket),
                onDrill = actions.onDrill,
            )
        }
    }
}

private fun bucketCountForMetric(bucket: TrendBucket, metric: StatsMetric): Int = when (metric) {
    StatsMetric.EXPENSE -> bucket.expenseCount
    StatsMetric.INCOME -> bucket.incomeCount
    StatsMetric.NET -> bucket.count
}

private fun bucketAmountForMetric(bucket: TrendBucket, metric: StatsMetric): Long = when (metric) {
    StatsMetric.EXPENSE -> bucket.expenseMinor
    StatsMetric.INCOME -> bucket.incomeMinor
    StatsMetric.NET -> bucket.incomeMinor - bucket.expenseMinor
}

private fun resolveTrendCardTitle(
    granularity: Granularity,
    metric: StatsMetric,
    trendMode: TrendViewMode,
): String {
    val prefix = when (granularity) {
        Granularity.DAY -> "每日"
        Granularity.WEEK -> "每周"
        Granularity.MONTH -> "每月"
    }
    val metricShort = when (metric) {
        StatsMetric.EXPENSE -> "支出"
        StatsMetric.INCOME -> "收入"
        StatsMetric.NET -> "结余"
    }
    return when (trendMode) {
        TrendViewMode.BAR -> "$prefix${metricShort}趋势"
        TrendViewMode.PACING -> "累计消费节奏"
        TrendViewMode.CASHFLOW -> "收支现金流对照"
    }
}

@Composable
private fun TrendCardHeader(
    cardTitle: String,
    trendMode: TrendViewMode,
    comparePrevious: Boolean,
    onToggleCompare: () -> Unit,
    onAllEntries: () -> Unit,
) {
    val tones = LocalTones.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    if (largeText) {
        Text(cardTitle, style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(4.dp))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!largeText) {
            Text(cardTitle, style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (trendMode == TrendViewMode.BAR) {
            Pill(
                text = "对比上期",
                selected = comparePrevious,
                onClick = onToggleCompare,
                small = true,
            )
            Spacer(Modifier.width(6.dp))
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onAllEntries)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("本期流水", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.pine)
            MochiGlyph("chevron-right", tones.pine, Modifier.size(12.dp), 1.9f)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendModeSelectorRow(
    selectedMode: TrendViewMode,
    onChangeTrendMode: (TrendViewMode) -> Unit,
) {
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val trendControls: @Composable () -> Unit = {
        TrendViewMode.entries.forEach { mode ->
            Pill(
                text = mode.label,
                selected = selectedMode == mode,
                onClick = { onChangeTrendMode(mode) },
                small = true,
            )
        }
    }
    if (largeText) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { trendControls() }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { trendControls() }
    }
}

@Composable
private fun TrendChartSection(
    model: TrendCardModel,
    points: List<V22TrendPoint>,
    onSelect: (Int) -> Unit,
) {
    val selected = model.selectedIndex.takeIf { it >= 0 }
    when (model.trendMode) {
        TrendViewMode.BAR -> {
            val averageMinor = model.data.averageDailyMinor
                .takeIf { model.data.granularity == Granularity.DAY && model.metric == StatsMetric.EXPENSE }
            V22TrendChart(
                points = points,
                metric = model.metric,
                kind = ChartKind.BAR,
                comparePrevious = model.comparePrevious,
                previousPoints = model.previousPoints,
                selectedIndex = selected,
                onSelectIndex = onSelect,
                showLegend = false,
                averageMinor = averageMinor,
                averageLabel = "日均 ${Money.formatMinor(model.data.averageDailyMinor)}",
            )
        }
        TrendViewMode.PACING -> V22PacingChart(
            points = model.pacingSeries,
            selectedIndex = selected,
            onSelectIndex = onSelect,
        )
        TrendViewMode.CASHFLOW -> V22TrendChart(
            points = points,
            metric = StatsMetric.NET,
            kind = ChartKind.COMPARE,
            comparePrevious = false,
            previousPoints = emptyList(),
            selectedIndex = selected,
            onSelectIndex = onSelect,
            showLegend = true,
        )
    }
}

private fun buildTrendBucketSummary(
    model: TrendCardModel,
    bucket: TrendBucket,
): String = when (model.trendMode) {
    TrendViewMode.CASHFLOW ->
        "${bucket.label} · 收入 ${Money.formatMinor(bucket.incomeMinor)} · 支出 ${Money.formatMinor(bucket.expenseMinor)}"
    TrendViewMode.PACING -> {
        val cumulative = model.pacingSeries.getOrNull(model.selectedIndex)?.currentCumulativeMinor
            ?: bucket.expenseMinor
        "${bucket.label} · 累计支出 ${Money.formatMinor(cumulative)}"
    }
    TrendViewMode.BAR -> {
        val amt = bucketAmountForMetric(bucket, model.metric)
        val avg = model.data.averageDailyMinor
        val showAvgHint = model.data.granularity == Granularity.DAY &&
            model.metric == StatsMetric.EXPENSE &&
            avg > 0L &&
            amt > 0L
        val avgHint = if (showAvgHint) {
            val diffPct = ((amt - avg).toDouble() / avg.toDouble() * 100.0).roundToInt()
            if (diffPct >= 0) " · 高于日均 +$diffPct%" else " · 低于日均 ${diffPct}%"
        } else {
            ""
        }
        "${bucket.label} · ${Money.formatMinor(amt)} · ${bucketCountForMetric(bucket, model.metric)} 笔$avgHint"
    }
}

@Composable
private fun TrendSelectedBucketBanner(
    summaryText: String,
    onDrill: () -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tones.pineSoft)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            summaryText,
            style = MochiType.small.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = tones.ink,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        MochiButton("查看流水", onDrill, primary = false)
    }
}

@Composable
internal fun QuarterlyPnlCard(
    rows: List<QuarterlyRow>,
    onDrillQuarter: (QuarterlyRow) -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Q1–Q4 季度损益", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            Text("点击季度看流水", style = MochiType.small, color = tones.muted)
        }
        Spacer(Modifier.height(10.dp))
        rows.forEachIndexed { index, row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onDrillQuarter(row) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(row.label, style = MochiType.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp), color = tones.ink)
                    Text(
                        "收 ${Money.formatMinor(row.incomeMinor)} · 支 ${Money.formatMinor(row.expenseMinor)}",
                        style = MochiType.small.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                        color = tones.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Money.formatMinor(row.netMinor),
                        style = MochiType.subMoney.copy(fontSize = 13.sp),
                        color = if (row.netMinor < 0L) tones.coral else tones.sage,
                    )
                    row.savingsRatePercent?.let { rate ->
                        Text(
                            "储蓄率 ${"%.0f".format(rate)}%",
                            style = MochiType.note.copy(fontSize = 10.sp),
                            color = tones.muted,
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
            }
            if (index != rows.lastIndex) {
                HorizontalDivider(color = tones.line.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
internal fun CalendarCard(
    data: StatsResult,
    weekdayWeekend: WeekdayWeekendStats,
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    onDrill: (LocalDate) -> Unit,
    weekStartMonday: Boolean = true,
) {
    val months = remember(data.calendarDays) {
        data.calendarDays.map { YearMonth.from(it.date) }.distinct().sorted()
    }
    val defaultMonth = YearMonth.from(data.window.endInclusive)
    var monthText by rememberSaveable(data.window.start.toString(), data.window.endInclusive.toString()) {
        mutableStateOf<String?>(null)
    }
    val month = monthText?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        ?: selected?.let { YearMonth.from(it) }
        ?: defaultMonth
    val monthIndex = months.indexOf(month)
    val day = selected?.takeIf { YearMonth.from(it) == month }
        ?.let { date -> data.calendarDays.firstOrNull { it.date == date && it.inRange } }

    MochiCard {
        CalendarCardHeader(
            month = month,
            monthIndex = monthIndex,
            months = months,
            onSelectMonth = { monthText = it.toString() },
        )
        Spacer(Modifier.height(10.dp))
        val monthDays = data.calendarDays.filter { YearMonth.from(it.date) == month }
        V22MonthCalendar(
            month = month,
            cells = monthDays.map { cell ->
                V22CalendarCell(
                    date = cell.date,
                    inRange = cell.inRange,
                    hasEntries = cell.count > 0,
                    expenseMinor = cell.expenseMinor,
                    level = cell.level,
                )
            },
            selectedDate = day?.date,
            onSelectDate = { date ->
                val target = data.calendarDays.firstOrNull { it.date == date }
                if (target?.inRange == true) onSelect(date)
            },
            weekStartMonday = weekStartMonday,
        )
        if (weekdayWeekend.weekdayAvgMinor > 0L || weekdayWeekend.weekendAvgMinor > 0L) {
            Spacer(Modifier.height(10.dp))
            WeekdayWeekendSummaryRow(weekdayWeekend = weekdayWeekend)
        }
        if (day != null) {
            Spacer(Modifier.height(10.dp))
            CalendarSelectedDayBanner(day = day, onDrill = onDrill)
        }
    }
}

@Composable
private fun CalendarCardHeader(
    month: YearMonth,
    monthIndex: Int,
    months: List<YearMonth>,
    onSelectMonth: (YearMonth) -> Unit,
) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("消费日历", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
        if (months.size > 1) {
            val canPrev = monthIndex > 0
            val canNext = monthIndex >= 0 && monthIndex < months.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canPrev) {
                            months.getOrNull(monthIndex - 1)?.let(onSelectMonth)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("chevron-left", if (canPrev) tones.inkSoft else tones.line, Modifier.size(14.dp), 1.8f)
                }
                Text("${month.monthValue}月", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.ink)
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canNext) {
                            months.getOrNull(monthIndex + 1)?.let(onSelectMonth)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("chevron-right", if (canNext) tones.inkSoft else tones.line, Modifier.size(14.dp), 1.8f)
                }
            }
        }
    }
}

@Composable
private fun WeekdayWeekendSummaryRow(weekdayWeekend: WeekdayWeekendStats) {
    val tones = LocalTones.current
    val weekdayAvg = Money.formatMinor(weekdayWeekend.weekdayAvgMinor)
    val weekendAvg = Money.formatMinor(weekdayWeekend.weekendAvgMinor)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tones.soft)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "工作日日均 $weekdayAvg · 周末日均 $weekendAvg",
            style = MochiType.small.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
            color = tones.inkSoft,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        weekdayWeekend.peakDayLabel?.let { peak ->
            Text(
                "${peak}最高",
                style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                color = tones.pine,
            )
        }
    }
}

@Composable
private fun CalendarSelectedDayBanner(
    day: com.mochi.ledger.domain.CalendarDay,
    onDrill: (LocalDate) -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tones.pineSoft)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "${day.date.monthValue}月${day.date.dayOfMonth}日 · 支出 ${Money.formatMinor(day.expenseMinor)}",
                style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                color = tones.ink,
            )
            Text(
                "收入 ${Money.formatMinor(day.incomeMinor)} · ${day.count} 笔",
                style = MochiType.small,
                color = tones.muted,
            )
        }
        MochiButton("查看流水", { onDrill(day.date) }, primary = false)
    }
}

@Composable
internal fun YearHeatmapLoading(year: Int, onYearChange: (Int) -> Unit) {
    val tones = LocalTones.current
    val placeholder = tones.soft.copy(alpha = 0.62f)
    val canMoveForward = year < LocalDate.now().year
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("年度热力图", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            Text(
                "‹",
                style = MochiType.section.copy(fontSize = 18.sp),
                color = tones.ink,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onYearChange(year - 1) }
                    .wrapContentSize(Alignment.Center)
                    .semantics { contentDescription = "上一年" },
            )
            Text(year.toString(), style = MochiType.subMoney, color = tones.ink)
            Text(
                "›",
                style = MochiType.section.copy(fontSize = 18.sp),
                color = if (canMoveForward) tones.ink else tones.muted.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = canMoveForward) { onYearChange(year + 1) }
                    .wrapContentSize(Alignment.Center)
                    .semantics {
                        contentDescription = "下一年"
                        if (!canMoveForward) disabled()
                    },
            )
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(10.dp)).background(placeholder))
    }
}
