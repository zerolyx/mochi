package com.mochi.ledger.domain

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.bill.BillCategoryClassifier
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

internal object FinancialPatternDetector {
    private val earnedParents = setOf("cat-salary", "cat-side-income")
    private val allowanceCategories = setOf(
        "cat-other-income-allowance",
        "cat-other-income-subsidy",
        "cat-other-income-family-support",
        "cat-other-income-scholarship",
    )
    private val aaAndGiftCategories = setOf("cat-other-income-aa", "cat-other-income-gift")

    private val excludedAaIncomeIds = setOf(
        "cat-salary", "cat-salary-base", "cat-salary-part", "cat-salary-bonus",
        "cat-salary-overtime", "cat-salary-commission", "cat-salary-internship",
        "cat-other-income-allowance", "cat-other-income-family-support",
        "cat-other-income-subsidy", "cat-other-income-scholarship",
        "cat-other-income-interest", "cat-other-income-invest",
    )

    private val aaExcludedFixedParents = setOf("cat-sub", "cat-edu", "cat-finance-cost")
    private val aaExcludedFixedCats = setOf(
        "cat-home-rent", "cat-home-utility", "cat-home-telecom", "cat-home-laundry",
        "cat-home-property", "cat-home-gas",
    )
    private val aaSocialParents = setOf("cat-food", "cat-transport", "cat-fun", "cat-social", "cat-shop")
    private val giftSocialParents = setOf("cat-food", "cat-fun", "cat-transport", "cat-social")
    private val fixedSubParentIds = setOf("cat-home", "cat-sub", "cat-car", "cat-finance-cost")
    private val retailNoiseKeywords = listOf(
        "超市", "便利店", "百货", "打车", "出行", "专车", "顺风车",
        "古茗", "茶百道", "蜜雪", "瑞幸", "星巴克", "喜茶", "霸王茶姬", "库迪", "奈雪",
    )
    private val strongFractions = listOf(0.5, 1.0 / 3.0, 0.25, 0.2, 2.0 / 3.0, 0.75, 0.4, 0.6, 0.8)
    private val giftFractions = listOf(0.5, 1.0 / 3.0, 0.25, 2.0 / 3.0, 0.75)
    private val groupSplitTargets = buildList {
        for (n in 2..6) {
            for (k in 1 until n) add(k.toDouble() / n.toDouble())
        }
    }

    private const val WINDOW_BEFORE_MS = 15L * 60_000L
    private const val WINDOW_24H_MS = 24L * 3_600_000L
    private const val WINDOW_12H_MS = 12L * 3_600_000L
    private const val WINDOW_6H_MS = 6L * 3_600_000L

    private data class PairMatch(
        val expense: EntryEntity,
        val net: Long,
        val incomes: List<EntryEntity>,
        val score: Int,
        val distanceMs: Long,
    )

    fun computeIncomeComposition(
        entries: List<EntryEntity>,
        categories: List<CategoryEntity>,
    ): IncomeComposition {
        val byId = categories.associateBy { it.id }
        var earned = 0L
        var allowance = 0L
        var aaAndGift = 0L
        var other = 0L
        entries.filter { it.type == EntryType.INCOME && it.amountMinor > 0L }.forEach { entry ->
            val catId = entry.categoryId
            val parentId = catId?.let(byId::get)?.parentId ?: catId
            when {
                parentId in earnedParents || catId == "cat-other-income-prize" -> earned += entry.amountMinor
                catId in allowanceCategories -> allowance += entry.amountMinor
                catId in aaAndGiftCategories -> aaAndGift += entry.amountMinor
                else -> other += entry.amountMinor
            }
        }
        val total = earned + allowance + aaAndGift + other
        val passiveRatio = if (total <= 0L) 0f else (allowance + aaAndGift).toFloat() / total.toFloat()
        return IncomeComposition(
            earnedMinor = earned,
            allowanceMinor = allowance,
            aaAndGiftMinor = aaAndGift,
            otherMinor = other,
            totalMinor = total,
            dominantPassiveSupport = passiveRatio >= 0.6f,
        )
    }

