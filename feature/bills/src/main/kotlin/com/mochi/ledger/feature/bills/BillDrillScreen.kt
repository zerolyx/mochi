package com.mochi.ledger.feature.bills

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.core.navigation.StatsDrill
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.ContributionDimension
import com.mochi.ledger.domain.FinancialAnalytics
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.StatsContribution
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.ui.components.DayHeader
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.EntryRow
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun BillDrillRoute(
    drill: StatsDrill,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    viewModel: BillDrillViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BillDrillScreen(
        state = state,
        drill = drill,
        viewModel = viewModel,
        onBack = onBack,
        onOpenDetail = onOpenDetail,
    )
}

@Composable
internal fun BillDrillScreen(
    state: BillDrillUiState,
    drill: StatsDrill,
    viewModel: BillDrillViewModel,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val tones = LocalTones.current
    var entries by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var refundWindowEntries by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var loadedKey by remember { mutableStateOf<Any?>(null) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(drill, state.selectedLedgerId) {
        entries = emptyList()
        refundWindowEntries = emptyList()
        loadedKey = null
        val requestedLedgerId = state.selectedLedgerId ?: return@LaunchedEffect
        val start = drill.refundWindowStart ?: drill.start
        val end = drill.refundWindowEndInclusive ?: drill.endInclusive
        val result = coroutineScope {
            val entriesDeferred = async { viewModel.entriesForRange(drill.start, drill.endInclusive, ledgerId = requestedLedgerId) }
            val refundsDeferred = async { viewModel.entriesForRange(start, end, ledgerId = requestedLedgerId) }
            entriesDeferred.await() to refundsDeferred.await()
        }
        if (viewModel.currentLedgerId() == requestedLedgerId) {
            entries = result.first
            refundWindowEntries = result.second
            loadedKey = drill to requestedLedgerId
        }
    }

    val isLoaded = loadedKey == (drill to state.selectedLedgerId)
    val computed = rememberBillDrillComputation(state, drill, entries, refundWindowEntries, query, isLoaded)
    val title = remember(drill, computed.categoryById, state.accounts) { buildDrillTitle(drill, computed.categoryById, state.accounts) }
    val subtitle = remember(drill, computed.categoryById, state.accounts) {
        buildDrillSubtitle(drill, state.accounts)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(tones.paper)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        MochiTopBar(title = title, subtitle = subtitle, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("bill_drill_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                BillDrillHeaderCard(
                    drill = drill,
                    totalNetMinor = computed.totalNetMinor,
                    count = computed.filtered.size,
                    query = query,
                    onQueryChange = { query = it },
                )
            }
            if (!isLoaded) {
                item(key = "loading") {
                    Text(stringResource(R.string.bills_drill_loading), style = MochiType.small, color = tones.muted)
                }
            } else if (computed.filtered.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        symbol = "∅",
                        title = stringResource(R.string.bills_drill_empty_title),
                        body = stringResource(R.string.bills_drill_empty_body),
                        actionLabel = stringResource(R.string.bills_drill_back_stats),
                        onAction = onBack,
                    )
                }
            } else {
                computed.groups.forEach { (day, dayEntries) ->
                    item(key = "day-$day") {
                        BillDrillDayCard(
                            day = day,
                            dayEntries = dayEntries,
                            computed = computed,
                            onOpenDetail = onOpenDetail,
                        )
                    }
                }
            }
        }
    }
}

private data class BillDrillComputed(
    val categoryById: Map<String, CategoryEntity>,
    val credit: Map<String, Long>,
    val allocations: Map<String, StatsContribution>,
    val filtered: List<EntryEntity>,
    val groups: Map<LocalDate, List<EntryEntity>>,
    val totalNetMinor: Long,
) {
    fun netExpenseOf(entry: EntryEntity): Long =
        allocations[entry.id]?.netMinor ?: (entry.amountMinor - (credit[entry.id] ?: 0L)).coerceAtLeast(0L)
}

