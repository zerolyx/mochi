package com.mochi.ledger.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.pressScale
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter


@Composable
fun FinanceSummaryCard(
    title: String,
    caption: String,
    stats: List<Pair<String, String>>,
    progress: Float? = null,
    accent: Color = LocalTones.current.pine,
) {
    val tones = LocalTones.current
    MochiCard {
        Text(title, style = MochiType.section, color = tones.ink)
        Text(caption, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.muted)
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stats.forEach { (label, value) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(tones.soft).padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(label, style = MochiType.small.copy(fontSize = 9.5.sp), color = tones.muted)
                    Text(
                        text = value,
                        style = MochiType.subMoney.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (progress != null) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(tones.soft)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(5.dp).clip(RoundedCornerShape(3.dp)).background(accent))
            }
        }
    }
}

// ---------------------------------------------------------------- 流水行

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EntryRow(
    entry: EntryEntity,
    category: CategoryEntity?,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    showDate: Boolean = false,
    modifier: Modifier = Modifier,
    accountName: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val tones = LocalTones.current
    val tone = categoryTone(category, tones)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick)
                } else Modifier,
            )
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(tone.bg),
            contentAlignment = Alignment.Center,
        ) {
            CategoryGlyph(
                key = category?.iconKey,
                tint = tone.fg,
                modifier = Modifier.size(19.dp),
                strokeWidthDp = 1.8f,
                contentDescription = category?.name,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.merchant.ifBlank { category?.name ?: EntryType.label(entry.type) },
                style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                color = tones.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                buildList {
                    if (showDate) add(dateLabel(entry.occurredAt))
                    add(category?.name ?: EntryType.label(entry.type))
                    if (entry.note.isNotBlank()) add(entry.note)
                    if (!accountName.isNullOrBlank()) add(accountName)
                    if (entry.type !in setOf(EntryType.EXPENSE, EntryType.INCOME) && entry.type != EntryType.TRANSFER) {
                        add(EntryType.label(entry.type))
                    }
                }.distinct().joinToString(" · "),
                style = MochiType.small.copy(fontSize = 12.sp),
                color = tones.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else {
            Text(
                Money.formatForType(entry.type, entry.amountMinor),
                style = MochiType.subMoney.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                color = when (entry.type) {
                    EntryType.EXPENSE, EntryType.LOAN_OUT -> tones.coral
                    EntryType.INCOME, EntryType.REFUND, EntryType.REIMBURSEMENT, EntryType.LOAN_IN -> tones.sage
                    else -> tones.pine
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
fun SwipeableEntryRow(
    entry: EntryEntity,
    category: CategoryEntity?,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    showDate: Boolean = false,
    modifier: Modifier = Modifier,
    accountName: String? = null,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val revealWidthPx = with(LocalDensity.current) { 156.dp.toPx() }
    val offsetX = remember(entry.id) { Animatable(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds(),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .heightIn(min = 56.dp)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                Triple("编辑", tones.pineSoft to tones.pineDeep) { onEdit() },
                Triple("复制", tones.soft to tones.ink) { onDuplicate() },
                Triple("删除", tones.coralSoft to tones.coral) { onDelete() },
            ).forEach { (label, colors, action) ->
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.first)
                        .clickable {
                            scope.launch {
                                offsetX.animateTo(0f)
                                action()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                        color = colors.second,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .background(tones.paper)
                .pointerInput(entry.id, revealWidthPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val next = (offsetX.value + dragAmount).coerceIn(-revealWidthPx, 0f)
                            scope.launch { offsetX.snapTo(next) }
                        },
                        onDragEnd = {
                            val target = if (offsetX.value < -revealWidthPx * 0.42f) -revealWidthPx else 0f
                            scope.launch { offsetX.animateTo(target) }
                        },
                        onDragCancel = {
                            scope.launch { offsetX.animateTo(0f) }
                        },
                    )
                },
        ) {
            EntryRow(
                entry = entry,
                category = category,
                onClick = {
                    if (offsetX.value < -8f) {
                        scope.launch { offsetX.animateTo(0f) }
                    } else {
                        onClick?.invoke()
                    }
                },
                onLongClick = onLongClick,
                showDate = showDate,
                accountName = accountName,
            )
        }
    }
}

@Composable
fun DayHeader(
    date: LocalDate,
    expenseMinor: Long,
    incomeMinor: Long,
    count: Int,
    onAdd: (() -> Unit)? = null,
    expenseLabel: String = "支出",
    addLabel: String = "＋记",
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(dateLabel(date), style = MochiType.small.copy(fontSize = 12.sp), color = tones.muted)
        Spacer(Modifier.width(8.dp))
        Text("$count 笔", style = MochiType.small.copy(fontSize = 11.sp), color = tones.muted.copy(alpha = .8f))
        Spacer(Modifier.weight(1f))
        if (incomeMinor > 0) {
            Text("收入 ${Money.formatMinor(incomeMinor)}", style = MochiType.small.copy(fontSize = 11.5.sp), color = tones.sage)
            Spacer(Modifier.width(8.dp))
        }
        if (expenseMinor > 0) {
            Text("$expenseLabel ${Money.formatMinor(expenseMinor)}", style = MochiType.small.copy(fontSize = 11.5.sp), color = tones.muted)
        }
        if (onAdd != null) {
            Text(
                addLabel,
                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                color = tones.pine,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(tones.pineSoft)
                    .clickable { onAdd() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
    }
}


@Composable
fun MochiSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MochiType.small,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = tones.card,
                checkedTrackColor = tones.pine,
                uncheckedThumbColor = tones.muted,
                uncheckedTrackColor = tones.soft,
                uncheckedBorderColor = tones.line,
            ),
        )
    }
}

@Composable
fun MochiSettingRow(
    title: String,
    value: String? = null,
    subtitle: String? = null,
    glyph: String? = null,
    glyphBg: Color? = null,
    glyphTint: Color? = null,
    badge: String? = null,
    showDivider: Boolean = false,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(glyphBg ?: tones.pineSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph(
                        key = glyph,
                        tint = glyphTint ?: tones.pine,
                        modifier = Modifier.size(18.dp),
                        strokeWidthDp = 1.75f,
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MochiType.small,
                        color = tones.muted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (!badge.isNullOrBlank()) {
                Text(
                    badge,
                    style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    color = tones.pine,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tones.pineSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (!value.isNullOrBlank()) {
                Text(
                    value,
                    style = MochiType.small.copy(fontSize = 13.sp),
                    color = tones.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            MochiGlyph("chevron-right", tones.muted, Modifier.size(14.dp), strokeWidthDp = 1.7f)
        }
        if (showDivider) {
            HorizontalDivider(color = tones.line.copy(alpha = 0.65f))
        }
    }
}