    fun detectPotentialAaOffsets(
        entries: List<EntryEntity>,
        credit: Map<String, Long>,
    ): AaOffsetSummary {
        val expenses = entries
            .asSequence()
            .filter { it.type == EntryType.EXPENSE }
            .map { it to (it.amountMinor - (credit[it.id] ?: 0L)).coerceAtLeast(0L) }
            .filter { it.second > 0L }
            .sortedBy { it.first.occurredAt }
            .toList()
        if (expenses.isEmpty()) return AaOffsetSummary(0, 0L, 0L)

        val candidateIncomes = entries.filter {
            it.type == EntryType.INCOME &&
                it.amountMinor > 0L &&
                it.categoryId !in excludedAaIncomeIds &&
                rootCategoryIdOf(it.categoryId) != "cat-side-income"
        }.sortedBy { it.occurredAt }

        val pairs = collectAaPairMatches(expenses, candidateIncomes)
        return resolveBestAaOffsets(expenses.sumOf { it.second }, pairs)
    }

    private fun collectAaPairMatches(
        expenses: List<Pair<EntryEntity, Long>>,
        candidateIncomes: List<EntryEntity>,
    ): List<PairMatch> {
        val pairs = mutableListOf<PairMatch>()
        var windowStart = 0
        var windowEnd = 0
        val incomeCount = candidateIncomes.size
        expenses.filter { it.second >= 1_000L }.forEach { (expense, net) ->
            val maxTime = expense.occurredAt + WINDOW_24H_MS
            val minTime = expense.occurredAt - WINDOW_BEFORE_MS
            while (windowEnd < incomeCount && candidateIncomes[windowEnd].occurredAt <= maxTime) windowEnd++
            while (windowStart < windowEnd && candidateIncomes[windowStart].occurredAt < minTime) windowStart++
            val eligibleIn24h = if (windowStart >= windowEnd) {
                emptyList()
            } else {
                (windowStart until windowEnd).asSequence()
                    .map { candidateIncomes[it] }
                    .filter { it.amountMinor < net }
                    .toList()
            }
            if (eligibleIn24h.isNotEmpty()) {
                collectMatchesForExpense(expense, net, eligibleIn24h, pairs)
            }
        }
        return pairs
    }

    private fun collectMatchesForExpense(
        expense: EntryEntity,
        net: Long,
        eligibleIn24h: List<EntryEntity>,
        pairs: MutableList<PairMatch>,
    ) {
        val rootCat = rootCategoryIdOf(expense.categoryId)
        val isExcludedFixed = expense.categoryId in aaExcludedFixedCats || rootCat in aaExcludedFixedParents
        collectGroupedAaMatches(expense, net, isExcludedFixed, eligibleIn24h, pairs)
        eligibleIn24h.forEach { inc ->
            val score = scoreSingleAaMatch(expense, net, inc, rootCat, isExcludedFixed)
            if (score > 0) {
                pairs += PairMatch(expense, net, listOf(inc), score, abs(inc.occurredAt - expense.occurredAt))
            }
        }
    }

    private fun collectGroupedAaMatches(
        expense: EntryEntity,
        net: Long,
        isExcludedFixed: Boolean,
        eligibleIn24h: List<EntryEntity>,
        pairs: MutableList<PairMatch>,
    ) {
        if (isExcludedFixed || net < 2_000L) return
        val aaIn24h = eligibleIn24h.filter { it.categoryId == "cat-other-income-aa" }
        if (aaIn24h.size < 2) return
        aaIn24h.groupBy { inc -> (inc.amountMinor + 50L) / 100L }
            .values
            .filter { it.size >= 2 }
            .forEach { group ->
                val sumAmt = group.sumOf { it.amountMinor }
                val groupRatio = sumAmt.toDouble() / net.toDouble()
                val ratioMatches = sumAmt <= (net * 85L) / 100L &&
                    groupSplitTargets.any { abs(groupRatio - it) <= 0.02 }
                if (ratioMatches) {
                    val avgDist = group.map { abs(it.occurredAt - expense.occurredAt) }.average().toLong()
                    pairs += PairMatch(expense, net, group, score = 100, distanceMs = avgDist)
                }
            }
    }

