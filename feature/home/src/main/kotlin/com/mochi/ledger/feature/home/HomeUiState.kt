package com.mochi.ledger.feature.home

import androidx.compose.runtime.Immutable
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.data.MonthTotals
import com.mochi.ledger.data.UpcomingBill
import com.mochi.ledger.domain.QuickDraft
import java.time.YearMonth

@Immutable
data class HomeUiState(
    val ready: Boolean = false,
    val ledgers: List<LedgerEntity> = emptyList(),
    val selectedLedger: LedgerEntity? = null,
    val month: YearMonth = YearMonth.now(),
    val monthStartDay: Int = 1,
    val maskAmounts: Boolean = false,
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val monthEntriesLoaded: Boolean = false,
    val totals: MonthTotals = MonthTotals(),
    val monthEntries: List<EntryEntity> = emptyList(),
    val weekEntries: List<EntryEntity> = emptyList(),
    val monthlyBudgetMinor: Long? = null,
    val budgetExcludedIds: Set<String> = emptySet(),
    val upcoming: List<UpcomingBill> = emptyList(),
    val quickSavedNonce: Int = 0,
)

@Immutable
data class HomeCallbacks(
    val onRecord: () -> Unit,
    val onOpenBills: () -> Unit,
    val onOpenSearch: () -> Unit = onOpenBills,
    val onOpenEntryDraft: (QuickDraft, Boolean) -> Unit,
    val onOpenDetail: (String) -> Unit,
    val onEditEntry: (String) -> Unit = onOpenDetail,
    val onDuplicateEntry: (EntryEntity) -> Unit = {},
    val onOpenLedgerManager: () -> Unit,
    val onOpenRecurring: () -> Unit,
    val onOpenImport: () -> Unit,
    val onOpenStats: () -> Unit,
    val onOpenBudget: () -> Unit = {},
)
