package com.mochi.ledger.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.CategorySlice
import com.mochi.ledger.domain.CategoryVariance
import com.mochi.ledger.domain.ExpenseStructureMetrics
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.domain.SubcategorySlice
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.EntryRow
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
internal data class CategoryBreakdownModel(
    val slices: List<CategorySlice>,
    val variances: List<CategoryVariance>,
    val subcategories: List<SubcategorySlice>,
    val expenseStructure: ExpenseStructureMetrics,
    val total: Long,
    val isIncome: Boolean,
    val categoryById: Map<String, CategoryEntity>,
    val showSubLevel: Boolean,
    val showAll: Boolean,
    val categoryBudgetByParentId: Map<String, Long> = emptyMap(),
)

@Immutable
internal data class CategoryBreakdownActions(
    val onToggleLevel: (Boolean) -> Unit,
    val onToggleShowAll: () -> Unit,
    val onOpenCategory: (CategorySlice) -> Unit,
    val onOpenSubcategory: (SubcategorySlice) -> Unit,
)

@Composable
internal fun CategoryBreakdownCard(
    model: CategoryBreakdownModel,
    actions: CategoryBreakdownActions,
) {
    val tones = LocalTones.current
    val v22Slices = remember(model.slices, tones, model.categoryById) {
        model.slices.map { s ->
            val cat = s.categoryId?.let { model.categoryById[it] }
            val tone = categoryTone(cat, tones)
            V22Slice(
                id = s.categoryId ?: UNCATEGORIZED_KEY,
                name = s.name,
                amountMinor = s.amountMinor,
                entryCount = s.count,
                share = s.percent.toFloat(),
                color = tone.fg,
                iconKey = cat?.iconKey,
            )
        }
    }
    val hasSubLevel = model.subcategories.any { it.parentId != null }

    MochiCard {
        CategoryBreakdownHeader(
            isIncome = model.isIncome,
            hasSubLevel = hasSubLevel,
            showSubLevel = model.showSubLevel,
            sliceCount = model.slices.size,
            onToggleLevel = actions.onToggleLevel,
        )
        if (model.slices.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (model.isIncome) "这段时间还没有收入分类" else "这段时间还没有支出分类",
                style = MochiType.small,
                color = tones.muted,
            )
        } else {
            Spacer(Modifier.height(12.dp))
            V22DonutChart(
                slices = v22Slices,
                totalMinor = model.total,
                selectedId = null,
                onSelect = { id ->
                    model.slices.firstOrNull { (it.categoryId ?: UNCATEGORIZED_KEY) == id }?.let(actions.onOpenCategory)
                },
                centerLabel = if (model.isIncome) "收入构成" else "支出构成",
                showLegend = false,
            )
            if (!model.isIncome && model.expenseStructure.totalMinor > 0L) {
                Spacer(Modifier.height(12.dp))
                ExpenseStructureBar(expenseStructure = model.expenseStructure)
            }
            Spacer(Modifier.height(14.dp))
            if (model.showSubLevel && model.subcategories.isNotEmpty()) {
                SubcategoryBreakdownList(
                    subcategories = model.subcategories,
                    categoryById = model.categoryById,
                    showAll = model.showAll,
                    onToggleShowAll = actions.onToggleShowAll,
                    onOpenSubcategory = actions.onOpenSubcategory,
                )
            } else {
                ParentCategoryBreakdownList(
                    variances = model.variances,
                    categoryById = model.categoryById,
                    isIncome = model.isIncome,
                    showAll = model.showAll,
                    categoryBudgetByParentId = model.categoryBudgetByParentId,
                    onToggleShowAll = actions.onToggleShowAll,
                    onOpenCategory = actions.onOpenCategory,
                )
            }
        }
    }
}

@Composable
private fun CategoryBreakdownHeader(
    isIncome: Boolean,
    hasSubLevel: Boolean,
    showSubLevel: Boolean,
    sliceCount: Int,
    onToggleLevel: (Boolean) -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (isIncome) "收入分类" else "支出分类",
            style = MochiType.section,
            color = tones.ink,
            modifier = Modifier.weight(1f),
        )
        if (hasSubLevel) {
            Pill("一级", !showSubLevel, { onToggleLevel(false) }, small = true)
            Pill("二级", showSubLevel, { onToggleLevel(true) }, small = true)
        } else if (sliceCount > 0) {
            Text("共 $sliceCount 类", style = MochiType.small, color = tones.muted)
        }
    }
}

