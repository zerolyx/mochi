package com.mochi.ledger.feature.billimport

import androidx.compose.runtime.Immutable
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.ImportBatchEntity

@Immutable
data class ImportUiState(
    val selectedLedgerId: String? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val batches: List<ImportBatchEntity> = emptyList(),
)
