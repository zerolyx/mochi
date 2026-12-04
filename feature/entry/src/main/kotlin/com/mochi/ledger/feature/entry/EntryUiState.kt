package com.mochi.ledger.feature.entry

import androidx.compose.runtime.Immutable
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryFormSaveStatus
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.domain.QuickDraft

@Immutable
data class EntryUiState(
    val selectedLedgerId: String? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val recentEntries: List<EntryEntity> = emptyList(),
    val continuousEntry: Boolean = false,
    val saveStatuses: Map<String, EntryFormSaveStatus> = emptyMap(),
)

@Immutable
data class EntryCallbacks(
    val onUndo: () -> Unit = {},
    val onDismissUndo: () -> Unit = {},
    val onClose: () -> Unit,
    val onSaved: () -> Unit,
)

@Immutable
data class EntryEditingBundle(
    val entry: EntryEntity? = null,
    val tagIds: List<String> = emptyList(),
    val loaded: Boolean = false,
)

@Immutable
data class EntryRouteInput(
    val editingId: String? = null,
    val initialDraft: QuickDraft? = null,
    val fromQuickInput: Boolean = false,
    val undoMessage: String? = null,
)