@Composable
private fun ExpenseStructureBar(expenseStructure: ExpenseStructureMetrics) {
    val tones = LocalTones.current
    val fixedPct = (expenseStructure.fixedShare * 100f).roundToInt()
    val discPct = (100 - fixedPct).coerceAtLeast(0)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tones.soft)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "固定刚性 $fixedPct% (${Money.formatMinor(expenseStructure.fixedMinor)})",
                style = MochiType.small.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = tones.pine,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "弹性消费 $discPct% (${Money.formatMinor(expenseStructure.discretionaryMinor)})",
                style = MochiType.small.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                color = tones.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(tones.card)) {
            if (expenseStructure.fixedShare > 0f) {
                Box(
                    Modifier
                        .weight(expenseStructure.fixedShare.coerceAtLeast(0.02f))
                        .height(5.dp)
                        .background(tones.pine),
                )
            }
            if (expenseStructure.discretionaryShare > 0f) {
                Box(
                    Modifier
                        .weight(expenseStructure.discretionaryShare.coerceAtLeast(0.02f))
                        .height(5.dp)
                        .background(tones.gold),
                )
            }
        }
    }
}

@Composable
private fun SubcategoryBreakdownList(
    subcategories: List<SubcategorySlice>,
    categoryById: Map<String, CategoryEntity>,
    showAll: Boolean,
    onToggleShowAll: () -> Unit,
    onOpenSubcategory: (SubcategorySlice) -> Unit,
) {
    val tones = LocalTones.current
    val visibleSubs = if (showAll) subcategories else subcategories.take(6)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        visibleSubs.forEach { sub ->
            val cat = sub.categoryId?.let { categoryById[it] }
            SubcategoryBreakdownRow(
                sub = sub,
                category = cat,
                onClick = { onOpenSubcategory(sub) },
            )
        }
    }
    if (subcategories.size > 6) {
        Spacer(Modifier.height(10.dp))
        ExpandToggleLabel(
            expanded = showAll,
            collapsedLabel = "展开全部 ${subcategories.size} 项",
            onClick = onToggleShowAll,
            color = tones.pine,
        )
    }
}

@Composable
private fun SubcategoryBreakdownRow(
    sub: SubcategorySlice,
    category: CategoryEntity?,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val tone = categoryTone(category, tones)
    val pct = "%.1f%%".format(sub.percent * 100)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(tone.bg),
            contentAlignment = Alignment.Center,
        ) {
            CategoryGlyph(
                key = sub.iconKey,
                tint = tone.fg,
                modifier = Modifier.size(17.dp),
                strokeWidthDp = 1.8f,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    sub.name,
                    style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    Money.formatMinor(sub.amountMinor),
                    style = MochiType.subMoney.copy(fontSize = 14.5.sp),
                    color = tones.ink,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BreakdownProgressTrack(
                    fraction = sub.percent.toFloat().coerceIn(0.03f, 1f),
                    fillColor = tone.fg,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    buildString {
                        sub.parentName?.let { append("$it · ") }
                        append("${sub.count} 笔 · $pct")
                    },
                    style = MochiType.small.copy(fontSize = 11.5.sp),
                    color = tones.muted,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
    }
}

@Composable
private fun ParentCategoryBreakdownList(
    variances: List<CategoryVariance>,
    categoryById: Map<String, CategoryEntity>,
    isIncome: Boolean,
    showAll: Boolean,
    categoryBudgetByParentId: Map<String, Long>,
    onToggleShowAll: () -> Unit,
    onOpenCategory: (CategorySlice) -> Unit,
) {
    val tones = LocalTones.current
    val visible = if (showAll) variances else variances.take(6)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        visible.forEach { variance ->
            val cat = variance.slice.categoryId?.let { categoryById[it] }
            val limitMinor = if (!isIncome && variance.slice.categoryId != null) {
                categoryBudgetByParentId[variance.slice.categoryId]
            } else {
                null
            }
            ParentCategoryBreakdownRow(
                variance = variance,
                category = cat,
                isIncome = isIncome,
                limitMinor = limitMinor,
                onClick = { onOpenCategory(variance.slice) },
            )
        }
    }
    if (variances.size > 6) {
        Spacer(Modifier.height(10.dp))
        ExpandToggleLabel(
            expanded = showAll,
            collapsedLabel = "展开全部 ${variances.size} 类",
            onClick = onToggleShowAll,
            color = tones.pine,
        )
    }
}

