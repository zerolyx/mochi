package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType

data class EntryMemoryCandidate(
    val title: String,
    val subtitle: String,
    val categoryId: String?,
    val accountId: String?,
    val merchant: String,
    val note: String,
    val amountMinor: Long,
    val sourceEntryId: String,
    val score: Int,
)

data class EntryMemoryAutoMatch(
    val categoryId: String,
    val accountId: String?,
    val suggestedAmountMinor: Long?,
    val matchedLabel: String,
    val fromHistory: Boolean,
)

data class EntryMemoryResult(
    val candidates: List<EntryMemoryCandidate>,
    val autoMatch: EntryMemoryAutoMatch?,
)

/**
 * 记账页实时智能记忆与自动匹配：
 * 根据当前备注输入召回历史流水，在用户输入“早餐”“星巴克”等词时，
 * 自动反填分类、账户并给出历史金额推荐（灵感源自一木记账的记忆回填）。
 */
object EntryMemoryMatcher {
    private val aliases = mapOf(
        "早饭" to "早餐",
        "早点" to "早餐",
        "午饭" to "午餐",
        "中饭" to "午餐",
        "便当" to "午餐",
        "晚饭" to "晚餐",
        "夜宵" to "夜宵",
        "宵夜" to "夜宵",
        "烧烤" to "火锅烧烤",
        "咖啡" to "咖啡",
        "奶茶" to "饮品",
        "饮料" to "饮品",
        "外卖" to "外卖",
        "滴滴" to "打车",
        "网约车" to "打车",
        "单车" to "骑行",
        "地铁" to "地铁",
        "公交" to "公交",
        "房租" to "房租",
        "水费" to "水电",
        "电费" to "水电",
        "煤气" to "燃气费用",
        "理发" to "理发护理",
        "快递" to "快递跑腿",
        "电影" to "电影",
        "游戏" to "游戏",
        "买菜" to "买菜做饭",
        "超市" to "生活用品",
        "日用品" to "生活用品",
        "工资" to "工资",
        "兼职" to "兼职",
        "奖金" to "奖金",
        "补贴" to "补贴",
        "红包" to "礼金",
        "利息" to "利息",
    )

    private data class CandidateKey(
        val title: String,
        val categoryId: String?,
        val accountId: String?,
        val amountMinor: Long,
    )

    private data class ScoredEntry(
        val candidate: EntryMemoryCandidate,
        val key: CandidateKey,
        val occurredAt: Long,
        val frequency: Int,
    )

    fun match(
        query: String,
        entryType: String,
        history: List<EntryEntity>,
        categories: List<CategoryEntity>,
        accounts: List<AccountEntity>,
    ): EntryMemoryResult {
        if (entryType !in EntryType.normal) return EntryMemoryResult(emptyList(), null)
        val trimmed = query.trim()
        val expectedCatType = if (entryType == EntryType.INCOME) "income" else "expense"
        val activeCategories = categories.filter { !it.archived && it.entryType == expectedCatType }
        val categoryById = activeCategories.associateBy { it.id }
        val activeAccountById = accounts.filter { !it.archived }.associateBy { it.id }
        val typedHistory = history.filter { it.type == entryType }

        if (trimmed.isBlank()) {
            return EntryMemoryResult(
                candidates = buildRecentCandidates(typedHistory, categoryById, activeAccountById),
                autoMatch = null,
            )
        }
        return searchCandidates(
            trimmed = trimmed,
            typedHistory = typedHistory,
            activeCategories = activeCategories,
            categoryById = categoryById,
            activeAccountById = activeAccountById,
        )
    }

    private fun buildRecentCandidates(
        typedHistory: List<EntryEntity>,
        categoryById: Map<String, CategoryEntity>,
        activeAccountById: Map<String, AccountEntity>,
    ): List<EntryMemoryCandidate> = typedHistory
        .sortedByDescending { it.occurredAt }
        .asSequence()
        .map { entry ->
            val category = entry.categoryId?.let { categoryById[it] }
            val account = entry.primaryAccountId?.let { activeAccountById[it] }
            val title = candidateTitle(entry, category)
            val key = CandidateKey(title, category?.id, account?.id, entry.amountMinor)
            key to EntryMemoryCandidate(
                title = title,
                subtitle = listOfNotNull(category?.name, account?.name).joinToString(" · "),
                categoryId = category?.id,
                accountId = account?.id,
                merchant = entry.merchant,
                note = entry.note,
                amountMinor = entry.amountMinor,
                sourceEntryId = entry.id,
                score = 1,
            )
        }
        .distinctBy { it.first }
        .map { it.second }
        .take(5)
        .toList()

