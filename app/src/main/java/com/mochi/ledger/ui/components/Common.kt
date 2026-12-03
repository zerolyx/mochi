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

// ---------------------------------------------------------------- 基础组件

@Composable
fun MochiCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tones = LocalTones.current
    val interaction = remember { MutableInteractionSource() }
    val base = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .background(tones.card)
        .border(0.8.dp, tones.line.copy(alpha = .7f), RoundedCornerShape(18.dp))
        .then(
            if (onClick != null) {
                Modifier
                    .clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                    ) { onClick() }
                    .pressScale(interaction)
            } else Modifier,
        )
    Column(modifier = modifier.then(base).padding(18.dp), content = content)
}

@Composable
fun SectionHead(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionGlyph: String? = null,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MochiType.section, color = tones.ink)
            if (subtitle != null) {
                Text(subtitle, style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (actionLabel != null && onAction != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAction() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (actionGlyph != null) {
                    MochiGlyph(
                        key = actionGlyph,
                        tint = tones.pine,
                        modifier = Modifier.size(11.dp),
                        strokeWidthDp = 2f,
                    )
                }
                Text(
                    actionLabel,
                    style = MochiType.small.copy(fontSize = 11.sp),
                    color = tones.pine,
                )
            }
        }
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    small: Boolean = false,
    enabled: Boolean = true,
) {
    val tones = LocalTones.current
    Text(
        text,
        style = MochiType.small.copy(fontSize = if (small) 10.5.sp else 12.sp),
        color = when {
            !enabled -> tones.muted.copy(alpha = .5f)
            selected -> tones.card
            else -> tones.inkSoft
        },
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) tones.pine else tones.card)
            .border(1.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(20.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = if (small) 9.dp else 11.dp, vertical = if (small) 5.dp else 7.dp),
    )
}

@Composable
fun MochiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    leadingGlyph: String? = null,
) {
    val tones = LocalTones.current
    val interaction = remember { MutableInteractionSource() }
    val contentColor = when {
        !enabled -> tones.muted
        primary -> tones.card
        else -> tones.pine
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) tones.pine.copy(alpha = if (enabled) 1f else .4f) else tones.pineSoft)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
            ) { onClick() }
            .pressScale(interaction)
            .padding(horizontal = 15.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        if (leadingGlyph != null) {
            MochiGlyph(
                key = leadingGlyph,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
                strokeWidthDp = 2f,
            )
        }
        Text(
            text,
            style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = contentColor,
        )
    }
}

@Composable
fun GlyphAction(
    text: String,
    glyph: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalTones.current.pine,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MochiGlyph(
            key = glyph,
            tint = tint,
            modifier = Modifier.size(11.dp),
            strokeWidthDp = 2f,
        )
        Text(
            text,
            style = MochiType.small.copy(fontSize = 11.sp),
            color = tint,
        )
    }
}

@Composable
fun MochiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String? = null,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leading: (@Composable () -> Unit)? = null,
    inputModifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Column(modifier) {
        if (label != null) {
            Text(label, style = MochiType.label, color = tones.muted, modifier = Modifier.padding(bottom = 6.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = inputModifier,
            singleLine = singleLine,
            textStyle = MochiType.body.copy(color = tones.ink),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = visualTransformation,
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(tones.card)
                        .border(1.dp, tones.line, RoundedCornerShape(11.dp))
                        .padding(horizontal = 12.dp, vertical = if (singleLine) 11.dp else 12.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = MochiType.body, color = tones.muted.copy(alpha = .75f))
                        }
                        inner()
                    }
                }
            },
        )
    }
}

@Composable
fun MoneyText(
    minor: Long,
    type: String? = null,
    style: TextStyle = MochiType.money,
    color: Color? = null,
    withSymbol: Boolean = true,
) {
    val tones = LocalTones.current
    val text = if (type != null) {
        Money.formatForType(type, minor)
    } else {
        Money.formatMinor(minor, withSymbol = withSymbol)
    }
    Text(
        text,
        style = style,
        color = color ?: when (type) {
            EntryType.EXPENSE, EntryType.LOAN_OUT -> tones.coral
            EntryType.INCOME, EntryType.REFUND, EntryType.REIMBURSEMENT, EntryType.LOAN_IN -> tones.sage
            EntryType.TRANSFER, EntryType.LOAN_REPAY -> tones.pine
            else -> tones.ink
        },
        maxLines = 1,
    )
}