@Composable
private fun ParentCategoryBreakdownRow(
    variance: CategoryVariance,
    category: CategoryEntity?,
    isIncome: Boolean,
    limitMinor: Long?,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val slice = variance.slice
    val tone = categoryTone(category, tones)
    val pct = "%.1f%%".format(slice.percent * 100)
    val momPct = variance.deltaPercent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(tone.bg),
            contentAlignment = Alignment.Center,
        ) {
            CategoryGlyph(
                key = category?.iconKey,
                tint = tone.fg,
                modifier = Modifier.size(17.dp),
                strokeWidthDp = 1.8f,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    slice.name,
                    style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    Money.formatMinor(slice.amountMinor),
                    style = MochiType.subMoney.copy(fontSize = 14.5.sp),
                    color = tones.ink,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BreakdownProgressTrack(
                    fraction = slice.percent.toFloat().coerceIn(0.03f, 1f),
                    fillColor = tone.fg,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                val catAvg = if (slice.count > 0) slice.amountMinor / slice.count else 0L
                Text(
                    if (catAvg > 0L) "${slice.count} 笔 · 均 ${Money.formatMinor(catAvg)} · $pct"
                    else "${slice.count} 笔 · $pct",
                    style = MochiType.small.copy(fontSize = 11.5.sp),
                    color = tones.muted,
                    maxLines = 1,
                )
                if (momPct != null && abs(momPct) >= 1.0) {
                    Spacer(Modifier.width(6.dp))
                    VarianceDeltaText(variance.deltaMinor > 0L, momPct, isIncome)
                }
            }
            if (limitMinor != null && limitMinor > 0L) {
                CategoryBudgetMeter(amountMinor = slice.amountMinor, limitMinor = limitMinor)
            }
        }
        Spacer(Modifier.width(6.dp))
        MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
    }
}

@Composable
private fun BreakdownProgressTrack(
    fraction: Float,
    fillColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Box(
        modifier
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(tones.soft),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(fillColor),
        )
    }
}

@Composable
private fun VarianceDeltaText(up: Boolean, momPct: Double, isIncome: Boolean) {
    val tones = LocalTones.current
    val arrow = if (up) "↑" else "↓"
    val momColor = if (isIncome) {
        if (up) tones.sage else tones.coral
    } else {
        if (up) tones.coral else tones.sage
    }
    Text(
        "$arrow${abs(momPct).roundToInt()}%",
        style = MochiType.small.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
        ),
        color = momColor,
        maxLines = 1,
    )
}

@Composable
private fun CategoryBudgetMeter(amountMinor: Long, limitMinor: Long) {
    val tones = LocalTones.current
    val budgetRatio = (amountMinor.toFloat() / limitMinor.toFloat()).coerceAtLeast(0f)
    val budgetPct = (budgetRatio * 100f).roundToInt()
    val overBudget = amountMinor > limitMinor
    val fillColor = when {
        overBudget -> tones.coral
        budgetRatio >= 0.8f -> tones.gold
        else -> tones.pine
    }
    Spacer(Modifier.height(4.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(tones.soft),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(budgetRatio.coerceIn(0.02f, 1f))
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(fillColor),
            )
        }
        Text(
            if (overBudget) "超预算 ${Money.formatMinor(amountMinor - limitMinor)} ($budgetPct%)"
            else "预算 ${Money.formatMinor(limitMinor)} · $budgetPct%",
            style = MochiType.note.copy(fontSize = 10.5.sp),
            color = if (overBudget) tones.coral else tones.inkSoft,
            maxLines = 1,
        )
    }
}

