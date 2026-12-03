package com.mochi.ledger.ui.stats

import com.mochi.ledger.ui.animationsEnabled
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.domain.DisplayStyle
import com.mochi.ledger.domain.MerchantRow
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.PacingPoint
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * V2.2 统计页图表层（契约见 `docs/v2.2/STATS_ARCHITECTURE.md` 第 5 节）。
 *
 * 设计约束：
 *  1. 只依赖 Compose 与 `StatsV22Model`（以及分析层公开的 `MerchantRow`），不直接吃
 *     `StatsAnalyticsResult`；页面负责把分析结果映射成这里的展示数据。
 *  2. 金额一律用整数分（Long）表达，只在画刻度 / 写文字那一刻换成元或万元，避免浮点累加误差。
 *  3. 颜色、字号、圆角全部来自 `LocalTones` / `MochiType`；亮暗主题、大字号、超长分类名都要能落位。
 *  4. 空列表只给一句文字提示，绝不画假数据；坐标轴/热力色阶在无有效数据时整块让位给提示。
 *  5. 动效用绘制进度驱动生长；系统关闭动画时直接落位，不保留无用的动画时钟。
 */
// ---------------------------------------------------------------------------
// 数据契约（名字/字段必须与 STATS_ARCHITECTURE.md 第 5 节一致）
// ---------------------------------------------------------------------------

/** 趋势图的一个时间桶。金额单位为分。 */
data class V22TrendPoint(
    val label: String,
    val startDate: LocalDate,
    val endDateInclusive: LocalDate,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val balanceMinor: Long,
    val entryCount: Int,
)

/** 环形图 / 排行 / 树图共用的一个分类分片。 */
data class V22Slice(
    val id: String,
    val name: String,
    val amountMinor: Long,
    val entryCount: Int,
    val share: Float,
    val color: Color? = null,
    val iconKey: String? = null,
)

/** 星期分布柱。 */
data class V22WeekdayBar(
    val label: String,
    val totalMinor: Long,
    val averageMinor: Long,
)

/** 时段分布柱。 */
data class V22HourBar(
    val label: String,
    val amountMinor: Long,
)

/** 月历的一格。[level] 为 0..4 档支出热力，0 表示无支出。 */
data class V22CalendarCell(
    val date: LocalDate,
    val inRange: Boolean,
    val hasEntries: Boolean,
    val expenseMinor: Long,
    val level: Int,
)

// ---------------------------------------------------------------------------
// 尺寸与常量
// ---------------------------------------------------------------------------

private val V22TrendHeight = 152.dp
private val V22DonutSize = 160.dp
private val V22TreemapHeight = 190.dp
private val V22WeekdayHeight = 148.dp
private val V22HourHeight = 136.dp
private val V22CalendarCellHeight = 40.dp

/** 图表初次进入用常规档，选中的读取不延迟。 */
private val V22AnimationMillis = MochiMotion.standardMillis

private val V22DashPattern = floatArrayOf(10f, 8f)
private val V22CursorDash = floatArrayOf(3.5f, 4f)

// ---------------------------------------------------------------------------
// 金额 / 占比 / 颜色的纯函数工具
// ---------------------------------------------------------------------------