@Composable
private fun rememberBillDrillComputation(
    state: BillDrillUiState,
    drill: StatsDrill,
    entries: List<EntryEntity>,
    refundWindowEntries: List<EntryEntity>,
    query: String,
    isLoaded: Boolean,
): BillDrillComputed {
    val categoryById = remember(state.categories) { state.categories.associateBy { it.id } }
    val excludedIds = rememberExcludedDrillExpenseIds(entries, refundWindowEntries, categoryById, drill)
    val refundEntries = remember(refundWindowEntries, excludedIds) {
        refundWindowEntries.filter { it.type == EntryType.REFUND && it.linkedEntryId !in excludedIds }
    }
    val visibleEntries = remember(entries, excludedIds) {
        entries.filterNot { it.id in excludedIds || (it.type == EntryType.REFUND && it.linkedEntryId in excludedIds) }
    }
    val childIds = remember(state.categories, drill.categoryId, drill.includeChildren) {
        expandDrillChildIds(drill.categoryId, drill.includeChildren, state.categories)
    }
    val selectedContributions = rememberSelectedContributions(visibleEntries, refundEntries, state.categories, drill)
    val filtered = remember(visibleEntries, drill, childIds, query, selectedContributions, isLoaded) {
        visibleEntries.filter { entry ->
            matchesDrillEntry(entry, drill, childIds, query, selectedContributions, isLoaded)
        }
    }
    val credit = remember(filtered, refundEntries, isLoaded) {
        if (!isLoaded) emptyMap()
        else StatsEngine.linkedRefundCreditFor(filtered.filter { it.type == EntryType.EXPENSE }, refundEntries)
    }
    val allocations = remember(filtered, credit, state.categories, drill, selectedContributions) {
        buildEntryAllocations(filtered, credit, state.categories, drill, selectedContributions)
    }
    val totalNetMinor = remember(filtered, allocations, credit) {
        filtered.filter { it.type == EntryType.EXPENSE }.sumOf { entry ->
            allocations[entry.id]?.netMinor ?: (entry.amountMinor - (credit[entry.id] ?: 0L)).coerceAtLeast(0L)
        }
    }
    val groups = remember(filtered) {
        filtered.sortedWith(
            compareByDescending<EntryEntity> { drillDayOf(it) }
                .thenBy { if (it.type == EntryType.EXPENSE) 0 else 1 }
                .thenByDescending { it.occurredAt },
        ).groupBy(::drillDayOf)
    }
    return BillDrillComputed(
        categoryById = categoryById,
        credit = credit,
        allocations = allocations,
        filtered = filtered,
        groups = groups,
        totalNetMinor = totalNetMinor,
    )
}

@Composable
private fun rememberExcludedDrillExpenseIds(
    entries: List<EntryEntity>,
    refundWindowEntries: List<EntryEntity>,
    categoryById: Map<String, CategoryEntity>,
    drill: StatsDrill,
): Set<String> = remember(entries, refundWindowEntries, categoryById, drill.excludeFixed, drill.excludedOutlierExpenseIds) {
    buildSet {
        addAll(drill.excludedOutlierExpenseIds)
        if (drill.excludeFixed) {
            (entries.asSequence() + refundWindowEntries.asSequence())
                .filter { entry ->
                    entry.type == EntryType.EXPENSE &&
                        FinancialAnalytics.isFixedExpenseCategory(categoryById[entry.categoryId], entry.source)
                }
                .mapTo(this) { it.id }
        }
    }
}

@Composable
private fun rememberSelectedContributions(
    visibleEntries: List<EntryEntity>,
    refundEntries: List<EntryEntity>,
    categories: List<CategoryEntity>,
    drill: StatsDrill,
): Map<String, StatsContribution> {
    val rows = remember(visibleEntries, refundEntries, categories) {
        StatsEngine.contributions(visibleEntries, refundEntries, categories)
    }
    return remember(rows, drill.contributionDimension, drill.contributionKey) {
        val dimension = drill.contributionDimension ?: return@remember emptyMap()
        rows.asSequence()
            .filter { it.dimension.name == dimension && it.key == drill.contributionKey }
            .associateBy { it.entryId }
    }
}

private fun expandDrillChildIds(
    categoryId: String?,
    includeChildren: Boolean,
    categories: List<CategoryEntity>,
): Set<String> {
    val parent = categoryId ?: return emptySet()
    return if (includeChildren) {
        categories.filter { it.parentId == parent }.map { it.id }.toSet() + parent
    } else {
        setOf(parent)
    }
}

