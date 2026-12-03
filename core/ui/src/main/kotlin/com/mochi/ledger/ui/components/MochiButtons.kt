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


@Suppress("UnusedParameter")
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
