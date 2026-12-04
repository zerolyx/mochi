package com.mochi.ledger.feature.manage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.CsvExporter
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.LoanWithPaid
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.RecurringRuleEntity
import com.mochi.ledger.data.ReimbursementEntity
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.domain.MochiClock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class LedgerOverviewStats(
    val entryCount: Int = 0,
    val activeDays: Int = 0,
    val streakDays: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MeViewModel @Inject constructor(
    private val ledgerRepo: LedgerRepository,
    private val accountRepo: AccountRepository,
    private val entryRepo: EntryRepository,
    private val planningRepo: PlanningRepository,
    private val sessionState: MochiSessionState,
    private val clock: MochiClock,
) : ViewModel() {

    private val zone = ZoneId.systemDefault()

    val selectedLedger: StateFlow<LedgerEntity?> =
        combine(ledgerRepo.observeLedgers(), sessionState.selectedLedgerId) { list, id ->
            list.firstOrNull { it.id == id } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<List<CategoryEntity>> = ledgerRepo.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tags: StateFlow<List<TagEntity>> = sessionState.selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else ledgerRepo.observeTags(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recurring: StateFlow<List<RecurringRuleEntity>> = sessionState.selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else planningRepo.observeRecurring(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val loans: StateFlow<List<LoanWithPaid>> = sessionState.selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else planningRepo.observeLoans(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reimbursements: StateFlow<List<ReimbursementEntity>> = sessionState.selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else planningRepo.observeReimbursements(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val statsRevision: StateFlow<Int> = sessionState.statsRevision

    suspend fun ledgerOverviewStats(
        ledgerId: String? = sessionState.selectedLedgerId.value,
        today: LocalDate = clock.today(),
    ): LedgerOverviewStats {
        val id = ledgerId ?: return LedgerOverviewStats()
        val entries = suspendRunCatching { entryRepo.entriesBetween(listOf(id), 0L, Long.MAX_VALUE) }
            .getOrDefault(emptyList())
        if (entries.isEmpty()) return LedgerOverviewStats()
        val dates = entries.mapTo(HashSet()) { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
        var cursor = if (today in dates) today else today.minusDays(1)
        var streak = 0
        while (cursor in dates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return LedgerOverviewStats(
            entryCount = entries.size,
            activeDays = dates.size,
            streakDays = streak,
        )
    }

    suspend fun exportCsv(): String? {
        val id = sessionState.selectedLedgerId.value ?: return null
        val entries = entryRepo.entriesBetween(listOf(id), 0L, Long.MAX_VALUE)
        if (entries.isEmpty()) return null
        val categoriesById = ledgerRepo.categoriesNow().associateBy { it.id }
        val accountsById = accountRepo.accountsNow().associateBy { it.id }
        return CsvExporter.entries(
            entries = entries,
            categories = categoriesById,
            accounts = accountsById,
            tags = ledgerRepo.entryTagNames(),
        )
    }
}
