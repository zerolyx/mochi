package com.mochi.ledger.feature.bills

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@Immutable
data class BillDrillUiState(
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val selectedLedgerId: String? = null,
)

@HiltViewModel
class BillDrillViewModel @Inject constructor(
    ledgerRepository: LedgerRepository,
    accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()

    val uiState: StateFlow<BillDrillUiState> = combine(
        ledgerRepository.observeCategories(),
        accountRepository.observeAccounts(),
        sessionState.selectedLedgerId,
    ) { categories, accounts, ledgerId ->
        BillDrillUiState(categories = categories, accounts = accounts, selectedLedgerId = ledgerId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BillDrillUiState())

    suspend fun entriesForRange(
        start: LocalDate,
        endInclusive: LocalDate,
        ledgerId: String? = sessionState.selectedLedgerId.value,
    ): List<EntryEntity> {
        val id = ledgerId ?: return emptyList()
        return entryRepository.entriesBetween(
            listOf(id),
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    fun currentLedgerId(): String? = sessionState.selectedLedgerId.value
}
