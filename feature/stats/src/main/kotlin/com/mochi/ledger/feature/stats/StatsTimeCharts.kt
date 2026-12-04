package com.mochi.ledger.feature.stats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.animationsEnabled
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil
import kotlin.math.min

private data class DayCellColors(val background: Color, val outline: Color, val textColor: Color)

private fun resolveDayCellColors(inRange: Boolean, hasEntries: Boolean, level: Int, tones: MochiTones): DayCellColors {
    if (!inRange) {
        return DayCellColors(Color.Transparent, tones.line.copy(alpha = 0.45f), tones.muted.copy(alpha = 0.5f))
    }
    if (!hasEntries) {
        return DayCellColors(Color.Transparent, tones.line.copy(alpha = 0.9f), tones.muted)
    }
    if (level <= 0) {
        return DayCellColors(tones.soft, Color.Transparent, tones.inkSoft)
    }
    val fill = lerp(tones.card, tones.pine, v22HeatFraction(level))
    return DayCellColors(fill, Color.Transparent, v22LabelOn(fill))
}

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
    val colors = resolveDayCellColors(inRange, hasEntries, level, tones)
    var cellModifier = modifier
        .height(V22CalendarCellHeight)
        .padding(2.dp)
        .clip(shape)
        .background(colors.background, shape)
    if (colors.outline != Color.Transparent) cellModifier = cellModifier.border(1.dp, colors.outline, shape)
    if (selected) cellModifier = cellModifier.border(1.8.dp, tones.coral, shape)
    if (inRange) cellModifier = cellModifier.clickable { onSelectDate(date) }
    Box(modifier = cellModifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString(), style = MochiType.small, color = colors.textColor, maxLines = 1, softWrap = false)
            if (inRange && hasEntries && level <= 0) {
                Spacer(Modifier.height(1.dp))
                Box(modifier = Modifier.size(3.dp).background(tones.moss, CircleShape))
            }
        }
    }
}

@Composable
private fun V22CalendarLegendSample(fill: Color, hollow: Boolean, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    val shape = RoundedCornerShape(3.dp)
    val base = modifier.size(11.dp).clip(shape).background(fill, shape)
    Box(modifier = if (hollow) base.border(1.dp, tones.line.copy(alpha = 0.9f), shape) else base)
}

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
                    label,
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
                        V22CalendarDayCell(date, cellByDate[date], date == selectedDate, onSelectDate, Modifier.weight(1f))
                    } else {
                        Spacer(modifier = Modifier.weight(1f).height(V22CalendarCellHeight))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        V22CalendarLegend()
    }
}

