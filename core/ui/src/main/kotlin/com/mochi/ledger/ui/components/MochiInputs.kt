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

private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
