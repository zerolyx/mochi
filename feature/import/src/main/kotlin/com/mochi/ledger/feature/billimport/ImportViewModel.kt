package com.mochi.ledger.feature.billimport

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.ImportRepository
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportRuleStore
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.bill.BillCategoryClassifier
import com.mochi.ledger.data.bill.BillParser
import com.mochi.ledger.data.bill.ImportPlan
import com.mochi.ledger.data.bill.ImportPlanner
import com.mochi.ledger.data.bill.TableReader
import com.mochi.ledger.domain.suspendRunCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ImportViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val ledgerRepository: LedgerRepository,
    private val accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val importRepository: ImportRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    var stageName by mutableStateOf("PICK")
    var plan by mutableStateOf<ImportPlan?>(null)
    var rows by mutableStateOf<List<ImportRowEntity>>(emptyList())
    var result by mutableStateOf<MochiRepository.ImportCommitResult?>(null)

    private val batchesFlow: Flow<List<ImportBatchEntity>> = sessionState.selectedLedgerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else importRepository.observeImportBatches(id)
    }

    val uiState: StateFlow<ImportUiState> = combine(
        sessionState.selectedLedgerId,
        ledgerRepository.observeCategories(),
        accountRepository.observeAccounts(),
        batchesFlow,
    ) { selectedLedgerId, categories, accounts, batches ->
        ImportUiState(
            selectedLedgerId = selectedLedgerId,
            categories = categories,
            accounts = accounts,
            batches = batches,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ImportUiState(selectedLedgerId = sessionState.selectedLedgerId.value),
    )

    suspend fun planImport(fileName: String, bytes: ByteArray): Result<ImportPlan> = suspendRunCatching {
        val ledgerId = sessionState.selectedLedgerId.value ?: error("请先选择账本")
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val table = withContext(Dispatchers.Default) { TableReader.read(bytes, fileName) }
        val customRules = ImportRuleStore.load(appContext)
        val recentEntries = entryRepository.recentEntries(listOf(ledgerId), 2000)
        val historyHints = withContext(Dispatchers.Default) { buildHistoryCategoryHints(recentEntries) }
        val activeCategories: List<CategoryEntity> = uiState.value.categories.ifEmpty {
            ledgerRepository.categoriesNow()
        }
        val activeAccounts: List<AccountEntity> = (uiState.value.accounts.map { it.account }).ifEmpty {
            accountRepository.accountsNow()
        }
        val parsed = withContext(Dispatchers.Default) {
            BillParser.parse(
                table = table,
                categories = activeCategories,
                fileHash = hash,
                historyHints = historyHints,
                customRules = customRules,
            )
        }
        val keys = parsed.rows.mapNotNull { it.externalKey }
        val existing = importRepository.existingExternalKeys(ledgerId, keys)
        ImportPlanner.build(
            parsed = parsed,
            fileName = fileName,
            fileHash = hash,
            ledgerId = ledgerId,
            existingKeys = existing,
            accounts = activeAccounts,
            existingManualEntries = recentEntries.filter { it.source != EntrySource.IMPORT },
        )
    }.onFailure { sessionState.emitMessage(it.message ?: "解析账单失败") }

    fun saveImportCategoryRule(entryType: String, merchant: String, categoryId: String) {
        if (entryType !in EntryType.normal || merchant.isBlank() || categoryId.isBlank()) return
        ImportRuleStore.upsert(
            context = appContext,
            entryType = entryType,
            merchantPattern = merchant,
            categoryId = categoryId,
        )
    }

    suspend fun commitImport(
        batch: ImportBatchEntity,
        rows: List<ImportRowEntity>,
        recordWithdrawalFees: Boolean = false,
    ): Result<MochiRepository.ImportCommitResult> = suspendRunCatching {
        importRepository.commitImport(batch, rows, recordWithdrawalFees = recordWithdrawalFees).also {
            sessionState.notifyDataMutated()
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "导入失败") }

    suspend fun undoImport(batchId: String): Result<Int> = suspendRunCatching {
        importRepository.undoImport(batchId).also { sessionState.notifyDataMutated() }
    }.onSuccess { sessionState.emitMessage("已撤销这一批导入，资产余额未改变") }
        .onFailure { sessionState.emitMessage(it.message ?: "撤销失败") }

    suspend fun importRows(batchId: String): List<ImportRowEntity> =
        importRepository.importRows(batchId)

    suspend fun importBatch(batchId: String): ImportBatchEntity? =
        importRepository.importBatch(batchId)

    suspend fun refundCandidates(amountMinor: Long, occurredAt: Long): List<EntryEntity> =
        sessionState.selectedLedgerId.value?.let { entryRepository.refundCandidates(it, amountMinor, occurredAt) }.orEmpty()

    suspend fun createAccount(
        name: String,
        type: String,
        subtype: String,
        openingMinor: Long,
    ): Result<AccountEntity> = suspendRunCatching {
        accountRepository.createAccount(name, type, subtype, openingMinor).also {
            sessionState.notifyDataMutated()
            sessionState.emitMessage("账户已创建")
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "创建账户失败") }

    private fun buildHistoryCategoryHints(entries: List<EntryEntity>): Map<String, String> {
        val ignoredCats = setOf("cat-other-expense-other", "cat-other-income-other")
        val counts = HashMap<String, MutableMap<String, Int>>()
        entries.forEach { entry ->
            val catId = entry.categoryId ?: return@forEach
            if (catId in ignoredCats || entry.type !in EntryType.normal) return@forEach
            val merchant = entry.merchant.trim()
            if (merchant.isBlank() || merchant == "未填写商户") return@forEach
            if (entry.note.isNotBlank()) {
                val itemKey = BillCategoryClassifier.historyKey(entry.type, merchant, entry.note)
                val map = counts.getOrPut(itemKey) { mutableMapOf() }
                map[catId] = (map[catId] ?: 0) + 1
            }
            if (!BillCategoryClassifier.isAggregatorMerchant(merchant)) {
                val merchantKey = BillCategoryClassifier.historyKey(entry.type, merchant)
                val map = counts.getOrPut(merchantKey) { mutableMapOf() }
                map[catId] = (map[catId] ?: 0) + 1
            }
        }
        return counts.mapValues { (_, freq) -> freq.maxByOrNull { it.value }?.key.orEmpty() }
            .filterValues { it.isNotBlank() }
    }
}