@Composable
fun EmptyState(
    symbol: String,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tones = LocalTones.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 42.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(symbol, style = MochiType.display, color = tones.pine)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(5.dp))
        Text(body, style = MochiType.small, color = tones.muted)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            MochiButton(actionLabel, onAction)
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit) {
    val tones = LocalTones.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("!", style = MochiType.display, color = tones.coral)
        Spacer(Modifier.height(6.dp))
        Text("暂时没能读出来", style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(5.dp))
        Text(message, style = MochiType.small, color = tones.muted)
        Spacer(Modifier.height(14.dp))
        MochiButton("重试", onRetry, primary = false)
    }
}

// ---------------------------------------------------------------- 头部

@Composable
fun MochiTopBar(
    title: String,
    eyebrow: String? = null,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    horizontalPadding: Dp = 20.dp,
    actions: @Composable RowScope.() -> Unit = {},
) {
    // V3 规范：页面标题直接进入内容，不再叠加英文眉标/编号。
    // 参数保留是为了兼容既有调用点，渲染层统一忽略。
    val tones = LocalTones.current
    Column(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph(
                        key = "chevron-left",
                        tint = tones.ink,
                        modifier = Modifier
                            .size(20.dp)
                            .semantics { contentDescription = "返回" },
                        strokeWidthDp = 1.8f,
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MochiType.title.copy(fontSize = 22.sp, lineHeight = 28.sp),
                    color = tones.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MochiType.small.copy(fontSize = 12.5.sp),
                        color = tones.muted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
        }
    }
}

@Composable
fun MonthSwitcher(
    month: YearMonth,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClick: (() -> Unit)? = null,
    onToday: (() -> Unit)? = null,
    subtitle: String? = null,
    isCurrentMonth: Boolean = month == YearMonth.now(),
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundArrow("chevron-left", "上个月", onPrevious)
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "${month.year}年${month.monthValue}月",
                style = MochiType.section.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                color = tones.ink,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MochiType.note.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                    color = tones.muted,
                )
            }
        }
        if (onToday != null && !isCurrentMonth) {
            Text(
                "本月",
                style = MochiType.small,
                color = tones.pine,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToday)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
        RoundArrow("chevron-right", "下个月", onNext)
    }
}

@Composable
private fun RoundArrow(glyph: String, label: String, onClick: () -> Unit) {
    val tones = LocalTones.current
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .clip(CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        MochiGlyph(
            key = glyph,
            tint = tones.inkSoft,
            modifier = Modifier
                .size(18.dp)
                .semantics { contentDescription = label },
            strokeWidthDp = 1.8f,
        )
    }
}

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
                    Text(value, style = MochiType.subMoney.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = tones.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
fun TagPill(text: String, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val tones = LocalTones.current
    Text(
        text,
        style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
        color = if (selected) tones.card else tones.inkSoft,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) tones.pine else tones.soft)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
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

@Composable
fun <T> MochiSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(tones.soft)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) tones.card else Color.Transparent)
                    .then(if (isSelected) Modifier.border(0.8.dp, tones.line, RoundedCornerShape(9.dp)) else Modifier)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MochiType.small.copy(
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (isSelected) tones.ink else tones.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun InfoIconButton(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    var open by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable { open = true }
            .semantics { contentDescription = title },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.2.dp, tones.muted.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("i", style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold), color = tones.muted)
        }
    }
    if (open) {
        MochiAlertDialog(
            title = title,
            text = message,
            confirmLabel = "知道了",
            dismissLabel = null,
            onConfirm = { open = false },
            onDismiss = { open = false },
        )
    }
}

// ---------------------------------------------------------------- 分类图标

