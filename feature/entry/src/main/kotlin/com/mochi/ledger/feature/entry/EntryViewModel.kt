package com.mochi.ledger.feature.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryFormSaveStatus
import com.mochi.ledger.data.EntryFormTransfer
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.EntryUndoPrompt
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.data.TrashUndoPrompt
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.suspendRunCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class EntryCatalogStreams(
    val selectedLedgerId: String?,
    val categories: List<com.mochi.ledger.data.CategoryEntity>,
    val accounts: List<com.mochi.ledger.data.AccountWithBalance>,
    val tags: List<TagEntity>,
    val recentEntries: List<EntryEntity>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EntryViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val planningRepository: PlanningRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    private val _saveStatuses = MutableStateFlow<Map<String, EntryFormSaveStatus>>(emptyMap())

    private val tagsFlow = sessionState.selectedLedgerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else ledgerRepository.observeTags(id)
    }

    private val recentFlow = sessionState.selectedLedgerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else entryRepository.observeRecentEntries(listOf(id), 5)
    }

    private val catalogFlow = combine(
        sessionState.selectedLedgerId,
        ledgerRepository.observeCategories(),
        accountRepository.observeAccounts(),
        tagsFlow,
        recentFlow,
    ) { ledgerId, categories, accounts, tags, recent ->
        EntryCatalogStreams(ledgerId, categories, accounts, tags, recent)
    }

    val uiState: StateFlow<EntryUiState> = combine(
        catalogFlow,
        sessionState.continuousEntry,
        _saveStatuses,
    ) { catalog, continuous, statuses ->
        EntryUiState(
            selectedLedgerId = catalog.selectedLedgerId,
            categories = catalog.categories,
            accounts = catalog.accounts,
            tags = catalog.tags,
            recentEntries = catalog.recentEntries,
            continuousEntry = continuous,
            saveStatuses = statuses,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = EntryUiState(
            selectedLedgerId = sessionState.selectedLedgerId.value,
            continuousEntry = sessionState.continuousEntry.value,
        ),
    )

    suspend fun loadEditingBundle(editingId: String): EntryEditingBundle {
        val entry = suspendRunCatching { entryRepository.entry(editingId) }.getOrNull()
        val tagIds = if (entry == null) emptyList() else {
            suspendRunCatching { ledgerRepository.entryTagIds(editingId) }.getOrDefault(emptyList())
        }
        return EntryEditingBundle(entry = entry, tagIds = tagIds, loaded = true)
    }

    fun submitEntryFormSave(
        operationId: String,
        draft: NewEntry,
        editingEntryId: String? = null,
        undoDraft: QuickDraft? = null,
        transfer: EntryFormTransfer? = null,
        excludeFromBudget: Boolean = false,
        attachments: List<Triple<String, String, ByteArray>> = emptyList(),
    ) {
        if (_saveStatuses.value.containsKey(operationId)) return
        updateSaveStatus(operationId, EntryFormSaveStatus(inProgress = true))
        viewModelScope.launch {
            val result: Result<Any?> = suspendRunCatching {
                val resolvedDraft = resolveDraftTags(draft, transfer != null, excludeFromBudget)
                val saved = persistDraft(resolvedDraft, editingEntryId, undoDraft, transfer)
                attachReceiptsIfNeeded(editingEntryId ?: (saved as? String), attachments)
                saved
            }
            updateSaveStatus(
                operationId,
                EntryFormSaveStatus(
                    inProgress = false,
                    succeeded = result.isSuccess,
                    message = result.exceptionOrNull()?.message,
                ),
            )
        }
    }

    private suspend fun resolveDraftTags(
        draft: NewEntry,
        isTransfer: Boolean,
        excludeFromBudget: Boolean,
    ): NewEntry {
        if (isTransfer) return draft
        val existingExcludeId = planningRepository.excludeBudgetTagIdOrNull(draft.ledgerId)
        val baseTags = if (existingExcludeId != null) {
            draft.tagIds.filterNot { it == existingExcludeId }
        } else {
            draft.tagIds
        }
        val finalTags = if (excludeFromBudget && draft.type == EntryType.EXPENSE) {
            val excludeId = existingExcludeId ?: planningRepository.ensureExcludeBudgetTagId(draft.ledgerId)
            (baseTags + excludeId).distinct()
        } else {
            baseTags
        }
        return draft.copy(tagIds = finalTags)
    }

    private suspend fun persistDraft(
        draft: NewEntry,
        editingEntryId: String?,
        undoDraft: QuickDraft?,
        transfer: EntryFormTransfer?,
    ): Any? = when {
        transfer != null -> {
            val id = entryRepository.addTransfer(
                ledgerId = draft.ledgerId,
                fromAccountId = transfer.fromAccountId,
                toAccountId = transfer.toAccountId,
                amountMinor = draft.amountMinor,
                occurredAt = draft.occurredAt,
                note = draft.note,
                feeMinor = transfer.feeMinor,
                counterAmountMinor = draft.counterAmountMinor,
                counterOriginalAmountMinor = draft.counterOriginalAmountMinor,
                counterRateMicros = draft.counterRateMicros,
            )
            sessionState.notifyDataMutated()
            sessionState.emitMessage("已转账")
            id
        }
        editingEntryId != null -> {
            entryRepository.updateEntry(editingEntryId, draft)
            sessionState.notifyDataMutated()
            sessionState.emitMessage("已保存")
            editingEntryId
        }
        else -> {
            val id = entryRepository.addEntry(draft)
            sessionState.notifyDataMutated()
            if (undoDraft != null) {
                sessionState.emitUndoPrompt(
                    EntryUndoPrompt(
                        entryId = id,
                        message = "已记 ${Money.formatMinor(draft.amountMinor)}",
                        draft = undoDraft,
                    ),
                )
            } else {
                sessionState.emitMessage("已记")
            }
            id
        }
    }

    private suspend fun attachReceiptsIfNeeded(
        entryId: String?,
        attachments: List<Triple<String, String, ByteArray>>,
    ) {
        if (attachments.isEmpty() || entryId.isNullOrBlank()) return
        attachments.forEach { (fileName, mime, bytes) ->
            entryRepository.addAttachment(entryId, fileName, mime, bytes)
        }
    }

    fun acknowledgeEntryFormSave(operationId: String) {
        _saveStatuses.update { it - operationId }
    }

    private fun updateSaveStatus(operationId: String, status: EntryFormSaveStatus) {
        _saveStatuses.update { current ->
            val next = current + (operationId to status)
            val running = next.filterValues { it.inProgress }
            val completed = next.entries.filterNot { it.value.inProgress }.takeLast(12).associate { it.toPair() }
            running + completed
        }
    }

    fun rememberLastAccount(accountId: String?) = sessionState.rememberLastAccount(accountId)

    fun markQuickSaved() = sessionState.markQuickSaved()

    suspend fun defaultAccountFor(categoryId: String?, type: String): String? {
        val ledgerId = sessionState.selectedLedgerId.value ?: return null
        if (type == EntryType.TRANSFER) return null
        val state = uiState.value
        val allowed = state.accounts.asSequence()
            .map { it.account }
            .filter { !it.archived }
            .filter { type != EntryType.INCOME || it.type == AccountType.ASSET }
            .toList()
        if (allowed.isEmpty()) return null
        val byCategory = recentCategoryAccountId(ledgerId, categoryId, type, state.categories)
        val candidates = listOf(sessionState.defaultAccountId.value, byCategory, sessionState.lastAccountId())
        val allowedIds = allowed.mapTo(mutableSetOf()) { it.id }
        return candidates.firstOrNull { it != null && it in allowedIds }
            ?: allowed.firstOrNull { it.type == AccountType.ASSET }?.id
            ?: allowed.first().id
    }

    private suspend fun recentCategoryAccountId(
        ledgerId: String,
        categoryId: String?,
        type: String,
        categories: List<CategoryEntity>,
    ): String? {
        val recent = suspendRunCatching { entryRepository.recentEntries(listOf(ledgerId), limit = 40) }
            .getOrDefault(emptyList())
        val parentId = categories.firstOrNull { it.id == categoryId }?.parentId
        val categoryGroup = categories.filter { category ->
            category.id == categoryId ||
                category.parentId == parentId ||
                category.id == parentId ||
                (parentId == null && category.parentId == categoryId)
        }.mapTo(mutableSetOf()) { it.id }
        return recent.firstOrNull {
            it.type == type && it.categoryId in categoryGroup && it.primaryAccountId != null
        }?.primaryAccountId
    }

    suspend fun merchantSuggestions(): List<String> =
        sessionState.selectedLedgerId.value?.let { entryRepository.merchantSuggestions(it) }.orEmpty()

    suspend fun noteSuggestions(): List<String> =
        sessionState.selectedLedgerId.value?.let { entryRepository.noteSuggestions(it) }.orEmpty()

    suspend fun lastEntryForMerchant(merchant: String): EntryEntity? =
        sessionState.selectedLedgerId.value?.let { entryRepository.lastEntryForMerchant(it, merchant) }

    suspend fun recentEntriesForRecall(limit: Int = 150): List<EntryEntity> =
        sessionState.selectedLedgerId.value?.let { entryRepository.recentEntries(listOf(it), limit) }.orEmpty()

    suspend fun refundableExpenses(limit: Int = 30): List<EntryEntity> =
        sessionState.selectedLedgerId.value?.let {
            suspendRunCatching { entryRepository.refundableExpenses(it, limit) }.getOrDefault(emptyList())
        }.orEmpty()

    suspend fun createTag(name: String): Result<TagEntity> = suspendRunCatching {
        val ledgerId = sessionState.selectedLedgerId.value ?: error("请先选择账本")
        ledgerRepository.createTag(ledgerId, name)
    }.onSuccess { sessionState.invalidateStats() }
        .onFailure { sessionState.emitMessage(it.message ?: "创建标签失败") }

    suspend fun deleteEntry(entryId: String): Result<Unit> = suspendRunCatching {
        val groupKey = entryRepository.deleteEntry(entryId)
        sessionState.notifyDataMutated()
        if (groupKey == null) {
            sessionState.emitMessage("已删除")
        } else {
            sessionState.emitTrashUndoPrompt(TrashUndoPrompt(listOf(groupKey), "已移入回收站 1 笔"))
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "删除失败") }
}
