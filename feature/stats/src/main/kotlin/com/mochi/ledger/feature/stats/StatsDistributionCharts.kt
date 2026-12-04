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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.domain.MerchantRow
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.animationsEnabled
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTones
import com.mochi.ledger.ui.theme.MochiType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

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
    val cumulativeAngles = remember(items, sum) { computeCumulativeAngles(items, sum) }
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
                modifier = Modifier.fillMaxSize().pointerInput(items) {
                    detectTapGestures { offset ->
                        val geometry = v22DonutGeometry(this, size.width.toFloat(), size.height.toFloat())
                        val index = v22DonutIndexAt(offset, geometry, cumulativeAngles, 12.dp.toPx())
                        if (index != null && index in items.indices) reportSelect.value(items[index].id)
                    }
                },
            ) {
                drawDonutArcs(items, cumulativeAngles, selectedIndex, if (motionOn) animatedGrowth.value else 1f, tones)
            }
            DonutCenterLabel(displayTotal = displayTotal, centerLabel = centerLabel)
        }
        if (showLegend) {
            Spacer(Modifier.height(10.dp))
            DonutLegendList(
                items = items,
                sum = sum,
                selectedIndex = selectedIndex,
                onSelect = { reportSelect.value(it) },
            )
        }
    }
}

private fun computeCumulativeAngles(items: List<V22Slice>, sum: Long): FloatArray {
    val result = FloatArray(items.size)
    var accumulated = 0.0
    items.forEachIndexed { index, slice ->
        accumulated += slice.amountMinor.toDouble() / sum.toDouble()
        result[index] = (accumulated * 360.0).toFloat().coerceIn(0f, 360f)
    }
    if (result.isNotEmpty()) result[result.lastIndex] = 360f
    return result
}