/** V3 分类 iconKey → 墨线字形。映射同时兼容旧版种子数据的 Lucide 键名。 */
fun categoryGlyphKey(key: String?): String = when (key) {
    // 一级分类
    "food" -> "bowl"
    "shop" -> "tote"
    "transport" -> "bus"
    "home" -> "house"
    "fun" -> "ticket"
    "sub" -> "subscription"
    "social" -> "red-envelope"
    "health" -> "medical-kit"
    "salary" -> "banknote"
    "income" -> "coin-sprout"
    "other" -> "tag"

    // 二级分类
    "breakfast" -> "breakfast"
    "coffee" -> "coffee"
    "fruit" -> "fruit"
    "cake", "dessert" -> "cake"
    "cooking" -> "cooking"
    "tea" -> "tea"
    "lunch", "bento" -> "bento"
    "dinner" -> "dinner"
    "utensils" -> "bowl"
    "drink" -> "drink"
    "night" -> "skewer"
    "supplies" -> "bottle"
    "lipstick", "beauty" -> "lipstick"
    "paw", "pet" -> "paw"
    "shopping-bag" -> "tote"
    "digital", "card" -> "phone"
    "clothes" -> "shirt"
    "bus" -> "bus"
    "subway", "train" -> "train"
    "taxi" -> "taxi"
    "bike" -> "bike"
    "fuel", "gas" -> "fuel"
    "plane-jet", "flight" -> "plane-jet"
    "parking" -> "parking"
    "rent" -> "key"
    "utility" -> "bolt"
    "wifi", "telecom" -> "wifi"
    "wrench", "repair" -> "wrench"
    "goods" -> "lamp"
    "movie" -> "movie"
    "game", "gamepad-2" -> "gamepad-2"
    "travel", "plane" -> "suitcase"
    "dumbbell", "sport" -> "dumbbell"
    "music" -> "music"
    "software" -> "window"
    "cloud" -> "cloud"
    "cpu", "ai" -> "cpu"
    "play-box", "media" -> "play-box"
    "gift" -> "gift"
    "party" -> "clink"
    "heart-hand", "family" -> "heart-hand"
    "medicine" -> "pill"
    "clinic" -> "stethoscope"
    "shield-plus", "insurance" -> "shield-plus"
    "work", "briefcase" -> "briefcase"
    "bonus" -> "gift"
    "subsidy", "piggy-bank" -> "coin-sprout"
    "interest" -> "percent-coin"
    "invest", "investment" -> "investment"
    "tag" -> "tag"
    "bank", "wallet", "cash", "credit-card", "receivable", "payable" -> key
    else -> if (key != null && MochiGlyphKeySet.contains(key)) key else "tag"
}

/** 兼容旧调用点：账户 subtype 转成同族账户字形。 */
fun accountGlyphKey(type: String, subtype: String): String = when {
    subtype == AccountType.CREDIT -> "credit-card"
    subtype == AccountType.BANK -> "bank"
    subtype == AccountType.CASH -> "cash"
    subtype == AccountType.WALLET -> "wallet"
    subtype == AccountType.INVESTMENT -> "investment"
    subtype == AccountType.RECEIVABLE -> "receivable"
    subtype == AccountType.PAYABLE -> "payable"
    type == AccountType.LIABILITY -> "credit-card"
    else -> "wallet"
}

private val MochiGlyphKeySet = setOf(
    "bowl", "breakfast", "bento", "dinner", "drink", "skewer", "coffee", "fruit", "cake", "cooking", "tea",
    "scooter", "plate", "hotpot", "milk",
    "tote", "bottle", "shirt", "phone", "lipstick", "paw", "shoe", "handbag", "glasses", "plug", "spray", "scissors",
    "bus", "train", "taxi", "bike", "fuel", "plane-jet", "parking", "car", "car-wash", "ship",
    "house", "key", "bolt", "lamp", "wifi", "wrench", "washer", "truck", "flame", "bed", "building",
    "ticket", "movie", "gamepad-2", "suitcase", "dumbbell", "music", "tent", "dice", "palette",
    "subscription", "window", "cloud", "cpu", "play-box", "globe", "lock-shield", "store",
    "red-envelope", "gift", "clink", "heart-hand", "ring", "baby",
    "medical-kit", "pill", "stethoscope", "shield-plus", "tooth", "syringe",
    "banknote", "briefcase", "coin-sprout", "percent-coin", "savings-jar", "book-open", "grad-cap", "trophy", "sparkles",
    "heart-pulse", "tag", "folder", "pie", "wallet", "bank", "card", "credit-card", "cash",
    "investment", "receivable", "payable", "nav-home", "nav-bill", "nav-chart",
    "nav-user", "plus", "pen", "scan", "moon", "sun", "chevron-right",
    "chevron-left", "chevron-down", "chevron-up", "more", "swap", "calendar", "note",
    "note-edit", "link", "download", "upload", "arrow-down", "arrow-up",
    "search", "filter", "tune", "check", "close", "copy", "trash", "replay",
    "backspace", "file", "receipt",
)

