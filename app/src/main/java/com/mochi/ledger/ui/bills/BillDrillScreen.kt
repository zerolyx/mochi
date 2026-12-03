package com.mochi.ledger.ui.bills

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.FinancialAnalytics
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.DayHeader
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.EntryRow
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.stats.StatsDrill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

@Composable
fun BillDrillScreen(
    vm: MochiViewModel,
    drill: StatsDrill,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val tones = LocalTones.current
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val selectedLedgerId by vm.selectedLedgerId.collectAsStateWithLifecycle()
    var entries by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var refundWindowEntries by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var loadedKey by remember { mutableStateOf<Any?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(drill, selectedLedgerId) {
        entries = emptyList()
        refundWindowEntries = emptyList()
        loadedKey = null
        val requestedLedgerId = selectedLedgerId ?: return@LaunchedEffect
        val start = drill.refundWindowStart ?: drill.start
        val end = drill.refundWindowEndInclusive ?: drill.endInclusive
        val result = coroutineScope {
            val entriesDeferred = async { vm.entriesForRange(drill.start, drill.endInclusive, ledgerId = requestedLedgerId) }
            val refundsDeferred = async { vm.entriesForRange(start, end, ledgerId = requestedLedgerId) }
            entriesDeferred.await() to refundsDeferred.await()
        }
        if (vm.selectedLedgerId.value == requestedLedgerId) {
            entries = result.first
            refundWindowEntries = result.second
            loadedKey = drill to requestedLedgerId
        }
    }
    val isLoaded = loadedKey == (drill to selectedLedgerId)

    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val excludedExpenseIds = remember(entries, refundWindowEntries, categoryById, drill.excludeFixed, drill.excludedOutlierExpenseIds) {
        buildSet {
            addAll(drill.excludedOutlierExpenseIds)
            if (drill.excludeFixed) {
                (entries.asSequence() + refundWindowEntries.asSequence())
                    .filter { it.type == EntryType.EXPENSE && FinancialAnalytics.isFixedExpenseCategory(categoryById[it.categoryId], it.source) }
                    .mapTo(this) { it.id }
            }
        }
    }
    val refundEntries = remember(refundWindowEntries, excludedExpenseIds) {
        refundWindowEntries.filter { it.type == EntryType.REFUND && it.linkedEntryId !in excludedExpenseIds }
    }
    val visibleEntries = remember(entries, excludedExpenseIds) {
        entries.filterNot { entry ->
            entry.id in excludedExpenseIds ||
                (entry.type == EntryType.REFUND && entry.linkedEntryId in excludedExpenseIds)
        }
    }
    val childIds = remember(categories, drill.categoryId, drill.includeChildren) {
        val parent = drill.categoryId ?: return@remember emptySet()
        if (drill.includeChildren) {
            categories.filter { it.parentId == parent }.map { it.id }.toSet() + parent
        } else {
            setOf(parent)
        }
    }
    val contributionRows = remember(visibleEntries, refundEntries, categories) {
        com.mochi.ledger.domain.StatsEngine.contributions(visibleEntries, refundEntries, categories)
    }
    val selectedContributions = remember(contributionRows, drill.contributionDimension, drill.contributionKey) {
        if (drill.contributionDimension == null) emptyMap()
        else contributionRows.asSequence()
            .filter {
                it.dimension.name == drill.contributionDimension && it.key == drill.contributionKey
            }
            .associateBy { it.entryId }
    }
    val filtered = remember(visibleEntries, drill, childIds, query, selectedContributions, isLoaded) {
        visibleEntries.filter { entry ->
            val typeOk = drill.type == null || drill.type == "all" ||
                (drill.type == EntryType.EXPENSE && entry.type in setOf(EntryType.EXPENSE, EntryType.REFUND)) ||
                (drill.type == EntryType.INCOME && entry.type == EntryType.INCOME) ||
                entry.type == drill.type
            val categoryOk = when {
                drill.contributionDimension == "CATEGORY" -> EntryMeta.categoryShares(entry).any { (categoryId, _) ->
                    categoryId == drill.contributionKey || categoryId in childIds
                }
                drill.uncategorizedOnly -> entry.categoryId == null
                drill.categoryId == null -> true
                else -> entry.categoryId in childIds || EntryMeta.categoryShares(entry).any { it.first in childIds }
            }
            val merchantOk = drill.merchant == null || entry.merchant == drill.merchant
            val accountOk = drill.contributionDimension == "ACCOUNT" || drill.accountId == null ||
                entry.primaryAccountId == drill.accountId || entry.counterAccountId == drill.accountId
            val sourceOk = drill.source == null || entry.source == drill.source
            val amountOk = (drill.amountMinMinor == null || entry.amountMinor >= drill.amountMinMinor) &&
                (drill.amountMaxMinor == null || entry.amountMinor <= drill.amountMaxMinor)
            val idOk = drill.includeEntryIds == null || entry.id in drill.includeEntryIds
            val queryOk = query.isBlank() || listOf(entry.merchant, entry.note, entry.type)
                .any { it.contains(query, true) }
            val hasContribution = !isLoaded || drill.contributionDimension == null || drill.contributionDimension == "CATEGORY" || entry.type == EntryType.REFUND ||
                selectedContributions[entry.id]?.netMinor?.let { it > 0 } == true
            typeOk && categoryOk && merchantOk && accountOk && sourceOk && amountOk && idOk && queryOk && hasContribution
        }
    }
    // 下钻明细与统计同一退款口径：净支出 = 原额 - 已关联退款。
    val credit = remember(filtered, refundEntries, isLoaded) {
        if (!isLoaded) emptyMap() else
        com.mochi.ledger.domain.StatsEngine.linkedRefundCreditFor(
            expenses = filtered.filter { it.type == EntryType.EXPENSE },
            refunds = refundEntries,
        )
    }
    fun netExpenseOf(entry: EntryEntity): Long =
        (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
    fun allocationOf(entry: EntryEntity): com.mochi.ledger.domain.StatsContribution? {
        if (drill.contributionDimension == "CATEGORY" && entry.type == EntryType.EXPENSE) {
            val categoryId = drill.contributionKey ?: drill.categoryId
            val ids = if (categoryId == null) emptySet() else {
                categories.filter { it.parentId == categoryId }.map { it.id }.toSet() + categoryId
            }
            val shares = com.mochi.ledger.domain.StatsEngine.categoryBreakdown(
                entry,
                credit[entry.id] ?: 0L,
                categories,
            ).filterKeys { it == categoryId || it in ids }.values
            if (shares.isEmpty()) return null
            return com.mochi.ledger.domain.StatsContribution(
                entry.id,
                entry.type,
                entry.occurredAt,
                com.mochi.ledger.domain.ContributionDimension.CATEGORY,
                categoryId,
                shares.sumOf { it.first },
                shares.sumOf { (gross, net) -> gross - net },
            )
        }
        return selectedContributions[entry.id]
    }
    fun selectedExpenseOf(entry: EntryEntity) = allocationOf(entry)?.netMinor ?: netExpenseOf(entry)
    val expenseEntries = filtered.filter { it.type == EntryType.EXPENSE }
    val grossExpense = expenseEntries.sumOf { allocationOf(it)?.grossMinor ?: it.amountMinor }
    val refunded = expenseEntries.sumOf { allocationOf(it)?.refundMinor ?: (credit[it.id] ?: 0) }
    val expense = expenseEntries.sumOf(::selectedExpenseOf)
    val income = filtered.filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor }
    // 同一天内先列消费原单，再列退款/收入，方便逐笔核对净额。
    val groups = filtered
        .sortedWith(
            compareByDescending<EntryEntity> { dayOf(it) }
                .thenBy { if (it.type == EntryType.EXPENSE) 0 else 1 }
                .thenByDescending { it.occurredAt },
        )
        .groupBy { dayOf(it) }
    val categoryScoped = drill.categoryId != null || drill.uncategorizedOnly
    val categoryName = if (drill.uncategorizedOnly) "未分类" else categoryById[drill.categoryId]?.name
    val merchantName = drill.merchant?.ifBlank { "未填写商户" }
    val accountName = accounts.firstOrNull { it.account.id == drill.accountId }?.account?.name
    val title = when {
        categoryScoped -> "${categoryName ?: "分类"}明细"
        merchantName != null -> "${merchantName}明细"
        drill.accountId != null -> "${accountName ?: "账户"}明细"
        drill.start == drill.endInclusive -> "当日明细"
        else -> "流水明细"
    }
    val subtitle = buildString {
        append(drill.start.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")))
        if (drill.endInclusive != drill.start) append(" — ").append(drill.endInclusive.format(DateTimeFormatter.ofPattern("MM.dd")))
        if (drill.excludeFixed) append(" · 不含固定开销")
        if (drill.excludedOutlierExpenseIds.isNotEmpty()) append(" · 不含偶发大额")
        if (categoryScoped && merchantName != null) append(" · ").append(merchantName)
        if ((categoryScoped || merchantName != null) && accountName != null) append(" · ").append(accountName)
        drill.type?.takeIf { it != "all" }?.let { append(" · ").append(EntryType.label(it)) }
        drill.source?.let { append(" · 来源 ").append(it) }
        drill.amountMinMinor?.let { append(" · ≥ ").append(Money.formatMinor(it)) }
        drill.amountMaxMinor?.let { append(" · ≤ ").append(Money.formatMinor(it)) }
    }

    Column(Modifier.fillMaxSize().background(tones.paper).statusBarsPadding().navigationBarsPadding()) {
        MochiTopBar(
            title = title,
            subtitle = subtitle,
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("bill_drill_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 30.dp),
        ) {
            item(key = "summary") {
                MochiCard {
                    Row {
                        Text("${filtered.size} 笔", style = MochiType.small.copy(fontSize = 11.sp), color = tones.muted)
                        Spacer(Modifier.weight(1f))
                        Text("净支出 ${Money.formatMinor(expense)}", style = MochiType.note, color = tones.coral)
                        Text("  收入 ${Money.formatMinor(income)}", style = MochiType.note, color = tones.sage)
                    }
                    if (refunded > 0) {
                        Text(
                            "消费原额 ${Money.formatMinor(grossExpense)} · 统计范围内退款 ${Money.formatMinor(refunded)}",
                            style = MochiType.note.copy(fontSize = 10.5.sp),
                            color = tones.muted,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    Spacer(Modifier.padding(top = 6.dp))
                    MochiTextField(query, { query = it }, placeholder = "在当前结果里搜索")
                }
            }
            if (!isLoaded) {
                item(key = "loading") {
                    Text("正在载入流水…", style = MochiType.small, color = tones.muted)
                }
            } else if (filtered.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        symbol = "∅",
                        title = "没有匹配的流水",
                        body = "统计条件和筛选会一起继承；换个条件或返回上一页。",
                        actionLabel = "返回统计",
                        onAction = onBack,
                    )
                }
            }
            groups.forEach { (day, dayEntries) ->
                item(key = "day-$day") {
                    val dayExpense = dayEntries.filter { it.type == EntryType.EXPENSE }.sumOf(::selectedExpenseOf)
                    val dayIncome = dayEntries.filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor }
                    DayHeader(day, dayExpense, dayIncome, dayEntries.size)
                    MochiCard {
                        dayEntries.forEachIndexed { index, entry ->
                            Column {
                                EntryRow(
                                    entry = entry,
                                    category = entry.categoryId?.let { categoryById[it] },
                                    onClick = { onOpenDetail(entry.id) },
                                )
                                if (entry.type == EntryType.EXPENSE) {
                                    val allocation = allocationOf(entry)
                                    val netMinor = allocation?.netMinor ?: netExpenseOf(entry)
                                    if (netMinor != entry.amountMinor) {
                                        val isPartial = allocation != null && allocation.grossMinor != entry.amountMinor
                                        val hasRefund = (allocation?.refundMinor ?: credit[entry.id] ?: 0L) > 0L
                                        val label = when {
                                            isPartial && hasRefund -> "本项净支出"
                                            hasRefund -> "退款后计入"
                                            else -> "本项计入"
                                        }
                                        Text(
                                            "$label ${Money.formatMinor(netMinor)}",
                                            style = MochiType.note,
                                            color = tones.muted,
                                            modifier = Modifier.padding(start = 50.dp, bottom = 8.dp),
                                        )
                                    }
                                }
                            }
                            if (index != dayEntries.lastIndex) {
                                androidx.compose.foundation.layout.Box(
                                    Modifier.fillMaxWidth().height(1.dp).background(tones.line.copy(alpha = .5f)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun dayOf(entry: EntryEntity): LocalDate =
    Instant.ofEpochMilli(entry.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate()
