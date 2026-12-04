package com.mochi.ledger.feature.stats

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochi.ledger.domain.DisplayStyle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class V22TrendPoint(
    val label: String,
    val startDate: LocalDate,
    val endDateInclusive: LocalDate,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val balanceMinor: Long,
    val entryCount: Int,
)

data class V22Slice(
    val id: String,
    val name: String,
    val amountMinor: Long,
    val entryCount: Int,
    val share: Float,
    val color: Color? = null,
    val iconKey: String? = null,
)

data class V22WeekdayBar(
    val label: String,
    val totalMinor: Long,
    val averageMinor: Long,
)

data class V22HourBar(
    val label: String,
    val amountMinor: Long,
)

data class V22CalendarCell(
    val date: LocalDate,
    val inRange: Boolean,
    val hasEntries: Boolean,
    val expenseMinor: Long,
    val level: Int,
)

internal val V22TrendHeight = 152.dp
internal val V22DonutSize = 160.dp
internal val V22TreemapHeight = 190.dp
internal val V22WeekdayHeight = 148.dp
internal val V22HourHeight = 136.dp
internal val V22CalendarCellHeight = 40.dp

internal val V22AnimationMillis = MochiMotion.standardMillis
internal val V22DashPattern = floatArrayOf(10f, 8f)
internal val V22CursorDash = floatArrayOf(3.5f, 4f)

@Immutable
internal data class V22Axis(val min: Double, val max: Double, val ticks: List<Double>) {
    val isEmpty: Boolean get() = ticks.isEmpty() || max <= min
    val inTenThousands: Boolean get() = maxOf(abs(min), abs(max)) >= 10_000.0
}

internal class V22Plot(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)

    fun xFor(index: Int, count: Int, barMode: Boolean): Float {
        if (count <= 1) return (left + right) / 2f
        return if (barMode) {
            left + width * (index + 0.5f) / count.toFloat()
        } else {
            left + width * index.toFloat() / (count - 1).toFloat()
        }
    }

    fun yFor(value: Double, axis: V22Axis): Float {
        val span = (axis.max - axis.min).coerceAtLeast(1e-9)
        val clamped = value.coerceIn(axis.min, axis.max)
        return bottom - ((clamped - axis.min) / span).toFloat() * height
    }
}

internal fun v22GroupDigits(digits: String): String {
    if (digits.length <= 3) return digits
    val builder = StringBuilder(digits.length + digits.length / 3 + 1)
    var group = 0
    for (index in digits.indices.reversed()) {
        if (group == 3) {
            builder.append(',')
            group = 0
        }
        builder.append(digits[index])
        group++
    }
    return builder.reverse().toString()
}

internal fun v22YuanBody(magnitudeMinor: Long): String {
    val whole = magnitudeMinor / 100L
    val cents = (magnitudeMinor % 100L).toInt()
    if (cents == 0) return v22GroupDigits(whole.toString())
    val fraction = if (cents % 10 == 0) (cents / 10).toString() else cents.toString().padStart(2, '0')
    return v22GroupDigits(whole.toString()) + "." + fraction
}

internal fun v22Money(minor: Long): String = Money.formatMinor(minor)

internal fun v22CompactMoney(minor: Long): String {
    if (DisplayStyle.maskAmounts) return "¥•••"
    val magnitude = if (minor == Long.MIN_VALUE) Long.MAX_VALUE else abs(minor)
    val yuan = magnitude / 100.0
    val sign = if (minor < 0L) "-¥" else "¥"
    return if (yuan >= 10_000.0) sign + v22Trim(yuan / 10_000.0, 1) + "万" else sign + v22YuanBody(magnitude)
}

internal fun v22Trim(value: Double, maxDecimals: Int): String {
    if (!value.isFinite()) return "0"
    val factor = when (maxDecimals) {
        0 -> 1L
        1 -> 10L
        else -> 100L
    }
    val negative = value < 0.0
    val scaled = (abs(value) * factor).roundToLong()
    val whole = scaled / factor
    val fraction = scaled % factor
    val body = if (maxDecimals <= 0 || fraction == 0L) {
        v22GroupDigits(whole.toString())
    } else {
        val digits = fraction.toString().padStart(maxDecimals, '0').trimEnd('0')
        if (digits.isEmpty()) v22GroupDigits(whole.toString()) else v22GroupDigits(whole.toString()) + "." + digits
    }
    return if (negative) "-$body" else body
}