    private fun scoreSingleAaMatch(
        expense: EntryEntity,
        net: Long,
        inc: EntryEntity,
        rootCat: String?,
        isExcludedFixed: Boolean,
    ): Int = when (inc.categoryId) {
        "cat-other-income-aa" -> scoreAaCategoryMatch(expense, net, inc, rootCat, isExcludedFixed)
        "cat-other-income-gift" -> scoreGiftCategoryMatch(expense, net, inc, rootCat, isExcludedFixed)
        else -> 0
    }

    private fun scoreAaCategoryMatch(
        expense: EntryEntity,
        net: Long,
        inc: EntryEntity,
        rootCat: String?,
        isExcludedFixed: Boolean,
    ): Int {
        val delta = inc.occurredAt - expense.occurredAt
        val absDist = abs(delta)
        val ratio = inc.amountMinor.toDouble() / net.toDouble()
        val exactTolerance = if (isExcludedFixed || net < 2_000L) 0.01 else 0.015
        val bestStrongError = strongFractions.minOf { abs(ratio - it) }

        if (bestStrongError <= exactTolerance && (net >= 2_000L || bestStrongError <= 0.012)) {
            return 95 - (bestStrongError * 500).toInt().coerceAtMost(10)
        }
        val withinSocialWindow = !isExcludedFixed && net >= 2_000L && absDist <= WINDOW_6H_MS
        val matchingContext = delta >= -WINDOW_BEFORE_MS && rootCat in aaSocialParents && ratio in 0.18..0.85
        return if (withinSocialWindow && matchingContext) 65 else 0
    }

    private fun scoreGiftCategoryMatch(
        expense: EntryEntity,
        net: Long,
        inc: EntryEntity,
        rootCat: String?,
        isExcludedFixed: Boolean,
    ): Int {
        if (isExcludedFixed || net < 2_000L || inc.amountMinor < 500L) return 0
        val absDist = abs(inc.occurredAt - expense.occurredAt)
        val ratio = inc.amountMinor.toDouble() / net.toDouble()
        val eligibleContext = absDist <= WINDOW_12H_MS && rootCat in giftSocialParents && expense.categoryId != "cat-fun-game"
        return if (eligibleContext && giftFractions.any { abs(ratio - it) <= 0.01 }) 78 else 0
    }

    private fun resolveBestAaOffsets(totalExpenseMinor: Long, pairs: List<PairMatch>): AaOffsetSummary {
        val sortedPairs = pairs.sortedWith(
            compareByDescending<PairMatch> { it.score }
                .thenByDescending { it.incomes.size }
                .thenBy { it.distanceMs },
        )
        val usedIncomeIds = HashSet<String>()
        val usedOffsetByExpense = HashMap<String, Long>()
        val matchedExpenseIds = HashSet<String>()

        sortedPairs.forEach { pair ->
            acceptAaPairIfEligible(pair, usedIncomeIds, usedOffsetByExpense, matchedExpenseIds)
        }
        val offsetMinor = usedOffsetByExpense.values.sum()
        return AaOffsetSummary(
            matchedExpenseCount = matchedExpenseIds.size,
            estimatedOffsetMinor = offsetMinor,
            estimatedRealExpenseMinor = (totalExpenseMinor - offsetMinor).coerceAtLeast(0L),
            matchedExpenseIds = matchedExpenseIds,
            matchedIncomeIds = usedIncomeIds,
        )
    }

    private fun acceptAaPairIfEligible(
        pair: PairMatch,
        usedIncomeIds: MutableSet<String>,
        usedOffsetByExpense: MutableMap<String, Long>,
        matchedExpenseIds: MutableSet<String>,
    ) {
        if (pair.incomes.any { it.id in usedIncomeIds }) return
        val already = usedOffsetByExpense[pair.expense.id] ?: 0L
        val maxOffset = (pair.net * 85L) / 100L
        val addSum = pair.incomes.sumOf { it.amountMinor }
        if (already + addSum <= maxOffset) {
            usedOffsetByExpense[pair.expense.id] = already + addSum
            pair.incomes.forEach { usedIncomeIds += it.id }
            matchedExpenseIds += pair.expense.id
        }
    }

    private fun rootCategoryIdOf(catId: String?): String? {
        if (catId == null) return null
        val parts = catId.split("-")
        if (parts.size < 2 || parts[0] != "cat") return catId
        return when {
            parts.size >= 3 && parts[1] == "other" -> "cat-other-${parts[2]}"
            parts.size >= 3 && parts[1] == "finance" && parts[2] == "cost" -> "cat-finance-cost"
            parts.size >= 3 && parts[1] == "side" && parts[2] == "income" -> "cat-side-income"
            else -> "cat-${parts[1]}"
        }
    }

