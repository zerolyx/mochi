package com.mochi.ledger.feature.billimport

import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.ImportBatchEntity

data class ImportUiState(
    val selectedLedgerId: String? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val batches: List<ImportBatchEntity> = emptyList(),
)
