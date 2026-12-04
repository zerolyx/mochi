package com.mochi.ledger.feature.manage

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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.BudgetCategoryEntity
import com.mochi.ledger.data.BudgetMonthEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntrySplit
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.Money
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
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private sealed interface BudgetModal {
    data object CopyConfirm : BudgetModal
    data object EditTotal : BudgetModal
    data class CategoryEditor(
        val presetCategoryId: String? = null,
        val editing: BudgetCategoryEntity? = null,
    ) : BudgetModal
}

private data class BudgetPeriodStats(
    val pct: Int,
    val daysLeft: Int,
    val dailyAllowance: Long,
    val elapsed: Int,
    val projected: Long,
    val showProjection: Boolean,
)

@Composable
fun BudgetScreen(
    onBack: () -> Unit,
    vm: PlanningManageViewModel = hiltViewModel(),
) {
    val tones = LocalTones.current
    val month by vm.month.collectAsStateWithLifecycle()
    val monthStartDay by vm.monthStartDay.collectAsStateWithLifecycle()
    val entries by vm.monthEntries.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var totalBudget by remember { mutableStateOf<BudgetMonthEntity?>(null) }
    var categoryBudgets by remember { mutableStateOf<List<BudgetCategoryEntity>>(emptyList()) }
    var activeModal by remember { mutableStateOf<BudgetModal?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var carryover by remember { mutableStateOf<Long?>(null) }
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

    val spentByCategory = remember(entries, categories, budgetExcludedIds) {
        computeBudgetSpentByParent(entries, categories, budgetExcludedIds)
    }
    val spent = spentByCategory.values.sum()
    val total = totalBudget?.totalMinor ?: 0L
    val parents = categories.filter { it.parentId == null && it.entryType == "expense" && !it.archived }.sortedBy { it.sortOrder }
    val today = LocalDate.now()
    val isCurrentMonth = BillingCycle.currentBillingMonth(today, monthStartDay) == month
    val byCategory = categoryBudgets.associateBy { it.categoryId }
    val categoryRows = parents.filter { byCategory.containsKey(it.id) || (spentByCategory[it.id] ?: 0L) > 0L }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "预算管理",
            onBack = onBack,
            actions = {
                if (hasPreviousBudget) {
                    Text(
                        "沿用上月",
                        style = MochiType.small.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { activeModal = BudgetModal.CopyConfirm }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            },
        )
        MonthSwitcher(
            month = month,
            onPrevious = vm::previousMonth,
            onNext = vm::nextMonth,
            subtitle = BillingCycle.cycleCaption(month, monthStartDay),
            isCurrentMonth = isCurrentMonth,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "total") {
                TotalBudgetCard(
                    month = month,
                    monthStartDay = monthStartDay,
                    today = today,
                    isCurrentMonth = isCurrentMonth,
                    entries = entries,
                    spent = spent,
                    total = total,
                    carryover = carryover,
                    onEditTotal = { activeModal = BudgetModal.EditTotal },
                )
            }
            item(key = "catSection") {
                CategoryBudgetsSection(
                    rows = categoryRows,
                    byCategory = byCategory,
                    spentByCategory = spentByCategory,
                    onOpenAdd = { activeModal = BudgetModal.CategoryEditor() },
                    onRowClick = { category ->
                        val existing = byCategory[category.id]
                        activeModal = if (existing != null) {
                            BudgetModal.CategoryEditor(editing = existing)
                        } else {
                            BudgetModal.CategoryEditor(presetCategoryId = category.id)
                        }
                    },
                )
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

    BudgetDialogsHost(
        vm = vm,
        month = month,
        totalBudget = totalBudget,
        parents = parents,
        categoryBudgets = categoryBudgets,
        modal = activeModal,
        onDismiss = { activeModal = null },
        onReload = { reload++ },
    )
}

@Composable
private fun TotalBudgetCard(
    month: YearMonth,
    monthStartDay: Int,
    today: LocalDate,
    isCurrentMonth: Boolean,
    entries: List<EntryEntity>,
    spent: Long,
    total: Long,
    carryover: Long?,
    onEditTotal: () -> Unit,
) {
    val tones = LocalTones.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val stats = remember(month, monthStartDay, today, isCurrentMonth, entries, spent, total) {
        calculateBudgetPeriodStats(month, monthStartDay, today, isCurrentMonth, entries, spent, total)
    }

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
            MochiButton(text = if (total > 0L) "修改" else "设置", onClick = onEditTotal, primary = total == 0L)
        }
        if (total > 0L) {
            Spacer(Modifier.height(12.dp))
            BudgetProgressBar(ratio = (spent.toFloat() / total).coerceIn(0f, 1f), overLimit = spent > total, heightDp = 7)
            Spacer(Modifier.height(14.dp))
            Hairline()
            Spacer(Modifier.height(12.dp))
            TotalBudgetMetricsStrip(largeText, stats, spent, total, isCurrentMonth)
            TotalBudgetFooterNotes(stats.showProjection, stats.projected, total, carryover)
        }
    }
}

private fun calculateBudgetPeriodStats(
    month: YearMonth,
    monthStartDay: Int,
    today: LocalDate,
    isCurrentMonth: Boolean,
    entries: List<EntryEntity>,
    spent: Long,
    total: Long,
): BudgetPeriodStats {
    val pct = if (total <= 0L) 0 else (spent * PERCENT_SCALE / total).toInt()
    val (cycleStart, cycleEnd) = BillingCycle.monthRange(month, monthStartDay)
    val totalDays = ChronoUnit.DAYS.between(cycleStart, cycleEnd).toInt() + 1
    val elapsed = when {
        isCurrentMonth -> (ChronoUnit.DAYS.between(cycleStart, today).toInt() + 1).coerceIn(1, totalDays)
        today.isAfter(cycleEnd) -> totalDays
        else -> 0
    }
    val daysLeft = if (isCurrentMonth) (totalDays - elapsed).coerceAtLeast(0) else 0
    val dailyAllowance = if (daysLeft > 0) ((total - spent).coerceAtLeast(0) / daysLeft) else 0L
    val projected = if (elapsed > 0) spent * totalDays / elapsed else 0L
    val recordedDays = entries.asSequence()
        .filter { it.type == EntryType.EXPENSE }
        .map { Instant.ofEpochMilli(it.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate() }
        .distinct()
        .take(MIN_PROJECTION_DAYS)
        .count()
    return BudgetPeriodStats(
        pct = pct,
        daysLeft = daysLeft,
        dailyAllowance = dailyAllowance,
        elapsed = elapsed,
        projected = projected,
        showProjection = isCurrentMonth && daysLeft > 0 && recordedDays >= MIN_PROJECTION_DAYS,
    )
}

@Composable
private fun BudgetProgressBar(ratio: Float, overLimit: Boolean, heightDp: Int) {
    val tones = LocalTones.current
    Box(Modifier.fillMaxWidth().height(heightDp.dp).clip(RoundedCornerShape(999.dp)).background(tones.soft)) {
        Box(
            Modifier
                .fillMaxWidth(ratio)
                .height(heightDp.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (overLimit) tones.coral else tones.pine),
        )
    }
}

@Composable
private fun TotalBudgetMetricsStrip(
    largeText: Boolean,
    stats: BudgetPeriodStats,
    spent: Long,
    total: Long,
    isCurrentMonth: Boolean,
) {
    val tones = LocalTones.current
    val usageLabel = "已使用 · ${stats.pct}%"
    val remainingLabel = if (spent > total) "已超支" else "剩余可用"
    val remaining = Money.formatMinor(if (spent > total) spent - total else total - spent)
    val dailyLabel = if (stats.daysLeft > 0) "每天还能花" else "月度状态"
    val dailyText = when {
        stats.daysLeft > 0 -> Money.formatMinor(stats.dailyAllowance)
        isCurrentMonth -> "最后一天"
        stats.elapsed > 0 -> "已结束"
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
}

@Composable
private fun TotalBudgetFooterNotes(
    showProjection: Boolean,
    projected: Long,
    total: Long,
    carryover: Long?,
) {
    val tones = LocalTones.current
    val positiveCarry = carryover?.takeIf { it > 0L }
    if (!showProjection && positiveCarry == null) return
    Spacer(Modifier.height(10.dp))
    Hairline()
    Spacer(Modifier.height(8.dp))
    if (showProjection) {
        val text = if (projected > total) {
            "按当前节奏预计支出 ${Money.formatMinor(projected)}，将超支 ${Money.formatMinor(projected - total)}"
        } else {
            "按当前节奏预计支出 ${Money.formatMinor(projected)}，低于预算 ${Money.formatMinor(total - projected)}"
        }
        Text(text = text, style = MochiType.note, color = if (projected > total) tones.coral else tones.muted)
    }
    positiveCarry?.let { carry ->
        Text(
            "上月预算结余 ${Money.formatMinor(carry)}",
            style = MochiType.note,
            color = tones.pine,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun CategoryBudgetsSection(
    rows: List<CategoryEntity>,
    byCategory: Map<String, BudgetCategoryEntity>,
    spentByCategory: Map<String, Long>,
    onOpenAdd: () -> Unit,
    onRowClick: (CategoryEntity) -> Unit,
) {
    SectionHead(
        title = "分类预算",
        subtitle = "分别设置常用分类的花销上限",
        actionLabel = if (rows.isEmpty()) null else "添加",
        onAction = if (rows.isEmpty()) null else onOpenAdd,
        actionGlyph = "plus",
    )
    if (rows.isEmpty()) {
        ManageEmptyCard(
            glyph = "pie",
            title = "暂无分类预算",
            subtitle = "为餐饮、购物等高频分类单独设定月度上限",
            actionLabel = "添加分类预算",
            onAction = onOpenAdd,
        )
        return
    }
    MochiCard {
        rows.forEachIndexed { index, category ->
            if (index > 0) {
                Spacer(Modifier.height(8.dp))
                Hairline()
                Spacer(Modifier.height(8.dp))
            }
            CategoryBudgetRow(
                category = category,
                limit = byCategory[category.id]?.limitMinor ?: 0L,
                used = spentByCategory[category.id] ?: 0L,
                onClick = { onRowClick(category) },
            )
        }
    }
}

@Composable
private fun CategoryBudgetRow(
    category: CategoryEntity,
    limit: Long,
    used: Long,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val percent = if (limit > 0L) (used * PERCENT_SCALE / limit).toInt() else 0
    val tone = categoryTone(category, tones)
    val statusText = when {
        limit <= 0L -> "本月已支 ${Money.formatMinor(used)}"
        used > limit -> "超支 ${Money.formatMinor(used - limit)} · $percent%"
        else -> "剩余 ${Money.formatMinor(limit - used)} · $percent%"
    }
    val rightColor = when {
        limit == 0L -> tones.pine
        used > limit -> tones.coral
        else -> tones.ink
    }
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(tone.bg), contentAlignment = Alignment.Center) {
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
                Text(statusText, style = MochiType.note, color = if (limit > 0L && used > limit) tones.coral else tones.muted)
            }
            Text(
                text = if (limit > 0L) "${Money.formatMinor(used)} / ${Money.formatMinor(limit)}" else "设额度",
                style = MochiType.small.copy(
                    fontWeight = if (limit > 0L) FontWeight.Medium else FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = rightColor,
            )
        }
        if (limit > 0L) {
            Spacer(Modifier.height(7.dp))
            BudgetProgressBar(ratio = (used.toFloat() / limit).coerceIn(0f, 1f), overLimit = used > limit, heightDp = 6)
        }
    }
}

@Composable
private fun BudgetDialogsHost(
    vm: PlanningManageViewModel,
    month: YearMonth,
    totalBudget: BudgetMonthEntity?,
    parents: List<CategoryEntity>,
    categoryBudgets: List<BudgetCategoryEntity>,
    modal: BudgetModal?,
    onDismiss: () -> Unit,
    onReload: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    when (modal) {
        BudgetModal.CopyConfirm -> MochiAlertDialog(
            title = "沿用上月预算？",
            text = "会将 ${month.minusMonths(1)} 的总预算和分类额度复制到 $month，不会改动历史月份数据。",
            confirmLabel = "复制",
            onConfirm = {
                onDismiss()
                scope.launch {
                    vm.copyBudgetFromPrevious(month)
                    onReload()
                }
            },
            onDismiss = onDismiss,
        )
        BudgetModal.EditTotal -> EditTotalBudgetDialog(
            vm = vm,
            month = month,
            totalBudget = totalBudget,
            onDismiss = onDismiss,
            onSaved = {
                onDismiss()
                onReload()
            },
        )
        is BudgetModal.CategoryEditor -> EditCategoryBudgetDialog(
            vm = vm,
            month = month,
            parents = parents,
            categoryBudgets = categoryBudgets,
            presetCategoryId = modal.presetCategoryId,
            editing = modal.editing,
            onDismiss = onDismiss,
            onSaved = {
                onDismiss()
                onReload()
            },
        )
        null -> Unit
    }
}

@Composable
private fun EditTotalBudgetDialog(
    vm: PlanningManageViewModel,
    month: YearMonth,
    totalBudget: BudgetMonthEntity?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(totalBudget?.totalMinor?.let { Money.inputText(it) }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    ManageEditorDialog(
        title = "设置 $month 总预算",
        subtitle = "预算仅用于超支提醒，不会限制日常记账",
        error = error,
        confirmEnabled = !submitting,
        onDismiss = onDismiss,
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
                            onSaved()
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

@Composable
private fun EditCategoryBudgetDialog(
    vm: PlanningManageViewModel,
    month: YearMonth,
    parents: List<CategoryEntity>,
    categoryBudgets: List<BudgetCategoryEntity>,
    presetCategoryId: String?,
    editing: BudgetCategoryEntity?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var categoryId by remember(editing?.categoryId) {
        val fallback = parents.firstOrNull { cat -> categoryBudgets.none { it.categoryId == cat.id } }?.id
        mutableStateOf(editing?.categoryId ?: presetCategoryId ?: fallback)
    }
    var text by remember(editing?.categoryId) {
        mutableStateOf(editing?.limitMinor?.let { Money.inputText(it) }.orEmpty())
    }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    ManageEditorDialog(
        title = if (editing != null) "编辑分类预算" else "添加分类预算",
        error = error,
        confirmEnabled = !submitting,
        onDismiss = onDismiss,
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
                            onSaved()
                        } finally {
                            submitting = false
                        }
                    }
                }
            }
        },
    ) {
        BudgetCategoryChipsRow(parents = parents, selectedId = categoryId, onSelect = { categoryId = it })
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
                            onSaved()
                        }
                    }
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun BudgetCategoryChipsRow(
    parents: List<CategoryEntity>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    val tones = LocalTones.current
    Text("选择一级分类", style = MochiType.label, color = tones.muted)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        parents.forEach { category ->
            val selected = selectedId == category.id
            val tone = categoryTone(category, tones)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) tones.pine else tones.paper)
                    .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                    .clickable { onSelect(category.id) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                CategoryGlyph(category.iconKey, if (selected) tones.card else tone.fg, Modifier.size(14.dp), strokeWidthDp = 1.75f)
                Text(
                    category.name,
                    style = MochiType.small.copy(
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (selected) tones.card else tones.ink,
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

private fun computeBudgetSpentByParent(
    entries: List<EntryEntity>,
    categories: List<CategoryEntity>,
    excludedIds: Set<String>,
): Map<String, Long> {
    val parentById = categories.associateBy { it.id }
    val map = mutableMapOf<String, Long>()
    val expenseIds = entries.filter { it.type == EntryType.EXPENSE && it.id !in excludedIds }.map { it.id }.toSet()
    val refunds = entries.filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
        .groupBy { it.linkedEntryId }
        .mapValues { (_, list) -> list.sumOf { it.amountMinor } }
    entries.filter { it.id in expenseIds }.forEach { entry ->
        val net = (entry.amountMinor - (refunds[entry.id] ?: 0L)).coerceAtLeast(0L)
        val splits = EntryMeta.splits(entry.splitsJson)
        if (splits.isEmpty()) {
            val parentId = resolveParentCategoryId(entry.categoryId, parentById)
            map[parentId] = (map[parentId] ?: 0L) + net
        } else {
            accumulateSplitSpent(splits, net, parentById, map)
        }
    }
    return map
}

private fun accumulateSplitSpent(
    splits: List<EntrySplit>,
    net: Long,
    parentById: Map<String, CategoryEntity>,
    map: MutableMap<String, Long>,
) {
    val totalSplit = splits.sumOf { it.amountMinor }.coerceAtLeast(1L)
    var remainder = net
    splits.forEachIndexed { index, split ->
        val share = if (index == splits.lastIndex) {
            remainder
        } else {
            (net * split.amountMinor / totalSplit).also { remainder -= it }
        }
        val parentId = resolveParentCategoryId(split.categoryId, parentById)
        map[parentId] = (map[parentId] ?: 0L) + share
    }
}

private fun resolveParentCategoryId(
    categoryId: String?,
    parentById: Map<String, CategoryEntity>,
): String {
    val category = categoryId?.let { parentById[it] }
    return category?.parentId ?: category?.id.orEmpty()
}

private const val PERCENT_SCALE = 100
private const val MIN_PROJECTION_DAYS = 5