internal fun v22AxisText(value: Double, inTenThousands: Boolean): String =
    if (inTenThousands) v22Trim(value / 10_000.0, 2) else v22Trim(value, 2)

internal fun v22NiceStep(raw: Double): Double {
    if (!raw.isFinite() || raw <= 0.0) return 1.0
    val exponent = floor(log10(raw))
    val magnitude = 10.0.pow(exponent)
    val normalized = raw / magnitude
    val snapped = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 5.0 -> 5.0
        else -> 10.0
    }
    return snapped * magnitude
}

internal fun v22Percent(share: Float): String {
    if (!share.isFinite()) return "0%"
    val percent = share * 100f
    return when {
        percent <= 0f -> "0%"
        percent < 0.1f -> "<0.1%"
        else -> v22Trim(percent.toDouble(), 1) + "%"
    }
}

internal fun v22LabelOn(background: Color): Color =
    if (background.luminance() > 0.42f) Color(0xFF1F2E28) else Color(0xFFF7F5EE)

internal fun v22Palette(tones: MochiTones): List<Color> = listOf(
    tones.pine,
    tones.coral,
    tones.gold,
    tones.moss,
    tones.blue,
    tones.lilac,
    tones.peach,
    tones.pineDeep,
)

internal fun v22SliceColor(tones: MochiTones, index: Int): Color {
    val palette = v22Palette(tones)
    return palette[((index % palette.size) + palette.size) % palette.size]
}

internal fun v22ResolvedSliceColor(slice: V22Slice, tones: MochiTones, index: Int): Color =
    slice.color ?: v22SliceColor(tones, index)

internal fun v22MetricValue(point: V22TrendPoint, metric: StatsMetric): Long = when (metric) {
    StatsMetric.EXPENSE -> point.expenseMinor
    StatsMetric.INCOME -> point.incomeMinor
    StatsMetric.NET -> point.balanceMinor
}

internal fun v22MetricColor(metric: StatsMetric, tones: MochiTones): Color = when (metric) {
    StatsMetric.EXPENSE -> tones.pine
    StatsMetric.INCOME -> tones.moss
    StatsMetric.NET -> tones.pine
}

internal fun v22HeatFraction(level: Int): Float = when (level.coerceIn(1, 4)) {
    1 -> 0.22f
    2 -> 0.42f
    3 -> 0.62f
    else -> 0.82f
}

