package com.mochi.ledger.feature.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.domain.CalendarDay
import com.mochi.ledger.domain.CategorySlice
import com.mochi.ledger.domain.HourRow
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.TrendBucket
import com.mochi.ledger.domain.WeekdayRow
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

enum class StatsMetric(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
    NET("结余"),
}

enum class ChartKind(val label: String) {
    AREA("面积"),
    LINE("折线"),
    BAR("柱状"),
    COMPARE("收支对比"),
}

enum class CategoryMode(val label: String) {
    RANK("排行"),
    DONUT("环形"),
    TREE("树图"),
}

enum class MerchantSort(val label: String) {
    AMOUNT("金额"),
    COUNT("次数"),
    AVG("均价"),
}

val StatColors = listOf(
    Color(0xFF376250),
    Color(0xFF78A58A),
    Color(0xFFD2A86E),
    Color(0xFFC47F69),
    Color(0xFF8094B7),
    Color(0xFFA5B8A9),
    Color(0xFF9C7D70),
    Color(0xFF6D8790),
)

private fun metricValue(bucket: TrendBucket, metric: StatsMetric): Long = when (metric) {
    StatsMetric.EXPENSE -> bucket.expenseMinor
    StatsMetric.INCOME -> bucket.incomeMinor
    StatsMetric.NET -> bucket.incomeMinor - bucket.expenseMinor
}

private data class TrendChartRange(
    val values: List<Long>,
    val maxValue: Long,
    val minValue: Long,
    val span: Long,
)

private fun computeTrendChartRange(
    buckets: List<TrendBucket>,
    metric: StatsMetric,
    kind: ChartKind,
): TrendChartRange {
    val values = buckets.map { metricValue(it, metric) }
    val maxValue = when (kind) {
        ChartKind.COMPARE -> maxOf(1L, buckets.maxOfOrNull { maxOf(it.expenseMinor, it.incomeMinor) } ?: 1L)
        else -> maxOf(1L, values.maxOrNull() ?: 1L)
    }
    val minValue = if (metric == StatsMetric.NET && kind != ChartKind.COMPARE) {
        minOf(0L, values.minOrNull() ?: 0L)
    } else {
        0L
    }
    return TrendChartRange(values, maxValue, minValue, (maxValue - minValue).coerceAtLeast(1L))
}

private data class TrendDrawGeom(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
    val width: Float,
    val height: Float,
    val x: (Int) -> Float,
    val y: (Long) -> Float,
)

