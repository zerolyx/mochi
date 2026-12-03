package com.mochi.ledger.ui.stats

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntrySplit
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Granularity
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.domain.TrendBucket
import java.time.LocalDate
import java.time.YearMonth

internal const val UNCATEGORIZED_KEY = "__uncategorized__"

internal enum class StatsPeriodTab(val label: String) {
    RECENT("近期"),
    WEEK("周"),
    MONTH("月"),
    YEAR("年"),
    CUSTOM("自定义"),
}

internal enum class TrendViewMode(val label: String) {
    BAR("趋势柱图"),
    PACING("累计节奏"),
    CASHFLOW("收支现金流"),
}

internal enum class StatsLens(val label: String) {
    OVERVIEW("收支概览"),
    BEHAVIOR("消费习惯"),
    ATTRIBUTION("商户与周期"),
}

data class StatsDrill(
    val start: LocalDate,
    val endInclusive: LocalDate,
    val categoryId: String? = null,
    val merchant: String? = null,
    val accountId: String? = null,
    val source: String? = null,
    val type: String? = null,
    val contributionDimension: String? = null,
    val contributionKey: String? = null,
    val uncategorizedOnly: Boolean = false,
    val refundWindowStart: LocalDate? = null,
    val refundWindowEndInclusive: LocalDate? = null,
    val amountMinMinor: Long? = null,
    val amountMaxMinor: Long? = null,
    /** 分类下钻时是否包含子分类；父级汇总下钻默认包含。 */
    val includeChildren: Boolean = true,
    val excludeFixed: Boolean = false,
    val excludedOutlierExpenseIds: Set<String> = emptySet(),
    val categoryScopeIds: Set<String>? = null,
    val includeEntryIds: Set<String>? = null,
)

data class StatsFilter(
    val type: String = "all",
    val categoryId: String? = null,
    val accountId: String? = null,
    val source: String? = null,
    val amountMinMinor: Long? = null,
    val amountMaxMinor: Long? = null,
)

internal val StatsFilterSaver = androidx.compose.runtime.saveable.listSaver<StatsFilter, String>(
    save = { filter ->
        listOf(
            filter.type,
            filter.categoryId.orEmpty(),
            filter.accountId.orEmpty(),
            filter.source.orEmpty(),
            filter.amountMinMinor?.toString().orEmpty(),
            filter.amountMaxMinor?.toString().orEmpty(),
        )
    },
    restore = { values ->
        fun nullable(index: Int): String? = values.getOrNull(index)?.takeIf(String::isNotEmpty)
        StatsFilter(
            type = values.getOrNull(0)?.takeIf(String::isNotEmpty) ?: "all",
            categoryId = nullable(1),
            accountId = nullable(2),
            source = nullable(3),
            amountMinMinor = nullable(4)?.toLongOrNull(),
            amountMaxMinor = nullable(5)?.toLongOrNull(),
        )
    },
)

internal fun matchesStatsFilter(
    entry: EntryEntity,
    filter: StatsFilter,
    categoryIds: Set<String>?,
): Boolean {
    val typeOk = when (filter.type) {
        "all" -> entry.type == EntryType.EXPENSE || entry.type == EntryType.INCOME || entry.type == EntryType.REFUND
        "expense" -> entry.type == EntryType.EXPENSE || entry.type == EntryType.REFUND
        "income" -> entry.type == EntryType.INCOME
        else -> entry.type == filter.type
    }
    val categoryOk = categoryIds == null || EntryMeta.categoryShares(entry).any { it.first in categoryIds }
    val accountOk = filter.accountId == null ||
        entry.primaryAccountId == filter.accountId || entry.counterAccountId == filter.accountId
    val sourceOk = filter.source == null || entry.source == filter.source
    val minOk = filter.amountMinMinor == null || entry.amountMinor >= filter.amountMinMinor
    val maxOk = filter.amountMaxMinor == null || entry.amountMinor <= filter.amountMaxMinor
    return typeOk && categoryOk && accountOk && sourceOk && minOk && maxOk
}

/**
 * 按原流水投影选定分类份额，金额筛选先于投影执行，并结合退款分配计算真实净额。
 */
internal fun projectStatsCategory(
    entries: List<EntryEntity>,
    refunds: List<EntryEntity>,
    categoryIds: Set<String>?,
    categories: List<CategoryEntity>,
): Pair<List<EntryEntity>, List<EntryEntity>> {
    if (categoryIds == null) return entries to refunds
    val credit = StatsEngine.linkedRefundCreditFor(entries, refunds)
    val remainingCredit = mutableMapOf<String, Long>()
    val selectedEntries = entries.filter { it.type != EntryType.REFUND }.mapNotNull { entry ->
        val shares = EntryMeta.categoryShares(entry)
        val selectedShares = shares.filter { it.first in categoryIds }
        if (selectedShares.isEmpty()) return@mapNotNull null
        val gross = selectedShares.sumOf { it.second }
        val originalCredit = credit[entry.id] ?: 0L
        val selectedCredit = if (selectedShares.size == shares.size) originalCredit else {
            StatsEngine.categoryBreakdown(entry, originalCredit, categories).asSequence()
                .filter { it.key in categoryIds }
                .sumOf { (_, amounts) -> amounts.first - amounts.second }
        }
        remainingCredit[entry.id] = selectedCredit
        if (selectedShares.size == shares.size) return@mapNotNull entry
        entry.copy(
            categoryId = selectedShares.first().first,
            amountMinor = gross,
            splitsJson = EntryMeta.encodeSplits(selectedShares.map { (id, amount) -> EntrySplit(id, amount) }),
            paymentsJson = EntryMeta.scalePayments(entry.paymentsJson, gross),
        )
    }
    val selectedRefunds = refunds.sortedBy { it.occurredAt }.mapNotNull { refund ->
        val original = refund.linkedEntryId
        if (original == null) return@mapNotNull refund.takeIf { it.categoryId in categoryIds }
        val available = remainingCredit[original] ?: return@mapNotNull null
        val amount = minOf(available, refund.amountMinor)
        if (amount <= 0L) return@mapNotNull null
        remainingCredit[original] = available - amount
        refund.copy(amountMinor = amount)
    }
    return selectedEntries to selectedRefunds
}

internal fun countActiveFilters(filter: StatsFilter): Int {
    var count = 0
    if (filter.type != "all") count++
    if (filter.categoryId != null) count++
    if (filter.accountId != null) count++
    if (filter.source != null) count++
    if (filter.amountMinMinor != null || filter.amountMaxMinor != null) count++
    return count
}

internal fun metricTypeOverride(metric: StatsMetric): String = when (metric) {
    StatsMetric.EXPENSE -> EntryType.EXPENSE
    StatsMetric.INCOME -> EntryType.INCOME
    StatsMetric.NET -> "all"
}

internal fun bucketEnd(bucket: TrendBucket, granularity: Granularity): LocalDate = when (granularity) {
    Granularity.DAY -> bucket.start
    Granularity.WEEK -> bucket.start.plusDays(6)
    Granularity.MONTH -> YearMonth.from(bucket.start).atEndOfMonth()
}
