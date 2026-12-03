package com.mochi.ledger.ui.import

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.bill.ImportPlan

/**
 * Keeps an in-progress import preview across Activity recreation without writing its draft to saved state.
 * A new process receives a fresh PICK session, so it can never restore into an empty preview/result page.
 */
class ImportSessionViewModel : ViewModel() {
    var stageName by mutableStateOf("PICK")
    var plan by mutableStateOf<ImportPlan?>(null)
    var rows by mutableStateOf<List<ImportRowEntity>>(emptyList())
    var result by mutableStateOf<MochiRepository.ImportCommitResult?>(null)
}