@Composable
fun CategoryGlyph(
    key: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidthDp: Float = 1.7f,
    contentDescription: String? = null,
) {
    val accessible = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    MochiGlyph(
        key = categoryGlyphKey(key),
        tint = tint,
        modifier = accessible,
        strokeWidthDp = strokeWidthDp,
    )
}

@Composable
fun AccountGlyph(
    type: String,
    subtype: String,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidthDp: Float = 1.7f,
) {
    MochiGlyph(
        key = accountGlyphKey(type, subtype),
        tint = tint,
        modifier = modifier,
        strokeWidthDp = strokeWidthDp,
    )
}

/** 账户定制徽章：按真实品牌/金融账户语义绘制柔和圆角双色微标，适配亮暗主题。 */
@Composable
fun AccountBrandIcon(
    name: String,
    type: String,
    subtype: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val dark = tones.isDark
    val spec = resolveAccountBadgeSpec(name, type, subtype, dark)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 28))
            .background(spec.bg),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawAccountBadgeArt(spec, dark)
        }
    }
}

private enum class AccountBadgeKind {
    WECHAT,
    ALIPAY,
    UNIONPAY,
    CASH,
    BANK,
    INVESTMENT,
    CREDIT_BLACK,
    HUABEI,
    BAITIAO,
    WALLET,
    PAYABLE,
    RECEIVABLE,
}

private data class AccountBadgeSpec(
    val kind: AccountBadgeKind,
    val bg: Color,
    val fg: Color,
    val accent: Color,
)

