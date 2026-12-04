package com.mochi.ledger.feature.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.domain.DisplayStyle
import com.mochi.ledger.domain.PacingPoint
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.animationsEnabled
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTones
import com.mochi.ledger.ui.theme.MochiType
import kotlin.math.abs
import kotlin.math.min

private data class V22TrendDrawParams(
    val points: List<V22TrendPoint>,
    val previousPoints: List<V22TrendPoint>,
    val metric: StatsMetric,
    val kind: ChartKind,
    val comparePrevious: Boolean,
    val showExpense: Boolean,
    val showIncome: Boolean,
    val axis: V22Axis,
    val tones: MochiTones,
    val growth: Float,
    val active: Int?,
    val measurer: TextMeasurer,
    val labelStyle: TextStyle,
    val gutter: Dp,
    val averageMinor: Long?,
    val averageLabel: String,
)

@Composable
fun V22TrendChart(
    points: List<V22TrendPoint>,
    metric: StatsMetric,
    kind: ChartKind,
    comparePrevious: Boolean,
    previousPoints: List<V22TrendPoint>,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showLegend: Boolean = true,
    averageMinor: Long? = null,
    averageLabel: String = "日均",
) {
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val density = LocalDensity.current
    val reportSelection = rememberUpdatedState(onSelectIndex)

    if (points.isEmpty()) {
        V22EmptyBox("这段时间还没有记录", modifier = modifier, height = V22TrendHeight)
        return
    }

    val barMode = kind == ChartKind.BAR || kind == ChartKind.COMPARE
    val axis = remember(points, previousPoints, metric, kind, comparePrevious) {
        v22BuildAxis(collectTrendAxisValues(points, previousPoints, metric, kind, comparePrevious))
    }
    val tickStyle = MochiType.small.copy(
        fontSize = 9.5.sp,
        color = tones.muted,
        fontFeatureSettings = "tnum",
    )
    val hideAmounts = DisplayStyle.maskAmounts
    val gutter = remember(axis, tickStyle, measurer, density, hideAmounts) {
        computeAxisGutter(axis, tickStyle, measurer, density, hideAmounts)
    }

    var showExpense by remember { mutableStateOf(true) }
    var showIncome by remember { mutableStateOf(true) }
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22TrendGrowth",
    )

    val active = selectedIndex?.takeIf { it in points.indices }
    val chartDescription = if (active != null) {
        "收支趋势图，${v22TrendReadout(points[active], metric, kind)}"
    } else {
        "收支趋势图，共 ${points.size} 个数据点。"
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (!axis.isEmpty && !hideAmounts) {
            Text(
                if (axis.inTenThousands) "金额（万元）" else "金额（元）",
                style = MochiType.note,
                color = tones.muted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(V22TrendHeight)
                .testTag("stats_v22_trend_chart")
                .semantics { contentDescription = chartDescription }
                .then(
                    if (axis.isEmpty) Modifier else Modifier.v22TrendScrub(points.size, barMode, gutter) { reportSelection.value(it) },
                ),
        ) {
            if (axis.isEmpty) {
                drawV22EmptyHint(tones, measurer, "这段时间还没有记录", MochiType.body.copy(color = tones.muted))
                return@Canvas
            }
            drawV22TrendChart(
                V22TrendDrawParams(
                    points = points,
                    previousPoints = previousPoints,
                    metric = metric,
                    kind = kind,
                    comparePrevious = comparePrevious,
                    showExpense = showExpense,
                    showIncome = showIncome,
                    axis = axis,
                    tones = tones,
                    growth = if (motionOn) animatedGrowth.value else 1f,
                    active = active,
                    measurer = measurer,
                    labelStyle = tickStyle,
                    gutter = gutter,
                    averageMinor = averageMinor,
                    averageLabel = averageLabel,
                ),
            )
        }
        Spacer(Modifier.height(6.dp))
        if (showLegend) {
            V22TrendLegendRow(
                kind = kind,
                metric = metric,
                comparePrevious = comparePrevious && previousPoints.isNotEmpty(),
                showExpense = showExpense,
                showIncome = showIncome,
                onToggleExpense = { showExpense = !showExpense },
                onToggleIncome = { showIncome = !showIncome },
            )
        }
    }
}