private fun buildEntryAllocations(
    filtered: List<EntryEntity>,
    credit: Map<String, Long>,
    categories: List<CategoryEntity>,
    drill: StatsDrill,
    selectedContributions: Map<String, StatsContribution>,
): Map<String, StatsContribution> {
    if (drill.contributionDimension != "CATEGORY") return selectedContributions
    val categoryId = drill.contributionKey ?: drill.categoryId
    val ids = if (categoryId == null) emptySet() else categories.filter { it.parentId == categoryId }.map { it.id }.toSet() + categoryId
    val result = mutableMapOf<String, StatsContribution>()
    filtered.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
        val shares = StatsEngine.categoryBreakdown(entry, credit[entry.id] ?: 0L, categories)
            .filterKeys { it == categoryId || it in ids }.values
        if (shares.isNotEmpty()) {
            result[entry.id] = StatsContribution(
                entry.id,
                entry.type,
                entry.occurredAt,
                ContributionDimension.CATEGORY,
                categoryId,
                shares.sumOf { it.first },
                shares.sumOf { (gross, net) -> gross - net },
            )
        }
    }
    return result
}

private fun matchesDrillEntry(
    entry: EntryEntity,
    drill: StatsDrill,
    childIds: Set<String>,
    query: String,
    selectedContributions: Map<String, StatsContribution>,
    isLoaded: Boolean,
): Boolean = matchesDrillTypeAndCategory(entry, drill, childIds) &&
    matchesDrillMetadataAndQuery(entry, drill, query, selectedContributions, isLoaded)

private fun matchesDrillTypeAndCategory(
    entry: EntryEntity,
    drill: StatsDrill,
    childIds: Set<String>,
): Boolean {
    val typeOk = when (drill.type) {
        null, "all" -> true
        EntryType.EXPENSE -> entry.type in setOf(EntryType.EXPENSE, EntryType.REFUND)
        EntryType.INCOME -> entry.type == EntryType.INCOME
        else -> entry.type == drill.type
    }
    val categoryOk = when {
        drill.contributionDimension == "CATEGORY" -> EntryMeta.categoryShares(entry).any { (catId, _) ->
            catId == drill.contributionKey || catId in childIds
        }
        drill.uncategorizedOnly -> entry.categoryId == null
        drill.categoryId == null -> true
        else -> entry.categoryId in childIds || EntryMeta.categoryShares(entry).any { it.first in childIds }
    }
    return typeOk && categoryOk
}

private fun matchesDrillMetadataAndQuery(
    entry: EntryEntity,
    drill: StatsDrill,
    query: String,
    selectedContributions: Map<String, StatsContribution>,
    isLoaded: Boolean,
): Boolean = matchesDrillAccountAndSource(entry, drill) &&
    matchesDrillAmountAndId(entry, drill) &&
    matchesDrillQueryAndContribution(entry, drill, query, selectedContributions, isLoaded)

private fun matchesDrillAccountAndSource(entry: EntryEntity, drill: StatsDrill): Boolean {
    val merchantOk = drill.merchant == null || entry.merchant == drill.merchant
    val accountOk = drill.contributionDimension == "ACCOUNT" || drill.accountId == null ||
        entry.primaryAccountId == drill.accountId || entry.counterAccountId == drill.accountId
    val sourceOk = drill.source == null || entry.source == drill.source
    return merchantOk && accountOk && sourceOk
}

private fun matchesDrillAmountAndId(entry: EntryEntity, drill: StatsDrill): Boolean {
    val minOk = drill.amountMinMinor == null || entry.amountMinor >= drill.amountMinMinor!!
    val maxOk = drill.amountMaxMinor == null || entry.amountMinor <= drill.amountMaxMinor!!
    val idOk = drill.includeEntryIds == null || entry.id in drill.includeEntryIds!!
    return minOk && maxOk && idOk
}

private fun matchesDrillQueryAndContribution(
    entry: EntryEntity,
    drill: StatsDrill,
    query: String,
    selectedContributions: Map<String, StatsContribution>,
    isLoaded: Boolean,
): Boolean {
    val queryOk = query.isBlank() || listOf(entry.merchant, entry.note, entry.type).any { it.contains(query, ignoreCase = true) }
    val hasContribution = !isLoaded || drill.contributionDimension == null ||
        drill.contributionDimension == "CATEGORY" ||
        entry.type == EntryType.REFUND ||
        (selectedContributions[entry.id]?.netMinor ?: 0L) > 0L
    return queryOk && hasContribution
}

