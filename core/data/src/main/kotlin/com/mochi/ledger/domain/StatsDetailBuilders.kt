package com.mochi.ledger.domain

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryType
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

internal object StatsDetailBuilders {
    fun buildBuckets(
        window: StatsWindow,
        granularity: Granularity,
        entries: List<EntryEntity>,
        refunds: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
        weekStartMonday: Boolean = true,
        monthStartDay: Int = 1,
    ): List<TrendBucket> {
        val starts = collectBucketStarts(window, granularity, weekStartMonday, monthStartDay)
        val expense = mutableMapOf<LocalDate, Long>()
        val income = mutableMapOf<LocalDate, Long>()
        val expenseCounts = mutableMapOf<LocalDate, Int>()
        val incomeCounts = mutableMapOf<LocalDate, Int>()
        val refundCounts = mutableMapOf<LocalDate, Int>()

        entries.forEach { entry ->
            val key = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
                .bucketStart(granularity, weekStartMonday, monthStartDay)
            accumulateEntryIntoBucket(entry, key, credit, expense, income, expenseCounts, incomeCounts)
        }
        refunds.filter { it.type == EntryType.REFUND }.forEach { refund ->
            val key = Instant.ofEpochMilli(refund.occurredAt).atZone(zone).toLocalDate()
                .bucketStart(granularity, weekStartMonday, monthStartDay)
            refundCounts[key] = (refundCounts[key] ?: 0) + 1
        }
        return starts.map { start ->
            val key = start.bucketStart(granularity, weekStartMonday, monthStartDay)
            val expCount = expenseCounts[key] ?: 0
            val incCount = incomeCounts[key] ?: 0
            val refCount = refundCounts[key] ?: 0
            val totalCount = expCount + incCount + refCount
            TrendBucket(
                start = start,
                label = bucketLabel(start, granularity, window),
                expenseMinor = (expense[key] ?: 0).coerceAtLeast(0),
                incomeMinor = income[key] ?: 0,
                count = totalCount,
                hasData = totalCount > 0,
                expenseCount = expCount,
                incomeCount = incCount,
                refundCount = refCount,
            )
        }
    }

    private fun collectBucketStarts(
        window: StatsWindow,
        granularity: Granularity,
        weekStartMonday: Boolean,
        monthStartDay: Int,
    ): List<LocalDate> {
        val starts = mutableListOf<LocalDate>()
        var cursor = window.start.bucketStart(granularity, weekStartMonday, monthStartDay)
        val last = window.endInclusive.bucketStart(granularity, weekStartMonday, monthStartDay)
        while (!cursor.isAfter(last)) {
            starts += cursor
            cursor = when (granularity) {
                Granularity.DAY -> cursor.plusDays(1)
                Granularity.WEEK -> cursor.plusWeeks(1)
                Granularity.MONTH -> cursor.plusMonths(1)
            }
        }
        return starts
    }

    private fun accumulateEntryIntoBucket(
        entry: EntryEntity,
        key: LocalDate,
        credit: Map<String, Long>,
        expense: MutableMap<LocalDate, Long>,
        income: MutableMap<LocalDate, Long>,
        expenseCounts: MutableMap<LocalDate, Int>,
        incomeCounts: MutableMap<LocalDate, Int>,
    ) {
        when (entry.type) {
            EntryType.EXPENSE -> {
                expense[key] = (expense[key] ?: 0) + entry.amountMinor - (credit[entry.id] ?: 0)
                expenseCounts[key] = (expenseCounts[key] ?: 0) + 1
            }
            EntryType.INCOME -> {
                income[key] = (income[key] ?: 0) + entry.amountMinor
                incomeCounts[key] = (incomeCounts[key] ?: 0) + 1
            }
        }
    }

    private fun bucketLabel(start: LocalDate, granularity: Granularity, window: StatsWindow): String {
        val spansYears = window.start.year != window.endInclusive.year
        return when (granularity) {
            Granularity.DAY -> if (spansYears) {
                "${start.year}/${start.monthValue}/${start.dayOfMonth}"
            } else {
                "${start.monthValue}/${start.dayOfMonth}"
            }
            Granularity.WEEK -> weeklyBucketLabel(start, window, spansYears)
            Granularity.MONTH -> if (spansYears) "${start.year}/${start.monthValue}" else "${start.monthValue}月"
        }
    }

    private fun weeklyBucketLabel(start: LocalDate, window: StatsWindow, spansYears: Boolean): String {
        val visibleStart = maxOf(start, window.start)
        val visibleEnd = minOf(start.plusDays(6), window.endInclusive)
        val startLabel = formatDayLabel(visibleStart, includeYear = spansYears)
        if (visibleStart == visibleEnd) return startLabel
        val includeEndYear = spansYears || visibleStart.month != visibleEnd.month
        val endLabel = formatDayLabel(visibleEnd, includeYear = includeEndYear)
        return "$startLabel–$endLabel"
    }

