package com.mochi.ledger.feature.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

/** 管理页顶部汇总指标项。 */
data class ManageMetric(
    val label: String,
    val value: String,
    val highlight: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

/** 管理页三栏式编辑汇总条。 */
@Composable
fun ManageSummaryStrip(
    metrics: List<ManageMetric>,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val stacked = LocalDensity.current.fontScale >= 1.5f
    MochiCard(modifier = modifier) {
        if (stacked) {
            metrics.forEachIndexed { index, metric ->
                if (index > 0) Hairline()
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .then(metric.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(metric.label, modifier = Modifier.weight(1f), style = MochiType.small, color = tones.muted)
                    Text(
                        metric.value,
                        modifier = Modifier.weight(1f),
                        style = MochiType.subMoney,
                        textAlign = TextAlign.End,
                        color = if (metric.highlight) tones.pine else tones.ink,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                metrics.forEachIndexed { index, metric ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .padding(horizontal = 8.dp)
                                .width(0.8.dp)
                                .height(28.dp)
                                .background(tones.line),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .then(
                                if (metric.onClick != null) {
                                    Modifier.clickable { metric.onClick.invoke() }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            metric.value,
                            style = MochiType.section.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (metric.highlight) tones.pine else tones.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            metric.label,
                            style = MochiType.note,
                            color = if (metric.highlight) tones.pine else tones.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** 暖纸风轻量单行搜索栏。 */
@Composable
fun ManageSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tones.card)
            .border(0.8.dp, tones.line, RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        MochiGlyph(
            key = "search",
            tint = tones.muted,
            modifier = Modifier.size(16.dp),
            strokeWidthDp = 1.8f,
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MochiType.small.copy(fontSize = 13.5.sp),
                    color = tones.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MochiType.body.copy(fontSize = 13.5.sp, color = tones.ink),
                cursorBrush = SolidColor(tones.pine),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(tones.soft)
                    .clickable { onValueChange("") }
                    .semantics { contentDescription = "清空" },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(
                    key = "close",
                    tint = tones.muted,
                    modifier = Modifier.size(10.dp),
                    strokeWidthDp = 1.9f,
                )
            }
        }
    }
}

/** 轻量操作菜单项。 */
data class ManageSheetAction(
    val label: String,
    val glyph: String,
    val danger: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/** 替代原生 DropdownMenu 的统一编辑风操作浮层。 */
@Composable
fun ManageActionSheetDialog(
    title: String,
    subtitle: String? = null,
    actions: List<ManageSheetAction>,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(328.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(tones.card)
                .border(0.8.dp, tones.line, RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            Text(
                title,
                style = MochiType.section.copy(fontSize = 17.sp),
                color = tones.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 2.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            actions.forEachIndexed { index, action ->
                if (index > 0) Hairline()
                val fg = when {
                    !action.enabled -> tones.muted.copy(alpha = 0.42f)
                    action.danger -> tones.coral
                    else -> tones.ink
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = action.enabled) {
                            onDismiss()
                            action.onClick()
                        }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochiGlyph(
                        key = action.glyph,
                        tint = fg,
                        modifier = Modifier.size(17.dp),
                        strokeWidthDp = 1.8f,
                    )
                    Text(
                        action.label,
                        style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                        color = fg,
                        modifier = Modifier.weight(1f),
                    )
                    if (!action.danger && action.enabled) {
                        MochiGlyph(
                            key = "chevron-right",
                            tint = tones.muted.copy(alpha = 0.7f),
                            modifier = Modifier.size(13.dp),
                            strokeWidthDp = 1.7f,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tones.soft)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "取消",
                    style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = tones.inkSoft,
                )
            }
        }
    }
}

/** 统一编辑风目标选择浮层（用于分类/标签合并等场景）。 */
@Composable
fun <T> ManagePickerDialog(
    title: String,
    subtitle: String,
    items: List<T>,
    emptyText: String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    itemContent: @Composable RowScope.(T) -> Unit,
) {
    val tones = LocalTones.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(328.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(tones.card)
                .border(0.8.dp, tones.line, RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            Text(title, style = MochiType.section.copy(fontSize = 17.sp), color = tones.ink)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            if (items.isEmpty()) {
                Text(
                    emptyText,
                    style = MochiType.small,
                    color = tones.muted,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    items.forEachIndexed { index, item ->
                        if (index > 0) Hairline()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(item) }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemContent(item)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tones.soft)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "取消",
                    style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = tones.inkSoft,
                )
            }
        }
    }
}

/** 所有分类编辑器可选的手绘实物图标键名（均已映射到 categoryGlyphKey & MochiGlyph）。 */
val CuratedCategoryIcons: List<String> = listOf(
    "food", "breakfast", "lunch", "dinner", "drink", "coffee",
    "fruit", "cake", "cooking", "tea", "night", "scooter",
    "plate", "hotpot", "milk", "shop", "clothes", "lipstick",
    "paw", "supplies", "digital", "shoe", "handbag", "glasses",
    "plug", "spray", "scissors", "gift", "transport", "subway",
    "taxi", "bike", "fuel", "plane-jet", "parking", "car",
    "car-wash", "ship", "home", "rent", "utility", "wifi",
    "wrench", "goods", "washer", "truck", "flame", "bed",
    "building", "fun", "movie", "game", "travel", "dumbbell",
    "music", "tent", "dice", "palette", "sub", "software",
    "cloud", "cpu", "play-box", "globe", "lock-shield", "store",
    "social", "party", "heart-hand", "ring", "baby", "health",
    "medicine", "clinic", "shield-plus", "tooth", "syringe", "grad-cap",
    "book-open", "salary", "work", "bonus", "invest", "interest",
    "trophy", "sparkles", "tag",
)

/** 6 列可视化分类图标选择器。 */
@Composable
fun CategoryIconPickerGrid(
    selectedKey: String,
    accentBg: Color,
    accentFg: Color,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 200.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tones.paper)
            .border(0.8.dp, tones.line.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CuratedCategoryIcons.chunked(6).forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowKeys.forEach { key ->
                    val selected = key == selectedKey
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (selected) accentBg else tones.card)
                            .border(
                                width = if (selected) 1.4.dp else 0.7.dp,
                                color = if (selected) accentFg else tones.line.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(11.dp),
                            )
                            .clickable { onSelect(key) },
                        contentAlignment = Alignment.Center,
                    ) {
                        CategoryGlyph(
                            key = key,
                            tint = if (selected) accentFg else tones.inkSoft,
                            modifier = Modifier.size(18.dp),
                            strokeWidthDp = 1.75f,
                        )
                    }
                }
                repeat(6 - rowKeys.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 统一编辑风空状态卡片。 */
@Composable
fun ManageEmptyCard(
    glyph: String,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tones = LocalTones.current
    MochiCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tones.soft),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(glyph, tones.pine, Modifier.size(21.dp), strokeWidthDp = 1.75f)
            }
            Spacer(Modifier.height(10.dp))
            Text(title, style = MochiType.section, color = tones.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MochiType.note, color = tones.muted, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(14.dp))
                MochiButton(actionLabel, onAction)
            }
        }
    }
}

/** 统一编辑风表单弹窗，替代原生 AlertDialog。 */
@Composable
fun ManageEditorDialog(
    title: String,
    subtitle: String? = null,
    error: String? = null,
    confirmLabel: String = "保存",
    confirmEnabled: Boolean = true,
    danger: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tones = LocalTones.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(336.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(tones.card)
                .border(0.8.dp, tones.line, RoundedCornerShape(22.dp))
                .padding(20.dp),
        ) {
            Text(title, style = MochiType.section.copy(fontSize = 17.sp), color = tones.ink)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 3.dp))
            }
            if (!error.isNullOrBlank()) {
                Text(error, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "取消",
                    style = MochiType.small.copy(fontSize = 12.5.sp),
                    color = tones.muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
                Spacer(Modifier.width(6.dp))
                val pillBg = when {
                    !confirmEnabled -> tones.muted.copy(alpha = 0.4f)
                    danger -> tones.coral
                    else -> tones.pine
                }
                Text(
                    confirmLabel,
                    style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.card,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(pillBg)
                        .clickable(enabled = confirmEnabled, onClick = onConfirm)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}