internal fun v22FitText(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    maxWidthPx: Float,
): String {
    if (maxWidthPx <= 2f || text.isEmpty()) return ""
    if (measurer.measure(text, style).size.width <= maxWidthPx) return text
    var low = 1
    var high = text.length
    var best = ""
    while (low <= high) {
        val middle = (low + high) / 2
        val candidate = text.substring(0, middle).trimEnd() + "…"
        if (measurer.measure(candidate, style).size.width <= maxWidthPx) {
            best = candidate
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return best
}

@Composable
internal fun V22EmptyBox(
    text: String,
    modifier: Modifier = Modifier,
    height: Dp = 150.dp,
) {
    val tones = LocalTones.current
    Box(
        modifier = modifier.fillMaxWidth().height(height),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MochiType.body,
            color = tones.muted,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
internal fun V22LegendItem(
    tones: MochiTones,
    color: Color,
    label: String,
    modifier: Modifier = Modifier,
    dashed: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.35f
    Row(
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dashed) {
            Canvas(modifier = Modifier.size(width = 15.dp, height = 9.dp)) {
                drawLine(
                    color = color.copy(alpha = alpha),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.8.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .then(
                        if (enabled) {
                            Modifier.background(color, CircleShape)
                        } else {
                            Modifier.border(1.dp, color.copy(alpha = 0.6f), CircleShape)
                        },
                    ),
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MochiType.small,
            color = if (enabled) tones.inkSoft else tones.muted.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun v22Plot(density: Density, width: Float, height: Float, gutter: Dp): V22Plot {
    val left = density.run { gutter.toPx() }
    val right = (width - density.run { 10.dp.toPx() }).coerceAtLeast(left + 8f)
    val top = density.run { 10.dp.toPx() }
    val bottom = (height - density.run { 24.dp.toPx() }).coerceAtLeast(top + 8f)
    return V22Plot(left, top, right, bottom)
}

internal fun v22BuildAxis(values: List<Double>): V22Axis {
    val finite = values.filter { it.isFinite() }
    if (finite.isEmpty()) return V22Axis(0.0, 0.0, emptyList())
    val low = minOf(finite.minOrNull() ?: 0.0, 0.0)
    val high = maxOf(finite.maxOrNull() ?: 0.0, 0.0)
    if (low == 0.0 && high == 0.0) return V22Axis(0.0, 0.0, emptyList())
    var step = v22NiceStep((high - low) / 4.0).coerceAtLeast(1e-6)
    val tickMin = floor(low / step + 1e-9) * step
    val tickMax = ceil(high / step - 1e-9) * step
    var guard = 0
    while ((tickMax - tickMin) / step > 7.0 && guard < 8) {
        step *= 2.0
        guard++
    }
    val ticks = ArrayList<Double>(8)
    var tick = tickMin
    guard = 0
    while (tick <= tickMax + step * 1e-6 && guard < 16) {
        ticks.add(tick)
        tick += step
        guard++
    }
    if (ticks.isEmpty()) ticks.add(0.0)
    return V22Axis(ticks.first(), ticks.last(), ticks)
}

internal fun Modifier.v22TrendScrub(
    count: Int,
    barMode: Boolean,
    gutter: Dp,
    onIndex: (Int) -> Unit,
): Modifier {
    if (count <= 0) return this
    return this
        .pointerInput(count, barMode, gutter) {
            detectTapGestures { offset ->
                val plot = v22Plot(this, size.width.toFloat(), size.height.toFloat(), gutter)
                onIndex(v22TrendIndexAt(offset.x, plot, count, barMode))
            }
        }
        .pointerInput(count, barMode, gutter) {
            detectHorizontalDragGestures(
                onDragStart = { offset ->
                    val plot = v22Plot(this, size.width.toFloat(), size.height.toFloat(), gutter)
                    onIndex(v22TrendIndexAt(offset.x, plot, count, barMode))
                },
                onHorizontalDrag = { change, _ ->
                    val plot = v22Plot(this, size.width.toFloat(), size.height.toFloat(), gutter)
                    onIndex(v22TrendIndexAt(change.position.x, plot, count, barMode))
                },
            )
        }
}

internal fun v22TrendIndexAt(x: Float, plot: V22Plot, count: Int, barMode: Boolean): Int {
    if (count <= 1) return 0
    val ratio = ((x - plot.left) / plot.width).coerceIn(0f, 1f)
    return if (barMode) {
        floor(ratio * count).toInt().coerceIn(0, count - 1)
    } else {
        (ratio * (count - 1)).roundToInt().coerceIn(0, count - 1)
    }
}

internal fun v22Polyline(points: List<Offset>): Path = Path().apply {
    points.forEachIndexed { index, offset ->
        if (index == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y)
    }
}

internal fun v22TrendReadout(point: V22TrendPoint, metric: StatsMetric, kind: ChartKind): String {
    val body = if (kind == ChartKind.COMPARE) {
        "支出 ${v22Money(point.expenseMinor)} · 收入 ${v22Money(point.incomeMinor)}"
    } else {
        when (metric) {
            StatsMetric.EXPENSE -> "支出 ${v22Money(point.expenseMinor)}"
            StatsMetric.INCOME -> "收入 ${v22Money(point.incomeMinor)}"
            StatsMetric.NET -> "结余 ${v22Money(point.balanceMinor)}"
        }
    }
    return "${point.label} · $body · ${point.entryCount} 笔"
}

internal fun DrawScope.drawV22LabelsForAxis(
    labels: List<String>,
    plot: V22Plot,
    barMode: Boolean,
    tones: MochiTones,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
) {
    val count = labels.size
    if (count == 0) return
    val sample = measurer.measure(labels.first(), labelStyle).size.width.toFloat()
    val capacity = floor(plot.width / (sample + 16.dp.toPx())).toInt().coerceAtLeast(1)
    val stride = ceil(count.toFloat() / capacity).toInt().coerceAtLeast(1)
    val indices = ArrayList<Int>(count)
    var index = 0
    while (index < count) {
        indices.add(index)
        index += stride
    }
    if (count > 1 && indices.lastOrNull() != count - 1) indices.add(count - 1)
    val gap = 4.dp.toPx()
    val endWidth = measurer.measure(labels.last(), labelStyle).size.width.toFloat()
    val endLeft = (plot.xFor(count - 1, count, barMode) - endWidth / 2)
        .coerceIn(0f, (size.width - endWidth).coerceAtLeast(0f))
    var lastRight = Float.NEGATIVE_INFINITY
    indices.forEach { at ->
        val text = labels[at]
        val width = measurer.measure(text, labelStyle).size.width.toFloat()
        val centerX = plot.xFor(at, count, barMode)
        val left = (centerX - width / 2f).coerceIn(0f, (size.width - width).coerceAtLeast(0f))
        val sharesEndSpace = at != count - 1 && left + width + gap > endLeft
        if ((at == 0 || left >= lastRight + gap) && !sharesEndSpace) {
            drawText(
                textMeasurer = measurer,
                text = text,
                topLeft = Offset(left, plot.bottom + 6.dp.toPx()),
                style = labelStyle.copy(color = tones.muted),
            )
            lastRight = left + width
        }
    }
}

internal fun DrawScope.drawV22EmptyHint(
    tones: MochiTones,
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
) {
    val y = size.height * 0.52f
    drawLine(
        color = tones.line,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1.2.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 7.dp.toPx())),
    )
    val layout = measurer.measure(text, style)
    drawText(
        textMeasurer = measurer,
        text = text,
        topLeft = Offset(
            ((size.width - layout.size.width) / 2f).coerceAtLeast(0f),
            y - layout.size.height - 8.dp.toPx(),
        ),
        style = style,
    )
}

internal fun DrawScope.drawV22CenteredText(text: String, style: TextStyle, measurer: TextMeasurer) {
    val layout = measurer.measure(text, style)
    drawText(
        textMeasurer = measurer,
        text = text,
        topLeft = Offset(
            ((size.width - layout.size.width) / 2f).coerceAtLeast(0f),
            (size.height - layout.size.height) / 2f,
        ),
        style = style,
    )
}

internal fun DrawScope.drawV22SeriesDot(center: Offset, color: Color, tones: MochiTones) {
    drawCircle(tones.card, 5.4.dp.toPx(), center)
    drawCircle(color, 3.dp.toPx(), center)
}

internal fun DrawScope.drawV22TrendGrid(
    axis: V22Axis,
    plot: V22Plot,
    tones: MochiTones,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
) {
    for (tick in axis.ticks) {
        val y = plot.yFor(tick, axis)
        drawLine(
            color = tones.line.copy(alpha = 0.5f),
            start = Offset(plot.left, y),
            end = Offset(plot.right, y),
            strokeWidth = 1.dp.toPx(),
        )
        if (DisplayStyle.maskAmounts) continue
        val text = v22AxisText(tick, axis.inTenThousands)
        val layout = measurer.measure(text, labelStyle)
        drawText(
            textMeasurer = measurer,
            text = text,
            topLeft = Offset(
                (plot.left - 6.dp.toPx() - layout.size.width).coerceAtLeast(0f),
                y - layout.size.height / 2f,
            ),
            style = labelStyle,
        )
    }
    if (axis.min < -1e-9) {
        val zeroY = plot.yFor(0.0, axis)
        drawLine(
            color = tones.ink.copy(alpha = 0.28f),
            start = Offset(plot.left, zeroY),
            end = Offset(plot.right, zeroY),
            strokeWidth = 1.4.dp.toPx(),
        )
    }
    drawLine(
        color = tones.line,
        start = Offset(plot.left, plot.bottom),
        end = Offset(plot.right, plot.bottom),
        strokeWidth = 1.dp.toPx(),
    )
}