private fun resolveAccountBadgeSpec(
    name: String,
    type: String,
    subtype: String,
    dark: Boolean,
): AccountBadgeSpec {
    return when {
        name.contains("微信") -> AccountBadgeSpec(
            kind = AccountBadgeKind.WECHAT,
            bg = if (dark) Color(0xFF1D3326) else Color(0xFFE7F6EC),
            fg = if (dark) Color(0xFF42CA80) else Color(0xFF07B155),
            accent = if (dark) Color(0xFF1D3326) else Color(0xFFFFFFFF),
        )
        name.contains("支付宝") -> AccountBadgeSpec(
            kind = AccountBadgeKind.ALIPAY,
            bg = if (dark) Color(0xFF1B2B3E) else Color(0xFFE8F2FE),
            fg = if (dark) Color(0xFF5EA0FF) else Color(0xFF1677FF),
            accent = Color(0xFFFFFFFF),
        )
        name.contains("云闪付") || name.contains("银联") -> AccountBadgeSpec(
            kind = AccountBadgeKind.UNIONPAY,
            bg = if (dark) Color(0xFF332320) else Color(0xFFFAEDE8),
            fg = if (dark) Color(0xFFDF7E66) else Color(0xFFC95A42),
            accent = if (dark) Color(0xFF6CA5AD) else Color(0xFF2B6F79),
        )
        name.contains("花呗") -> AccountBadgeSpec(
            kind = AccountBadgeKind.HUABEI,
            bg = if (dark) Color(0xFF1C2C3F) else Color(0xFFE9F2FE),
            fg = if (dark) Color(0xFF63A4FF) else Color(0xFF1677FF),
            accent = if (dark) Color(0xFF9AC4FF) else Color(0xFF69ADFF),
        )
        name.contains("白条") -> AccountBadgeSpec(
            kind = AccountBadgeKind.BAITIAO,
            bg = if (dark) Color(0xFF362321) else Color(0xFFFCECE8),
            fg = if (dark) Color(0xFFE58671) else Color(0xFFD6513C),
            accent = Color(0xFFFFFFFF),
        )
        subtype == AccountType.CREDIT || (type == AccountType.LIABILITY && subtype != AccountType.PAYABLE) -> AccountBadgeSpec(
            kind = AccountBadgeKind.CREDIT_BLACK,
            bg = if (dark) Color(0xFF3A3731) else Color(0xFF262420),
            fg = Color(0xFFE2BD74),
            accent = Color(0xFFF4E6C3),
        )
        subtype == AccountType.PAYABLE || type == AccountType.LIABILITY -> AccountBadgeSpec(
            kind = AccountBadgeKind.PAYABLE,
            bg = if (dark) Color(0xFF382722) else Color(0xFFF9EAE4),
            fg = if (dark) Color(0xFFE18E74) else Color(0xFFC96442),
            accent = Color(0xFFFFFFFF),
        )
        subtype == AccountType.CASH || name.contains("现金") -> AccountBadgeSpec(
            kind = AccountBadgeKind.CASH,
            bg = if (dark) Color(0xFF33291E) else Color(0xFFFBF0E1),
            fg = if (dark) Color(0xFFE2A769) else Color(0xFFC27232),
            accent = if (dark) Color(0xFFF3CFA0) else Color(0xFFE7B67D),
        )
        subtype == AccountType.INVESTMENT || name.contains("理财") || name.contains("基金") || name.contains("股票") -> AccountBadgeSpec(
            kind = AccountBadgeKind.INVESTMENT,
            bg = if (dark) Color(0xFF2D2A1F) else Color(0xFFF3EFE0),
            fg = if (dark) Color(0xFFD8B86A) else Color(0xFF9A772A),
            accent = if (dark) Color(0xFF93B8A0) else Color(0xFF4A7359),
        )
        subtype == AccountType.BANK -> {
            val bankColors = when {
                name.contains("招") -> Color(0xFFD1544D) to Color(0xFFFCECEB)
                name.contains("工") -> Color(0xFFC94A4A) to Color(0xFFFCEBEB)
                name.contains("建") -> Color(0xFF2B67B2) to Color(0xFFEBF2FB)
                name.contains("农") -> Color(0xFF2C8A6D) to Color(0xFFE9F5F0)
                name.contains("中") -> Color(0xFFA94D47) to Color(0xFFF8ECEB)
                else -> Color(0xFF4A6B8C) to Color(0xFFECF1F7)
            }
            AccountBadgeSpec(
                kind = AccountBadgeKind.BANK,
                bg = if (dark) Color(0xFF232C36) else bankColors.second,
                fg = if (dark) bankColors.first.copy(alpha = 0.9f) else bankColors.first,
                accent = Color(0xFFE4BF76),
            )
        }
        subtype == AccountType.RECEIVABLE -> AccountBadgeSpec(
            kind = AccountBadgeKind.RECEIVABLE,
            bg = if (dark) Color(0xFF223027) else Color(0xFFEAF3EC),
            fg = if (dark) Color(0xFF8CC29E) else Color(0xFF4A7359),
            accent = Color(0xFFFFFFFF),
        )
        else -> AccountBadgeSpec(
            kind = AccountBadgeKind.WALLET,
            bg = if (dark) Color(0xFF282E2B) else Color(0xFFE9ECE6),
            fg = if (dark) Color(0xFFA5C2B2) else Color(0xFF2B4C3F),
            accent = Color(0xFFFFFFFF),
        )
    }
}

