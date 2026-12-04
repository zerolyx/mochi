package com.mochi.ledger.feature.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.BudgetCategoryEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.StatsRange
import com.mochi.ledger.domain.suspendRunCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

private data class StatsCatalogSnapshot(
    val ledgers: List<LedgerEntity>,
    val selectedLedgerId: String?,
    val categories: List<CategoryEntity>,
    val accounts: List<AccountWithBalance>,
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val planningRepository: PlanningRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()
    private var lastStatsAnalysis: Pair<StatsAnalysisCacheKey, CachedStatsAnalysis>? = null

    private val catalogFlow = combine(
        ledgerRepository.observeLedgers(),
        sessionState.selectedLedgerId,
        ledgerRepository.observeCategories(),
        accountRepository.observeAccounts(),
    ) { ledgers, selectedLedgerId, categories, accounts ->
        StatsCatalogSnapshot(ledgers, selectedLedgerId, categories, accounts)
    }

    val uiState: StateFlow<StatsUiState> = combine(
        catalogFlow,
        sessionState.monthStartDay,
        sessionState.weekStartMonday,
        sessionState.statsRevision,
    ) { catalog, monthStartDay, weekStartMonday, statsRevision ->
        StatsUiState(
            ledgers = catalog.ledgers,
            selectedLedgerId = catalog.selectedLedgerId,
            categories = catalog.categories,
            accounts = catalog.accounts,
            monthStartDay = monthStartDay,
            weekStartMonday = weekStartMonday,
            statsRevision = statsRevision,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StatsUiState(
            selectedLedgerId = sessionState.selectedLedgerId.value,
            monthStartDay = sessionState.monthStartDay.value,
            weekStartMonday = sessionState.weekStartMonday.value,
            statsRevision = sessionState.statsRevision.value,
        ),
    )

    fun cachedStatsAnalysis(key: StatsAnalysisCacheKey): CachedStatsAnalysis? = synchronized(this) {
        lastStatsAnalysis?.takeIf { it.first == key }?.second
    }

    fun rememberStatsAnalysis(key: StatsAnalysisCacheKey, value: CachedStatsAnalysis) {
        synchronized(this) {
            lastStatsAnalysis = key to value
        }
    }

    suspend fun statsSnapshot(
        ledgerId: String?,
        range: StatsRange,
        today: LocalDate = LocalDate.now(),
    ): StatsSnapshot {
        val state = uiState.value
        val startDay = state.monthStartDay
        val weekMonday = state.weekStartMonday
        val window = range.window(today, startDay, weekMonday)
        if (ledgerId == null) {
            return StatsSnapshot(window, emptyList(), emptyList(), emptyList(), state.categories, null)
        }
        val current = entryRepository.entriesBetween(
            listOf(ledgerId),
            window.startMillis(zone),
            window.endExclusiveMillis(zone),
        )
        val previous = entryRepository.entriesBetween(
            listOf(ledgerId),
            window.previousStartMillis(zone),
            window.previousEndExclusiveMillis(zone),
        )
        val refunds = (previous.asSequence() + current.asSequence())
            .filter { it.type == EntryType.REFUND }
            .toList()
        val budgetMonth = BillingCycle.billingMonthForWindow(window, startDay)
        val budget = suspendRunCatching {
            budgetMonth?.let { planningRepository.monthlyBudget(ledgerId, it)?.totalMinor }
        }.getOrNull()
        val accountNames = state.accounts.associate { it.account.id to it.account.name }
        val entryTags = suspendRunCatching {
            ledgerRepository.entryTagNames(
                listOf(ledgerId),
                window.previousStartMillis(zone),
                window.endExclusiveMillis(zone),
            )
        }.getOrDefault(emptyMap())
        val knownExpenseIds = (current.asSequence() + previous.asSequence())
            .filter { it.type == EntryType.EXPENSE }
            .map { it.id }
            .toSet()
        return StatsSnapshot(
            window = window,
            current = current,
            previous = previous,
            refunds = refunds,
            categories = state.categories,
            budgetTotalMinor = budget,
            accountNames = accountNames,
            entryTags = entryTags,
            knownExpenseIds = knownExpenseIds,
        )
    }

    suspend fun entriesForYear(
        year: Int,
        ledgerId: String? = sessionState.selectedLedgerId.value,
    ): List<EntryEntity> {
        ledgerId ?: return emptyList()
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return entryRepository.entriesBetween(listOf(ledgerId), start, end)
    }

    suspend fun categoryBudgets(month: YearMonth): List<BudgetCategoryEntity> {
        val ledgerId = sessionState.selectedLedgerId.value ?: return emptyList()
        return suspendRunCatching { planningRepository.categoryBudgets(ledgerId, month) }.getOrDefault(emptyList())
    }

    fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
}