private fun buildDrillTitle(
    drill: StatsDrill,
    categoryById: Map<String, CategoryEntity>,
    accounts: List<AccountWithBalance>,
): String {
    val categoryScoped = drill.categoryId != null || drill.uncategorizedOnly
    val categoryName = if (drill.uncategorizedOnly) "未分类" else categoryById[drill.categoryId]?.name
    val merchantName = drill.merchant?.ifBlank { "未填写商户" }
    val accountName = accounts.firstOrNull { it.account.id == drill.accountId }?.account?.name
    return when {
        categoryScoped -> "${categoryName ?: "分类"}明细"
        merchantName != null -> "${merchantName}明细"
        drill.accountId != null -> "${accountName ?: "账户"}明细"
        drill.start == drill.endInclusive -> "当日明细"
        else -> "流水明细"
    }
}

private fun buildDrillSubtitle(drill: StatsDrill, accounts: List<AccountWithBalance>): String {
    val categoryScoped = drill.categoryId != null || drill.uncategorizedOnly
    val merchantName = drill.merchant?.ifBlank { "未填写商户" }
    val accountName = accounts.firstOrNull { it.account.id == drill.accountId }?.account?.name
    return buildString {
        append(drill.start.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")))
        if (drill.endInclusive != drill.start) append(" — ").append(drill.endInclusive.format(DateTimeFormatter.ofPattern("MM.dd")))
        if (drill.excludeFixed) append(" · 不含固定开销")
        if (drill.excludedOutlierExpenseIds.isNotEmpty()) append(" · 不含偶发大额")
        if (categoryScoped && merchantName != null) append(" · ").append(merchantName)
        if ((categoryScoped || merchantName != null) && accountName != null) append(" · ").append(accountName)
        drill.type?.takeIf { it != "all" }?.let { append(" · ").append(EntryType.label(it)) }
        drill.source?.let { append(" · 来源 ").append(it) }
    }
}

@Composable
private fun BillDrillHeaderCard(
    drill: StatsDrill,
    totalNetMinor: Long,
    count: Int,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val tones = LocalTones.current
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy/MM/dd") }
    MochiCard {
        Text("${drill.start.format(fmt)} - ${drill.endInclusive.format(fmt)}", style = MochiType.note, color = tones.muted)
        Spacer(Modifier.height(4.dp))
        Text(
            "共 $count 笔 · 净额 ${Money.formatMinor(totalNetMinor)}",
            style = MochiType.section.copy(fontSize = 15.sp),
            color = tones.ink,
        )
        Spacer(Modifier.height(10.dp))
        MochiTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.bills_drill_search_placeholder),
        )
    }
}

@Composable
private fun BillDrillDayCard(
    day: LocalDate,
    dayEntries: List<EntryEntity>,
    computed: BillDrillComputed,
    onOpenDetail: (String) -> Unit,
) {
    val tones = LocalTones.current
    val dayExpense = dayEntries.filter { it.type == EntryType.EXPENSE }.sumOf { computed.netExpenseOf(it) }
    val dayIncome = dayEntries.filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor }
    DayHeader(day, dayExpense, dayIncome, dayEntries.size)
    MochiCard {
        dayEntries.forEachIndexed { index, entry ->
            Column {
                EntryRow(
                    entry = entry,
                    category = entry.categoryId?.let { computed.categoryById[it] },
                    onClick = { onOpenDetail(entry.id) },
                )
                if (entry.type == EntryType.EXPENSE) {
                    BillDrillNetCaption(entry, computed.allocations[entry.id], computed.credit[entry.id])
                }
            }
            if (index != dayEntries.lastIndex) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line.copy(alpha = .5f)))
            }
        }
    }
}

@Composable
private fun BillDrillNetCaption(
    entry: EntryEntity,
    allocation: StatsContribution?,
    creditMinor: Long?,
) {
    val tones = LocalTones.current
    val netMinor = allocation?.netMinor ?: (entry.amountMinor - (creditMinor ?: 0L)).coerceAtLeast(0L)
    if (netMinor == entry.amountMinor) return
    val isPartial = allocation != null && allocation.grossMinor != entry.amountMinor
    val hasRefund = (allocation?.refundMinor ?: creditMinor ?: 0L) > 0L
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

private fun drillDayOf(entry: EntryEntity): LocalDate =
    Instant.ofEpochMilli(entry.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate()