private fun DrawScope.drawAccountBadgeArt(spec: AccountBadgeSpec, dark: Boolean) {
    val u = size.minDimension / 24f
    val round = StrokeCap.Round
    val roundJoin = StrokeJoin.Round

    when (spec.kind) {
        AccountBadgeKind.WECHAT -> {
            // 实心双气泡：主气泡 + 前景子气泡 + 内眼点
            val main = Path().apply {
                addOval(Rect(3.6f * u, 4.8f * u, 16.0f * u, 15.2f * u))
                moveTo(5.8f * u, 13.8f * u)
                lineTo(4.7f * u, 16.8f * u)
                lineTo(8.1f * u, 14.9f * u)
                close()
            }
            drawPath(main, spec.fg)
            val subBg = Path().apply {
                addOval(Rect(9.2f * u, 9.0f * u, 20.6f * u, 18.8f * u))
            }
            drawPath(subBg, spec.bg)
            val sub = Path().apply {
                addOval(Rect(9.8f * u, 9.6f * u, 20.4f * u, 18.5f * u))
                moveTo(18.6f * u, 17.2f * u)
                lineTo(19.6f * u, 19.6f * u)
                lineTo(16.6f * u, 18.1f * u)
                close()
            }
            drawPath(sub, spec.fg)
            drawCircle(spec.accent, 0.9f * u, Offset(13.2f * u, 13.5f * u))
            drawCircle(spec.accent, 0.9f * u, Offset(17.0f * u, 13.5f * u))
        }
        AccountBadgeKind.ALIPAY -> {
            drawRoundRect(
                color = spec.fg,
                topLeft = Offset(4.4f * u, 4.4f * u),
                size = Size(15.2f * u, 15.2f * u),
                cornerRadius = CornerRadius(4.2f * u, 4.2f * u),
            )
            val strokes = Path().apply {
                moveTo(7.4f * u, 8.6f * u); lineTo(16.6f * u, 8.6f * u)
                moveTo(12.0f * u, 6.2f * u); lineTo(12.0f * u, 11.4f * u)
                moveTo(8.0f * u, 11.4f * u); lineTo(16.0f * u, 11.4f * u)
                cubicTo(14.3f * u, 14.6f * u, 11.2f * u, 16.8f * u, 7.2f * u, 17.8f * u)
                moveTo(9.2f * u, 13.2f * u)
                cubicTo(11.8f * u, 15.4f * u, 14.4f * u, 17.0f * u, 17.2f * u, 17.9f * u)
            }
            drawPath(strokes, spec.accent, style = Stroke(1.65f * u, cap = round, join = roundJoin))
        }
        AccountBadgeKind.UNIONPAY -> {
            drawRoundRect(
                color = spec.fg,
                topLeft = Offset(4.2f * u, 6.4f * u),
                size = Size(15.6f * u, 11.2f * u),
                cornerRadius = CornerRadius(2.4f * u, 2.4f * u),
            )
            drawRoundRect(
                color = spec.accent,
                topLeft = Offset(10.0f * u, 6.4f * u),
                size = Size(9.8f * u, 11.2f * u),
                cornerRadius = CornerRadius(2.4f * u, 2.4f * u),
            )
            drawLine(Color.White, Offset(6.5f * u, 14.4f * u), Offset(17.5f * u, 14.4f * u), 1.3f * u, cap = round)
        }
        AccountBadgeKind.BANK -> {
            drawRoundRect(
                color = spec.fg,
                topLeft = Offset(3.8f * u, 5.8f * u),
                size = Size(16.4f * u, 12.4f * u),
                cornerRadius = CornerRadius(2.6f * u, 2.6f * u),
            )
            // 银行卡金属芯片与细条纹
            drawRoundRect(
                color = spec.accent,
                topLeft = Offset(6.4f * u, 8.8f * u),
                size = Size(4.2f * u, 3.2f * u),
                cornerRadius = CornerRadius(0.9f * u, 0.9f * u),
            )
            drawLine(Color.White.copy(alpha = 0.78f), Offset(6.4f * u, 14.8f * u), Offset(17.2f * u, 14.8f * u), 1.35f * u, cap = round)
        }
        AccountBadgeKind.CASH -> {
            drawRoundRect(
                color = spec.accent,
                topLeft = Offset(5.2f * u, 5.4f * u),
                size = Size(14.4f * u, 9.2f * u),
                cornerRadius = CornerRadius(2.0f * u, 2.0f * u),
            )
            drawRoundRect(
                color = spec.fg,
                topLeft = Offset(3.8f * u, 8.2f * u),
                size = Size(15.0f * u, 9.8f * u),
                cornerRadius = CornerRadius(2.2f * u, 2.2f * u),
            )
            drawCircle(Color.White, 2.4f * u, Offset(11.3f * u, 13.1f * u), style = Stroke(1.3f * u))
        }
        AccountBadgeKind.INVESTMENT -> {
            val axis = Path().apply {
                moveTo(5.2f * u, 18.2f * u); lineTo(18.8f * u, 18.2f * u)
            }
            drawPath(axis, spec.fg.copy(alpha = 0.45f), style = Stroke(1.4f * u, cap = round))
            val chart = Path().apply {
                moveTo(5.4f * u, 15.6f * u)
                lineTo(9.8f * u, 11.8f * u)
                lineTo(13.2f * u, 13.6f * u)
                lineTo(18.4f * u, 7.0f * u)
            }
            drawPath(chart, spec.fg, style = Stroke(2.1f * u, cap = round, join = roundJoin))
            drawCircle(spec.accent, 2.0f * u, Offset(18.4f * u, 7.0f * u))
        }
        AccountBadgeKind.CREDIT_BLACK -> {
            // 卡片底已为深炭黑，画暖金 EMV 芯片、磁条细线与 NFC 波纹
            drawRoundRect(
                color = spec.fg,
                topLeft = Offset(4.8f * u, 6.2f * u),
                size = Size(5.6f * u, 4.4f * u),
                cornerRadius = CornerRadius(1.2f * u, 1.2f * u),
            )
            drawLine(spec.bg, Offset(6.8f * u, 6.4f * u), Offset(6.8f * u, 10.4f * u), 0.9f * u)
            drawLine(spec.fg.copy(alpha = 0.65f), Offset(4.8f * u, 15.8f * u), Offset(18.6f * u, 15.8f * u), 1.4f * u, cap = round)
            drawArc(
                color = spec.accent.copy(alpha = 0.85f),
                startAngle = -48f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(13.6f * u, 6.2f * u),
                size = Size(5.2f * u, 5.2f * u),
                style = Stroke(1.35f * u, cap = round),
            )
            drawArc(
                color = spec.accent.copy(alpha = 0.55f),
                startAngle = -48f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(11.6f * u, 5.0f * u),
                size = Size(7.6f * u, 7.6f * u),
                style = Stroke(1.3f * u, cap = round),
            )
        }
        AccountBadgeKind.HUABEI -> {
            drawArc(
                color = spec.fg,
                startAngle = 155f,
                sweepAngle = 230f,
                useCenter = false,
                topLeft = Offset(5.2f * u, 5.4f * u),
                size = Size(13.6f * u, 13.6f * u),
                style = Stroke(2.2f * u, cap = round),
            )
            drawCircle(spec.fg, 2.0f * u, Offset(12.0f * u, 12.2f * u))
        }
        AccountBadgeKind.BAITIAO -> {
            drawRoundRect(
                color = spec.fg,
                topLeft = Offset(4.0f * u, 6.2f * u),
                size = Size(16.0f * u, 11.6f * u),
                cornerRadius = CornerRadius(2.4f * u, 2.4f * u),
            )
            drawLine(spec.accent, Offset(7.2f * u, 10.2f * u), Offset(16.8f * u, 10.2f * u), 1.5f * u, cap = round)
            drawLine(spec.accent, Offset(7.2f * u, 14.0f * u), Offset(13.2f * u, 14.0f * u), 1.5f * u, cap = round)
        }
        else -> {
            val body = Path().apply {
                addRoundRect(RoundRect(Rect(4.4f * u, 6.2f * u, 19.6f * u, 17.8f * u), CornerRadius(2.8f * u)))
            }
            drawPath(body, spec.fg)
            drawCircle(spec.bg, 1.5f * u, Offset(15.6f * u, 12.0f * u))
        }
    }
}

