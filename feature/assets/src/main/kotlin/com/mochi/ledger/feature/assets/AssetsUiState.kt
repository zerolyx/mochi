package com.mochi.ledger.feature.assets

import androidx.compose.runtime.Immutable
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.LoanWithPaid

@Immutable
data class AssetsUiState(
    val selectedLedgerId: String? = null,
    val accounts: List<AccountWithBalance> = emptyList(),
    val loans: List<LoanWithPaid> = emptyList(),
    val assetTotalMinor: Long = 0L,
    val liabilityTotalMinor: Long = 0L,
    val netWorthMinor: Long = 0L,
    val statsRevision: Int = 0,
    val maskAmounts: Boolean = false,
)

@Immutable
data class AssetsCallbacks(
    val onOpenDetail: (String) -> Unit = {},
    val onOpenInstallments: () -> Unit = {},
    val onOpenLoans: () -> Unit = {},
    val onOpenSavings: () -> Unit = {},
)
