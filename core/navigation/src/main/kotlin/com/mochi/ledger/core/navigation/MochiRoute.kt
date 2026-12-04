package com.mochi.ledger.core.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe navigation routes replacing manual rememberSaveable string state in MochiApp.
 */
@Serializable
sealed interface MochiRoute {
    @Serializable data object Home : MochiRoute
    @Serializable data object Stats : MochiRoute
    @Serializable data object Assets : MochiRoute
    @Serializable data object Me : MochiRoute
    @Serializable data class MeSubpage(val destination: String) : MochiRoute
    @Serializable data class Bills(val batchId: String? = null, val autoFocusSearch: Boolean = false) : MochiRoute
    @Serializable data class BillDrill(val payloadJson: String) : MochiRoute
    @Serializable data class EntryDetail(val entryId: String) : MochiRoute
    @Serializable data class EntryEditor(
        val editingId: String? = null,
        val draftJson: String? = null,
        val fromQuickInput: Boolean = false,
    ) : MochiRoute

    @Serializable data object Import : MochiRoute
    @Serializable data object Ledgers : MochiRoute
    @Serializable data object Categories : MochiRoute
    @Serializable data object Tags : MochiRoute
    @Serializable data object Templates : MochiRoute
    @Serializable data object Budget : MochiRoute
    @Serializable data object Recurring : MochiRoute
    @Serializable data object Savings : MochiRoute
    @Serializable data object Loans : MochiRoute
    @Serializable data object Reimbursement : MochiRoute
    @Serializable data object Installments : MochiRoute
    @Serializable data object Backup : MochiRoute
    @Serializable data object Health : MochiRoute
    @Serializable data object Trash : MochiRoute
    @Serializable data object Memory : MochiRoute
    @Serializable data object Ocr : MochiRoute
    @Serializable data object Settings : MochiRoute
}