@Composable
private fun ExpandToggleLabel(
    expanded: Boolean,
    collapsedLabel: String,
    onClick: () -> Unit,
    color: androidx.compose.ui.graphics.Color,
) {
    Text(
        if (expanded) "收起" else collapsedLabel,
        style = MochiType.small.copy(fontWeight = FontWeight.Medium),
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    )
}

@Composable
internal fun CategoryDetailOverlay(
    slice: CategorySlice,
    rangeText: String,
    entries: List<EntryEntity>,
    credit: Map<String, Long>,
    categories: List<CategoryEntity>,
    accountNameById: Map<String, String>,
    isIncome: Boolean,
    onBack: () -> Unit,
    onDrill: () -> Unit,
    onDrillChild: (String) -> Unit,
) {
    val tones = LocalTones.current
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val parentCat = slice.categoryId?.let { categoryById[it] }
    val tone = categoryTone(parentCat, tones)

    val parentId = slice.categoryId
    val ids = remember(parentId, categories) {
        if (parentId == null) emptySet()
        else buildSet {
            add(parentId)
            categories.filter { it.parentId == parentId }.forEach { add(it.id) }
        }
    }
    fun allocation(entry: EntryEntity): Pair<Long, Long> =
        allocateEntryForCategory(entry, credit[entry.id] ?: 0L, categories, ids, slice.categoryId == null)

    val targetType = if (isIncome) EntryType.INCOME else EntryType.EXPENSE
    val relevant = remember(entries, ids, slice.categoryId, isIncome, credit, categories) {
        entries.filter { entry -> entry.type == targetType && allocation(entry).second > 0 }
            .sortedByDescending { it.occurredAt }
    }
    val merchants = remember(relevant) {
        relevant.filter { it.merchant.isNotBlank() }
            .groupBy { it.merchant }
            .map { (name, list) -> name to list.sumOf { allocation(it).second } }
            .sortedByDescending { it.second }
            .take(5)
    }
    val children = remember(categories, slice.categoryId, relevant, credit) {
        computeChildCategoryStats(categories, slice.categoryId, relevant, credit)
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = slice.name,
            subtitle = "$rangeText · ${if (isIncome) "收入分类" else "支出分类"}",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("category_detail_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "summary") {
                CategoryDetailSummaryCard(
                    slice = slice,
                    iconKey = parentCat?.iconKey,
                    tone = tone,
                    onDrill = onDrill,
                )
            }
            if (children.isNotEmpty()) {
                item(key = "children") {
                    CategoryDetailChildrenCard(
                        children = children,
                        parentAmount = slice.amountMinor.coerceAtLeast(1L),
                        barColor = tone.fg,
                        onDrillChild = onDrillChild,
                    )
                }
            }
            if (merchants.isNotEmpty()) {
                item(key = "merchants") {
                    CategoryDetailMerchantsCard(merchants = merchants)
                }
            }
            if (relevant.isNotEmpty()) {
                item(key = "entries") {
                    CategoryDetailEntriesCard(
                        relevant = relevant,
                        categoryById = categoryById,
                        parentCat = parentCat,
                        accountNameById = accountNameById,
                        allocatedAmount = { entry -> allocation(entry).second },
                        onDrill = onDrill,
                    )
                }
            }
        }
    }
}

private fun allocateEntryForCategory(
    entry: EntryEntity,
    entryCredit: Long,
    categories: List<CategoryEntity>,
    ids: Set<String>,
    includeUncategorized: Boolean,
): Pair<Long, Long> {
    val breakdown = StatsEngine.categoryBreakdown(entry, entryCredit, categories)
    return breakdown
        .filterKeys { it in ids || (includeUncategorized && it == null) }
        .values
        .fold(0L to 0L) { total, share -> (total.first + share.first) to (total.second + share.second) }
}

