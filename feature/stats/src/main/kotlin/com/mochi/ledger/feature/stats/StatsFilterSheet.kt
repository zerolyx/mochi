package com.mochi.ledger.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun FixedExpenseScopeMenu(
    excludeFixed: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    var expanded by remember { mutableStateOf(false) }
    val scopeLabel = if (excludeFixed) "不含固定开销" else "含固定开销"
    Box(modifier) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .background(if (excludeFixed) tones.pineSoft else tones.soft)
                .border(
                    width = 1.dp,
                    color = if (excludeFixed) tones.pine.copy(alpha = 0.45f) else tones.line.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                )
                .clickable(role = Role.Button) { expanded = true }
                .testTag("stats_fixed_scope")
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val contentColor = if (excludeFixed) tones.pine else tones.inkSoft
            Text(scopeLabel, style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = contentColor)
            MochiGlyph("chevron-down", contentColor, Modifier.size(12.dp), 1.9f)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = tones.card,
        ) {
            listOf(false to "含固定开销", true to "不含固定开销").forEach { (option, label) ->
                val isSelected = option == excludeFixed
                val textColor = if (isSelected) tones.pine else tones.ink
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            style = MochiType.body.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
                            color = textColor,
                        )
                    },
                    leadingIcon = {
                        if (isSelected) MochiGlyph("check", textColor, Modifier.size(16.dp), 1.9f)
                        else Spacer(Modifier.size(16.dp))
                    },
                    modifier = Modifier
                        .testTag(if (option) "stats_fixed_scope_exclude" else "stats_fixed_scope_include")
                        .semantics { selected = isSelected },
                    onClick = {
                        onChange(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun DateButton(date: LocalDate, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tones.soft)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiGlyph("calendar", tones.muted, Modifier.size(15.dp), 1.85f)
        Spacer(Modifier.width(6.dp))
        Column {
            Text(label, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.muted)
            Text(
                date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")),
                style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                color = tones.ink,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatsFilterSheet(
    filter: StatsFilter,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    excludeFixed: Boolean,
    excludeOutliers: Boolean,
    outlierCount: Int,
    onApply: (StatsFilter, Boolean, Boolean) -> Unit,
    onReset: () -> Unit,
) {
    val tones = LocalTones.current
    var local by remember { mutableStateOf(filter) }
    var minText by remember { mutableStateOf(filter.amountMinMinor?.let { Money.inputText(it) } ?: "") }
    var maxText by remember { mutableStateOf(filter.amountMaxMinor?.let { Money.inputText(it) } ?: "") }
    var rangeError by remember { mutableStateOf<String?>(null) }
    var hideFixed by remember { mutableStateOf(excludeFixed) }
    var hideOutliers by remember { mutableStateOf(excludeOutliers) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("统计筛选", style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(10.dp))
        StatsFilterScopeSection(hideFixed, hideOutliers, outlierCount, { hideFixed = it }, { hideOutliers = !hideOutliers })
        Spacer(Modifier.height(10.dp))
        StatsFilterChipsSection(categories, accounts, local) { local = it }
        Spacer(Modifier.height(10.dp))
        StatsFilterAmountRow(
            minText = minText,
            maxText = maxText,
            rangeError = rangeError,
            onMinChange = { minText = it.filter { c -> c.isDigit() || c == '.' }; rangeError = null },
            onMaxChange = { maxText = it.filter { c -> c.isDigit() || c == '.' }; rangeError = null },
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MochiButton("应用", {
                val validated = validateAmountRange(minText, maxText)
                if (validated.second != null) {
                    rangeError = validated.second
                } else {
                    val (min, max) = validated.first
                    onApply(local.copy(amountMinMinor = min, amountMaxMinor = max), hideFixed, hideOutliers)
                }
            })
            MochiButton("重置", onReset, primary = false)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsFilterScopeSection(
    hideFixed: Boolean,
    hideOutliers: Boolean,
    outlierCount: Int,
    onHideFixedChange: (Boolean) -> Unit,
    onToggleOutliers: () -> Unit,
) {
    val tones = LocalTones.current
    Text("统计口径", style = MochiType.label, color = tones.inkSoft)
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FixedExpenseScopeMenu(excludeFixed = hideFixed, onChange = onHideFixedChange)
        if (outlierCount > 0 || hideOutliers) {
            Pill(
                text = if (hideOutliers) "已剔除大额" else "剔除大额 ($outlierCount)",
                selected = hideOutliers,
                onClick = onToggleOutliers,
                small = true,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsFilterChipsSection(
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    local: StatsFilter,
    onUpdate: (StatsFilter) -> Unit,
) {
    val tones = LocalTones.current
    Text("分类", style = MochiType.label, color = tones.inkSoft)
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        categories.filter { it.parentId == null && !it.archived }.forEach { category ->
            Pill(category.name, local.categoryId == category.id, {
                onUpdate(local.copy(categoryId = if (local.categoryId == category.id) null else category.id))
            }, small = true)
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("账户", style = MochiType.label, color = tones.inkSoft)
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        accounts.forEach { account ->
            Pill(account.name, local.accountId == account.id, {
                onUpdate(local.copy(accountId = if (local.accountId == account.id) null else account.id))
            }, small = true)
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("来源", style = MochiType.label, color = tones.inkSoft)
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            null to "全部", "manual" to "手动", "import" to "导入",
            "recurring" to "周期", "ocr" to "识别", "transfer_fee" to "手续费",
        ).forEach { (value, label) ->
            Pill(label, local.source == value, { onUpdate(local.copy(source = value)) }, small = true)
        }
    }
}

@Composable
private fun StatsFilterAmountRow(
    minText: String,
    maxText: String,
    rangeError: String?,
    onMinChange: (String) -> Unit,
    onMaxChange: (String) -> Unit,
) {
    val tones = LocalTones.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MochiTextField(
            minText,
            onMinChange,
            label = "最低金额",
            placeholder = "0.00",
            modifier = Modifier.weight(1f),
            keyboardType = KeyboardType.Decimal,
        )
        MochiTextField(
            maxText,
            onMaxChange,
            label = "最高金额",
            placeholder = "不限",
            modifier = Modifier.weight(1f),
            keyboardType = KeyboardType.Decimal,
        )
    }
    rangeError?.let { message ->
        Text(message, style = MochiType.small, color = tones.coral, modifier = Modifier.padding(top = 5.dp))
    }
}

private fun validateAmountRange(minText: String, maxText: String): Pair<Pair<Long?, Long?>, String?> {
    val min = Money.parsePositiveMinor(minText)
    val max = Money.parsePositiveMinor(maxText)
    val error = when {
        minText.isNotBlank() && min == null -> "最低金额格式不正确。"
        maxText.isNotBlank() && max == null -> "最高金额格式不正确。"
        min != null && max != null && min > max -> "最低金额不能高于最高金额。"
        else -> null
    }
    return (min to max) to error
}
