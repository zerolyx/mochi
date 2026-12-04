package com.mochi.ledger.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryUndoPrompt
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.TrashUndoPrompt
import com.mochi.ledger.domain.suspendRunCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_TIMEOUT_MS = 5_000L

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val ledgerRepository: LedgerRepository,
    accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {

    val themeMode: StateFlow<Int> = sessionState.themeMode
    val ready: StateFlow<Boolean> = sessionState.ready
    val appLock: StateFlow<Boolean> = sessionState.appLock
    val sessionUnlocked: StateFlow<Boolean> = sessionState.sessionUnlocked
    val maskAmounts: StateFlow<Boolean> = sessionState.maskAmounts
    val messages = sessionState.messages
    val undoPrompts = sessionState.undoPrompts
    val trashUndoPrompts = sessionState.trashUndoPrompts

    val accounts: StateFlow<List<AccountWithBalance>> = accountRepository.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = sessionState.selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else ledgerRepository.observeCategories() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    init {
        viewModelScope.launch {
            suspendRunCatching { ledgerRepository.ensureSeed() }
                .onFailure { sessionState.emitMessage(it.message ?: "初始化账本失败") }
            val list = suspendRunCatching { ledgerRepository.ledgersNow() }.getOrDefault(emptyList())
            val saved = sessionState.savedLedgerId()
            val resolved = saved?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
            sessionState.markReady(resolved)
        }
    }

    fun unlockSession() {
        sessionState.unlockSession()
    }

    fun lockSession() {
        sessionState.lockSession()
    }

    suspend fun undoEntry(prompt: EntryUndoPrompt): Result<Unit> = suspendRunCatching {
        entryRepository.deleteEntry(prompt.entryId)
        sessionState.invalidateStats()
        sessionState.notifyDataMutated()
        sessionState.emitMessage("已撤销")
    }.onFailure { sessionState.emitMessage(it.message ?: "撤销失败") }

    suspend fun undoTrash(prompt: TrashUndoPrompt): Result<Unit> {
        var restored = 0
        var failed = 0
        prompt.groupKeys.forEach { key ->
            suspendRunCatching { entryRepository.restoreTrashGroup(key) }
                .onSuccess { restored++ }
                .onFailure { failed++ }
        }
        sessionState.invalidateStats()
        sessionState.notifyDataMutated()
        val msg = if (failed == 0) {
            "已撤销删除"
        } else {
            "已恢复 $restored 组，$failed 组仍在回收站，可去回收站手动恢复"
        }
        sessionState.emitMessage(msg)
        return Result.success(Unit)
    }
}
