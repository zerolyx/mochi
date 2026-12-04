package com.mochi.ledger.feature.stats

import androidx.compose.runtime.Immutable
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.domain.StatsRange
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.domain.StatsWindow

@Immutable
data class StatsUiState(
    val ledgers: List<LedgerEntity> = emptyList(),
    val selectedLedgerId: String? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val monthStartDay: Int = 1,
    val weekStartMonday: Boolean = true,
    val statsRevision: Int = 0,
)

@Immutable
data class StatsSnapshot(
    val window: StatsWindow,
    val current: List<EntryEntity>,
    val previous: List<EntryEntity>,
    val refunds: List<EntryEntity>,
    val categories: List<CategoryEntity>,
    val budgetTotalMinor: Long?,
    val accountNames: Map<String, String> = emptyMap(),
    val entryTags: Map<String, List<String>> = emptyMap(),
    val knownExpenseIds: Set<String> = emptySet(),
)

data class StatsAnalysisCacheKey(
    val ledgerId: String?,
    val range: StatsRange,
    val zoneId: String,
    val sourceSnapshot: StatsSnapshot,
    val type: String,
    val categoryId: String?,
    val accountId: String?,
    val source: String?,
    val amountMinMinor: Long?,
    val amountMaxMinor: Long?,
    val monthStartDay: Int = 1,
    val weekStartMonday: Boolean = true,
)

data class CachedStatsAnalysis(
    val snapshot: StatsSnapshot,
    val result: StatsResult,
)
