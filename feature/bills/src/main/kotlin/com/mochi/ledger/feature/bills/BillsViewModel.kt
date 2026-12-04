package com.mochi.ledger.feature.bills

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.CsvExporter
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.ImportRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.MonthEntriesSnapshot
import com.mochi.ledger.data.MonthTotals
import com.mochi.ledger.data.TrashUndoPrompt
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
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

private data class BillsMonthBounds(
    val ledgerId: String?,
    val month: YearMonth,
    val startDay: Int,
    val startMillis: Long,
    val endExclusiveMillis: Long,
)

private data class BillsCoreCatalogs(
    val ledgers: List<com.mochi.ledger.data.LedgerEntity>,
    val selectedLedger: com.mochi.ledger.data.LedgerEntity?,
    val categories: List<com.mochi.ledger.data.CategoryEntity>,
    val accounts: List<com.mochi.ledger.data.AccountWithBalance>,
    val tags: List<com.mochi.ledger.data.TagEntity>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BillsViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val importRepository: ImportRepository?,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    constructor(
        ledgerRepository: LedgerRepository,
        accountRepository: AccountRepository,
        entryRepository: EntryRepository,
        sessionState: MochiSessionState,
    ) : this(ledgerRepository, accountRepository, entryRepository, null, sessionState)

    private val zone = ZoneId.systemDefault()

    private val ledgersFlow = ledgerRepository.observeLedgers()
    private val selectedLedgerFlow = combine(ledgersFlow, sessionState.selectedLedgerId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }
    private val tagsFlow = sessionState.selectedLedgerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else ledgerRepository.observeTags(id)
    }
    private val importBatchesFlow: Flow<List<ImportBatchEntity>> = sessionState.selectedLedgerId.flatMapLatest { id ->
        val repo = importRepository
        if (id == null || repo == null) flowOf(emptyList()) else repo.observeImportBatches(id)
    }

    private val monthBounds: Flow<BillsMonthBounds> =
        combine(sessionState.selectedLedgerId, sessionState.month, sessionState.monthStartDay) { id, month, day ->
            val (start, endInclusive) = BillingCycle.monthRange(month, day)
            BillsMonthBounds(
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

    private val coreCatalogsFlow: Flow<BillsCoreCatalogs> = combine(
        ledgersFlow,
        selectedLedgerFlow,
        ledgerRepository.observeCategories(),
        accountRepository.observeAccounts(),
        tagsFlow,
    ) { ledgers, selectedLedger, categories, accounts, tags ->
        BillsCoreCatalogs(ledgers, selectedLedger, categories, accounts, tags)
    }

    val uiState: StateFlow<BillsUiState> = combine(
        coreCatalogsFlow,
        importBatchesFlow,
        monthSnapshotFlow,
        combine(
            sessionState.month,
            sessionState.monthStartDay,
            sessionState.weekStartMonday,
            sessionState.ready,
        ) { month, startDay, weekMonday, ready -> arrayOf(month, startDay, weekMonday, ready) },
    ) { catalogs, batches, snapshot, prefs ->
        BillsUiState(
            ledgers = catalogs.ledgers,
            selectedLedger = catalogs.selectedLedger,
            categories = catalogs.categories,
            accounts = catalogs.accounts,
            tags = catalogs.tags,
            importBatches = batches,
            monthEntriesSnapshot = snapshot,
            month = prefs[0] as YearMonth,
            monthStartDay = prefs[1] as Int,
            weekStartMonday = prefs[2] as Boolean,
            ready = prefs[3] as Boolean,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BillsUiState())

    fun previousMonth() = sessionState.previousMonth()
    fun nextMonth() = sessionState.nextMonth()
    fun goToMonth(target: YearMonth) = sessionState.goToMonth(target)
    fun goToCurrentMonth() = sessionState.goToCurrentMonth()

    fun entryWindow(limit: Int): Flow<List<EntryEntity>> = monthBounds.flatMapLatest { bounds ->
        val id = bounds.ledgerId ?: return@flatMapLatest flowOf(emptyList())
        entryRepository.observeEntriesPage(listOf(id), bounds.startMillis, bounds.endExclusiveMillis, limit)
    }

    fun billsEntries(
        filter: BillsFilter,
        importBatchId: String? = null,
    ): Flow<List<EntryEntity>> = monthBounds.flatMapLatest { bounds ->
        val ledgerId = bounds.ledgerId ?: return@flatMapLatest flowOf(emptyList())
        val start = when {
            filter.startDate != null -> filter.startDate.atStartOfDay(zone).toInstant().toEpochMilli()
            filter.allTime || importBatchId != null -> 0L
            else -> bounds.startMillis
        }
        val end = when {
            filter.endDate != null -> filter.endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            filter.allTime || importBatchId != null -> Long.MAX_VALUE
            else -> bounds.endExclusiveMillis
        }
        entryRepository.observeEntrySearch(
            ledgerIds = listOf(ledgerId),
            start = start,
            endExclusive = end,
            type = filter.type,
            categoryId = filter.categoryId,
            accountId = filter.accountId,
            source = filter.source,
            minMinor = filter.amountMinMinor,
            maxMinor = filter.amountMaxMinor,
            tagId = filter.tagId,
            query = filter.query.trim(),
            importBatchId = importBatchId,
        )
    }

    fun billsRefunds(
        allTime: Boolean = false,
        customStart: LocalDate? = null,
        customEnd: LocalDate? = null,
    ): Flow<List<EntryEntity>> = monthBounds.flatMapLatest { bounds ->
        val ledgerId = bounds.ledgerId ?: return@flatMapLatest flowOf(emptyList())
        val start = when {
            customStart != null -> customStart.atStartOfDay(zone).toInstant().toEpochMilli()
            allTime -> 0L
            else -> bounds.startMillis
        }
        val end = when {
            customEnd != null -> customEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            allTime -> Long.MAX_VALUE
            else -> bounds.endExclusiveMillis
        }
        entryRepository.observeEntrySearch(
            ledgerIds = listOf(ledgerId),
            start = start,
            endExclusive = end,
            type = EntryType.REFUND,
            categoryId = null,
            accountId = null,
            source = null,
            minMinor = null,
            maxMinor = null,
            tagId = null,
            query = "",
        )
    }

    suspend fun exportCurrentMonthCsv(): String? {
        val ledgerId = sessionState.selectedLedgerId.value ?: return null
        val (start, end) = BillingCycle.monthRange(sessionState.month.value, sessionState.monthStartDay.value)
        val entries = entryRepository.entriesBetween(
            listOf(ledgerId),
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        return exportEntriesCsv(entries)
    }

    suspend fun exportEntriesCsv(entries: List<EntryEntity>): String? {
        if (entries.isEmpty()) return null
        return CsvExporter.entries(
            entries = entries,
            categories = ledgerRepository.categoriesNow().associateBy { it.id },
            accounts = accountRepository.accountsNow().associateBy { it.id },
            tags = ledgerRepository.entryTagNames(),
        )
    }

    suspend fun deleteEntry(entryId: String): Result<Unit> = suspendRunCatching {
        val groupKey = entryRepository.deleteEntry(entryId)
        sessionState.invalidateStats()
        sessionState.notifyDataMutated()
        if (groupKey == null) {
            sessionState.emitMessage("已删除")
        } else {
            sessionState.emitTrashUndoPrompt(TrashUndoPrompt(listOf(groupKey), "已移入回收站 1 笔"))
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "删除失败") }

    suspend fun batchSetCategory(ids: Collection<String>, categoryId: String): Result<MochiRepository.BatchOutcome> =
        suspendRunCatching {
            entryRepository.batchSetCategory(ids, categoryId).also {
                sessionState.invalidateStats()
                sessionState.notifyDataMutated()
            }
        }.onSuccess { sessionState.emitMessage(it.message) }
            .onFailure { sessionState.emitMessage(it.message ?: "批量改分类失败") }

    suspend fun batchDelete(ids: Collection<String>): Result<MochiRepository.BatchOutcome> =
        suspendRunCatching {
            entryRepository.batchDelete(ids).also {
                sessionState.invalidateStats()
                sessionState.notifyDataMutated()
            }
        }.onSuccess { outcome ->
            if (outcome.groupKeys.isEmpty()) {
                sessionState.emitMessage(outcome.message)
            } else {
                val msg = if (outcome.skipped == 0) {
                    "已移入回收站 ${outcome.changed} 笔"
                } else {
                    "已移入回收站 ${outcome.changed} 笔 · 保留 ${outcome.skipped} 笔"
                }
                sessionState.emitTrashUndoPrompt(TrashUndoPrompt(outcome.groupKeys, msg))
            }
        }.onFailure { sessionState.emitMessage(it.message ?: "批量删除失败") }

    suspend fun batchCorrect(
        ids: Collection<String>,
        accountId: String?,
        occurredAt: Long?,
        merchant: String?,
        note: String?,
    ): Result<MochiRepository.BatchCorrectionOutcome> = suspendRunCatching {
        entryRepository.batchCorrect(ids, accountId, occurredAt, merchant, note).also {
            sessionState.invalidateStats()
            sessionState.notifyDataMutated()
        }
    }.onSuccess { sessionState.emitMessage("已改 ${it.changed} 笔，跳过 ${it.skipped} 笔") }
        .onFailure { sessionState.emitMessage(it.message ?: "批量修正失败") }

    suspend fun changeTags(entryIds: Collection<String>, tagIds: Collection<String>, add: Boolean): Result<Unit> =
        suspendRunCatching {
            ledgerRepository.changeTagsForEntries(entryIds, tagIds, add)
            sessionState.invalidateStats()
            sessionState.notifyDataMutated()
        }.onSuccess { sessionState.emitMessage("已更新标签") }
            .onFailure { sessionState.emitMessage(it.message ?: "更新标签失败") }
}