@Composable
private fun V22CalendarLegend() {
    val tones = LocalTones.current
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
            "格子深浅 = 当天支出",
            style = MochiType.small,
            color = tones.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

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
    val valueStyle = MochiType.small.copy(fontSize = 9.sp, color = tones.inkSoft, fontFeatureSettings = "tnum")
    val isEmpty = bars.isEmpty() || bars.all { it.totalMinor <= 0L }
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22WeekdayGrowth",
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier.fillMaxWidth().height(V22WeekdayHeight).pointerInput(bars, onSelect) {
                detectTapGestures { position ->
                    if (bars.isNotEmpty() && size.width > 0) {
                        val index = (position.x * bars.size / size.width).toInt().coerceIn(0, bars.lastIndex)
                        if (bars[index].totalMinor > 0) onSelect?.invoke(index)
                    }
                }
            },
        ) {
            if (isEmpty) {
                drawV22EmptyHint(tones, measurer, "这段时间还没有支出", MochiType.body.copy(color = tones.muted))
                return@Canvas
            }
            drawWeekdayBarsCanvas(bars, tones, measurer, labelStyle, valueStyle, if (motionOn) animatedGrowth.value else 1f)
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

private fun DrawScope.drawWeekdayBarsCanvas(
    bars: List<V22WeekdayBar>,
    tones: MochiTones,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    growth: Float,
) {
    val plotTop = 22.dp.toPx()
    val plotBottom = (size.height - 22.dp.toPx()).coerceAtLeast(plotTop + 8f)
    val plotHeight = plotBottom - plotTop
    val peak = bars.maxOf { it.totalMinor.coerceAtLeast(0L) }.coerceAtLeast(1L)
    val slot = size.width / bars.size
    val barWidth = (slot * 0.5f).coerceIn(7.dp.toPx(), 26.dp.toPx())
    val corner = CornerRadius(min(barWidth / 2f, 6.dp.toPx()))
    bars.forEachIndexed { index, bar ->
        val centerX = slot * index + slot / 2f
        drawRoundRect(tones.soft.copy(alpha = 0.8f), Offset(centerX - barWidth / 2f, plotTop), Size(barWidth, plotHeight), corner)
        val value = bar.totalMinor.coerceAtLeast(0L)
        if (value > 0L) {
            val height = (plotHeight * value.toFloat() / peak.toFloat() * growth.coerceIn(0f, 1f))
                .coerceAtLeast(min(4.dp.toPx(), plotHeight))
                .coerceAtMost(plotHeight)
            val top = plotBottom - height
            drawRoundRect(
                Brush.verticalGradient(listOf(tones.pine, tones.moss), top, plotBottom),
                Offset(centerX - barWidth / 2f, top),
                Size(barWidth, height),
                corner,
            )
            val average = bar.averageMinor.coerceAtLeast(0L)
            if (average > 0L && growth > 0.6f) {
                val averageY = plotBottom - plotHeight * average.toFloat() / peak.toFloat()
                drawLine(
                    tones.card,
                    Offset(centerX - barWidth / 2f + 1.dp.toPx(), averageY),
                    Offset(centerX + barWidth / 2f - 1.dp.toPx(), averageY),
                    1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            val valueLayout = measurer.measure(v22CompactMoney(value), valueStyle)
            if (valueLayout.size.width <= slot - 4.dp.toPx()) {
                val tx = (centerX - valueLayout.size.width / 2f).coerceAtLeast(0f)
                val ty = (top - valueLayout.size.height - 2.dp.toPx()).coerceAtLeast(0f)
                drawText(measurer, v22CompactMoney(value), Offset(tx, ty), valueStyle)
            }
        }
        val labelLayout = measurer.measure(bar.label, labelStyle)
        val labelX = (centerX - labelLayout.size.width / 2f).coerceAtLeast(0f)
        drawText(measurer, bar.label, Offset(labelX, plotBottom + 6.dp.toPx()), labelStyle)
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
    val valueStyle = MochiType.small.copy(fontSize = 9.sp, color = tones.inkSoft, fontFeatureSettings = "tnum")
    val isEmpty = bars.isEmpty() || bars.all { it.amountMinor <= 0L }
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animatedGrowth = animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = MochiMotion.millis(V22AnimationMillis, motionOn)),
        label = "v22HourGrowth",
    )
    Canvas(
        modifier = modifier.fillMaxWidth().height(V22HourHeight).pointerInput(bars, onSelect) {
            detectTapGestures { position ->
                if (bars.isNotEmpty() && size.width > 0) {
                    val index = (position.x * bars.size / size.width).toInt().coerceIn(0, bars.lastIndex)
                    if (bars[index].amountMinor > 0) onSelect?.invoke(index)
                }
            }
        },
    ) {
        if (isEmpty) {
            drawV22EmptyHint(tones, measurer, "这段时间还没有支出", MochiType.body.copy(color = tones.muted))
            return@Canvas
        }
        drawHourBarsCanvas(bars, tones, measurer, labelStyle, valueStyle, if (motionOn) animatedGrowth.value else 1f)
    }
}

private fun DrawScope.drawHourBarsCanvas(
    bars: List<V22HourBar>,
    tones: MochiTones,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    growth: Float,
) {
    val plotTop = 20.dp.toPx()
    val plotBottom = (size.height - 22.dp.toPx()).coerceAtLeast(plotTop + 8f)
    val plotHeight = plotBottom - plotTop
    val peak = bars.maxOf { it.amountMinor.coerceAtLeast(0L) }.coerceAtLeast(1L)
    val slot = size.width / bars.size
    val barWidth = (slot * 0.5f).coerceIn(6.dp.toPx(), 26.dp.toPx())
    val corner = CornerRadius(min(barWidth / 2f, 6.dp.toPx()))
    bars.forEachIndexed { index, bar ->
        val centerX = slot * index + slot / 2f
        drawRoundRect(tones.soft.copy(alpha = 0.8f), Offset(centerX - barWidth / 2f, plotTop), Size(barWidth, plotHeight), corner)
        val value = bar.amountMinor.coerceAtLeast(0L)
        if (value > 0L) {
            val height = (plotHeight * value.toFloat() / peak.toFloat() * growth.coerceIn(0f, 1f))
                .coerceAtLeast(min(4.dp.toPx(), plotHeight))
                .coerceAtMost(plotHeight)
            val top = plotBottom - height
            drawRoundRect(
                Brush.verticalGradient(listOf(tones.coral, tones.gold), top, plotBottom),
                Offset(centerX - barWidth / 2f, top),
                Size(barWidth, height),
                corner,
            )
            val valueLayout = measurer.measure(v22CompactMoney(value), valueStyle)
            if (valueLayout.size.width <= slot - 2.dp.toPx()) {
                val tx = (centerX - valueLayout.size.width / 2f).coerceAtLeast(0f)
                val ty = (top - valueLayout.size.height - 2.dp.toPx()).coerceAtLeast(0f)
                drawText(measurer, v22CompactMoney(value), Offset(tx, ty), valueStyle)
            }
        }
        val labelLayout = measurer.measure(bar.label, labelStyle)
        val labelX = (centerX - labelLayout.size.width / 2f).coerceAtLeast(0f)
        drawText(measurer, bar.label, Offset(labelX, plotBottom + 6.dp.toPx()), labelStyle)
    }
}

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
                val topLeft = Offset((size.width - side) / 2f + inset, (size.height - side) / 2f + inset)
                val arcSize = Size((side - inset * 2f).coerceAtLeast(1f), (side - inset * 2f).coerceAtLeast(1f))
                drawArc(tones.soft, 0f, 360f, false, topLeft, arcSize, style = Stroke(width = stroke))
                drawArc(
                    ringColor,
                    -90f,
                    360f * ratio * (if (motionOn) animatedGrowth.value else 1f).coerceIn(0f, 1f),
                    false,
                    topLeft,
                    arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    v22Trim((raw * 100.0).coerceAtLeast(0.0), 0) + "%",
                    style = MochiType.moneyAt(19.sp),
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(84.dp),
                    textAlign = TextAlign.Center,
                )
                Text("已用", style = MochiType.small, color = tones.muted, maxLines = 1)
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                if (remaining >= 0L) "剩余 ${v22Money(remaining)}" else "已超支 ${v22Money(-remaining)}",
                style = MochiType.subMoney,
                color = if (remaining >= 0L) tones.pine else tones.coral,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "已花 ${v22Money(spentMinor)}",
                style = MochiType.small,
                color = tones.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "预算 ${v22Money(budgetMinor)}",
                style = MochiType.small,
                color = tones.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