/** 从右往左每三位插一个逗号："1234567" -> "1,234,567"。 */
private fun v22GroupDigits(digits: String): String {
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

/** 绝对金额（分）-> 千分位「元」串，不带符号、不带货币符号。 */
private fun v22YuanBody(magnitudeMinor: Long): String {
    val whole = magnitudeMinor / 100L
    val cents = (magnitudeMinor % 100L).toInt()
    if (cents == 0) return v22GroupDigits(whole.toString())
    val fraction = if (cents % 10 == 0) (cents / 10).toString() else cents.toString().padStart(2, '0')
    return v22GroupDigits(whole.toString()) + "." + fraction
}

/** 整数分 -> "¥1,234.50" / "-¥80.00"；图例与 KPI 必须同一套两位小数口径。 */
private fun v22Money(minor: Long): String = Money.formatMinor(minor)

/** 大额紧凑展示："¥1.2万"，避免中心文字把环形挤爆。 */
private fun v22CompactMoney(minor: Long): String {
    if (DisplayStyle.maskAmounts) return "¥•••"
    val magnitude = if (minor == Long.MIN_VALUE) Long.MAX_VALUE else abs(minor)
    val yuan = magnitude / 100.0
    val sign = if (minor < 0L) "-¥" else "¥"
    return if (yuan >= 10_000.0) sign + v22Trim(yuan / 10_000.0, 1) + "万" else sign + v22YuanBody(magnitude)
}

/** 数字转字符串，最多 [maxDecimals] 位小数，末尾 0 去掉，支持负数。 */
private fun v22Trim(value: Double, maxDecimals: Int): String {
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
    return if (negative) "-" + body else body
}

private fun v22AxisText(value: Double, inTenThousands: Boolean): String {
    return if (inTenThousands) v22Trim(value / 10_000.0, 2) else v22Trim(value, 2)
}

/** 把任意步长收敛到 1 / 2 / 5 × 10^n，刻度才会长成"好看"的数。 */
private fun v22NiceStep(raw: Double): Double {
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

/** 0..1 占比 -> "32.4%"；极小值用 "<0.1%"，不显示"0.0%"制造歧义。 */
private fun v22Percent(share: Float): String {
    if (!share.isFinite()) return "0%"
    val percent = share * 100f
    return when {
        percent <= 0f -> "0%"
        percent < 0.1f -> "<0.1%"
        else -> v22Trim(percent.toDouble(), 1) + "%"
    }
}

/** 深色底上用浅字、浅色底上用深字，保证亮暗主题下树图/日历文字都可读。 */
private fun v22LabelOn(background: Color): Color =
    if (background.luminance() > 0.42f) Color(0xFF1F2E28) else Color(0xFFF7F5EE)

/** 分类色板：与旧图表一致，全部来自主题令牌。 */
private fun v22Palette(tones: MochiTones): List<Color> = listOf(
    tones.pine,
    tones.coral,
    tones.gold,
    tones.moss,
    tones.blue,
    tones.lilac,
    tones.peach,
    tones.pineDeep,
)

private fun v22SliceColor(tones: MochiTones, index: Int): Color {
    val palette = v22Palette(tones)
    return palette[((index % palette.size) + palette.size) % palette.size]
}

private fun v22ResolvedSliceColor(slice: V22Slice, tones: MochiTones, index: Int): Color =
    slice.color ?: v22SliceColor(tones, index)

private fun v22MetricValue(point: V22TrendPoint, metric: StatsMetric): Long = when (metric) {
    StatsMetric.EXPENSE -> point.expenseMinor
    StatsMetric.INCOME -> point.incomeMinor
    StatsMetric.NET -> point.balanceMinor
}

private fun v22MetricColor(metric: StatsMetric, tones: MochiTones): Color = when (metric) {
    StatsMetric.EXPENSE -> tones.pine
    StatsMetric.INCOME -> tones.moss
    StatsMetric.NET -> tones.pine
}

/** 日历热力 4 档：与卡片底色的混合比例，级别越高越深。 */
private fun v22HeatFraction(level: Int): Float = when (level.coerceIn(1, 4)) {
    1 -> 0.22f
    2 -> 0.42f
    3 -> 0.62f
    else -> 0.82f
}

/** 文本过长时按宽度截断并补省略号；返回空串表示放不下。 */
private fun v22FitText(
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

// ---------------------------------------------------------------------------
// 通用小件
// ---------------------------------------------------------------------------

/** 空态：只给一句文字，占住版面高度，避免图表区域塌陷导致页面跳动。 */
@Composable
private fun V22EmptyBox(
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

/** 图例项：圆点或虚线样本 + 文字；[onClick] 非空时可点（用于 COMPARE 双序列开关）。 */
@Composable
private fun V22LegendItem(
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

// ---------------------------------------------------------------------------
// 趋势图：面积 / 折线 / 柱状 / 收支对比 + 上一周期虚线 + 点选游标
// ---------------------------------------------------------------------------

private data class V22Axis(val min: Double, val max: Double, val ticks: List<Double>) {
    val isEmpty: Boolean get() = ticks.isEmpty() || max <= min
    val inTenThousands: Boolean get() = maxOf(abs(min), abs(max)) >= 10_000.0
}

private class V22Plot(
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

private fun v22Plot(density: Density, width: Float, height: Float, gutter: Dp): V22Plot {
    val left = density.run { gutter.toPx() }
    val right = (width - density.run { 10.dp.toPx() }).coerceAtLeast(left + 8f)
    val top = density.run { 10.dp.toPx() }
    val bottom = (height - density.run { 24.dp.toPx() }).coerceAtLeast(top + 8f)
    return V22Plot(left, top, right, bottom)
}

/** 趋势轴：把「元」值收敛到 0 对称可见的 4–6 条 nice 刻度；全 0 返回空轴（空态）。 */
private fun v22BuildAxis(values: List<Double>): V22Axis {
    val finite = values.filter { it.isFinite() }
    if (finite.isEmpty()) return V22Axis(0.0, 0.0, emptyList())
    var low = finite.minOrNull() ?: 0.0
    var high = finite.maxOrNull() ?: 0.0
    if (low > 0.0) low = 0.0
    if (high < 0.0) high = 0.0
    if (low == 0.0 && high == 0.0) return V22Axis(0.0, 0.0, emptyList())
    val span = high - low
    var step = v22NiceStep(span / 4.0).coerceAtLeast(1e-6)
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

/** 点按 / 横向拖动的命中：横向只认图内，纵向事件留给外层滚动。 */
private fun Modifier.v22TrendScrub(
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

private fun v22TrendIndexAt(x: Float, plot: V22Plot, count: Int, barMode: Boolean): Int {
    if (count <= 1) return 0
    val ratio = ((x - plot.left) / plot.width).coerceIn(0f, 1f)
    return if (barMode) {
        floor(ratio * count).toInt().coerceIn(0, count - 1)
    } else {
        (ratio * (count - 1)).roundToInt().coerceIn(0, count - 1)
    }
}

private fun v22Polyline(points: List<Offset>): Path = Path().apply {
    points.forEachIndexed { index, offset ->
        if (index == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y)
    }
}

private fun v22TrendReadout(point: V22TrendPoint, metric: StatsMetric, kind: ChartKind): String {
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

/**
 * 趋势图。支持四种形态、三种指标、上一周期虚线、负结余零轴。
 *
 * 交互：点按或横向拖动选择最近的桶，选中处画竖线并回调 [onSelectIndex]；
 * 回调由页面写入 `StatsPageUiState.selectedTrendIndex`，组件本身不藏选中态。
 *
 * @param comparePrevious 为 true 且 [previousPoints] 非空时，额外画上一周期虚线。
 */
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
            if (comparePrevious) {
                previousPoints.forEach { values.add(v22MetricValue(it, metric) / 100.0) }
            }
        }
        v22BuildAxis(values)
    }
    val isEmpty = axis.isEmpty
    val tickStyle = MochiType.small.copy(
        fontSize = 9.5.sp,
        color = tones.muted,
        fontFeatureSettings = "tnum",
    )
    val hideAmounts = DisplayStyle.maskAmounts
    val gutter: Dp = remember(axis, tickStyle, measurer, density, hideAmounts) {
        if (axis.ticks.isEmpty() || hideAmounts) {
            0.dp
        } else {
            val widest = axis.ticks.maxOf { measurer.measure(v22AxisText(it, axis.inTenThousands), tickStyle).size.width }
            with(density) { (widest + 10.dp.toPx()).toDp() }
        }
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
        if (!isEmpty && !hideAmounts) {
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
                    if (isEmpty) {
                        Modifier
                    } else {
                        Modifier.v22TrendScrub(points.size, barMode, gutter) { index ->
                            reportSelection.value(index)
                        }
                    },
                ),
        ) {
            if (isEmpty) {
                drawV22EmptyHint(tones, measurer, "这段时间还没有记录", MochiType.body.copy(color = tones.muted))
                return@Canvas
            }
            drawV22TrendChart(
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
            )
        }
        Spacer(Modifier.height(6.dp))
        if (showLegend) Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (kind == ChartKind.COMPARE) {
                V22LegendItem(
                    tones = tones,
                    color = tones.coral,
                    label = "支出",
                    enabled = showExpense,
                    onClick = { showExpense = !showExpense },
                    modifier = Modifier.weight(1f),
                )
                V22LegendItem(
                    tones = tones,
                    color = tones.moss,
                    label = "收入",
                    enabled = showIncome,
                    onClick = { showIncome = !showIncome },
                    modifier = Modifier.weight(1f),
                )
                if (comparePrevious && previousPoints.isNotEmpty()) {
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
                V22LegendItem(
                    tones = tones,
                    color = v22MetricColor(metric, tones),
                    label = metric.label,
                    modifier = Modifier.weight(1f),
                )
                if (comparePrevious && previousPoints.isNotEmpty()) {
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
}

/**
 * 累计消耗节奏曲线：对比本期累计支出、上期同期累计（虚线）与预算线性参考线（点虚线）。
 */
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
    val isEmpty = axis.isEmpty
    val tickStyle = MochiType.small.copy(
        fontSize = 9.5.sp,
        color = tones.muted,
        fontFeatureSettings = "tnum",
    )
    val hideAmounts = DisplayStyle.maskAmounts
    val gutter: Dp = remember(axis, tickStyle, measurer, density, hideAmounts) {
        if (axis.ticks.isEmpty() || hideAmounts) {
            0.dp
        } else {
            val widest = axis.ticks.maxOf { measurer.measure(v22AxisText(it, axis.inTenThousands), tickStyle).size.width }
            with(density) { (widest + 10.dp.toPx()).toDp() }
        }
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

    Column(modifier = modifier.fillMaxWidth()) {
        if (!isEmpty && !hideAmounts) {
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
                .semantics {
                    contentDescription = if (activePoint != null) {
                        "累计消费节奏图，${activePoint.label} 累计 ${v22Money(activePoint.currentCumulativeMinor)}"
                    } else {
                        "累计消费节奏图，共 ${points.size} 个时间点。"
                    }
                }
                .then(
                    if (isEmpty) Modifier
                    else Modifier.v22TrendScrub(points.size, barMode = false, gutter = gutter) { index ->
                        reportSelection.value(index)
                    },
                ),
        ) {
            if (isEmpty) {
                drawV22EmptyHint(tones, measurer, "这段时间还没有累计消费", MochiType.body.copy(color = tones.muted))
                return@Canvas
            }
            val plot = v22Plot(this, size.width, size.height, gutter)
            val progress = (if (motionOn) animatedGrowth.value else 1f).coerceIn(0f, 1f)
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
                    drawPath(
                        path = area,
                        brush = Brush.verticalGradient(
                            colors = listOf(tones.pine.copy(alpha = 0.16f), Color.Transparent),
                            startY = plot.top,
                            endY = plot.bottom,
                        ),
                    )
                    drawPath(
                        path = v22Polyline(currentOffsets),
                        color = tones.pine,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
            if (progress >= 0.99f) {
                currentOffsets.lastOrNull()?.let { endDot ->
                    drawV22SeriesDot(endDot, tones.pine, tones)
                }
            }

            if (active != null && active in currentOffsets.indices) {
                val cursorOffset = currentOffsets[active]
                drawLine(
                    color = tones.ink.copy(alpha = 0.30f),
                    start = Offset(cursorOffset.x, plot.top),
                    end = Offset(cursorOffset.x, plot.bottom),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(V22CursorDash),
                )
                points[active].previousCumulativeMinor?.let { prevVal ->
                    drawCircle(
                        color = tones.muted,
                        radius = 2.6.dp.toPx(),
                        center = Offset(cursorOffset.x, plot.yFor(prevVal / 100.0, axis)),
                    )
                }
                drawV22SeriesDot(cursorOffset, tones.pine, tones)
            }

            drawV22LabelsForAxis(points.map { it.label }, plot, barMode = false, tones, measurer, tickStyle)
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            V22LegendItem(tones = tones, color = tones.pine, label = "本期累计")
            if (hasPrevious) {
                V22LegendItem(tones = tones, color = tones.muted, label = "上期同期", dashed = true)
            }
            if (hasBudgetGuide) {
                V22LegendItem(tones = tones, color = tones.gold, label = "预算进度", dashed = true)
            }
        }
    }
}

private fun DrawScope.drawV22LabelsForAxis(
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

private fun DrawScope.drawV22TrendChart(
    points: List<V22TrendPoint>,
    previousPoints: List<V22TrendPoint>,
    metric: StatsMetric,
    kind: ChartKind,
    comparePrevious: Boolean,
    showExpense: Boolean,
    showIncome: Boolean,
    axis: V22Axis,
    tones: MochiTones,
    growth: Float,
    active: Int?,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    gutter: Dp,
    averageMinor: Long? = null,
    averageLabel: String = "日均",
) {
    val plot = v22Plot(this, size.width, size.height, gutter)
    val progress = growth.coerceIn(0f, 1f)

    drawV22TrendGrid(axis, plot, tones, measurer, labelStyle)

    if (!DisplayStyle.maskAmounts && averageMinor != null && averageMinor > 0L && kind == ChartKind.BAR && metric != StatsMetric.NET && !axis.isEmpty) {
        val avgValue = averageMinor / 100.0
        if (avgValue in axis.min..axis.max) {
            val avgY = plot.yFor(avgValue, axis)
            drawLine(
                color = tones.muted.copy(alpha = 0.5f),
                start = Offset(plot.left, avgY),
                end = Offset(plot.right, avgY),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(V22DashPattern),
            )
            val avgTextStyle = labelStyle.copy(color = tones.muted)
            val avgLayout = measurer.measure(averageLabel, avgTextStyle)
            val padX = 5.dp.toPx()
            val padY = 2.dp.toPx()
            val labelX = (plot.left + 4.dp.toPx()).coerceAtMost((plot.right - avgLayout.size.width - padX * 2).coerceAtLeast(plot.left))
            val labelY = (avgY - avgLayout.size.height - padY * 2 - 2.dp.toPx()).coerceAtLeast(plot.top)
            drawRoundRect(
                color = tones.card.copy(alpha = 0.88f),
                topLeft = Offset(labelX - padX, labelY),
                size = Size(avgLayout.size.width + padX * 2, avgLayout.size.height + padY * 2),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            drawText(
                textMeasurer = measurer,
                text = averageLabel,
                topLeft = Offset(labelX, labelY + padY),
                style = avgTextStyle,
            )
        }
    }

    if (comparePrevious && previousPoints.isNotEmpty()) {
        drawV22PreviousSeries(
            previousPoints = previousPoints,
            plot = plot,
            axis = axis,
            tones = tones,
            metric = metric,
            kind = kind,
            showExpense = showExpense,
            showIncome = showIncome,
            alpha = 0.5f * progress,
        )
    }

    if (kind == ChartKind.COMPARE && !showExpense && !showIncome) {
        drawV22CenteredText("点按图例打开要看的序列", MochiType.body.copy(color = tones.muted), measurer)
        return
    }

    when (kind) {
        ChartKind.AREA, ChartKind.LINE -> drawV22LineSeries(
            points = points,
            metric = metric,
            kind = kind,
            plot = plot,
            axis = axis,
            tones = tones,
            progress = progress,
        )
        ChartKind.BAR -> drawV22SingleBars(
            points = points,
            metric = metric,
            plot = plot,
            axis = axis,
            tones = tones,
            progress = progress,
        )
        ChartKind.COMPARE -> drawV22CompareBars(
            points = points,
            plot = plot,
            axis = axis,
            tones = tones,
            showExpense = showExpense,
            showIncome = showIncome,
            progress = progress,
        )
    }

    drawV22TrendCursor(
        points = points,
        metric = metric,
        kind = kind,
        plot = plot,
        axis = axis,
        tones = tones,
        active = active,
        showExpense = showExpense,
        showIncome = showIncome,
    )
    drawV22TrendXLabels(points, plot, kind, tones, measurer, labelStyle)
}

private fun DrawScope.drawV22TrendGrid(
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
    // 负值区间才画零轴：结余穿零时它是唯一能读正负的基准线。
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

private fun DrawScope.drawV22PreviousSeries(
    previousPoints: List<V22TrendPoint>,
    plot: V22Plot,
    axis: V22Axis,
    tones: MochiTones,
    metric: StatsMetric,
    kind: ChartKind,
    showExpense: Boolean,
    showIncome: Boolean,
    alpha: Float,
) {
    if (alpha <= 0.01f) return
    val count = previousPoints.size
    val series = ArrayList<Pair<List<Double>, Color>>(2)
    if (kind == ChartKind.COMPARE) {
        if (showExpense) {
            series.add(previousPoints.map { it.expenseMinor / 100.0 } to tones.coral)
        }
        if (showIncome) {
            series.add(previousPoints.map { it.incomeMinor / 100.0 } to tones.moss)
        }
    } else if (count > 0) {
        series.add(
            previousPoints.map { v22MetricValue(it, metric) / 100.0 } to v22MetricColor(metric, tones),
        )
    }
    series.forEach { (values, color) ->
        val offsets = values.mapIndexed { index, value ->
            Offset(plot.xFor(index, values.size, false), plot.yFor(value, axis))
        }
        if (offsets.size >= 2) {
            drawPath(
                path = v22Polyline(offsets),
                color = color.copy(alpha = alpha),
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

private fun DrawScope.drawV22LineSeries(
    points: List<V22TrendPoint>,
    metric: StatsMetric,
    kind: ChartKind,
    plot: V22Plot,
    axis: V22Axis,
    tones: MochiTones,
    progress: Float,
) {
    val color = v22MetricColor(metric, tones)
    val count = points.size
    val offsets = points.mapIndexed { index, point ->
        Offset(
            plot.xFor(index, count, false),
            plot.yFor(v22MetricValue(point, metric) / 100.0, axis),
        )
    }
    val reveal = plot.left + plot.width * progress.coerceIn(0f, 1f)
    clipRect(left = 0f, top = 0f, right = reveal, bottom = size.height) {
        if (kind == ChartKind.AREA && offsets.size >= 2) {
            val zeroY = plot.yFor(0.0, axis)
            val area = Path().apply {
                moveTo(offsets.first().x, zeroY)
                offsets.forEach { lineTo(it.x, it.y) }
                lineTo(offsets.last().x, zeroY)
                close()
            }
            drawPath(
                path = area,
                brush = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = 0.20f), color.copy(alpha = 0.02f)),
                    startY = plot.top,
                    endY = plot.bottom,
                ),
            )
        }
        if (offsets.size >= 2) {
            drawPath(
                path = v22Polyline(offsets),
                color = color,
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        } else if (offsets.size == 1) {
            drawCircle(color, 4.dp.toPx(), offsets.first())
        }
        if (offsets.size in 2..14) {
            offsets.forEach { offset ->
                drawCircle(tones.card, 4.2.dp.toPx(), offset)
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
    val slot = plot.width / count
    val barWidth = (slot * 0.6f).coerceIn(3.dp.toPx(), 24.dp.toPx())
    val corner = CornerRadius(min(barWidth / 2f, 4.dp.toPx()))
    points.forEachIndexed { index, point ->
        val value = v22MetricValue(point, metric) / 100.0
        if (value == 0.0) return@forEachIndexed
        val color = if (value < 0.0) tones.coral else v22MetricColor(metric, tones)
        val centerX = plot.xFor(index, count, true)
        val valueY = plot.yFor(value, axis)
        val fullHeight = abs(zeroY - valueY)
        val height = (fullHeight * progress.coerceIn(0f, 1f)).coerceAtLeast(1.dp.toPx())
        val top = if (value >= 0.0) zeroY - height else zeroY
        drawRoundRect(
            color = color,
            topLeft = Offset(centerX - barWidth / 2f, top),
            size = Size(barWidth, height),
            cornerRadius = corner,
        )
    }
}

private fun DrawScope.drawV22CompareBars(
    points: List<V22TrendPoint>,
    plot: V22Plot,
    axis: V22Axis,
    tones: MochiTones,
    showExpense: Boolean,
    showIncome: Boolean,
    progress: Float,
) {
    val count = points.size
    val visible = ArrayList<Pair<Color, (V22TrendPoint) -> Long>>(2)
    if (showExpense) visible.add(tones.coral to { point: V22TrendPoint -> point.expenseMinor })
    if (showIncome) visible.add(tones.moss to { point: V22TrendPoint -> point.incomeMinor })
    if (visible.isEmpty()) return
    val zeroY = plot.yFor(0.0, axis)
    val slot = plot.width / count
    val barWidth = when (visible.size) {
        1 -> (slot * 0.5f).coerceIn(3.dp.toPx(), 22.dp.toPx())
        else -> (slot * 0.34f).coerceIn(2.5.dp.toPx(), 16.dp.toPx())
    }
    val gap = 1.5.dp.toPx()
    val corner = CornerRadius(min(barWidth / 2f, 3.5.dp.toPx()))
    points.forEachIndexed { index, point ->
        val centerX = plot.xFor(index, count, true)
        visible.forEachIndexed { seriesIndex, series ->
            val (color, valueOf) = series
            val value = valueOf(point) / 100.0
            if (value <= 0.0) return@forEachIndexed
            val valueY = plot.yFor(value, axis)
            val height = (abs(zeroY - valueY) * progress.coerceIn(0f, 1f)).coerceAtLeast(1.dp.toPx())
            val offsetX = when (visible.size) {
                1 -> 0f
                else -> (seriesIndex - (visible.size - 1) / 2f) * (barWidth + gap)
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(color, color.copy(alpha = 0.55f)),
                    startY = zeroY - height,
                    endY = zeroY,
                ),
                topLeft = Offset(centerX + offsetX - barWidth / 2f, zeroY - height),
                size = Size(barWidth, height),
                cornerRadius = corner,
            )
        }
    }
}

private fun DrawScope.drawV22TrendCursor(
    points: List<V22TrendPoint>,
    metric: StatsMetric,
    kind: ChartKind,
    plot: V22Plot,
    axis: V22Axis,
    tones: MochiTones,
    active: Int?,
    showExpense: Boolean,
    showIncome: Boolean,
) {
    if (active == null || active !in points.indices) return
    val count = points.size
    val barMode = kind == ChartKind.BAR || kind == ChartKind.COMPARE
    val x = plot.xFor(active, count, barMode)
    if (barMode) {
        val slot = plot.width / count
        drawRoundRect(
            color = tones.soft.copy(alpha = 0.55f),
            topLeft = Offset(x - slot / 2f, plot.top),
            size = Size(slot, plot.height),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
    }
    drawLine(
        color = tones.ink.copy(alpha = 0.30f),
        start = Offset(x, plot.top),
        end = Offset(x, plot.bottom),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(V22CursorDash),
    )
    val point = points[active]
    if (kind == ChartKind.COMPARE) {
        if (showExpense) {
            drawV22SeriesDot(
                Offset(x, plot.yFor(point.expenseMinor / 100.0, axis)),
                tones.coral,
                tones,
            )
        }
        if (showIncome) {
            drawV22SeriesDot(
                Offset(x, plot.yFor(point.incomeMinor / 100.0, axis)),
                tones.moss,
                tones,
            )
        }
    } else {
        drawV22SeriesDot(
            Offset(x, plot.yFor(v22MetricValue(point, metric) / 100.0, axis)),
            v22MetricColor(metric, tones),
            tones,
        )
    }
}

private fun DrawScope.drawV22SeriesDot(center: Offset, color: Color, tones: MochiTones) {
    drawCircle(tones.card, 5.4.dp.toPx(), center)
    drawCircle(color, 3.dp.toPx(), center)
}

private fun DrawScope.drawV22TrendXLabels(
    points: List<V22TrendPoint>,
    plot: V22Plot,
    kind: ChartKind,
    tones: MochiTones,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
) {
    drawV22LabelsForAxis(
        labels = points.map { it.label },
        plot = plot,
        barMode = kind == ChartKind.BAR || kind == ChartKind.COMPARE,
        tones = tones,
        measurer = measurer,
        labelStyle = labelStyle,
    )
}

/** 无数据：一条虚线 + 一句居中说明。 */
private fun DrawScope.drawV22EmptyHint(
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

private fun DrawScope.drawV22CenteredText(text: String, style: TextStyle, measurer: TextMeasurer) {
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

// ---------------------------------------------------------------------------
// 环形图：中心总金额 + 支出构成，扇区点选，图例含金额/占比
// ---------------------------------------------------------------------------

private class V22DonutGeometry(
    val center: Offset,
    val radius: Float,
    val stroke: Float,
)

private fun v22DonutGeometry(density: Density, width: Float, height: Float): V22DonutGeometry {
    val side = min(width, height)
    val stroke = density.run { 22.dp.toPx() }
    val pad = density.run { 5.dp.toPx() }
    val radius = (side / 2f - pad - stroke / 2f).coerceAtLeast(stroke)
    return V22DonutGeometry(Offset(width / 2f, height / 2f), radius, stroke)
}

private fun v22DonutIndexAt(
    position: Offset,
    geometry: V22DonutGeometry,
    cumulativeAngles: FloatArray,
    tolerance: Float,
): Int? {
    if (cumulativeAngles.isEmpty()) return null
    val dx = position.x - geometry.center.x
    val dy = position.y - geometry.center.y
    val distance = sqrt(dx * dx + dy * dy)
    val outer = geometry.radius + geometry.stroke / 2f + tolerance
    val inner = (geometry.radius - geometry.stroke / 2f - tolerance).coerceAtLeast(0f)
    if (distance > outer || distance < inner) return null
    val raw = (atan2(dy, dx) * 180.0 / PI).toFloat() + 90f
    val angle = ((raw % 360f) + 360f) % 360f
    for (index in cumulativeAngles.indices) {
        if (angle <= cumulativeAngles[index] + 0.0001f) return index
    }
    return cumulativeAngles.lastIndex
}

/**
 * 支出构成环形图。中心固定展示总金额 + "支出构成"，扇区可点，图例文字带金额和占比，
 * 不依赖颜色单独传达信息。
 *
 * @param totalMinor 页面口径的总金额；为 0 时退回分片求和。
 * @param selectedId 受控选中分片 id。
 */
@Composable
fun V22DonutChart(
    slices: List<V22Slice>,
    totalMinor: Long,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    centerLabel: String = "支出构成",
    showLegend: Boolean = true,
) {
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val items = remember(slices) { slices.filter { it.amountMinor > 0L } }
    val sum = remember(items) { items.sumOf { it.amountMinor } }
    if (items.isEmpty() || sum <= 0L) {
        V22EmptyBox("这段时间还没有支出构成", modifier = modifier, height = V22DonutSize)
        return
    }
    val reportSelect = rememberUpdatedState(onSelect)
    val cumulativeAngles = remember(items, sum) {
        val result = FloatArray(items.size)
        var accumulated = 0.0
        items.forEachIndexed { index, slice ->
            accumulated += slice.amountMinor.toDouble() / sum.toDouble()
            result[index] = (accumulated * 360.0).toFloat().coerceIn(0f, 360f)
        }
        if (result.isNotEmpty()) result[result.lastIndex] = 360f
        result
    }
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22DonutGrowth",
    )
    val selectedIndex = items.indexOfFirst { it.id == selectedId }
    val displayTotal = if (totalMinor > 0L) totalMinor else sum

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(V22DonutSize), contentAlignment = Alignment.Center) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(items) {
                        detectTapGestures { offset ->
                            val geometry = v22DonutGeometry(this, size.width.toFloat(), size.height.toFloat())
                            val index = v22DonutIndexAt(
                                position = offset,
                                geometry = geometry,
                                cumulativeAngles = cumulativeAngles,
                                tolerance = 12.dp.toPx(),
                            )
                            if (index != null && index in items.indices) {
                                reportSelect.value(items[index].id)
                            }
                        }
                    },
            ) {
                val geometry = v22DonutGeometry(this, size.width, size.height)
                drawCircle(
                    color = tones.soft,
                    radius = geometry.radius,
                    center = geometry.center,
                    style = Stroke(width = geometry.stroke),
                )
                val topLeft = Offset(
                    geometry.center.x - geometry.radius,
                    geometry.center.y - geometry.radius,
                )
                val arcSize = Size(geometry.radius * 2f, geometry.radius * 2f)
                // 选中扇区最后画，宽描边压在相邻片上，选中态才清晰。
                val order = items.indices.sortedBy { if (it == selectedIndex) 1 else 0 }
                order.forEach { index ->
                    val start = if (index == 0) 0f else cumulativeAngles[index - 1]
                    val end = cumulativeAngles[index]
                    val sweep = (end - start).coerceAtLeast(0f)
                    val gap = if (items.size > 1) 1.2f else 0f
                    val growth = if (motionOn) animatedGrowth.value else 1f
                    val drawnSweep = (sweep - gap).coerceAtLeast(0.4f) * growth.coerceIn(0f, 1f)
                    val isSelected = index == selectedIndex
                    val color = v22ResolvedSliceColor(items[index], tones, index)
                    val alpha = if (selectedIndex < 0 || isSelected) 1f else 0.42f
                    drawArc(
                        color = color.copy(alpha = alpha),
                        startAngle = -90f + start + gap / 2f,
                        sweepAngle = drawnSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(
                            width = if (isSelected) geometry.stroke + 5.dp.toPx() else geometry.stroke,
                            cap = if (items.size > 1) StrokeCap.Butt else StrokeCap.Round,
                        ),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (abs(displayTotal) >= 100_000_000L) v22CompactMoney(displayTotal) else v22Money(displayTotal),
                    style = MochiType.moneyAt(16.sp),
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(116.dp),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = centerLabel,
                    style = MochiType.label.copy(fontSize = 11.sp),
                    color = tones.muted,
                    maxLines = 1,
                )
            }
        }
        if (showLegend) {
            Spacer(Modifier.height(10.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { index, slice ->
                    val share = if (slice.share.isFinite() && slice.share > 0f) {
                        slice.share
                    } else {
                        slice.amountMinor.toFloat() / sum.toFloat()
                    }
                    val selected = index == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                            .then(
                                if (selected) {
                                    Modifier
                                        .background(tones.soft.copy(alpha = 0.8f), RoundedCornerShape(9.dp))
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                } else {
                                    Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                },
                            )
                            .clickable { reportSelect.value(slice.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(v22ResolvedSliceColor(slice, tones, index), CircleShape),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = slice.name,
                            style = MochiType.body,
                            color = tones.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = v22Money(slice.amountMinor),
                                style = MochiType.moneySm,
                                color = tones.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = v22Percent(share),
                                style = MochiType.small,
                                color = tones.muted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 分类排行：横向进度按总额占比，整行可点
// ---------------------------------------------------------------------------

@Composable
fun V22CategoryRank(
    slices: List<V22Slice>,
    onSelect: (String) -> Unit,
    onDrill: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    selectedId: String? = null,
) {
    val tones = LocalTones.current
    if (slices.isEmpty()) {
        V22EmptyBox("这段时间还没有分类数据", modifier = modifier, height = 150.dp)
        return
    }
    val total = slices.sumOf { it.amountMinor.coerceAtLeast(0L) }.coerceAtLeast(1L)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        slices.forEachIndexed { index, slice ->
            val isSelected = selectedId == slice.id
            val color = v22ResolvedSliceColor(slice, tones, index)
            val share = if (slice.share.isFinite() && slice.share > 0f) {
                slice.share
            } else {
                slice.amountMinor.coerceAtLeast(0L).toFloat() / total.toFloat()
            }
            val fraction = if (slice.amountMinor <= 0L) 0f else share.coerceIn(0.02f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("category_rank_row_${slice.id}")
                    .padding(vertical = 2.dp)
                    .background(if (isSelected) tones.pineSoft else tones.card.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .then(if (isSelected) Modifier.border(1.dp, tones.pine.copy(alpha = .55f), RoundedCornerShape(10.dp)) else Modifier)
                    .semantics { selected = isSelected }
                    .clickable {
                        // 排行视图按验收口径“点整行下钻”；合成桶（其他/未分类）没有明细，退回选中。
                        if (onDrill != null) onDrill(slice.id) else onSelect(slice.id)
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${index + 1}",
                        style = MochiType.label.copy(
                            color = if (index < 3) tones.coral else tones.muted,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        modifier = Modifier.width(20.dp),
                    )
                    Text(
                        text = slice.name,
                        style = MochiType.body.copy(fontWeight = FontWeight.Medium),
                        color = tones.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = v22Money(slice.amountMinor),
                        style = MochiType.moneySm,
                        color = tones.ink,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(tones.soft, RoundedCornerShape(3.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .background(color, RoundedCornerShape(3.dp)),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = v22Percent(share),
                        style = MochiType.small,
                        color = tones.muted,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${slice.entryCount} 笔",
                        style = MochiType.small,
                        color = tones.muted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 树图：面积映射金额，标签省略，块可点
// ---------------------------------------------------------------------------

private class V22TreemapBlock(
    val slice: V22Slice,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    fun contains(x: Float, y: Float): Boolean =
        x >= left && x <= right && y >= top && y <= bottom
}

/**
 * squarified treemap：按金额降序，逐行放置，每行选择让最差长宽比最小的项数。
 * 面积严格等比例映射金额；浮点兜底把剩余项铺在余下区域，保证不丢数据。
 */
private fun v22TreemapBlocks(
    slices: List<V22Slice>,
    width: Float,
    height: Float,
    gap: Float,
): List<V22TreemapBlock> {
    val items = slices.filter { it.amountMinor > 0L }.sortedByDescending { it.amountMinor }
    if (items.isEmpty() || width <= 1f || height <= 1f) return emptyList()
    val total = items.sumOf { it.amountMinor }.toDouble()
    if (total <= 0.0) return emptyList()
    val scale = width.toDouble() * height.toDouble() / total
    val blocks = ArrayList<V22TreemapBlock>(items.size)
    var x = 0f
    var y = 0f
    var w = width
    var h = height
    var index = 0
    while (index < items.size && w > 1f && h > 1f) {
        val side = min(w, h)
        var rowSum = 0.0
        var bestWorst = Double.MAX_VALUE
        var take = 0
        while (index + take < items.size) {
            val area = items[index + take].amountMinor.toDouble() * scale
            val candidateSum = rowSum + area
            val thickness = candidateSum / side
            if (thickness <= 0.0) break
            var worst = 0.0
            for (k in 0..take) {
                val itemArea = items[index + k].amountMinor.toDouble() * scale
                val length = itemArea / thickness
                if (length > 0.0) {
                    worst = max(worst, max(thickness / length, length / thickness))
                }
            }
            if (take > 0 && worst > bestWorst) break
            bestWorst = worst
            rowSum = candidateSum
            take++
        }
        if (take <= 0) break
        val thickness = (rowSum / side).toFloat().coerceAtLeast(0.5f)
        if (w >= h) {
            val stripWidth = thickness.coerceAtMost(w)
            var cursor = y
            for (k in 0 until take) {
                val itemArea = items[index + k].amountMinor.toDouble() * scale
                val itemHeight = if (stripWidth > 0.5f) {
                    (itemArea / stripWidth.toDouble()).toFloat()
                } else {
                    h / take.toFloat()
                }
                val bottom = if (k == take - 1) {
                    y + h
                } else {
                    (cursor + itemHeight).coerceAtMost(y + h)
                }
                blocks.add(
                    V22TreemapBlock(
                        slice = items[index + k],
                        left = x + gap / 2f,
                        top = cursor + gap / 2f,
                        right = x + stripWidth - gap / 2f,
                        bottom = bottom - gap / 2f,
                    ),
                )
                cursor = bottom
            }
            x += stripWidth
            w -= stripWidth
        } else {
            val stripHeight = thickness.coerceAtMost(h)
            var cursor = x
            for (k in 0 until take) {
                val itemArea = items[index + k].amountMinor.toDouble() * scale
                val itemWidth = if (stripHeight > 0.5f) {
                    (itemArea / stripHeight.toDouble()).toFloat()
                } else {
                    w / take.toFloat()
                }
                val right = if (k == take - 1) x + w else (cursor + itemWidth).coerceAtMost(x + w)
                blocks.add(
                    V22TreemapBlock(
                        slice = items[index + k],
                        left = cursor + gap / 2f,
                        top = y + gap / 2f,
                        right = right - gap / 2f,
                        bottom = y + stripHeight - gap / 2f,
                    ),
                )
                cursor = right
            }
            y += stripHeight
            h -= stripHeight
        }
        index += take
    }
    // 浮点误差/极端值兜底：剩余项在余下区域里等宽铺开，保证每笔金额都有面积。
    if (index < items.size && w > 1f && h > 1f) {
        val remaining = items.size - index
        val cellWidth = (w / remaining).coerceAtLeast(0.5f)
        for (k in index until items.size) {
            val offset = (k - index).toFloat() * cellWidth
            blocks.add(
                V22TreemapBlock(
                    slice = items[k],
                    left = x + offset + gap / 2f,
                    top = y + gap / 2f,
                    right = x + offset + cellWidth - gap / 2f,
                    bottom = y + h - gap / 2f,
                ),
            )
        }
    }
    return blocks.filter { it.width > 1f && it.height > 1f }
}

@Composable
fun V22Treemap(
    slices: List<V22Slice>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val reportSelect = rememberUpdatedState(onSelect)
    val positive = remember(slices) { slices.filter { it.amountMinor > 0L } }
    if (positive.isEmpty()) {
        V22EmptyBox("这段时间还没有分类数据", modifier = modifier, height = V22TreemapHeight)
        return
    }
    val total = remember(positive) { positive.sumOf { it.amountMinor }.coerceAtLeast(1L) }
    val labelStyle = MochiType.small.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(V22TreemapHeight)
            .pointerInput(positive) {
                detectTapGestures { offset ->
                    val blocks = v22TreemapBlocks(
                        slices = positive,
                        width = size.width.toFloat(),
                        height = size.height.toFloat(),
                        gap = 2.dp.toPx(),
                    )
                    blocks.lastOrNull { it.contains(offset.x, offset.y) }?.let {
                        reportSelect.value(it.slice.id)
                    }
                }
            },
    ) {
        val blocks = v22TreemapBlocks(positive, size.width, size.height, 2.dp.toPx())
        if (blocks.isEmpty()) {
            drawV22CenteredText("这段时间还没有分类数据", MochiType.body.copy(color = tones.muted), measurer)
            return@Canvas
        }
        blocks.forEach { block ->
            val fill = v22ResolvedSliceColor(block.slice, tones, positive.indexOf(block.slice))
            val textColor = v22LabelOn(fill)
            drawRoundRect(
                color = fill,
                topLeft = Offset(block.left, block.top),
                size = Size(block.width, block.height),
                cornerRadius = CornerRadius(5.dp.toPx()),
            )
            val innerWidth = block.width - 10.dp.toPx()
            if (innerWidth <= 8f || block.height <= 18.dp.toPx()) return@forEach
            val share = block.slice.amountMinor.toFloat() / total.toFloat()
            val name = v22FitText(measurer, block.slice.name, labelStyle, innerWidth)
            if (name.isEmpty()) return@forEach
            val nameLayout = measurer.measure(name, labelStyle)
            drawText(
                textMeasurer = measurer,
                text = name,
                topLeft = Offset(
                    block.left + 5.dp.toPx(),
                    block.top + 5.dp.toPx(),
                ),
                style = labelStyle.copy(color = textColor),
            )
            if (block.height > 40.dp.toPx() && innerWidth > 44.dp.toPx()) {
                val percentText = v22FitText(measurer, v22Percent(share), labelStyle.copy(fontWeight = FontWeight.Normal), innerWidth)
                if (percentText.isNotEmpty()) {
                    drawText(
                        textMeasurer = measurer,
                        text = percentText,
                        topLeft = Offset(
                            block.left + 5.dp.toPx(),
                            block.top + 5.dp.toPx() + nameLayout.size.height + 1.dp.toPx(),
                        ),
                        style = labelStyle.copy(color = textColor.copy(alpha = 0.78f), fontWeight = FontWeight.Normal),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 商户排行：排名/商户/次数/金额或均价，整行可点
// ---------------------------------------------------------------------------

private fun v22MerchantValue(merchant: MerchantRow, sort: MerchantSort): Long = when (sort) {
    MerchantSort.AMOUNT -> merchant.amountMinor
    MerchantSort.COUNT -> merchant.count.toLong()
    MerchantSort.AVG -> merchant.averageMinor
}

@Composable
fun V22MerchantRank(
    merchants: List<MerchantRow>,
    sort: MerchantSort,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    if (merchants.isEmpty()) {
        V22EmptyBox("这段时间还没有商户数据", modifier = modifier, height = 150.dp)
        return
    }
    val rows = remember(merchants, sort) {
        merchants.sortedWith(
            compareByDescending<MerchantRow> { v22MerchantValue(it, sort) }
                .thenByDescending { it.amountMinor },
        )
    }
    val totalAmount = rows.sumOf { it.amountMinor }.coerceAtLeast(1L)
    fun shareOf(row: MerchantRow): Float = row.amountMinor.toFloat() / totalAmount
    val maxShare = rows.maxOf { shareOf(it) }.coerceAtLeast(0.0001f)
    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, merchant ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(merchant.merchant) }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${index + 1}",
                    style = MochiType.label.copy(
                        color = if (index < 3) tones.coral else tones.muted,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    modifier = Modifier.width(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = merchant.displayName,
                        style = MochiType.body.copy(fontWeight = FontWeight.Medium),
                        color = tones.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(tones.soft, RoundedCornerShape(2.dp)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((shareOf(merchant) / maxShare).coerceIn(0f, 1f))
                                .height(3.dp)
                                .background(v22SliceColor(tones, index), RoundedCornerShape(2.dp)),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "占比 ${v22Percent(shareOf(merchant))}",
                        style = MochiType.small,
                        color = tones.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val primary = when (sort) {
                        MerchantSort.AMOUNT -> v22Money(merchant.amountMinor)
                        MerchantSort.COUNT -> "${merchant.count} 次"
                        MerchantSort.AVG -> v22Money(merchant.averageMinor)
                    }
                    val secondary = when (sort) {
                        MerchantSort.AMOUNT -> "${merchant.count} 次"
                        MerchantSort.COUNT -> v22Money(merchant.amountMinor)
                        MerchantSort.AVG -> "共 ${v22Money(merchant.amountMinor)}"
                    }
                    Text(
                        text = primary,
                        style = MochiType.moneySm,
                        color = tones.ink,
                        maxLines = 1,
                    )
                    Text(
                        text = secondary,
                        style = MochiType.small,
                        color = tones.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (index != rows.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .height(1.dp)
                        .background(tones.line.copy(alpha = 0.65f)),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 月历热力：周一起 7 列，4 档热力，无记录 / 有记录零支出可区分，选中描边
// ---------------------------------------------------------------------------

@Composable
private fun V22CalendarDayCell(
    date: LocalDate,
    cell: V22CalendarCell?,
    selected: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val shape = RoundedCornerShape(9.dp)
    val inRange = cell?.inRange ?: false
    val hasEntries = cell?.hasEntries ?: false
    val level = cell?.level ?: 0
    val heatFraction = if (hasEntries && level > 0) v22HeatFraction(level) else 0f
    val fill = if (heatFraction > 0f) lerp(tones.card, tones.pine, heatFraction) else Color.Transparent
    val background = when {
        !inRange -> Color.Transparent
        !hasEntries -> Color.Transparent
        level <= 0 -> tones.soft
        else -> fill
    }
    val outline = when {
        !inRange -> tones.line.copy(alpha = 0.45f)
        !hasEntries -> tones.line.copy(alpha = 0.9f)
        else -> Color.Transparent
    }
    val textColor = when {
        !inRange -> tones.muted.copy(alpha = 0.5f)
        !hasEntries -> tones.muted
        level <= 0 -> tones.inkSoft
        else -> v22LabelOn(fill)
    }
    var cellModifier = modifier
        .height(V22CalendarCellHeight)
        .padding(2.dp)
        .clip(shape)
        .background(background, shape)
    if (outline != Color.Transparent) {
        cellModifier = cellModifier.border(1.dp, outline, shape)
    }
    cellModifier = if (selected) {
        cellModifier.border(1.8.dp, tones.coral, shape)
    } else {
        cellModifier
    }
    if (inRange) {
        cellModifier = cellModifier.clickable { onSelectDate(date) }
    }
    Box(modifier = cellModifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MochiType.small,
                color = textColor,
                maxLines = 1,
                softWrap = false,
            )
            if (inRange && hasEntries && level <= 0) {
                Spacer(Modifier.height(1.dp))
                Box(modifier = Modifier.size(3.dp).background(tones.moss, CircleShape))
            }
        }
    }
}

@Composable
private fun V22CalendarLegendSample(
    fill: Color,
    hollow: Boolean,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val shape = RoundedCornerShape(3.dp)
    var boxModifier = modifier.size(11.dp).clip(shape).background(fill, shape)
    if (hollow) {
        boxModifier = boxModifier.border(1.dp, tones.line.copy(alpha = 0.9f), shape)
    }
    Box(modifier = boxModifier)
}

/**
 * 月历热力图。周一开头 7 列，格高 40dp（触控热区 ≥36dp）；
 * 无记录 = 空心描边、有记录但零支出 = 浅底 + 墨绿点、有支出 = 4 档松墨绿热力；
 * 选中日期用珊瑚色 1.8dp 描边。
 *
 * @param cells 页面只传当前窗口内的日期；月份里缺的日期按「范围外」显示，不可点。
 */
@Composable
fun V22MonthCalendar(
    month: YearMonth,
    cells: List<V22CalendarCell>,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    weekStartMonday: Boolean = true,
) {
    val tones = LocalTones.current
    if (cells.isEmpty()) {
        V22EmptyBox("这个月还没有记录", modifier = modifier, height = 150.dp)
        return
    }
    val cellByDate = remember(cells) { cells.associateBy { it.date } }
    val offset = if (weekStartMonday) month.atDay(1).dayOfWeek.value - 1 else month.atDay(1).dayOfWeek.value % 7
    val days = month.lengthOfMonth()
    val weeks = ceil((offset + days) / 7.0).toInt().coerceAtLeast(1)
    val weekLabels = if (weekStartMonday) {
        listOf("一", "二", "三", "四", "五", "六", "日")
    } else {
        listOf("日", "一", "二", "三", "四", "五", "六")
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            weekLabels.forEach { label ->
                Text(
                    text = label,
                    style = MochiType.small,
                    color = tones.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        repeat(weeks) { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                for (column in 0..6) {
                    val day = week * 7 + column - offset + 1
                    if (day in 1..days) {
                        val date = month.atDay(day)
                        V22CalendarDayCell(
                            date = date,
                            cell = cellByDate[date],
                            selected = date == selectedDate,
                            onSelectDate = onSelectDate,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .height(V22CalendarCellHeight),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            V22CalendarLegendSample(fill = Color.Transparent, hollow = true)
            Text("无记录", style = MochiType.small, color = tones.muted, maxLines = 1)
            Spacer(Modifier.width(2.dp))
            V22CalendarLegendSample(fill = tones.soft, hollow = false)
            Text("有记录无支出", style = MochiType.small, color = tones.muted, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("少", style = MochiType.small, color = tones.muted, maxLines = 1)
            for (level in 1..4) {
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .background(lerp(tones.card, tones.pine, v22HeatFraction(level)), RoundedCornerShape(3.dp)),
                )
            }
            Text("多", style = MochiType.small, color = tones.muted, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(
                text = "格子深浅 = 当天支出",
                style = MochiType.small,
                color = tones.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 星期分布 / 时段分布
// ---------------------------------------------------------------------------

@Composable
fun V22WeekdayBars(
    bars: List<V22WeekdayBar>,
    modifier: Modifier = Modifier,
    onSelect: ((Int) -> Unit)? = null,
) {
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val labelStyle = MochiType.small.copy(fontSize = 9.5.sp, color = tones.muted)
    val valueStyle = MochiType.small.copy(
        fontSize = 9.sp,
        color = tones.inkSoft,
        fontFeatureSettings = "tnum",
    )
    val isEmpty = bars.isEmpty() || bars.all { it.totalMinor <= 0L }
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22WeekdayGrowth",
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(V22WeekdayHeight).pointerInput(bars, onSelect) {
            detectTapGestures { position ->
                if (bars.isNotEmpty() && size.width > 0) {
                    val index = (position.x * bars.size / size.width).toInt().coerceIn(0, bars.lastIndex)
                    if (bars[index].totalMinor > 0) onSelect?.invoke(index)
                }
            }
        }) {
            if (isEmpty) {
                drawV22EmptyHint(
                    tones,
                    measurer,
                    "这段时间还没有支出",
                    MochiType.body.copy(color = tones.muted),
                )
                return@Canvas
            }
            val plotTop = 22.dp.toPx()
            val plotBottom = (size.height - 22.dp.toPx()).coerceAtLeast(plotTop + 8f)
            val plotHeight = plotBottom - plotTop
            val peak = bars.maxOf { it.totalMinor.coerceAtLeast(0L) }.coerceAtLeast(1L)
            val slot = size.width / bars.size
            val barWidth = (slot * 0.5f).coerceIn(7.dp.toPx(), 26.dp.toPx())
            val corner = CornerRadius(min(barWidth / 2f, 6.dp.toPx()))
            bars.forEachIndexed { index, bar ->
                val centerX = slot * index + slot / 2f
                drawRoundRect(
                    color = tones.soft.copy(alpha = 0.8f),
                    topLeft = Offset(centerX - barWidth / 2f, plotTop),
                    size = Size(barWidth, plotHeight),
                    cornerRadius = corner,
                )
                val value = bar.totalMinor.coerceAtLeast(0L)
                if (value > 0L) {
                    val growth = if (motionOn) animatedGrowth.value else 1f
                    val height = (plotHeight * value.toFloat() / peak.toFloat() * growth.coerceIn(0f, 1f))
                        .coerceAtLeast(min(4.dp.toPx(), plotHeight))
                        .coerceAtMost(plotHeight)
                    val top = plotBottom - height
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(tones.pine, tones.moss),
                            startY = top,
                            endY = plotBottom,
                        ),
                        topLeft = Offset(centerX - barWidth / 2f, top),
                        size = Size(barWidth, height),
                        cornerRadius = corner,
                    )
                    val average = bar.averageMinor.coerceAtLeast(0L)
                    if (average > 0L && growth > 0.6f) {
                        val averageY = plotBottom - plotHeight * average.toFloat() / peak.toFloat()
                        drawLine(
                            color = tones.card,
                            start = Offset(centerX - barWidth / 2f + 1.dp.toPx(), averageY),
                            end = Offset(centerX + barWidth / 2f - 1.dp.toPx(), averageY),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    val valueText = v22CompactMoney(value)
                    val valueLayout = measurer.measure(valueText, valueStyle)
                    if (valueLayout.size.width <= slot - 4.dp.toPx()) {
                        drawText(
                            textMeasurer = measurer,
                            text = valueText,
                            topLeft = Offset(
                                (centerX - valueLayout.size.width / 2f).coerceAtLeast(0f),
                                (top - valueLayout.size.height - 2.dp.toPx()).coerceAtLeast(0f),
                            ),
                            style = valueStyle,
                        )
                    }
                }
                val labelLayout = measurer.measure(bar.label, labelStyle)
                drawText(
                    textMeasurer = measurer,
                    text = bar.label,
                    topLeft = Offset(
                        (centerX - labelLayout.size.width / 2f).coerceAtLeast(0f),
                        plotBottom + 6.dp.toPx(),
                    ),
                    style = labelStyle,
                )
            }
        }
        if (!isEmpty) {
            Text(
                text = "柱高 = 当前口径 · 白线 = 日均",
                style = MochiType.small,
                color = tones.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
fun V22HourBars(
    bars: List<V22HourBar>,
    modifier: Modifier = Modifier,
    onSelect: ((Int) -> Unit)? = null,
) {
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val labelStyle = MochiType.small.copy(fontSize = 9.sp, color = tones.muted)
    val valueStyle = MochiType.small.copy(
        fontSize = 9.sp,
        color = tones.inkSoft,
        fontFeatureSettings = "tnum",
    )
    val isEmpty = bars.isEmpty() || bars.all { it.amountMinor <= 0L }
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22HourGrowth",
    )
    Canvas(modifier = modifier.fillMaxWidth().height(V22HourHeight).pointerInput(bars, onSelect) {
        detectTapGestures { position ->
            if (bars.isNotEmpty() && size.width > 0) {
                val index = (position.x * bars.size / size.width).toInt().coerceIn(0, bars.lastIndex)
                if (bars[index].amountMinor > 0) onSelect?.invoke(index)
            }
        }
    }) {
        if (isEmpty) {
            drawV22EmptyHint(
                tones,
                measurer,
                "这段时间还没有支出",
                MochiType.body.copy(color = tones.muted),
            )
            return@Canvas
        }
        val plotTop = 20.dp.toPx()
        val plotBottom = (size.height - 22.dp.toPx()).coerceAtLeast(plotTop + 8f)
        val plotHeight = plotBottom - plotTop
        val peak = bars.maxOf { it.amountMinor.coerceAtLeast(0L) }.coerceAtLeast(1L)
        val slot = size.width / bars.size
        val barWidth = (slot * 0.5f).coerceIn(6.dp.toPx(), 26.dp.toPx())
        val corner = CornerRadius(min(barWidth / 2f, 6.dp.toPx()))
        bars.forEachIndexed { index, bar ->
            val centerX = slot * index + slot / 2f
            drawRoundRect(
                color = tones.soft.copy(alpha = 0.8f),
                topLeft = Offset(centerX - barWidth / 2f, plotTop),
                size = Size(barWidth, plotHeight),
                cornerRadius = corner,
            )
            val value = bar.amountMinor.coerceAtLeast(0L)
            if (value > 0L) {
                val growth = if (motionOn) animatedGrowth.value else 1f
                val height = (plotHeight * value.toFloat() / peak.toFloat() * growth.coerceIn(0f, 1f))
                    .coerceAtLeast(min(4.dp.toPx(), plotHeight))
                    .coerceAtMost(plotHeight)
                val top = plotBottom - height
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(tones.coral, tones.gold),
                        startY = top,
                        endY = plotBottom,
                    ),
                    topLeft = Offset(centerX - barWidth / 2f, top),
                    size = Size(barWidth, height),
                    cornerRadius = corner,
                )
                val valueText = v22CompactMoney(value)
                val valueLayout = measurer.measure(valueText, valueStyle)
                if (valueLayout.size.width <= slot - 2.dp.toPx()) {
                    drawText(
                        textMeasurer = measurer,
                        text = valueText,
                        topLeft = Offset(
                            (centerX - valueLayout.size.width / 2f).coerceAtLeast(0f),
                            (top - valueLayout.size.height - 2.dp.toPx()).coerceAtLeast(0f),
                        ),
                        style = valueStyle,
                    )
                }
            }
            val labelLayout = measurer.measure(bar.label, labelStyle)
            drawText(
                textMeasurer = measurer,
                text = bar.label,
                topLeft = Offset(
                    (centerX - labelLayout.size.width / 2f).coerceAtLeast(0f),
                    plotBottom + 6.dp.toPx(),
                ),
                style = labelStyle,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 预算环
// ---------------------------------------------------------------------------

/**
 * 预算执行环。[progress] 是「已花 / 预算」，可大于 1；颜色只是辅助，
 * 右侧文字永远写明「剩余」或「已超支」，不让色弱用户只靠颜色判断。
 */
@Composable
fun V22BudgetRing(
    progress: Float,
    spentMinor: Long,
    budgetMinor: Long,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    if (budgetMinor <= 0L) {
        V22EmptyBox("本月还没有设置预算", modifier = modifier, height = 110.dp)
        return
    }
    val raw = if (progress.isFinite()) progress else 0f
    val ratio = raw.coerceIn(0f, 1f)
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22BudgetGrowth",
    )
    val ringColor = when {
        raw > 1f -> tones.coral
        raw >= 0.85f -> tones.gold
        else -> tones.pine
    }
    val remaining = budgetMinor - spentMinor
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(modifier = Modifier.size(104.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 10.dp.toPx()
                val side = min(size.width, size.height)
                val inset = stroke / 2f + 2.dp.toPx()
                val topLeft = Offset(
                    (size.width - side) / 2f + inset,
                    (size.height - side) / 2f + inset,
                )
                val arcSize = Size(
                    (side - inset * 2f).coerceAtLeast(1f),
                    (side - inset * 2f).coerceAtLeast(1f),
                )
                drawArc(
                    color = tones.soft,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke),
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * ratio * (if (motionOn) animatedGrowth.value else 1f).coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = v22Trim((raw * 100.0).coerceAtLeast(0.0), 0) + "%",
                    style = MochiType.moneyAt(19.sp),
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(84.dp),
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "已用",
                    style = MochiType.small,
                    color = tones.muted,
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = if (remaining >= 0L) {
                    "剩余 ${v22Money(remaining)}"
                } else {
                    "已超支 ${v22Money(-remaining)}"
                },
                style = MochiType.subMoney,
                color = if (remaining >= 0L) tones.pine else tones.coral,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "已花 ${v22Money(spentMinor)}",
                style = MochiType.small,
                color = tones.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "预算 ${v22Money(budgetMinor)}",
                style = MochiType.small,
                color = tones.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