    private fun formatDayLabel(date: LocalDate, includeYear: Boolean): String =
        if (includeYear) "${date.year}/${date.monthValue}/${date.dayOfMonth}" else "${date.monthValue}/${date.dayOfMonth}"

    fun buildCategories(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        categories: Map<String, CategoryEntity>,
        incomeMode: Boolean,
    ): List<CategorySlice> {
        val targetType = if (incomeMode) EntryType.INCOME else EntryType.EXPENSE
        val totals = mutableMapOf<String?, Long>()
        val entryIds = mutableMapOf<String?, MutableSet<String>>()
        entries.filter { it.type == targetType }.forEach { entry ->
            val netTotal = if (incomeMode) {
                entry.amountMinor
            } else {
                (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            }
            if (netTotal > 0) {
                accumulateEntryCategoryShares(entry, netTotal, categories, totals, entryIds)
            }
        }
        val total = totals.values.sum()
        if (total <= 0) return emptyList()
        return totals.entries
            .sortedByDescending { it.value }
            .mapIndexed { index, (id, amount) ->
                toCategorySlice(index, id, amount, total, categories, entryIds)
            }
    }

    private fun accumulateEntryCategoryShares(
        entry: EntryEntity,
        netTotal: Long,
        categories: Map<String, CategoryEntity>,
        totals: MutableMap<String?, Long>,
        entryIds: MutableMap<String?, MutableSet<String>>,
    ) {
        // 一单多分类：按拆分子项分配净额；退款同时按比例冲减各子项。
        val shares = EntryMeta.categoryShares(entry)
        val netShares = allocateNet(shares.map { it.second }, netTotal)
        shares.forEachIndexed { index, share ->
            val amount = netShares[index]
            if (amount <= 0) return@forEachIndexed
            val topId = resolveTopLevelCategoryId(share.first, categories)
            totals[topId] = (totals[topId] ?: 0) + amount
            entryIds.getOrPut(topId) { mutableSetOf() } += entry.id
        }
    }

    private fun resolveTopLevelCategoryId(id: String?, categories: Map<String, CategoryEntity>): String? {
        if (id == null) return null
        val category = categories[id] ?: return id
        return category.parentId?.takeIf { categories.containsKey(it) } ?: id
    }

    private fun toCategorySlice(
        index: Int,
        id: String?,
        amount: Long,
        total: Long,
        categories: Map<String, CategoryEntity>,
        entryIds: Map<String?, Set<String>>,
    ): CategorySlice {
        val name = id?.let { categories[it] }?.name ?: "未分类"
        val children = categories.values.count { it.parentId == id }
        return CategorySlice(
            categoryId = id,
            name = name,
            path = if (children > 0) "$name · $children 个子类" else name,
            amountMinor = amount,
            count = entryIds[id]?.size ?: 0,
            percent = amount.toDouble() / total,
            colorIndex = index,
        )
    }

    /** 把净额按原分摊比例分配，尾差给最后一项，保证合计精确等于 netTotal。 */
    fun allocateNet(shares: List<Long>, netTotal: Long): List<Long> {
        if (shares.isEmpty()) return emptyList()
        val sum = shares.sum()
        if (sum <= 0) return shares.map { 0L }
        if (shares.size == 1) return listOf(netTotal)
        val allocated = shares.map { share ->
            BigDecimal(share).multiply(BigDecimal(netTotal))
                .divide(BigDecimal(sum), 0, java.math.RoundingMode.DOWN)
                .toLong()
        }.toMutableList()
        var remainder = netTotal - allocated.sum()
        var index = allocated.lastIndex
        while (remainder > 0 && index >= 0) {
            allocated[index] += 1
            remainder--
            index--
        }
        return allocated
    }

    fun buildAccountSlices(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        accountNames: Map<String, String>,
    ): List<AccountSlice> {
        val totals = mutableMapOf<String?, Long>()
        val counts = mutableMapOf<String?, Int>()
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val net = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (net <= 0) return@forEach
            val payments = EntryMeta.payments(entry.paymentsJson)
            if (payments.isNotEmpty()) {
                // 合付：按原分摊比例把净额分回各账户，保证账户切片合计 = 支出 KPI（直接加毛额会虚高）。
                allocateNet(payments.map { it.amountMinor }, net).forEachIndexed { index, amount ->
                    val accountId = payments[index].accountId
                    if (amount <= 0) return@forEachIndexed
                    totals[accountId] = (totals[accountId] ?: 0) + amount
                    counts[accountId] = (counts[accountId] ?: 0) + 1
                }
            } else {
                totals[entry.primaryAccountId] = (totals[entry.primaryAccountId] ?: 0) + net
                counts[entry.primaryAccountId] = (counts[entry.primaryAccountId] ?: 0) + 1
            }
        }
        return totals.entries.sortedByDescending { it.value }.map { (id, amount) ->
            AccountSlice(id, id?.let { accountNames[it] } ?: "未指定账户", amount, counts[id] ?: 0)
        }
    }