@Composable
fun TrendChart(
    buckets: List<TrendBucket>,
    metric: StatsMetric,
    kind: ChartKind,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val measurer = rememberTextMeasurer()
    val n = buckets.size
    val chartRange = remember(buckets, metric, kind) { computeTrendChartRange(buckets, metric, kind) }
    val labelStyle = TextStyle(fontSize = 9.sp, color = tones.muted)
    val lineColor = when (metric) {
        StatsMetric.EXPENSE -> tones.coral
        StatsMetric.INCOME -> tones.sage
        StatsMetric.NET -> tones.pine
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(228.dp)
            .pointerInput(buckets, kind) {
                detectTapGestures { offset ->
                    if (n == 0) return@detectTapGestures
                    val left = 42.dp.toPx()
                    val right = size.width - 10.dp.toPx()
                    val usable = (right - left).coerceAtLeast(1f)
                    val index = if (n == 1) 0 else ((offset.x - left) / usable * (n - 1)).toInt().coerceIn(0, n - 1)
                    onSelect(index)
                }
            },
    ) {
        val left = 42.dp.toPx()
        val right = size.width - 10.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 26.dp.toPx()
        val width = (right - left).coerceAtLeast(1f)
        val height = (bottom - top).coerceAtLeast(1f)
        fun x(index: Int): Float = if (n <= 1) left + width / 2 else left + index * width / (n - 1)
        fun y(value: Long): Float = bottom - ((value - chartRange.minValue).toFloat() / chartRange.span) * height
        val geom = TrendDrawGeom(left, right, top, bottom, width, height, ::x, ::y)

        drawTrendGrid(geom, chartRange, tones, measurer, labelStyle)
        drawTrendData(buckets, chartRange, kind, metric, lineColor, tones, geom)
        drawTrendSelectionAndLabels(buckets, metric, kind, selectedIndex, tones, geom, measurer, labelStyle)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTrendGrid(
    geom: TrendDrawGeom,
    chartRange: TrendChartRange,
    tones: com.mochi.ledger.ui.theme.MochiTones,
    measurer: androidx.compose.ui.text.TextMeasurer,
    labelStyle: TextStyle,
) {
    for (i in 0..4) {
        val yy = geom.top + geom.height * i / 4
        drawLine(tones.line.copy(alpha = .5f), Offset(geom.left, yy), Offset(geom.right, yy), strokeWidth = 1f)
        val value = chartRange.maxValue - (chartRange.maxValue - chartRange.minValue) * i / 4
        drawText(measurer, Money.compact(value), topLeft = Offset(2.dp.toPx(), yy - 10.dp.toPx()), style = labelStyle)
    }
    if (chartRange.minValue < 0L) {
        val zeroY = geom.y(0L)
        drawLine(tones.muted.copy(alpha = .35f), Offset(geom.left, zeroY), Offset(geom.right, zeroY), strokeWidth = 1f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTrendData(
    buckets: List<TrendBucket>,
    chartRange: TrendChartRange,
    kind: ChartKind,
    metric: StatsMetric,
    lineColor: Color,
    tones: com.mochi.ledger.ui.theme.MochiTones,
    geom: TrendDrawGeom,
) {
    val n = buckets.size
    val x = geom.x
    val y = geom.y
    if (kind == ChartKind.BAR) {
        val slot = geom.width / n.coerceAtLeast(1)
        val barWidth = minOf(14.dp.toPx(), slot * .56f)
        buckets.forEachIndexed { index, bucket ->
            val v = metricValue(bucket, metric)
            val zeroY = y(0)
            val valueY = y(v)
            val rectTop = minOf(zeroY, valueY)
            val rectHeight = kotlin.math.abs(zeroY - valueY).coerceAtLeast(2f)
            drawRoundRect(
                color = lineColor.copy(alpha = .88f),
                topLeft = Offset(x(index) - barWidth / 2, rectTop),
                size = androidx.compose.ui.geometry.Size(barWidth, rectHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
            )
        }
    } else if (kind == ChartKind.COMPARE) {
        drawSeries(buckets.map { it.expenseMinor }, tones.coral, x, y, filled = false)
        drawSeries(buckets.map { it.incomeMinor }, tones.sage, x, y, filled = false)
    } else {
        if (kind == ChartKind.AREA && n > 0) {
            val path = Path()
            chartRange.values.forEachIndexed { index, value ->
                if (index == 0) path.moveTo(x(index), y(value)) else path.lineTo(x(index), y(value))
            }
            path.lineTo(x(n - 1), y(chartRange.minValue.coerceAtMost(0)))
            path.lineTo(x(0), y(chartRange.minValue.coerceAtMost(0)))
            path.close()
            drawPath(path, lineColor.copy(alpha = .13f))
        }
        drawSeries(chartRange.values, lineColor, x, y, filled = true)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTrendSelectionAndLabels(
    buckets: List<TrendBucket>,
    metric: StatsMetric,
    kind: ChartKind,
    selectedIndex: Int,
    tones: com.mochi.ledger.ui.theme.MochiTones,
    geom: TrendDrawGeom,
    measurer: androidx.compose.ui.text.TextMeasurer,
    labelStyle: TextStyle,
) {
    val n = buckets.size
    val x = geom.x
    val y = geom.y
    if (selectedIndex in 0 until n) {
        val xx = x(selectedIndex)
        drawLine(
            tones.pine.copy(alpha = .55f),
            Offset(xx, geom.top),
            Offset(xx, geom.bottom),
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
        )
        if (kind != ChartKind.BAR) {
            val v = metricValue(buckets[selectedIndex], metric)
            val dotColor = when (metric) {
                StatsMetric.INCOME -> tones.sage
                StatsMetric.NET -> tones.pine
                StatsMetric.EXPENSE -> tones.coral
            }
            drawCircle(dotColor, 4.5.dp.toPx(), Offset(xx, y(v)))
        }
    }
    listOf(0, (n - 1) / 4, (n - 1) / 2, (n - 1) * 3 / 4, n - 1)
        .filter { it in 0 until n }
        .distinct()
        .forEach { index ->
            val layout = measurer.measure(buckets[index].label, labelStyle)
            val tx = (x(index) - layout.size.width / 2f).coerceIn(geom.left, geom.right - layout.size.width)
            drawText(layout, topLeft = Offset(tx, geom.bottom + 6.dp.toPx()))
        }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeries(
    values: List<Long>,
    color: Color,
    x: (Int) -> Float,
    y: (Long) -> Float,
    filled: Boolean,
) {
    if (values.isEmpty()) return
    val path = Path()
    values.forEachIndexed { index, value ->
        if (index == 0) path.moveTo(x(index), y(value)) else path.lineTo(x(index), y(value))
    }
    drawPath(
        path,
        color,
        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
    )
    if (filled) {
        values.forEachIndexed { index, value ->
            drawCircle(color, radius = if (index == values.lastIndex) 4.dp.toPx() else 2.6.dp.toPx(), center = Offset(x(index), y(value)))
        }
    }
}

@Composable
fun CategoryDonut(
    slices: List<CategorySlice>,
    totalMinor: Long,
    label: String,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Box(modifier = modifier.size(148.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(148.dp)) {
            val stroke = 18.dp.toPx()
            if (slices.isEmpty()) {
                drawArc(tones.soft, 0f, 360f, false, style = Stroke(stroke))
                return@Canvas
            }
            var start = -90f
            slices.forEach { slice ->
                val sweep = (slice.percent * 360f).toFloat().coerceAtLeast(1.5f)
                drawArc(
                    color = StatColors[slice.colorIndex % StatColors.size],
                    startAngle = start + 1.2f,
                    sweepAngle = (sweep - 2.4f).coerceAtLeast(.6f),
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Money.compact(totalMinor), style = MochiType.subMoney.copy(fontSize = 17.sp), color = tones.ink)
            Text(label, style = MochiType.note.copy(fontSize = 9.sp), color = tones.muted)
        }
    }
}

@Composable
fun BudgetRing(percent: Double, over: Boolean, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    Box(modifier = modifier.size(76.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(76.dp)) {
            val stroke = 9.dp.toPx()
            drawArc(tones.soft, 0f, 360f, false, style = Stroke(stroke))
            drawArc(
                color = if (over) tones.coral else tones.pine,
                startAngle = -90f,
                sweepAngle = (percent.coerceIn(0.0, 100.0) * 3.6).toFloat(),
                useCenter = false,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Text(
            "${percent.toInt()}%",
            style = MochiType.subMoney.copy(fontSize = 14.sp),
            color = if (over) tones.coral else tones.ink,
        )
    }
}

@Composable
fun WeekdayBars(rows: List<WeekdayRow>, average: Boolean = false, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    val values = rows.map { if (average) it.averageMinor else it.totalMinor }
    val max = values.maxOrNull()?.coerceAtLeast(1) ?: 1
    Row(
        modifier = modifier.fillMaxWidth().height(132.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        rows.forEachIndexed { index, row ->
            val value = values[index]
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Text(
                    if (value == 0L) "—" else Money.compact(value),
                    style = MochiType.note.copy(fontSize = 8.5.sp),
                    color = tones.muted,
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height((value.toFloat() / max * 74).coerceAtLeast(3f).dp)
                        .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                        .background(tones.pine),
                )
                Spacer(Modifier.height(4.dp))
                Text(row.label, style = MochiType.note.copy(fontSize = 9.sp), color = tones.muted)
            }
        }
    }
}

@Composable
fun HourBars(hours: List<HourRow>, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    val max = hours.maxOfOrNull { it.amountMinor }?.coerceAtLeast(1) ?: 1
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().height(66.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            hours.forEach { hour ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height((hour.amountMinor.toFloat() / max * 58).coerceAtLeast(2f).dp)
                        .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                        .background(if (hour.amountMinor > 0) tones.pine else tones.soft),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0", "6", "12", "18", "23").forEach {
                Text(it, style = MochiType.note.copy(fontSize = 8.5.sp), color = tones.muted)
            }
        }
    }
}

@Composable
fun CalendarHeatmap(
    days: List<CalendarDay>,
    selected: java.time.LocalDate?,
    onSelect: (java.time.LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    weekStartMonday: Boolean = true,
) {
    val tones = LocalTones.current
    val first = days.firstOrNull() ?: return
    val leading = if (weekStartMonday) first.date.dayOfWeek.value - 1 else first.date.dayOfWeek.value % 7
    val headerLabels = if (weekStartMonday) {
        listOf("一", "二", "三", "四", "五", "六", "日")
    } else {
        listOf("日", "一", "二", "三", "四", "五", "六")
    }
    val cells = remember(days, leading) {
        buildList<CalendarDay?> {
            repeat(leading) { add(null) }
            addAll(days)
        }
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            headerLabels.forEach {
                Text(
                    it,
                    style = MochiType.note.copy(fontSize = 9.sp),
                    color = tones.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        CalendarDayHeatmapCell(
                            day = day,
                            selected = selected == day.date,
                            onSelect = { onSelect(day.date) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CalendarDayHeatmapCell(
    day: CalendarDay,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val color = when (day.level) {
        1 -> tones.pineSoft
        2 -> Color(0xFFB8CBBD)
        3 -> Color(0xFF789A85)
        4 -> tones.pine
        else -> tones.soft
    }
    val textColor = if (day.level >= 3) Color.White else tones.inkSoft
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .then(
                if (selected) Modifier.border(2.dp, tones.coral, RoundedCornerShape(8.dp)) else Modifier,
            )
            .pointerInput(day) { detectTapGestures { onSelect() } }
            .padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${day.date.dayOfMonth}", style = MochiType.note.copy(fontSize = 9.5.sp), color = textColor)
            if (day.expenseMinor > 0) {
                Text(
                    Money.compact(day.expenseMinor),
                    style = MochiType.note.copy(fontSize = 7.5.sp),
                    color = textColor.copy(alpha = .85f),
                )
            }
        }
    }
}