private fun DrawScope.drawDonutArcs(
    items: List<V22Slice>,
    cumulativeAngles: FloatArray,
    selectedIndex: Int,
    growth: Float,
    tones: MochiTones,
) {
    val geometry = v22DonutGeometry(this, size.width, size.height)
    drawCircle(tones.soft, geometry.radius, geometry.center, style = Stroke(width = geometry.stroke))
    val topLeft = Offset(geometry.center.x - geometry.radius, geometry.center.y - geometry.radius)
    val arcSize = Size(geometry.radius * 2f, geometry.radius * 2f)
    items.indices.sortedBy { if (it == selectedIndex) 1 else 0 }.forEach { index ->
        val start = if (index == 0) 0f else cumulativeAngles[index - 1]
        val sweep = (cumulativeAngles[index] - start).coerceAtLeast(0f)
        val gap = if (items.size > 1) 1.2f else 0f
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

@Composable
private fun DonutCenterLabel(displayTotal: Long, centerLabel: String) {
    val tones = LocalTones.current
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

@Composable
private fun DonutLegendList(
    items: List<V22Slice>,
    sum: Long,
    selectedIndex: Int,
    onSelect: (String) -> Unit,
) {
    val tones = LocalTones.current
    Column(modifier = Modifier.fillMaxWidth()) {
        items.forEachIndexed { index, slice ->
            val share = if (slice.share.isFinite() && slice.share > 0f) slice.share else slice.amountMinor.toFloat() / sum.toFloat()
            val selected = index == selectedIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.dp)
                    .then(if (selected) Modifier.background(tones.soft.copy(alpha = 0.8f), RoundedCornerShape(9.dp)) else Modifier)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .clickable { onSelect(slice.id) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(8.dp).background(v22ResolvedSliceColor(slice, tones, index), CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(
                    slice.name,
                    style = MochiType.body,
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        v22Money(slice.amountMinor),
                        style = MochiType.moneySm,
                        color = tones.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(v22Percent(share), style = MochiType.small, color = tones.muted, maxLines = 1)
                }
            }
        }
    }
}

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
                    .then(
                        if (isSelected) Modifier.border(1.dp, tones.pine.copy(alpha = .55f), RoundedCornerShape(10.dp)) else Modifier,
                    )
                    .semantics { selected = isSelected }
                    .clickable { if (onDrill != null) onDrill(slice.id) else onSelect(slice.id) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${index + 1}",
                        style = MochiType.label.copy(color = if (index < 3) tones.coral else tones.muted, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        modifier = Modifier.width(20.dp),
                    )
                    Text(
                        slice.name,
                        style = MochiType.body.copy(fontWeight = FontWeight.Medium),
                        color = tones.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(v22Money(slice.amountMinor), style = MochiType.moneySm, color = tones.ink, maxLines = 1)
                }
                Spacer(Modifier.height(6.dp))
                Box(modifier = Modifier.fillMaxWidth().height(6.dp).background(tones.soft, RoundedCornerShape(3.dp))) {
                    Box(modifier = Modifier.fillMaxWidth(fraction).height(6.dp).background(color, RoundedCornerShape(3.dp)))
                }
                Spacer(Modifier.height(5.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(v22Percent(share), style = MochiType.small, color = tones.muted, maxLines = 1, modifier = Modifier.weight(1f))
                    Text("${slice.entryCount} 笔", style = MochiType.small, color = tones.muted, maxLines = 1)
                }
            }
        }
    }
}

private class V22TreemapBlock(
    val slice: V22Slice,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom
}

private data class TreemapRect(var x: Float, var y: Float, var w: Float, var h: Float)

private fun bestTreemapRowCount(items: List<V22Slice>, index: Int, side: Float, scale: Double): Pair<Int, Double> {
    var rowSum = 0.0
    var bestWorst = Double.MAX_VALUE
    var take = 0
    var searching = true
    while (searching && index + take < items.size) {
        val candidateSum = rowSum + items[index + take].amountMinor.toDouble() * scale
        val thickness = candidateSum / side
        val worst = if (thickness > 0.0) computeRowWorstAspect(items, index, take, scale, thickness) else Double.POSITIVE_INFINITY
        if (thickness <= 0.0 || (take > 0 && worst > bestWorst)) {
            searching = false
        } else {
            bestWorst = worst
            rowSum = candidateSum
            take++
        }
    }
    return take to rowSum
}

private fun computeRowWorstAspect(
    items: List<V22Slice>,
    index: Int,
    take: Int,
    scale: Double,
    thickness: Double,
): Double {
    var worst = 0.0
    for (k in 0..take) {
        val length = items[index + k].amountMinor.toDouble() * scale / thickness
        if (length > 0.0) worst = max(worst, max(thickness / length, length / thickness))
    }
    return worst
}

private fun appendTreemapStrip(
    blocks: MutableList<V22TreemapBlock>,
    items: List<V22Slice>,
    index: Int,
    take: Int,
    rowSum: Double,
    scale: Double,
    gap: Float,
    rect: TreemapRect,
) {
    val thickness = (rowSum / min(rect.w, rect.h)).toFloat().coerceAtLeast(0.5f)
    if (rect.w >= rect.h) {
        val stripWidth = thickness.coerceAtMost(rect.w)
        var cursor = rect.y
        for (k in 0 until take) {
            val itemArea = items[index + k].amountMinor.toDouble() * scale
            val itemHeight = if (stripWidth > 0.5f) (itemArea / stripWidth.toDouble()).toFloat() else rect.h / take.toFloat()
            val bottom = if (k == take - 1) rect.y + rect.h else (cursor + itemHeight).coerceAtMost(rect.y + rect.h)
            val halfGap = gap / 2f
            blocks.add(
                V22TreemapBlock(
                    items[index + k],
                    rect.x + halfGap,
                    cursor + halfGap,
                    rect.x + stripWidth - halfGap,
                    bottom - halfGap,
                ),
            )
            cursor = bottom
        }
        rect.x += stripWidth
        rect.w -= stripWidth
    } else {
        val stripHeight = thickness.coerceAtMost(rect.h)
        var cursor = rect.x
        for (k in 0 until take) {
            val itemArea = items[index + k].amountMinor.toDouble() * scale
            val itemWidth = if (stripHeight > 0.5f) (itemArea / stripHeight.toDouble()).toFloat() else rect.w / take.toFloat()
            val right = if (k == take - 1) rect.x + rect.w else (cursor + itemWidth).coerceAtMost(rect.x + rect.w)
            val halfGap = gap / 2f
            blocks.add(
                V22TreemapBlock(
                    items[index + k],
                    cursor + halfGap,
                    rect.y + halfGap,
                    right - halfGap,
                    rect.y + stripHeight - halfGap,
                ),
            )
            cursor = right
        }
        rect.y += stripHeight
        rect.h -= stripHeight
    }
}

private fun TreemapRect.canDivide(): Boolean = w > 1f && h > 1f

private fun v22TreemapBlocks(slices: List<V22Slice>, width: Float, height: Float, gap: Float): List<V22TreemapBlock> {
    val items = slices.filter { it.amountMinor > 0L }.sortedByDescending { it.amountMinor }
    val total = items.sumOf { it.amountMinor }.toDouble()
    val hasValidCanvas = width > 1f && height > 1f && total > 0.0
    if (items.isEmpty() || !hasValidCanvas) return emptyList()
    val scale = width.toDouble() * height.toDouble() / total
    val blocks = ArrayList<V22TreemapBlock>(items.size)
    val rect = TreemapRect(0f, 0f, width, height)
    var index = 0
    var canContinue = true
    while (canContinue && index < items.size && rect.canDivide()) {
        val (take, rowSum) = bestTreemapRowCount(items, index, min(rect.w, rect.h), scale)
        if (take <= 0) {
            canContinue = false
        } else {
            appendTreemapStrip(blocks, items, index, take, rowSum, scale, gap, rect)
            index += take
        }
    }
    appendFallbackTreemapCells(blocks, items, index, rect, gap)
    return blocks.filter { it.width > 1f && it.height > 1f }
}

private fun appendFallbackTreemapCells(
    blocks: MutableList<V22TreemapBlock>,
    items: List<V22Slice>,
    index: Int,
    rect: TreemapRect,
    gap: Float,
) {
    if (index >= items.size || rect.w <= 1f || rect.h <= 1f) return
    val cellWidth = (rect.w / (items.size - index)).coerceAtLeast(0.5f)
    val halfGap = gap / 2f
    for (k in index until items.size) {
        val offset = (k - index).toFloat() * cellWidth
        blocks.add(
            V22TreemapBlock(
                items[k],
                rect.x + offset + halfGap,
                rect.y + halfGap,
                rect.x + offset + cellWidth - halfGap,
                rect.y + rect.h - halfGap,
            ),
        )
    }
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
        modifier = modifier.fillMaxWidth().height(V22TreemapHeight).pointerInput(positive) {
            detectTapGestures { offset ->
                v22TreemapBlocks(positive, size.width.toFloat(), size.height.toFloat(), 2.dp.toPx())
                    .lastOrNull { it.contains(offset.x, offset.y) }
                    ?.let { reportSelect.value(it.slice.id) }
            }
        },
    ) {
        drawTreemapBlocks(positive, total, tones, measurer, labelStyle)
    }
}