    private fun searchCandidates(
        trimmed: String,
        typedHistory: List<EntryEntity>,
        activeCategories: List<CategoryEntity>,
        categoryById: Map<String, CategoryEntity>,
        activeAccountById: Map<String, AccountEntity>,
    ): EntryMemoryResult {
        val canonicalAlias = aliasTargetFor(trimmed)
        val frequencyMap = typedHistory.groupingBy { entry ->
            val category = entry.categoryId?.let { categoryById[it] }
            val account = entry.primaryAccountId?.let { activeAccountById[it] }
            CandidateKey(candidateTitle(entry, category), category?.id, account?.id, entry.amountMinor)
        }.eachCount()

        val scored = typedHistory.mapNotNull { entry ->
            val category = entry.categoryId?.let { categoryById[it] }
            val parent = category?.parentId?.let { categoryById[it] }
            val account = entry.primaryAccountId?.let { activeAccountById[it] }
            val score = scoreEntry(
                query = trimmed,
                aliasTarget = canonicalAlias,
                entry = entry,
                category = category,
                parent = parent,
            )
            if (score <= 0) return@mapNotNull null
            val title = candidateTitle(entry, category)
            val key = CandidateKey(title, category?.id, account?.id, entry.amountMinor)
            val candidate = EntryMemoryCandidate(
                title = title,
                subtitle = listOfNotNull(category?.name, account?.name).joinToString(" · "),
                categoryId = category?.id,
                accountId = account?.id,
                merchant = entry.merchant,
                note = entry.note,
                amountMinor = entry.amountMinor,
                sourceEntryId = entry.id,
                score = score,
            )
            ScoredEntry(
                candidate = candidate,
                key = key,
                occurredAt = entry.occurredAt,
                frequency = frequencyMap[key] ?: 1,
            )
        }.sortedWith(
            compareByDescending<ScoredEntry> { it.candidate.score }
                .thenByDescending { it.frequency }
                .thenByDescending { it.occurredAt },
        )

        val topCandidates = scored.asSequence().distinctBy { it.key }.map { it.candidate }.take(5).toList()
        val topHistory = topCandidates.firstOrNull { it.score >= 45 && it.categoryId != null }
        val autoMatch = if (topHistory != null && topHistory.categoryId != null) {
            EntryMemoryAutoMatch(
                categoryId = topHistory.categoryId,
                accountId = topHistory.accountId,
                suggestedAmountMinor = topHistory.amountMinor,
                matchedLabel = topHistory.title,
                fromHistory = true,
            )
        } else {
            findFallbackCategory(trimmed, canonicalAlias, activeCategories)?.let { cat ->
                EntryMemoryAutoMatch(
                    categoryId = cat.id,
                    accountId = null,
                    suggestedAmountMinor = null,
                    matchedLabel = cat.name,
                    fromHistory = false,
                )
            }
        }
        return EntryMemoryResult(candidates = topCandidates, autoMatch = autoMatch)
    }

    private fun candidateTitle(entry: EntryEntity, category: CategoryEntity?): String =
        entry.merchant.ifBlank { entry.note }.ifBlank { category?.name ?: "上一笔" }

    private fun aliasTargetFor(query: String): String? {
        aliases.entries.firstOrNull { query.contains(it.key, ignoreCase = true) }?.let { return it.value }
        return null
    }

    private fun scoreEntry(
        query: String,
        aliasTarget: String?,
        entry: EntryEntity,
        category: CategoryEntity?,
        parent: CategoryEntity?,
    ): Int {
        var best = 0
        fun consider(field: String, exactScore: Int, prefixScore: Int, containsScore: Int, reverseContainsScore: Int) {
            if (field.isBlank()) return
            when {
                field.equals(query, ignoreCase = true) -> best = maxOf(best, exactScore)
                field.startsWith(query, ignoreCase = true) -> best = maxOf(best, prefixScore)
                field.contains(query, ignoreCase = true) -> best = maxOf(best, containsScore)
                query.length >= 2 && query.contains(field, ignoreCase = true) -> best = maxOf(best, reverseContainsScore)
            }
        }

        consider(entry.merchant, exactScore = 100, prefixScore = 85, containsScore = 65, reverseContainsScore = 52)
        consider(entry.note, exactScore = 95, prefixScore = 80, containsScore = 60, reverseContainsScore = 48)
        category?.let {
            consider(it.name, exactScore = 78, prefixScore = 68, containsScore = 54, reverseContainsScore = 50)
            if (aliasTarget != null && it.name.equals(aliasTarget, ignoreCase = true)) {
                best = maxOf(best, 72)
            }
        }
        parent?.let {
            consider(it.name, exactScore = 40, prefixScore = 36, containsScore = 28, reverseContainsScore = 24)
            if (aliasTarget != null && it.name.equals(aliasTarget, ignoreCase = true)) {
                best = maxOf(best, 52)
            }
        }
        return best
    }

    private fun findFallbackCategory(
        query: String,
        aliasTarget: String?,
        categories: List<CategoryEntity>,
    ): CategoryEntity? {
        val childrenFirst = categories.sortedWith(
            compareBy<CategoryEntity> { it.parentId == null }.thenBy { it.sortOrder },
        )
        if (aliasTarget != null) {
            childrenFirst.firstOrNull { it.name.equals(aliasTarget, ignoreCase = true) }?.let { return it }
        }
        childrenFirst.firstOrNull { it.name.equals(query, ignoreCase = true) }?.let { return it }
        childrenFirst.firstOrNull { it.name.startsWith(query, ignoreCase = true) }?.let { return it }
        childrenFirst.firstOrNull { it.name.contains(query, ignoreCase = true) }?.let { return it }
        if (query.length >= 2) {
            childrenFirst.firstOrNull { query.contains(it.name, ignoreCase = true) }?.let { return it }
        }
        return null
    }
}
