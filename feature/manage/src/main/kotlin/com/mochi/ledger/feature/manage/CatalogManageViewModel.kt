package com.mochi.ledger.feature.manage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.TagEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CatalogManageViewModel @Inject constructor(
    private val ledgerRepo: LedgerRepository,
    accountRepo: AccountRepository,
    private val entryRepo: EntryRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {

    val ledgers: StateFlow<List<LedgerEntity>> = ledgerRepo.observeLedgers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val archivedLedgers: StateFlow<List<LedgerEntity>> = ledgerRepo.observeAllLedgers()
        .map { list -> list.filter { it.archived } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedLedgerId: StateFlow<String?> = sessionState.selectedLedgerId

    val selectedLedger: StateFlow<LedgerEntity?> =
        combine(ledgers, selectedLedgerId) { list, id ->
            list.firstOrNull { it.id == id } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<List<CategoryEntity>> = ledgerRepo.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tags: StateFlow<List<TagEntity>> = selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else ledgerRepo.observeTags(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<AccountWithBalance>> = accountRepo.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectLedger(id: String) = sessionState.selectLedger(id)

    fun createLedger(name: String, onDone: (Result<LedgerEntity>) -> Unit = {}) {
        viewModelScope.launch {
            val result = suspendRunCatching { ledgerRepo.createLedger(name) }
            result.onSuccess {
                sessionState.selectLedger(it.id)
                sessionState.emitMessage("已新建账本「${it.name}」")
            }.onFailure {
                sessionState.emitMessage(it.message ?: "新建账本失败")
            }
            onDone(result)
        }
    }

    fun renameLedger(id: String, name: String) {
        viewModelScope.launch {
            suspendRunCatching { ledgerRepo.renameLedger(id, name) }
                .onSuccess { sessionState.emitMessage("账本已改名") }
                .onFailure { sessionState.emitMessage(it.message ?: "改名失败") }
        }
    }

    fun archiveLedger(id: String) {
        viewModelScope.launch {
            suspendRunCatching { ledgerRepo.archiveLedger(id) }
                .onSuccess {
                    if (selectedLedgerId.value == id) {
                        val fallback = ledgers.value.firstOrNull { it.id != id }?.id
                        if (fallback != null) {
                            sessionState.selectLedger(fallback)
                        } else {
                            sessionState.setSelectedLedgerIdInMemory(null)
                        }
                    }
                    sessionState.emitMessage("账本已归档，流水仍保留")
                }.onFailure {
                    sessionState.emitMessage(it.message ?: "归档失败")
                }
        }
    }

    fun restoreLedger(id: String) {
        viewModelScope.launch {
            suspendRunCatching { ledgerRepo.restoreLedger(id) }
                .onSuccess { sessionState.emitMessage("账本已恢复") }
                .onFailure { sessionState.emitMessage(it.message ?: "恢复失败") }
        }
    }

    suspend fun ledgerEntryCount(id: String): Int = entryRepo.ledgerEntryCount(id)

    suspend fun createCategory(
        parentId: String?,
        entryType: String,
        name: String,
        iconKey: String? = null,
    ): Result<CategoryEntity> = suspendRunCatching {
        ledgerRepo.createCategory(parentId, entryType, name, iconKey)
    }.onSuccess { sessionState.emitMessage("分类已添加") }
        .onFailure { sessionState.emitMessage(it.message ?: "添加分类失败") }

    suspend fun updateCategory(id: String, name: String, iconKey: String?): Result<Unit> = suspendRunCatching {
        ledgerRepo.updateCategory(id, name, iconKey)
    }.onSuccess { sessionState.emitMessage("分类已更新") }
        .onFailure { sessionState.emitMessage(it.message ?: "更新分类失败") }

    suspend fun mergeCategory(sourceId: String, targetId: String): Result<Pair<Int, Int>> = suspendRunCatching {
        ledgerRepo.mergeCategory(sourceId, targetId)
    }.onSuccess {
        sessionState.invalidateStats()
        sessionState.emitMessage("已合并 ${it.first} 笔流水")
    }.onFailure { sessionState.emitMessage(it.message ?: "合并失败") }

    suspend fun countCategoryUsage(categoryId: String): Int =
        suspendRunCatching { entryRepo.countCategoryUsage(categoryId) }.getOrDefault(0)

    suspend fun archiveCategory(id: String): Result<Unit> = suspendRunCatching {
        ledgerRepo.archiveCategory(id)
    }.onSuccess { sessionState.emitMessage("分类已停用") }
        .onFailure { sessionState.emitMessage(it.message ?: "停用失败") }

    suspend fun restoreCategory(id: String): Result<Unit> = suspendRunCatching {
        ledgerRepo.restoreCategory(id)
    }.onSuccess { sessionState.emitMessage("分类已恢复") }
        .onFailure { sessionState.emitMessage(it.message ?: "恢复失败") }

    suspend fun moveCategory(id: String, direction: Int): Result<Unit> = suspendRunCatching {
        ledgerRepo.moveCategory(id, direction)
    }.onFailure { sessionState.emitMessage(it.message ?: "排序失败") }

    suspend fun tagUsage(id: String): Int = ledgerRepo.tagUsage(id)

    suspend fun createTag(name: String): Result<TagEntity> = suspendRunCatching {
        val ledgerId = selectedLedgerId.value ?: error("请先选择账本")
        ledgerRepo.createTag(ledgerId, name)
    }.onSuccess { sessionState.invalidateStats() }
        .onFailure { sessionState.emitMessage(it.message ?: "创建标签失败") }

    suspend fun renameTag(id: String, name: String): Result<Unit> = suspendRunCatching {
        ledgerRepo.renameTag(id, name)
        sessionState.invalidateStats()
        sessionState.emitMessage("标签已改名")
    }.onFailure { sessionState.emitMessage(it.message ?: "改名失败") }

    suspend fun mergeTag(sourceId: String, targetId: String): Result<Int> = suspendRunCatching {
        ledgerRepo.mergeTag(sourceId, targetId)
    }.onSuccess {
        sessionState.invalidateStats()
        sessionState.emitMessage("已合并 $it 笔流水")
    }.onFailure { sessionState.emitMessage(it.message ?: "合并失败") }

    suspend fun reorderTag(id: String, delta: Int): Result<Unit> = suspendRunCatching {
        ledgerRepo.reorderTag(id, delta)
    }.onFailure { sessionState.emitMessage(it.message ?: "排序失败") }

    suspend fun deleteTag(id: String): Result<Unit> = suspendRunCatching {
        ledgerRepo.deleteTag(id)
        sessionState.invalidateStats()
        sessionState.emitMessage("标签已删除")
    }.onFailure { sessionState.emitMessage(it.message ?: "删除标签失败") }

    suspend fun merchantSuggestions(): List<String> = selectedLedgerId.value?.let {
        suspendRunCatching { entryRepo.merchantSuggestions(it) }.getOrDefault(emptyList())
    }.orEmpty()

    suspend fun noteSuggestions(): List<String> = selectedLedgerId.value?.let {
        suspendRunCatching { entryRepo.noteSuggestions(it) }.getOrDefault(emptyList())
    }.orEmpty()
}
