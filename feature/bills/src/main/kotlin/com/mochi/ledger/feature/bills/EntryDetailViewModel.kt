package com.mochi.ledger.feature.bills

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryAttachmentEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.data.TrashUndoPrompt
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.suspendRunCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@Immutable
data class EntryDetailUiState(
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val selectedLedgerId: String? = null,
)

@Immutable
data class EntryDetailBundle(
    val entry: EntryEntity? = null,
    val tagIds: List<String> = emptyList(),
    val linked: List<EntryEntity> = emptyList(),
    val original: EntryEntity? = null,
    val attachments: List<EntryAttachmentEntity> = emptyList(),
)

@Immutable
data class EntryDetailCallbacks(
    val onBack: () -> Unit,
    val onEdit: (String) -> Unit,
    val onDuplicate: (EntryEntity) -> Unit = {},
    val onOpenEntry: (String) -> Unit,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EntryDetailViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val planningRepository: PlanningRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    private val tagsFlow = sessionState.selectedLedgerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else ledgerRepository.observeTags(id)
    }

    val uiState: StateFlow<EntryDetailUiState> = combine(
        ledgerRepository.observeCategories(),
        accountRepository.observeAccounts(),
        tagsFlow,
        sessionState.selectedLedgerId,
    ) { categories, accounts, tags, ledgerId ->
        EntryDetailUiState(categories = categories, accounts = accounts, tags = tags, selectedLedgerId = ledgerId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EntryDetailUiState())

    suspend fun loadDetailBundle(entryId: String): EntryDetailBundle {
        val loaded = entryRepository.entry(entryId) ?: return EntryDetailBundle()
        val tagIds = ledgerRepository.entryTagIds(entryId)
        val linked = entryRepository.linkedEntries(entryId)
        val original = loaded.linkedEntryId?.let { entryRepository.entry(it) }?.takeIf { it.ledgerId == loaded.ledgerId }
        val attachments = suspendRunCatching { entryRepository.attachments(entryId) }.getOrDefault(emptyList())
        return EntryDetailBundle(loaded, tagIds, linked, original, attachments)
    }

    suspend fun attachments(entryId: String): List<EntryAttachmentEntity> = entryRepository.attachments(entryId)

    suspend fun addAttachment(
        entryId: String,
        fileName: String,
        mime: String,
        bytes: ByteArray,
    ): Result<EntryAttachmentEntity> = suspendRunCatching {
        entryRepository.addAttachment(entryId, fileName, mime, bytes).also { sessionState.notifyDataMutated() }
    }.onSuccess { sessionState.emitMessage("已添加小票图片") }
        .onFailure { sessionState.emitMessage(it.message ?: "添加附件失败") }

    suspend fun deleteAttachment(entryId: String, attachmentId: String): Result<Unit> = suspendRunCatching {
        entryRepository.deleteAttachment(entryId, attachmentId)
        sessionState.notifyDataMutated()
    }.onFailure { sessionState.emitMessage(it.message ?: "移除附件失败") }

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

    suspend fun addEntry(draft: NewEntry): Result<String> = suspendRunCatching {
        entryRepository.addEntry(draft).also {
            sessionState.invalidateStats()
            sessionState.notifyDataMutated()
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "保存失败") }

    suspend fun createReimbursement(
        originalEntryId: String,
        title: String,
        amountMinor: Long,
        targetAccountId: String? = null,
    ): Result<String> = suspendRunCatching {
        val ledgerId = sessionState.selectedLedgerId.value ?: error("请先选择账本")
        planningRepository.createReimbursement(ledgerId, originalEntryId, title, amountMinor, targetAccountId).id.also {
            sessionState.invalidateStats()
            sessionState.notifyDataMutated()
        }
    }.onSuccess { sessionState.emitMessage("报销已挂账，等待到账") }
        .onFailure { sessionState.emitMessage(it.message ?: "创建报销失败") }

    suspend fun emitMessage(message: String) = sessionState.emitMessage(message)
}
