package com.mochi.ledger.feature.manage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.core.datastore.MochiPreferencesDataSource
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.HealthRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.OperationLogEntity
import com.mochi.ledger.data.TrashEntryEntity
import com.mochi.ledger.data.backup.BackupPayload
import com.mochi.ledger.data.backup.LegacyBackupImporter
import com.mochi.ledger.data.backup.LegacyImportReport
import com.mochi.ledger.data.backup.MochiBackup
import com.mochi.ledger.data.backup.RestoreResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class DataAndSettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val databaseHolder: MochiDatabaseHolder,
    private val preferencesDataSource: MochiPreferencesDataSource,
    private val ledgerRepo: LedgerRepository,
    accountRepo: AccountRepository,
    private val entryRepo: EntryRepository,
    private val healthRepo: HealthRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {

    val externalBackupTree: StateFlow<String?> = preferencesDataSource.externalBackupTree
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val externalBackupStatus: StateFlow<String?> = preferencesDataSource.externalBackupStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val themeMode: StateFlow<Int> = sessionState.themeMode
    val showDecimals: StateFlow<Boolean> = sessionState.showDecimals
    val isoDates: StateFlow<Boolean> = sessionState.isoDates
    val maskAmounts: StateFlow<Boolean> = sessionState.maskAmounts
    val appLock: StateFlow<Boolean> = sessionState.appLock
    val monthStartDay: StateFlow<Int> = sessionState.monthStartDay
    val weekStartMonday: StateFlow<Boolean> = sessionState.weekStartMonday
    val defaultAccountId: StateFlow<String?> = sessionState.defaultAccountId
    val continuousEntry: StateFlow<Boolean> = sessionState.continuousEntry

    val accounts: StateFlow<List<AccountWithBalance>> = accountRepo.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = ledgerRepo.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun updateExternalBackupResult(treeUri: String, status: String) {
        preferencesDataSource.updateExternalBackupResult(treeUri, status)
    }

    suspend fun setExternalBackupStatus(status: String) {
        preferencesDataSource.setExternalBackupStatus(status)
    }

    fun exportBackup(passphrase: CharArray? = null): BackupPayload =
        MochiBackup.export(
            databaseHolder.database,
            passphrase = passphrase,
            context = appContext,
        )

    suspend fun restoreBackup(
        bytes: ByteArray,
        passphrase: CharArray? = null,
    ): Result<RestoreResult> = suspendRunCatching {
        withContext(Dispatchers.IO) {
            MochiBackup.restore(
                databaseHolder.database,
                String(bytes, Charsets.UTF_8),
                passphrase,
                appContext,
            )
        }
    }.onSuccess { result ->
        syncAfterDatabaseReplace()
        sessionState.emitMessage("备份已恢复：${result.tableCount} 张表 / ${result.rowCount} 行")
    }.onFailure {
        sessionState.emitMessage(it.message ?: "恢复失败，原账本未改变")
    }

    suspend fun importLegacyBackup(
        bytes: ByteArray,
        passphrase: CharArray? = null,
    ): Result<LegacyImportReport> = suspendRunCatching {
        withContext(Dispatchers.IO) {
            LegacyBackupImporter.import(
                databaseHolder.database,
                String(bytes, Charsets.UTF_8),
                passphrase,
            )
        }
    }.onSuccess { report ->
        syncAfterDatabaseReplace()
        sessionState.emitMessage("旧备份已导入：${report.tableCounts.values.sum()} 行，旧文件未修改")
    }.onFailure {
        sessionState.emitMessage(it.message ?: "旧备份导入失败，当前账本未改变")
    }

    private suspend fun syncAfterDatabaseReplace() {
        val list = suspendRunCatching { ledgerRepo.ledgersNow() }.getOrDefault(emptyList())
        val resolved = list.firstOrNull()?.id
        if (resolved != null) {
            sessionState.selectLedger(resolved)
        } else {
            sessionState.setSelectedLedgerIdInMemory(null)
        }
        sessionState.reloadPreferences()
        sessionState.notifyDataMutated()
    }

    fun setThemeMode(mode: Int) = sessionState.setThemeMode(mode)
    fun setShowDecimals(show: Boolean) = sessionState.setShowDecimals(show)
    fun setIsoDates(iso: Boolean) = sessionState.setIsoDates(iso)
    fun setMaskAmounts(mask: Boolean) = sessionState.setMaskAmounts(mask)
    fun setAppLock(enabled: Boolean) = sessionState.setAppLock(enabled)
    fun setMonthStartDay(day: Int) = sessionState.setMonthStartDay(day)
    fun setWeekStartMonday(monday: Boolean) = sessionState.setWeekStartMonday(monday)
    fun setDefaultAccountId(accountId: String?) = sessionState.setDefaultAccountId(accountId)
    fun setContinuousEntry(enabled: Boolean) = sessionState.setContinuousEntry(enabled)
    fun unlockSession() = sessionState.unlockSession()

    suspend fun trashEntries(): List<TrashEntryEntity> = entryRepo.trashEntries()

    suspend fun operationLog(limit: Int = 50): List<OperationLogEntity> = healthRepo.recentOperations(limit)

    suspend fun restoreTrash(trashId: String): Result<String> = suspendRunCatching {
        val trash = entryRepo.trashEntries().firstOrNull { it.id == trashId }
        val groupKey = trash?.groupKey
        val id = if (!groupKey.isNullOrBlank()) {
            entryRepo.restoreTrashGroup(groupKey)
        } else {
            entryRepo.restoreTrash(trashId)
        }
        sessionState.notifyDataMutated()
        id
    }.onSuccess { sessionState.emitMessage("已恢复流水") }
        .onFailure { sessionState.emitMessage(it.message ?: "恢复失败") }

    suspend fun purgeTrash(trashId: String): Result<Unit> = suspendRunCatching {
        entryRepo.purgeTrash(trashId)
        sessionState.emitMessage("已彻底删除")
    }.onFailure { sessionState.emitMessage(it.message ?: "删除失败") }
}