// ---------------------------------------------------------------- 日期文本

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun dateLabel(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    return dateLabel(date)
}

fun dateLabel(date: LocalDate): String {
    if (com.mochi.ledger.domain.DisplayStyle.isoDates) return date.toString()
    val today = LocalDate.now()
    return when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> date.format(SHORT_DATE)
    }
}

fun fullDateLabel(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val zoned = Instant.ofEpochMilli(millis).atZone(zone)
    if (com.mochi.ledger.domain.DisplayStyle.isoDates) {
        return zoned.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }
    val prefix = when (zoned.toLocalDate()) {
        LocalDate.now() -> "今天"
        LocalDate.now().minusDays(1) -> "昨天"
        LocalDate.now().minusDays(2) -> "前天"
        else -> zoned.toLocalDate().format(DateTimeFormatter.ofPattern("M月d日"))
    }
    return "$prefix ${zoned.format(TIME)}"
}

fun dayRange(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
    date.atStartOfDay(zone).toInstant().toEpochMilli() to
        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

@Composable
fun Hairline() {
    val tones = LocalTones.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line.copy(alpha = .55f)))
}

@Composable
fun AddFab(onClick: () -> Unit) {
    val tones = LocalTones.current
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(tones.pine)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        MochiGlyph(
            key = "plus",
            tint = tones.card,
            modifier = Modifier
                .size(22.dp)
                .semantics { contentDescription = "记一笔" },
            strokeWidthDp = 1.8f,
        )
    }
}

val MinTouch = 44.dp