private fun computeChildCategoryStats(
    categories: List<CategoryEntity>,
    parentId: String?,
    relevant: List<EntryEntity>,
    credit: Map<String, Long>,
): List<Triple<CategoryEntity, Long, Int>> =
    categories.filter { it.parentId == parentId }
        .mapNotNull { child ->
            val amounts = relevant.map { e ->
                StatsEngine.categoryBreakdown(e, credit[e.id] ?: 0L, categories)[child.id]?.second ?: 0L
            }
            val sum = amounts.sum()
            if (sum > 0L) Triple(child, sum, amounts.count { it > 0L }) else null
        }
        .sortedByDescending { it.second }

@Composable
private fun CategoryDetailSummaryCard(
    slice: CategorySlice,
    iconKey: String?,
    tone: com.mochi.ledger.ui.theme.CategoryTone,
    onDrill: () -> Unit,
) {
    val tones = LocalTones.current
    val shareText = "%.1f".format(slice.percent * 100)
    val avgMinor = if (slice.count == 0) 0L else slice.amountMinor / slice.count
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(tone.bg),
                contentAlignment = Alignment.Center,
            ) {
                CategoryGlyph(iconKey, tone.fg, Modifier.size(22.dp), strokeWidthDp = 1.85f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    Money.formatMinor(slice.amountMinor),
                    style = MochiType.heroMoney.copy(fontSize = 30.sp, lineHeight = 36.sp),
                    color = tones.ink,
                )
                Text(
                    "${slice.count} 笔 · 占比 $shareText% · 笔均 ${Money.formatMinor(avgMinor)}",
                    style = MochiType.small,
                    color = tones.muted,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        MochiButton("查看全部流水", onDrill, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun CategoryDetailChildrenCard(
    children: List<Triple<CategoryEntity, Long, Int>>,
    parentAmount: Long,
    barColor: androidx.compose.ui.graphics.Color,
    onDrillChild: (String) -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Text("二级分类", style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            children.forEach { (child, amount, count) ->
                val share = (amount.toDouble() / parentAmount).coerceIn(0.0, 1.0)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onDrillChild(child.id) }
                        .padding(vertical = 3.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            child.name,
                            style = MochiType.body.copy(fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${(share * 100).roundToInt()}% · $count 笔", style = MochiType.small, color = tones.muted)
                        Spacer(Modifier.width(8.dp))
                        Text(Money.formatMinor(amount), style = MochiType.subMoney, color = tones.ink)
                    }
                    Spacer(Modifier.height(4.dp))
                    BreakdownProgressTrack(
                        fraction = share.toFloat(),
                        fillColor = barColor,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryDetailMerchantsCard(merchants: List<Pair<String, Long>>) {
    val tones = LocalTones.current
    MochiCard {
        Text("消费最多的商家", style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(8.dp))
        merchants.forEachIndexed { idx, (name, amount) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, style = MochiType.body, color = tones.ink, modifier = Modifier.weight(1f))
                Text(Money.formatMinor(amount), style = MochiType.subMoney, color = tones.ink)
            }
            if (idx != merchants.lastIndex) HorizontalDivider(color = tones.line.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun CategoryDetailEntriesCard(
    relevant: List<EntryEntity>,
    categoryById: Map<String, CategoryEntity>,
    parentCat: CategoryEntity?,
    accountNameById: Map<String, String>,
    allocatedAmount: (EntryEntity) -> Long,
    onDrill: () -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("最近明细", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            Text(
                "全部 ›",
                style = MochiType.small.copy(fontWeight = FontWeight.Medium),
                color = tones.pine,
                modifier = Modifier.clickable(onClick = onDrill).padding(4.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        val preview = relevant.take(8)
        preview.forEachIndexed { idx, entry ->
            val allocated = allocatedAmount(entry)
            val shownEntry = if (entry.amountMinor != allocated) entry.copy(amountMinor = allocated) else entry
            EntryRow(
                entry = shownEntry,
                category = entry.categoryId?.let { categoryById[it] } ?: parentCat,
                showDate = true,
                accountName = entry.primaryAccountId?.let { accountNameById[it] },
                onClick = onDrill,
            )
            if (idx != preview.lastIndex) HorizontalDivider(color = tones.line.copy(alpha = 0.55f))
        }
    }
}