@Composable
private fun V22TrendLegendRow(
    kind: ChartKind,
    metric: StatsMetric,
    comparePrevious: Boolean,
    showExpense: Boolean,
    showIncome: Boolean,
    onToggleExpense: () -> Unit,
    onToggleIncome: () -> Unit,
) {
    val tones = LocalTones.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (kind == ChartKind.COMPARE) {
            V22LegendItem(
                tones = tones,
                color = tones.coral,
                label = "支出",
                enabled = showExpense,
                onClick = onToggleExpense,
                modifier = Modifier.weight(1f),
            )
            V22LegendItem(
                tones = tones,
                color = tones.moss,
                label = "收入",
                enabled = showIncome,
                onClick = onToggleIncome,
                modifier = Modifier.weight(1f),
            )
            if (comparePrevious) {
                V22LegendItem(
                    tones = tones,
                    color = tones.muted,
                    label = "上一周期",
                    dashed = true,
                    enabled = false,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            V22LegendItem(tones = tones, color = v22MetricColor(metric, tones), label = metric.label, modifier = Modifier.weight(1f))
            if (comparePrevious) {
                V22LegendItem(
                    tones = tones,
                    color = v22MetricColor(metric, tones),
                    label = "上一周期",
                    dashed = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun V22PacingChart(
    points: List<PacingPoint>,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val density = LocalDensity.current
    val reportSelection = rememberUpdatedState(onSelectIndex)

    if (points.isEmpty()) {
        V22EmptyBox("这段时间还没有累计记录", modifier = modifier, height = V22TrendHeight)
        return
    }

    val hasPrevious = remember(points) { points.any { it.previousCumulativeMinor != null } }
    val hasBudgetGuide = remember(points) { points.any { it.budgetGuideMinor != null } }
    val axis = remember(points) {
        val values = ArrayList<Double>(points.size * 3)
        points.forEach { point ->
            values.add(point.currentCumulativeMinor / 100.0)
            point.previousCumulativeMinor?.let { values.add(it / 100.0) }
            point.budgetGuideMinor?.let { values.add(it / 100.0) }
        }
        v22BuildAxis(values)
    }
    val tickStyle = MochiType.small.copy(
        fontSize = 9.5.sp,
        color = tones.muted,
        fontFeatureSettings = "tnum",
    )
    val hideAmounts = DisplayStyle.maskAmounts
    val gutter = remember(axis, tickStyle, measurer, density, hideAmounts) {
        computeAxisGutter(axis, tickStyle, measurer, density, hideAmounts)
    }

    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22PacingGrowth",
    )

    val active = selectedIndex?.takeIf { it in points.indices }
    val activePoint = active?.let(points::getOrNull)
    val pacingSemantics = if (activePoint != null) {
        "累计消费节奏图，${activePoint.label} 累计 ${v22Money(activePoint.currentCumulativeMinor)}"
    } else {
        "累计消费节奏图，共 ${points.size} 个时间点。"
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (!axis.isEmpty && !hideAmounts) {
            Text(
                if (axis.inTenThousands) "金额（万元）" else "金额（元）",
                style = MochiType.note,
                color = tones.muted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(V22TrendHeight)
                .testTag("stats_v22_pacing_chart")
                .semantics { contentDescription = pacingSemantics }
                .then(
                    if (axis.isEmpty) {
                        Modifier
                    } else {
                        Modifier.v22TrendScrub(points.size, barMode = false, gutter = gutter) { reportSelection.value(it) }
                    },
                ),
        ) {
            if (axis.isEmpty) {
                drawV22EmptyHint(tones, measurer, "这段时间还没有累计消费", MochiType.body.copy(color = tones.muted))
                return@Canvas
            }
            drawV22PacingCanvas(
                points = points,
                axis = axis,
                gutter = gutter,
                tones = tones,
                measurer = measurer,
                tickStyle = tickStyle,
                progress = (if (motionOn) animatedGrowth.value else 1f).coerceIn(0f, 1f),
                active = active,
            )
        }
        Spacer(Modifier.height(6.dp))
        V22PacingLegendRow(hasPrevious = hasPrevious, hasBudgetGuide = hasBudgetGuide)
    }
}

@Composable
private fun V22PacingLegendRow(hasPrevious: Boolean, hasBudgetGuide: Boolean) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        V22LegendItem(tones = tones, color = tones.pine, label = "本期累计")
        if (hasPrevious) V22LegendItem(tones = tones, color = tones.muted, label = "上期同期", dashed = true)
        if (hasBudgetGuide) V22LegendItem(tones = tones, color = tones.gold, label = "预算进度", dashed = true)
    }
}

private fun collectTrendAxisValues(
    points: List<V22TrendPoint>,
    previousPoints: List<V22TrendPoint>,
    metric: StatsMetric,
    kind: ChartKind,
    comparePrevious: Boolean,
): List<Double> {
    val values = ArrayList<Double>(points.size * 2 + previousPoints.size * 2)
    if (kind == ChartKind.COMPARE) {
        points.forEach {
            values.add(it.expenseMinor / 100.0)
            values.add(it.incomeMinor / 100.0)
        }
        if (comparePrevious) {
            previousPoints.forEach {
                values.add(it.expenseMinor / 100.0)
                values.add(it.incomeMinor / 100.0)
            }
        }
    } else {
        points.forEach { values.add(v22MetricValue(it, metric) / 100.0) }
        if (comparePrevious) previousPoints.forEach { values.add(v22MetricValue(it, metric) / 100.0) }
    }
    return values
}

private fun computeAxisGutter(
    axis: V22Axis,
    tickStyle: TextStyle,
    measurer: TextMeasurer,
    density: androidx.compose.ui.unit.Density,
    hideAmounts: Boolean,
): Dp {
    if (axis.ticks.isEmpty() || hideAmounts) return 0.dp
    val widest = axis.ticks.maxOf { measurer.measure(v22AxisText(it, axis.inTenThousands), tickStyle).size.width }
    return with(density) { (widest + 10.dp.toPx()).toDp() }
}

private fun DrawScope.drawV22PacingCanvas(
    points: List<PacingPoint>,
    axis: V22Axis,
    gutter: Dp,
    tones: MochiTones,
    measurer: TextMeasurer,
    tickStyle: TextStyle,
    progress: Float,
    active: Int?,
) {
    val plot = v22Plot(this, size.width, size.height, gutter)
    drawV22TrendGrid(axis, plot, tones, measurer, tickStyle)
    val budgetOffsets = points.mapIndexedNotNull { idx, p ->
        p.budgetGuideMinor?.let { Offset(plot.xFor(idx, points.size, false), plot.yFor(it / 100.0, axis)) }
    }
    if (budgetOffsets.size >= 2) {
        drawPath(
            path = v22Polyline(budgetOffsets),
            color = tones.gold.copy(alpha = 0.85f),
            style = Stroke(
                width = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            ),
        )
    }
    val prevOffsets = points.mapIndexedNotNull { idx, p ->
        p.previousCumulativeMinor?.let { Offset(plot.xFor(idx, points.size, false), plot.yFor(it / 100.0, axis)) }
    }
    if (prevOffsets.size >= 2) {
        drawPath(
            path = v22Polyline(prevOffsets),
            color = tones.muted.copy(alpha = 0.65f),
            style = Stroke(
                width = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(V22DashPattern),
            ),
        )
    }
    val currentOffsets = points.mapIndexed { idx, p ->
        Offset(plot.xFor(idx, points.size, false), plot.yFor(p.currentCumulativeMinor / 100.0, axis))
    }
    val reveal = if (progress >= 0.99f) size.width else plot.left + plot.width * progress
    clipRect(left = 0f, top = 0f, right = reveal, bottom = size.height) {
        if (currentOffsets.size >= 2) {
            val baseY = plot.yFor(0.0, axis)
            val area = Path().apply {
                moveTo(currentOffsets.first().x, baseY)
                currentOffsets.forEach { lineTo(it.x, it.y) }
                lineTo(currentOffsets.last().x, baseY)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(tones.pine.copy(alpha = 0.16f), Color.Transparent), plot.top, plot.bottom))
            drawPath(
                v22Polyline(currentOffsets),
                tones.pine,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
    if (progress >= 0.99f) currentOffsets.lastOrNull()?.let { drawV22SeriesDot(it, tones.pine, tones) }
    if (active != null && active in currentOffsets.indices) {
        val cursorOffset = currentOffsets[active]
        drawLine(
            tones.ink.copy(alpha = 0.30f),
            Offset(cursorOffset.x, plot.top),
            Offset(cursorOffset.x, plot.bottom),
            1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(V22CursorDash),
        )
        points[active].previousCumulativeMinor?.let { prevVal ->
            drawCircle(tones.muted, 2.6.dp.toPx(), Offset(cursorOffset.x, plot.yFor(prevVal / 100.0, axis)))
        }
        drawV22SeriesDot(cursorOffset, tones.pine, tones)
    }
    drawV22LabelsForAxis(points.map { it.label }, plot, barMode = false, tones, measurer, tickStyle)
}

private fun DrawScope.drawV22TrendChart(params: V22TrendDrawParams) {
    val plot = v22Plot(this, size.width, size.height, params.gutter)
    val progress = params.growth.coerceIn(0f, 1f)
    drawV22TrendGrid(params.axis, plot, params.tones, params.measurer, params.labelStyle)
    drawAverageReferenceLine(params, plot)

    if (params.comparePrevious && params.previousPoints.isNotEmpty()) {
        drawV22PreviousSeries(params, plot, alpha = 0.5f * progress)
    }
    if (params.kind == ChartKind.COMPARE && !params.showExpense && !params.showIncome) {
        drawV22CenteredText("点按图例打开要看的序列", MochiType.body.copy(color = params.tones.muted), params.measurer)
        return
    }
    when (params.kind) {
        ChartKind.AREA, ChartKind.LINE -> drawV22LineSeries(params, plot, progress)
        ChartKind.BAR -> drawV22SingleBars(params.points, params.metric, plot, params.axis, params.tones, progress)
        ChartKind.COMPARE -> drawV22CompareBars(params, plot, progress)
    }
    drawV22TrendCursor(params, plot)
    drawV22LabelsForAxis(
        labels = params.points.map { it.label },
        plot = plot,
        barMode = params.kind == ChartKind.BAR || params.kind == ChartKind.COMPARE,
        tones = params.tones,
        measurer = params.measurer,
        labelStyle = params.labelStyle,
    )
}

private fun DrawScope.drawAverageReferenceLine(params: V22TrendDrawParams, plot: V22Plot) {
    val avg = params.averageMinor ?: return
    val supportsAvgLine = !DisplayStyle.maskAmounts && avg > 0L && params.kind == ChartKind.BAR
    if (!supportsAvgLine || params.metric == StatsMetric.NET || params.axis.isEmpty) return
    val avgValue = avg / 100.0
    if (avgValue !in params.axis.min..params.axis.max) return
    val avgY = plot.yFor(avgValue, params.axis)
    drawLine(
        color = params.tones.muted.copy(alpha = 0.5f),
        start = Offset(plot.left, avgY),
        end = Offset(plot.right, avgY),
        strokeWidth = 1.2.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(V22DashPattern),
    )
    val avgTextStyle = params.labelStyle.copy(color = params.tones.muted)
    val avgLayout = params.measurer.measure(params.averageLabel, avgTextStyle)
    val padX = 5.dp.toPx()
    val padY = 2.dp.toPx()
    val maxX = (plot.right - avgLayout.size.width - padX * 2).coerceAtLeast(plot.left)
    val labelX = (plot.left + 4.dp.toPx()).coerceAtMost(maxX)
    val labelY = (avgY - avgLayout.size.height - padY * 2 - 2.dp.toPx()).coerceAtLeast(plot.top)
    drawRoundRect(
        color = params.tones.card.copy(alpha = 0.88f),
        topLeft = Offset(labelX - padX, labelY),
        size = Size(avgLayout.size.width + padX * 2, avgLayout.size.height + padY * 2),
        cornerRadius = CornerRadius(4.dp.toPx()),
    )
    drawText(params.measurer, params.averageLabel, Offset(labelX, labelY + padY), avgTextStyle)
}

private fun DrawScope.drawV22PreviousSeries(params: V22TrendDrawParams, plot: V22Plot, alpha: Float) {
    if (alpha <= 0.01f) return
    val prev = params.previousPoints
    val series = ArrayList<Pair<List<Double>, Color>>(2)
    if (params.kind == ChartKind.COMPARE) {
        if (params.showExpense) series.add(prev.map { it.expenseMinor / 100.0 } to params.tones.coral)
        if (params.showIncome) series.add(prev.map { it.incomeMinor / 100.0 } to params.tones.moss)
    } else if (prev.isNotEmpty()) {
        series.add(prev.map { v22MetricValue(it, params.metric) / 100.0 } to v22MetricColor(params.metric, params.tones))
    }
    series.forEach { (values, color) ->
        val offsets = values.mapIndexed { index, value ->
            Offset(plot.xFor(index, values.size, false), plot.yFor(value, params.axis))
        }
        if (offsets.size >= 2) {
            drawPath(
                v22Polyline(offsets),
                color.copy(alpha = alpha),
                style = Stroke(
                    width = 1.8.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(V22DashPattern),
                ),
            )
        } else if (offsets.size == 1) {
            drawCircle(color.copy(alpha = alpha), 2.4.dp.toPx(), offsets.first())
        }
    }
}

private fun DrawScope.drawV22LineSeries(params: V22TrendDrawParams, plot: V22Plot, progress: Float) {
    val color = v22MetricColor(params.metric, params.tones)
    val count = params.points.size
    val offsets = params.points.mapIndexed { index, point ->
        Offset(plot.xFor(index, count, false), plot.yFor(v22MetricValue(point, params.metric) / 100.0, params.axis))
    }
    val reveal = plot.left + plot.width * progress.coerceIn(0f, 1f)
    clipRect(left = 0f, top = 0f, right = reveal, bottom = size.height) {
        if (params.kind == ChartKind.AREA && offsets.size >= 2) {
            val zeroY = plot.yFor(0.0, params.axis)
            val area = Path().apply {
                moveTo(offsets.first().x, zeroY)
                offsets.forEach { lineTo(it.x, it.y) }
                lineTo(offsets.last().x, zeroY)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.20f), color.copy(alpha = 0.02f)), plot.top, plot.bottom))
        }
        if (offsets.size >= 2) {
            drawPath(v22Polyline(offsets), color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else if (offsets.size == 1) {
            drawCircle(color, 4.dp.toPx(), offsets.first())
        }
        if (offsets.size in 2..14) {
            offsets.forEach { offset ->
                drawCircle(params.tones.card, 4.2.dp.toPx(), offset)
                drawCircle(color, 2.4.dp.toPx(), offset)
            }
        }
    }
}

private fun DrawScope.drawV22SingleBars(
    points: List<V22TrendPoint>,
    metric: StatsMetric,
    plot: V22Plot,
    axis: V22Axis,
    tones: MochiTones,
    progress: Float,
) {
    val count = points.size
    val zeroY = plot.yFor(0.0, axis)
    val barWidth = (plot.width / count * 0.6f).coerceIn(3.dp.toPx(), 24.dp.toPx())
    val corner = CornerRadius(min(barWidth / 2f, 4.dp.toPx()))
    points.forEachIndexed { index, point ->
        val value = v22MetricValue(point, metric) / 100.0
        if (value == 0.0) return@forEachIndexed
        val color = if (value < 0.0) tones.coral else v22MetricColor(metric, tones)
        val centerX = plot.xFor(index, count, true)
        val valueY = plot.yFor(value, axis)
        val height = (abs(zeroY - valueY) * progress.coerceIn(0f, 1f)).coerceAtLeast(1.dp.toPx())
        val top = if (value >= 0.0) zeroY - height else zeroY
        drawRoundRect(color, Offset(centerX - barWidth / 2f, top), Size(barWidth, height), corner)
    }
}

private fun DrawScope.drawV22CompareBars(params: V22TrendDrawParams, plot: V22Plot, progress: Float) {
    val count = params.points.size
    val visible = ArrayList<Pair<Color, (V22TrendPoint) -> Long>>(2)
    if (params.showExpense) visible.add(params.tones.coral to { point -> point.expenseMinor })
    if (params.showIncome) visible.add(params.tones.moss to { point -> point.incomeMinor })
    if (visible.isEmpty()) return
    val zeroY = plot.yFor(0.0, params.axis)
    val slot = plot.width / count
    val barWidth = if (visible.size == 1) {
        (slot * 0.5f).coerceIn(3.dp.toPx(), 22.dp.toPx())
    } else {
        (slot * 0.34f).coerceIn(2.5.dp.toPx(), 16.dp.toPx())
    }
    val gap = 1.5.dp.toPx()
    val corner = CornerRadius(min(barWidth / 2f, 3.5.dp.toPx()))
    params.points.forEachIndexed { index, point ->
        val centerX = plot.xFor(index, count, true)
        visible.forEachIndexed { seriesIndex, (color, valueOf) ->
            val value = valueOf(point) / 100.0
            if (value <= 0.0) return@forEachIndexed
            val height = (abs(zeroY - plot.yFor(value, params.axis)) * progress.coerceIn(0f, 1f)).coerceAtLeast(1.dp.toPx())
            val offsetX = if (visible.size == 1) 0f else (seriesIndex - (visible.size - 1) / 2f) * (barWidth + gap)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f)), zeroY - height, zeroY),
                topLeft = Offset(centerX + offsetX - barWidth / 2f, zeroY - height),
                size = Size(barWidth, height),
                cornerRadius = corner,
            )
        }
    }
}

private fun DrawScope.drawV22TrendCursor(params: V22TrendDrawParams, plot: V22Plot) {
    val active = params.active ?: return
    if (active !in params.points.indices) return
    val count = params.points.size
    val barMode = params.kind == ChartKind.BAR || params.kind == ChartKind.COMPARE
    val x = plot.xFor(active, count, barMode)
    if (barMode) {
        val slot = plot.width / count
        drawRoundRect(
            color = params.tones.soft.copy(alpha = 0.55f),
            topLeft = Offset(x - slot / 2f, plot.top),
            size = Size(slot, plot.height),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
    }
    drawLine(
        color = params.tones.ink.copy(alpha = 0.30f),
        start = Offset(x, plot.top),
        end = Offset(x, plot.bottom),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(V22CursorDash),
    )
    val point = params.points[active]
    if (params.kind == ChartKind.COMPARE) {
        if (params.showExpense) {
            drawV22SeriesDot(Offset(x, plot.yFor(point.expenseMinor / 100.0, params.axis)), params.tones.coral, params.tones)
        }
        if (params.showIncome) {
            drawV22SeriesDot(Offset(x, plot.yFor(point.incomeMinor / 100.0, params.axis)), params.tones.moss, params.tones)
        }
    } else {
        val y = plot.yFor(v22MetricValue(point, params.metric) / 100.0, params.axis)
        drawV22SeriesDot(Offset(x, y), v22MetricColor(params.metric, params.tones), params.tones)
    }
}
