package com.mochi.ledger.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.BudgetCategoryEntity
import com.mochi.ledger.data.BudgetMonthEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.MonthSwitcher
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun BudgetScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val month by vm.month.collectAsStateWithLifecycle()
    val monthStartDay by vm.monthStartDay.collectAsStateWithLifecycle()
    val entries by vm.monthEntries.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var totalBudget by remember { mutableStateOf<BudgetMonthEntity?>(null) }
    var categoryBudgets by remember { mutableStateOf<List<BudgetCategoryEntity>>(emptyList()) }
    var showEditTotal by remember { mutableStateOf(false) }
    var showAddCategory by remember { mutableStateOf(false) }
    var editCategory by remember { mutableStateOf<BudgetCategoryEntity?>(null) }
    var presetCategoryId by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var carryover by remember { mutableStateOf<Long?>(null) }
    var showCopyConfirm by remember { mutableStateOf(false) }
    var hasPreviousBudget by remember(month) { mutableStateOf(false) }
    var budgetExcludedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(month, reload, entries) {
        totalBudget = vm.monthlyBudget(month)
        categoryBudgets = vm.categoryBudgets(month)
        carryover = vm.budgetCarryover(month)
        budgetExcludedIds = vm.budgetExcludedEntryIds()
        val previous = month.minusMonths(1)
        hasPreviousBudget = (vm.monthlyBudget(previous)?.totalMinor ?: 0L) > 0L || vm.categoryBudgets(previous).isNotEmpty()
    }

    val parentById = remember(categories) { categories.associateBy { it.id } }
    val spentByCategory: Map<String, Long> = remember(entries, categories, budgetExcludedIds) {
        val map = mutableMapOf<String, Long>()
        val expenseIds = entries.filter { it.type == EntryType.EXPENSE && it.id !in budgetExcludedIds }.map { it.id }.toSet()
        val refunds = entries.filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
            .groupBy { it.linkedEntryId }.mapValues { (_, list) -> list.sumOf { it.amountMinor } }
        entries.filter { it.id in expenseIds }.forEach { entry ->
            val net = (entry.amountMinor - (refunds[entry.id] ?: 0)).coerceAtLeast(0)
            val splits = EntryMeta.splits(entry.splitsJson)
            if (splits.isEmpty()) {
                val category = entry.categoryId?.let { parentById[it] }
                val parentId = category?.parentId ?: category?.id ?: ""
                map[parentId] = (map[parentId] ?: 0) + net
            } else {
                val totalSplit = splits.sumOf { it.amountMinor }.coerceAtLeast(1)
                var remainder = net
                splits.forEachIndexed { index, split ->
                    val share = if (index == splits.lastIndex) remainder
                    else (net * split.amountMinor / totalSplit).also { remainder -= it }
                    val category = split.categoryId?.let { parentById[it] }
                    val parentId = category?.parentId ?: category?.id ?: ""
                    map[parentId] = (map[parentId] ?: 0) + share
                }
            }
        }
        map
    }

    val spent = spentByCategory.values.sum()
    val total = totalBudget?.totalMinor ?: 0L
    val pct = if (total <= 0L) 0 else (spent * 100 / total).toInt()
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val parents = categories.filter { it.parentId == null && it.entryType == "expense" && !it.archived }.sortedBy { it.sortOrder }

    val today = LocalDate.now()
    val currentBillingMonth = com.mochi.ledger.domain.BillingCycle.currentBillingMonth(today, monthStartDay)
    val (cycleStart, cycleEnd) = remember(month, monthStartDay) {
        com.mochi.ledger.domain.BillingCycle.monthRange(month, monthStartDay)
    }
    val totalDays = java.time.temporal.ChronoUnit.DAYS.between(cycleStart, cycleEnd).toInt() + 1
    val isCurrentMonth = currentBillingMonth == month
    val elapsed = when {
        isCurrentMonth -> (java.time.temporal.ChronoUnit.DAYS.between(cycleStart, today).toInt() + 1).coerceIn(1, totalDays)
        today.isAfter(cycleEnd) -> totalDays
        else -> 0
    }
    val daysLeft = if (isCurrentMonth) (totalDays - elapsed).coerceAtLeast(0) else 0
    val dailyAllowance = if (daysLeft > 0) ((total - spent).coerceAtLeast(0) / daysLeft) else 0L
    val projected = if (elapsed > 0) spent * totalDays / elapsed else 0L
    val recordedSpendingDays = remember(entries) {
        entries.asSequence().filter { it.type == EntryType.EXPENSE }.map {
            java.time.Instant.ofEpochMilli(it.occurredAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        }.distinct().take(5).count()
    }
    val showProjection = isCurrentMonth && daysLeft > 0 && recordedSpendingDays >= 5

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "预算管理",
            onBack = onBack,
            actions = {
                if (hasPreviousBudget) Text(
                    "沿用上月",
                    style = MochiType.small.copy(fontWeight = FontWeight.Medium),
                    color = tones.pine,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showCopyConfirm = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            },
        )
        MonthSwitcher(
            month = month,
            onPrevious = { vm.previousMonth() },
            onNext = { vm.nextMonth() },
            subtitle = com.mochi.ledger.domain.BillingCycle.cycleCaption(month, monthStartDay),
            isCurrentMonth = isCurrentMonth,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "total") {
                MochiCard {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text("本月总预算", style = if (total > 0L) MochiType.small else MochiType.section, color = tones.ink)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (total > 0L) Money.formatMinor(total) else "本月已花 ${Money.formatMinor(spent)}",
                                style = if (total > 0L) MochiType.heroMoney else MochiType.note,
                                color = if (total > 0L) tones.ink else tones.muted,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        MochiButton(
                            text = if (total > 0L) "修改" else "设置",
                            onClick = { showEditTotal = true },
                            primary = total == 0L,
                        )
                    }
                    if (total > 0L) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(tones.soft),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth((spent.toFloat() / total).coerceIn(0f, 1f))
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (spent > total) tones.coral else tones.pine),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Hairline()
                        Spacer(Modifier.height(12.dp))
                        val usageLabel = "已使用 · $pct%"
                        val remainingLabel = if (spent > total) "已超支" else "剩余可用"
                        val remaining = Money.formatMinor(if (spent > total) spent - total else total - spent)
                        val dailyLabel = if (daysLeft > 0) "每天还能花" else "月度状态"
                        val dailyText = when {
                            daysLeft > 0 -> Money.formatMinor(dailyAllowance)
                            isCurrentMonth -> "最后一天"
                            elapsed > 0 -> "已结束"
                            else -> "未开始"
                        }
                        if (largeText) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BudgetMetricCell(usageLabel, Money.formatMinor(spent), false, alignStart = true)
                                Hairline()
                                BudgetMetricCell(remainingLabel, remaining, spent > total, alignStart = true)
                                Hairline()
                                BudgetMetricCell(dailyLabel, dailyText, false, alignStart = true)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                BudgetMetricCell(usageLabel, Money.formatMinor(spent), false, Modifier.weight(1f))
                                Box(Modifier.width(0.8.dp).height(28.dp).background(tones.line))
                                BudgetMetricCell(remainingLabel, remaining, spent > total, Modifier.weight(1f))
                                Box(Modifier.width(0.8.dp).height(28.dp).background(tones.line))
                                BudgetMetricCell(dailyLabel, dailyText, false, Modifier.weight(1f))
                            }
                        }
                        if (showProjection || (carryover ?: 0L) > 0L) {
                            Spacer(Modifier.height(10.dp))
                            Hairline()
                            Spacer(Modifier.height(8.dp))
                            if (showProjection) {
                                Text(
                                    text = if (projected > total) {
                                        "按当前节奏预计支出 ${Money.formatMinor(projected)}，将超支 ${Money.formatMinor(projected - total)}"
                                    } else {
                                        "按当前节奏预计支出 ${Money.formatMinor(projected)}，低于预算 ${Money.formatMinor(total - projected)}"
                                    },
                                    style = MochiType.note,
                                    color = if (projected > total) tones.coral else tones.muted,
                                )
                            }
                            carryover?.takeIf { it > 0L }?.let { carry ->
                                Text(
                                    "上月预算结余 ${Money.formatMinor(carry)}",
                                    style = MochiType.note,
                                    color = tones.pine,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            val byCategory = categoryBudgets.associateBy { it.categoryId }
            val rows = parents.filter { byCategory.containsKey(it.id) || (spentByCategory[it.id] ?: 0L) > 0L }

            item(key = "catSection") {
                SectionHead(
                    title = "分类预算",
                    subtitle = "分别设置常用分类的花销上限",
                    actionLabel = if (rows.isEmpty()) null else "添加",
                    onAction = if (rows.isEmpty()) null else ({ presetCategoryId = null; showAddCategory = true }),
                    actionGlyph = "plus",
                )
                if (rows.isEmpty()) {
                    ManageEmptyCard(
                        glyph = "pie",
                        title = "暂无分类预算",
                        subtitle = "为餐饮、购物等高频分类单独设定月度上限",
                        actionLabel = "添加分类预算",
                        onAction = { presetCategoryId = null; showAddCategory = true },
                    )
                } else {
                    MochiCard {
                        rows.forEachIndexed { index, category ->
                            if (index > 0) {
                                Spacer(Modifier.height(8.dp))
                                Hairline()
                                Spacer(Modifier.height(8.dp))
                            }
                            val limit = byCategory[category.id]?.limitMinor ?: 0L
                            val used = spentByCategory[category.id] ?: 0L
                            val percent = if (limit > 0L) (used * 100 / limit).toInt() else 0
                            val tone = categoryTone(category, tones)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        val existing = byCategory[category.id]
                                        if (existing != null) {
                                            editCategory = existing
                                        } else {
                                            presetCategoryId = category.id
                                            showAddCategory = true
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(36.dp).clip(CircleShape).background(tone.bg),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CategoryGlyph(category.iconKey, tone.fg, Modifier.size(17.dp), strokeWidthDp = 1.75f)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            category.name,
                                            style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                                            color = tones.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (limit > 0L) {
                                                if (used > limit) "超支 ${Money.formatMinor(used - limit)} · $percent%" else "剩余 ${Money.formatMinor(limit - used)} · $percent%"
                                            } else "本月已支 ${Money.formatMinor(used)}",
                                            style = MochiType.note,
                                            color = if (limit > 0L && used > limit) tones.coral else tones.muted,
                                        )
                                    }
                                    Text(
                                        text = if (limit > 0L) "${Money.formatMinor(used)} / ${Money.formatMinor(limit)}" else "设额度",
                                        style = MochiType.small.copy(
                                            fontWeight = if (limit > 0L) FontWeight.Medium else FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = when {
                                            limit == 0L -> tones.pine
                                            used > limit -> tones.coral
                                            else -> tones.ink
                                        },
                                    )
                                }
                                if (limit > 0L) {
                                    Spacer(Modifier.height(7.dp))
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(tones.soft),
                                    ) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth((used.toFloat() / limit).coerceIn(0f, 1f))
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (used > limit) tones.coral else tones.pine),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val uncategorized = spentByCategory[""] ?: 0L
            if (uncategorized > 0L) {
                item(key = "uncategorized") {
                    Text("未分类支出 ${Money.formatMinor(uncategorized)}", style = MochiType.note, color = tones.muted)
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCopyConfirm) {
        MochiAlertDialog(
            title = "沿用上月预算？",
            text = "会将 ${month.minusMonths(1)} 的总预算和分类额度复制到 $month，不会改动历史月份数据。",
            confirmLabel = "复制",
            onConfirm = {
                showCopyConfirm = false
                scope.launch {
                    vm.copyBudgetFromPrevious(month)
                    reload++
                }
            },
            onDismiss = { showCopyConfirm = false },
        )
    }

    if (showEditTotal) {
        var text by remember { mutableStateOf(totalBudget?.totalMinor?.let { Money.inputText(it) } ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        var submitting by remember { mutableStateOf(false) }
        ManageEditorDialog(
            title = "设置 $month 总预算",
            subtitle = "预算仅用于超支提醒，不会限制日常记账",
            error = error,
            confirmEnabled = !submitting,
            onDismiss = { showEditTotal = false },
            onConfirm = {
                val minor = Money.parseToMinor(text)
                when {
                    minor == null -> error = "请输入有效金额"
                    minor < 0 -> error = "总预算不能为负数"
                    else -> {
                        submitting = true
                        scope.launch {
                            try {
                                vm.setMonthlyBudget(month, minor)
                                showEditTotal = false
                                reload++
                            } finally {
                                submitting = false
                            }
                        }
                    }
                }
            },
        ) {
            MochiTextField(
                value = text,
                onValueChange = { text = it.filter { c -> c.isDigit() || c == '.' } },
                label = "预算金额",
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
        }
    }

    if (showAddCategory || editCategory != null) {
        val editing = editCategory
        var categoryId by remember(editing?.categoryId) {
            mutableStateOf(editing?.categoryId ?: presetCategoryId ?: parents.firstOrNull { !byCategoryContains(categoryBudgets, it.id) }?.id)
        }
        var text by remember(editing?.categoryId) {
            mutableStateOf(editing?.limitMinor?.let { Money.inputText(it) } ?: if (presetCategoryId != null) "" else "")
        }
        var error by remember { mutableStateOf<String?>(null) }
        var submitting by remember { mutableStateOf(false) }
        ManageEditorDialog(
            title = if (editing != null) "编辑分类预算" else "添加分类预算",
            error = error,
            confirmEnabled = !submitting,
            onDismiss = { showAddCategory = false; editCategory = null },
            onConfirm = {
                val id = categoryId
                val minor = Money.parseToMinor(text)
                when {
                    id == null -> error = "请选择分类"
                    minor == null -> error = "请输入有效金额"
                    minor <= 0 -> error = "额度需要大于 0"
                    else -> {
                        submitting = true
                        scope.launch {
                            try {
                                vm.setCategoryBudget(month, id, minor)
                                showAddCategory = false
                                editCategory = null
                                reload++
                            } finally {
                                submitting = false
                            }
                        }
                    }
                }
            },
        ) {
            Text("选择一级分类", style = MochiType.label, color = tones.muted)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                parents.forEach { category ->
                    val selected = categoryId == category.id
                    val tone = categoryTone(category, tones)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) tones.pine else tones.paper)
                            .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                            .clickable { categoryId = category.id }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        CategoryGlyph(category.iconKey, if (selected) tones.card else tone.fg, Modifier.size(14.dp), strokeWidthDp = 1.75f)
                        Text(
                            category.name,
                            style = MochiType.small.copy(fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (selected) tones.card else tones.ink,
                        )
                    }
                }
            }
            MochiTextField(
                value = text,
                onValueChange = { text = it.filter { c -> c.isDigit() || c == '.' } },
                label = "月度额度",
                placeholder = "0.00",
                keyboardType = KeyboardType.Decimal,
            )
            if (editing != null) {
                Text(
                    "清除该分类额度",
                    style = MochiType.note,
                    color = tones.coral,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            scope.launch {
                                vm.removeCategoryBudget(month, editing.categoryId)
                                editCategory = null
                                reload++
                            }
                        }
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BudgetMetricCell(
    label: String,
    value: String,
    danger: Boolean,
    modifier: Modifier = Modifier,
    alignStart: Boolean = false,
) {
    val tones = LocalTones.current
    Column(modifier = modifier, horizontalAlignment = if (alignStart) Alignment.Start else Alignment.CenterHorizontally) {
        Text(
            value,
            style = MochiType.section.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = if (danger) tones.coral else tones.ink,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(label, style = MochiType.note, color = tones.muted, maxLines = 1)
    }
}

private fun byCategoryContains(list: List<BudgetCategoryEntity>, id: String): Boolean = list.any { it.categoryId == id }