    fun buildTagSlices(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        entryTags: Map<String, List<String>>,
    ): List<TagSlice> {
        val totals = mutableMapOf<String, Long>()
        val counts = mutableMapOf<String, Int>()
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val net = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (net <= 0) return@forEach
            val tags = entryTags[entry.id].orEmpty().filter { it.isNotBlank() }.distinct()
            if (tags.isEmpty()) return@forEach
            val share = net / tags.size
            var remainder = net - share * tags.size
            tags.forEach { tag ->
                val amount = share + if (remainder > 0) 1 else 0
                if (remainder > 0) remainder--
                totals[tag] = (totals[tag] ?: 0) + amount
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        return totals.entries.sortedByDescending { it.value }
            .map { (name, amount) -> TagSlice(name, amount, counts[name] ?: 0) }
    }

    fun buildMerchants(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
    ): List<MerchantRow> {
        val totals = mutableMapOf<String, Long>()
        val counts = mutableMapOf<String, Int>()
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val amount = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (amount <= 0) return@forEach
            val key = entry.merchant
            totals[key] = (totals[key] ?: 0) + amount
            counts[key] = (counts[key] ?: 0) + 1
        }
        // 先保留完整候选集，排序交给界面选择的指标；未填写商户用展示名，但匹配键仍为空串。
        return totals.entries
            .sortedByDescending { it.value }
            .map { (merchant, amount) ->
                val count = counts[merchant] ?: 1
                MerchantRow(
                    merchant = merchant,
                    displayName = merchant.ifBlank { "未填写商户" },
                    amountMinor = amount,
                    count = count,
                    averageMinor = amount / count,
                )
            }
    }

    fun buildCalendar(
        window: StatsWindow,
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
    ): List<CalendarDay> {
        val firstDay = YearMonth.from(window.start).atDay(1)
        val lastDay = YearMonth.from(window.endInclusive).atEndOfMonth()
        val byDate = mutableMapOf<LocalDate, Pair<Long, Long>>()
        val counts = mutableMapOf<LocalDate, Int>()
        val recorded = mutableSetOf<LocalDate>()
        entries.forEach { entry ->
            val date = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
            if (!date.isBefore(window.start) && !date.isAfter(window.endInclusive)) {
                recorded += date
                accumulateCalendarEntry(entry, date, credit, byDate, counts)
            }
        }
        val max = byDate.values.maxOfOrNull { it.first } ?: 0L
        return generateSequence(firstDay) { it.plusDays(1) }
            .takeWhile { !it.isAfter(lastDay) }
            .map { date -> toCalendarDay(date, window, byDate[date], counts[date] ?: 0, date in recorded, max) }
            .toList()
    }

    private fun accumulateCalendarEntry(
        entry: EntryEntity,
        date: LocalDate,
        credit: Map<String, Long>,
        byDate: MutableMap<LocalDate, Pair<Long, Long>>,
        counts: MutableMap<LocalDate, Int>,
    ) {
        val (e, i) = byDate[date] ?: (0L to 0L)
        when (entry.type) {
            EntryType.EXPENSE -> {
                byDate[date] = (e + entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0) to i
                counts[date] = (counts[date] ?: 0) + 1
            }
            EntryType.INCOME -> {
                byDate[date] = e to (i + entry.amountMinor)
                counts[date] = (counts[date] ?: 0) + 1
            }
        }
    }

    private fun toCalendarDay(
        date: LocalDate,
        window: StatsWindow,
        totals: Pair<Long, Long>?,
        count: Int,
        hasRecorded: Boolean,
        maxExpense: Long,
    ): CalendarDay {
        val inRange = !date.isBefore(window.start) && !date.isAfter(window.endInclusive)
        val (expense, income) = totals ?: (0L to 0L)
        return CalendarDay(
            date = date,
            expenseMinor = if (inRange) expense else 0L,
            incomeMinor = if (inRange) income else 0L,
            count = if (inRange) count else 0,
            recorded = inRange && hasRecorded,
            level = heatLevel(expense, maxExpense),
            inRange = inRange,
        )
    }