    fun detectRecurringPatterns(
        entries: List<EntryEntity>,
        categories: List<CategoryEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<RecurringPattern> {
        val catById = categories.associateBy { it.id }
        val grouped = entries
            .filter {
                it.type == EntryType.EXPENSE &&
                    it.amountMinor > 0L &&
                    it.merchant.isNotBlank() &&
                    it.merchant != "未填写商户" &&
                    it.merchant != "转账"
            }
            .groupBy { it.merchant.trim() }

        return grouped.mapNotNull { (merchant, list) -> toRecurringPatternOrNull(merchant, list, catById, zone) }
            .sortedWith(
                compareByDescending<RecurringPattern> { it.isFixedAmount }
                    .thenByDescending { it.monthCount }
                    .thenByDescending { it.totalMinor },
            )
            .take(6)
    }

    private fun toRecurringPatternOrNull(
        merchant: String,
        list: List<EntryEntity>,
        catById: Map<String, CategoryEntity>,
        zone: ZoneId,
    ): RecurringPattern? {
        val months = list.map { YearMonth.from(Instant.ofEpochMilli(it.occurredAt).atZone(zone)) }.toSet()
        if (months.size < 2 || list.size < 2) return null

        val topCatId = list.mapNotNull { it.categoryId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val hasFixedCategory = hasAnyFixedCategory(list, catById)
        val isNoise = BillCategoryClassifier.isAggregatorMerchant(merchant) ||
            retailNoiseKeywords.any { merchant.contains(it, ignoreCase = true) }
        if (isNoise && !hasFixedCategory) return null

        val total = list.sumOf { it.amountMinor }
        if (total <= 0L) return null
        val stats = computeAmountStability(list, total)
        if (!qualifiesRecurringPattern(list.size, months.size, stats, hasFixedCategory)) return null

        return RecurringPattern(
            merchant = merchant,
            count = list.size,
            monthCount = months.size,
            totalMinor = total,
            avgTicketMinor = total / list.size,
            estimatedMonthlyMinor = total / months.size,
            categoryName = topCatId?.let { catById[it]?.name },
            isFixedAmount = stats.cv <= 0.15 || stats.nearMedianRatio >= 0.80,
        )
    }

    private data class AmountStability(val cv: Double, val nearMedianRatio: Double)

    private fun hasAnyFixedCategory(list: List<EntryEntity>, catById: Map<String, CategoryEntity>): Boolean =
        list.any { entry ->
            val cat = entry.categoryId?.let(catById::get)
            FinancialAnalytics.isFixedExpenseCategory(cat, entry.source) ||
                cat?.parentId in fixedSubParentIds ||
                cat?.id in fixedSubParentIds
        }

    private fun computeAmountStability(list: List<EntryEntity>, total: Long): AmountStability {
        val amounts = list.map { it.amountMinor.toDouble() }.sorted()
        val mean = total.toDouble() / list.size.toDouble()
        val variance = amounts.sumOf { (it - mean) * (it - mean) } / amounts.size.toDouble()
        val cv = kotlin.math.sqrt(variance) / mean
        val median = amounts[amounts.size / 2]
        val nearMedianRatio = amounts.count { abs(it - median) <= median * 0.15 }.toDouble() / amounts.size.toDouble()
        return AmountStability(cv, nearMedianRatio)
    }

    private fun qualifiesRecurringPattern(
        txCount: Int,
        monthCount: Int,
        stats: AmountStability,
        hasFixedCategory: Boolean,
    ): Boolean {
        val txPerMonth = txCount.toDouble() / monthCount.toDouble()
        val fixedBill = txPerMonth <= 2.2 &&
            (stats.cv <= 0.25 || stats.nearMedianRatio >= 0.70 || (hasFixedCategory && stats.cv <= 0.45))
        val stableUtility = monthCount >= 3 && txCount >= 3 && (stats.cv <= 0.30 || stats.nearMedianRatio >= 0.75)
        return fixedBill || stableUtility
    }
}