private fun DrawScope.drawTreemapBlocks(
    positive: List<V22Slice>,
    total: Long,
    tones: MochiTones,
    measurer: TextMeasurer,
    labelStyle: androidx.compose.ui.text.TextStyle,
) {
    val blocks = v22TreemapBlocks(positive, size.width, size.height, 2.dp.toPx())
    if (blocks.isEmpty()) {
        drawV22CenteredText("这段时间还没有分类数据", MochiType.body.copy(color = tones.muted), measurer)
        return
    }
    blocks.forEach { block ->
        val fill = v22ResolvedSliceColor(block.slice, tones, positive.indexOf(block.slice))
        val textColor = v22LabelOn(fill)
        drawRoundRect(fill, Offset(block.left, block.top), Size(block.width, block.height), CornerRadius(5.dp.toPx()))
        val innerWidth = block.width - 10.dp.toPx()
        if (innerWidth <= 8f || block.height <= 18.dp.toPx()) return@forEach
        val name = v22FitText(measurer, block.slice.name, labelStyle, innerWidth)
        if (name.isEmpty()) return@forEach
        val nameLayout = measurer.measure(name, labelStyle)
        drawText(measurer, name, Offset(block.left + 5.dp.toPx(), block.top + 5.dp.toPx()), labelStyle.copy(color = textColor))
        if (block.height > 40.dp.toPx() && innerWidth > 44.dp.toPx()) {
            val shareText = v22Percent(block.slice.amountMinor.toFloat() / total.toFloat())
            val pct = v22FitText(
                measurer = measurer,
                text = shareText,
                style = labelStyle.copy(fontWeight = FontWeight.Normal),
                maxWidthPx = innerWidth,
            )
            if (pct.isNotEmpty()) {
                drawText(
                    measurer,
                    pct,
                    Offset(block.left + 5.dp.toPx(), block.top + 5.dp.toPx() + nameLayout.size.height + 1.dp.toPx()),
                    labelStyle.copy(color = textColor.copy(alpha = 0.78f), fontWeight = FontWeight.Normal),
                )
            }
        }
    }
}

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
        merchants.sortedWith(compareByDescending<MerchantRow> { v22MerchantValue(it, sort) }.thenByDescending { it.amountMinor })
    }
    val totalAmount = rows.sumOf { it.amountMinor }.coerceAtLeast(1L)
    val maxShare = rows.maxOf { it.amountMinor.toFloat() / totalAmount }.coerceAtLeast(0.0001f)
    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, merchant ->
            val share = merchant.amountMinor.toFloat() / totalAmount
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpen(merchant.merchant) }.padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${index + 1}",
                    style = MochiType.label.copy(color = if (index < 3) tones.coral else tones.muted, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    modifier = Modifier.width(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        merchant.displayName,
                        style = MochiType.body.copy(fontWeight = FontWeight.Medium),
                        color = tones.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(tones.soft, RoundedCornerShape(2.dp))) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((share / maxShare).coerceIn(0f, 1f))
                                .height(3.dp)
                                .background(v22SliceColor(tones, index), RoundedCornerShape(2.dp)),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "占比 ${v22Percent(share)}",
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
                    Text(primary, style = MochiType.moneySm, color = tones.ink, maxLines = 1)
                    Text(secondary, style = MochiType.small, color = tones.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (index != rows.lastIndex) {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(1.dp).background(tones.line.copy(alpha = 0.65f)))
            }
        }
    }
}