    private fun heatLevel(expense: Long, max: Long): Int {
        if (expense <= 0 || max <= 0) return 0
        val ratio = expense.toDouble() / max
        return when {
            ratio <= 0.25 -> 1
            ratio <= 0.5 -> 2
            ratio <= 0.75 -> 3
            else -> 4
        }
    }

    fun buildWeekdays(
        window: StatsWindow,
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
        weekStartMonday: Boolean = true,
    ): List<WeekdayRow> {
        val totals = mutableMapOf<DayOfWeek, Long>()
        var cursor = window.start
        val days = mutableMapOf<DayOfWeek, Int>()
        while (!cursor.isAfter(window.endInclusive)) {
            days[cursor.dayOfWeek] = (days[cursor.dayOfWeek] ?: 0) + 1
            cursor = cursor.plusDays(1)
        }
        entries.filter { it.type == EntryType.EXPENSE }.forEach { entry ->
            val date = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
            val amount = (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
            if (amount > 0) totals[date.dayOfWeek] = (totals[date.dayOfWeek] ?: 0) + amount
        }
        val order = if (weekStartMonday) mondayFirstWeekOrder else sundayFirstWeekOrder
        return order.map { (day, label) ->
            val total = totals[day] ?: 0
            val count = (days[day] ?: 0).coerceAtLeast(1)
            WeekdayRow(day, label, total, days[day] ?: 0, total / count)
        }
    }

    private val mondayFirstWeekOrder = listOf(
        DayOfWeek.MONDAY to "周一",
        DayOfWeek.TUESDAY to "周二",
        DayOfWeek.WEDNESDAY to "周三",
        DayOfWeek.THURSDAY to "周四",
        DayOfWeek.FRIDAY to "周五",
        DayOfWeek.SATURDAY to "周六",
        DayOfWeek.SUNDAY to "周日",
    )

    private val sundayFirstWeekOrder = listOf(
        DayOfWeek.SUNDAY to "周日",
        DayOfWeek.MONDAY to "周一",
        DayOfWeek.TUESDAY to "周二",
        DayOfWeek.WEDNESDAY to "周三",
        DayOfWeek.THURSDAY to "周四",
        DayOfWeek.FRIDAY to "周五",
        DayOfWeek.SATURDAY to "周六",
    )

    fun buildHours(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
        zone: ZoneId,
    ): List<HourRow> {
        val amounts = LongArray(24)
        val counts = IntArray(24)
        entries.filter { it.type == EntryType.EXPENSE && it.timeKnown }.forEach { entry ->
            val hour = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).hour
            if (hour in 0..23) {
                amounts[hour] += (entry.amountMinor - (credit[entry.id] ?: 0)).coerceAtLeast(0)
                counts[hour] += 1
            }
        }
        return (0..23).map { HourRow(it, amounts[it], counts[it]) }
    }

    fun buildInsights(
        expense: Long,
        income: Long,
        averageDaily: Long,
        categories: List<CategorySlice>,
        previous: Long,
        sampleCount: Int,
        unmatchedRefund: Long,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        categories.firstOrNull()?.let { top ->
            out += Insight(
                title = "${top.name}是主要支出项",
                body = "占本期支出的 ${(top.percent * 100).roundToInt()}%，合计 ${Money.formatMinor(top.amountMinor)}。",
            )
        }
        if (expense > 0 || income > 0) {
            out += Insight(
                title = "日均支出 ${Money.formatMinor(averageDaily)}",
                body = "按所选范围的自然日计算；本期收入 ${Money.formatMinor(income)}，结余 ${Money.formatMinor(income - expense)}。",
            )
        }
        if (categories.size >= 3 && expense > 0) {
            val top3 = categories.take(3).sumOf { it.amountMinor }
            out += Insight(
                title = "Top 3 类别占 ${(top3 * 100.0 / expense).roundToInt()}%",
                body = "先看高频类别，再决定预算要不要挪额度。",
            )
        }
        if (previous > 0) {
            val diff = expense - previous
            val pct = diff * 100.0 / previous
            out += Insight(
                title = if (diff >= 0) "支出比上一周期增加" else "支出比上一周期减少",
                body = "变化约 ${Money.formatMinor(abs(diff))}（${"%+.1f".format(pct)}%）。正式口径按同长度周期比较。",
            )
        }
        if (unmatchedRefund > 0) {
            out += Insight(
                title = "有 ${Money.formatMinor(unmatchedRefund)} 退款待匹配",
                body = "这笔退款没有关联本期原支出，未被静默冲减；可在交易详情里关联原单。",
            )
        }
        if (sampleCount in 1..4) {
            out += Insight(
                title = "本期只有 $sampleCount 笔记录",
                body = "样本较少，趋势和占比可能不稳定；继续记账后再看更可靠。",
            )
        }
        return out
    }
}
