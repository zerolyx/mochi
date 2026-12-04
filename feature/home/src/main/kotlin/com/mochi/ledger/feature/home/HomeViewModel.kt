package com.mochi.ledger.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.MonthEntriesSnapshot
import com.mochi.ledger.data.MonthTotals
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.TrashUndoPrompt
import com.mochi.ledger.data.UpcomingBill
import com.mochi.ledger.data.monthTotalsFor
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.suspendRunCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject

private data class HomeMonthBounds(
    val ledgerId: String?,
    val month: YearMonth,
    val startDay: Int,
    val startMillis: Long,
    val endExclusiveMillis: Long,
)

private data class HomeBudgetAndRecurring(
    val monthlyBudgetMinor: Long? = null,
    val budgetExcludedIds: Set<String> = emptySet(),
    val upcoming: List<UpcomingBill> = emptyList(),
)

private data class HomeCoreStreams(
    val ledgers: List<com.mochi.ledger.data.LedgerEntity>,
    val selectedLedger: com.mochi.ledger.data.LedgerEntity?,
    val categories: List<com.mochi.ledger.data.CategoryEntity>,
    val accounts: List<com.mochi.ledger.data.AccountWithBalance>,
    val ready: Boolean,
)

private data class HomePrefsSnapshot(
    val month: YearMonth,
    val monthStartDay: Int,
    val maskAmounts: Boolean,
    val quickSavedNonce: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val planningRepository: PlanningRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()

    private val ledgersFlow = ledgerRepository.observeLedgers()
    private val selectedLedgerFlow = combine(ledgersFlow, sessionState.selectedLedgerId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }

    private val monthBounds: Flow<HomeMonthBounds> =
        combine(sessionState.selectedLedgerId, sessionState.month, sessionState.monthStartDay) { id, month, day ->
            val (start, endInclusive) = BillingCycle.monthRange(month, day)
            HomeMonthBounds(
                ledgerId = id,
                month = month,
                startDay = day,
                startMillis = start.atStartOfDay(zone).toInstant().toEpochMilli(),
                endExclusiveMillis = endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            )
        }

    private val monthSnapshotFlow: Flow<MonthEntriesSnapshot?> = monthBounds.flatMapLatest { bounds ->
        if (bounds.ledgerId == null) {
            flowOf(MonthEntriesSnapshot(null, bounds.month, emptyList(), MonthTotals()))
        } else {
            flow<MonthEntriesSnapshot?> {
                emit(null)
                emitAll(
                    entryRepository.observeEntries(
                        ledgerIds = listOf(bounds.ledgerId),
                        start = bounds.startMillis,
                        endExclusive = bounds.endExclusiveMillis,
                    ).map { entries ->
                        MonthEntriesSnapshot(bounds.ledgerId, bounds.month, entries, monthTotalsFor(entries))
                    },
                )
            }
        }
    }

    private val weekEntriesFlow: Flow<List<com.mochi.ledger.data.EntryEntity>> =
        combine(
            sessionState.selectedLedgerId,
            sessionState.month,
            sessionState.monthStartDay,
            sessionState.statsRevision,
        ) { id, month, startDay, _ ->
            Triple(id, month, startDay)
        }.flatMapLatest { (id, month, startDay) ->
            if (id == null) {
                flowOf(emptyList())
            } else {
                val today = LocalDate.now()
                val currentBilling = BillingCycle.currentBillingMonth(today, startDay)
                val (_, cycleEnd) = BillingCycle.monthRange(month, startDay)
                val chartEnd = if (month == currentBilling) minOf(today, cycleEnd) else cycleEnd
                val startMillis = chartEnd.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
                val endMillis = chartEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                entryRepository.observeEntries(listOf(id), startMillis, endMillis)
            }
        }

    private val budgetAndRecurringFlow: Flow<HomeBudgetAndRecurring> =
        combine(
            sessionState.selectedLedgerId,
            sessionState.month,
            sessionState.ready,
            sessionState.statsRevision,
        ) { id, month, ready, _ ->
            Triple(id, month, ready)
        }.flatMapLatest { (id, month, ready) ->
            flow {
                if (!ready || id == null) {
                    emit(HomeBudgetAndRecurring())
                } else {
                    val budgetMinor = suspendRunCatching { planningRepository.monthlyBudget(id, month)?.totalMinor }
                        .getOrNull()
                    val excludedIds = suspendRunCatching { planningRepository.budgetExcludedEntryIds(id) }
                        .getOrDefault(emptySet())
                    val upcoming = suspendRunCatching { planningRepository.upcomingRecurring(id, withinDays = 30) }
                        .getOrDefault(emptyList())
                    emit(HomeBudgetAndRecurring(budgetMinor, excludedIds, upcoming))
                }
            }
        }

    private val coreStreamsFlow = combine(
        ledgersFlow,
        selectedLedgerFlow,
        ledgerRepository.observeCategories(),
        accountRepository.observeAccounts(),
        sessionState.ready,
    ) { ledgers, selected, categories, accounts, ready ->
        HomeCoreStreams(ledgers, selected, categories, accounts, ready)
    }

    private val prefsFlow = combine(
        sessionState.month,
        sessionState.monthStartDay,
        sessionState.maskAmounts,
        sessionState.quickSavedNonce,
    ) { month, startDay, mask, nonce ->
        HomePrefsSnapshot(month, startDay, mask, nonce)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        coreStreamsFlow,
        prefsFlow,
        monthSnapshotFlow,
        weekEntriesFlow,
        budgetAndRecurringFlow,
    ) { core, prefs, monthSnapshot, weekEntries, extras ->
        val matchingSnapshot = monthSnapshot?.takeIf {
            it.ledgerId == core.selectedLedger?.id && it.month == prefs.month
        }
        HomeUiState(
            ready = core.ready,
            ledgers = core.ledgers,
            selectedLedger = core.selectedLedger,
            month = prefs.month,
            monthStartDay = prefs.monthStartDay,
            maskAmounts = prefs.maskAmounts,
            categories = core.categories,
            accounts = core.accounts,
            monthEntriesLoaded = matchingSnapshot != null,
            totals = matchingSnapshot?.totals ?: MonthTotals(),
            monthEntries = matchingSnapshot?.entries.orEmpty(),
            weekEntries = weekEntries,
            monthlyBudgetMinor = extras.monthlyBudgetMinor,
            budgetExcludedIds = extras.budgetExcludedIds,
            upcoming = extras.upcoming,
            quickSavedNonce = prefs.quickSavedNonce,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun selectLedger(id: String) = sessionState.selectLedger(id)

    fun createLedger(name: String) {
        viewModelScope.launch {
            suspendRunCatching { ledgerRepository.createLedger(name) }
                .onSuccess { ledger ->
                    sessionState.selectLedger(ledger.id)
                    sessionState.emitMessage("已新建账本「${ledger.name}」")
                }
                .onFailure { sessionState.emitMessage(it.message ?: "新建账本失败") }
        }
    }

    fun previousMonth() = sessionState.previousMonth()

    fun nextMonth() = sessionState.nextMonth()

    fun goToMonth(month: YearMonth) = sessionState.goToMonth(month)

    fun goToCurrentMonth() = sessionState.goToCurrentMonth()

    fun setMaskAmounts(mask: Boolean) = sessionState.setMaskAmounts(mask)

    fun deleteEntry(entryId: String) {
        viewModelScope.launch {
            suspendRunCatching { entryRepository.deleteEntry(entryId) }
                .onSuccess { groupKey ->
                    sessionState.notifyDataMutated()
                    if (groupKey == null) {
                        sessionState.emitMessage("已删除")
                    } else {
                        sessionState.emitTrashUndoPrompt(TrashUndoPrompt(listOf(groupKey), "已移入回收站 1 笔"))
                    }
                }
                .onFailure { sessionState.emitMessage(it.message ?: "删除失败") }
        }
    }

    fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun elapsedDaysInMonth(month: YearMonth, startDay: Int, today: LocalDate = LocalDate.now()): Int {
        val (start, endInclusive) = BillingCycle.monthRange(month, startDay)
        val end = when {
            !today.isBefore(start) && !today.isAfter(endInclusive) -> today
            today.isAfter(endInclusive) -> endInclusive
            else -> start
        }
        return ChronoUnit.DAYS.between(start, end).toInt() + 1
    }
}
