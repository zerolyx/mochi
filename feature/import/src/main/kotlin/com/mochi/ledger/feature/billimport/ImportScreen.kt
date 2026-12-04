package com.mochi.ledger.feature.billimport

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.FileLimits
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.bill.ImportPlan
import com.mochi.ledger.data.bill.ImportPlanner
import com.mochi.ledger.data.bill.UnmatchedChannelSuggestion
import com.mochi.ledger.data.bill.importRowSettlementIssue
import com.mochi.ledger.data.bill.needsImportFollowUp
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.theme.LocalTones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

private enum class ImportStage { PICK, PREVIEW, RESULT }

private class ImportListUi(
    val filter: androidx.compose.runtime.MutableState<String>,
    val query: androidx.compose.runtime.MutableState<String>,
    val page: androidx.compose.runtime.MutableState<Int>,
    val editId: androidx.compose.runtime.MutableState<String?>,
    val recordWithdrawalFees: androidx.compose.runtime.MutableState<Boolean>,
)

private class ImportBatchUi(
    val busy: androidx.compose.runtime.MutableState<Boolean>,
    val error: androidx.compose.runtime.MutableState<String?>,
    val linkRow: androidx.compose.runtime.MutableState<ImportRowEntity?>,
    val linkCandidates: androidx.compose.runtime.MutableState<List<EntryEntity>>,
)

private class ImportDialogUi(
    val showUndoConfirm: androidx.compose.runtime.MutableState<Boolean>,
    val undoBatchId: androidx.compose.runtime.MutableState<String?>,
    val showCommitConfirm: androidx.compose.runtime.MutableState<Boolean>,
    val showBulkCategoryDialog: androidx.compose.runtime.MutableState<Boolean>,
    val showChannelMapDialog: androidx.compose.runtime.MutableState<Boolean>,
    val bulkCategoryIds: androidx.compose.runtime.MutableState<Set<String>>,
)

private class ImportScreenUiHolder(
    val list: ImportListUi,
    val batch: ImportBatchUi,
    val dialogs: ImportDialogUi,
) {
    val busy get() = batch.busy
    val error get() = batch.error
    val linkRow get() = batch.linkRow
    val linkCandidates get() = batch.linkCandidates
    val filter get() = list.filter
    val query get() = list.query
    val page get() = list.page
    val editId get() = list.editId
    val recordWithdrawalFees get() = list.recordWithdrawalFees
    val showUndoConfirm get() = dialogs.showUndoConfirm
    val undoBatchId get() = dialogs.undoBatchId
    val showCommitConfirm get() = dialogs.showCommitConfirm
    val showBulkCategoryDialog get() = dialogs.showBulkCategoryDialog
    val showChannelMapDialog get() = dialogs.showChannelMapDialog
    val bulkCategoryIds get() = dialogs.bulkCategoryIds
}

@Composable
private fun rememberImportScreenUi(): ImportScreenUiHolder {
    val busy = remember { mutableStateOf(false) }
    val error = remember { mutableStateOf<String?>(null) }
    val filter = rememberSaveable { mutableStateOf("all") }
    val query = rememberSaveable { mutableStateOf("") }
    val page = rememberSaveable { mutableStateOf(0) }
    val editId = remember { mutableStateOf<String?>(null) }
    val showUndoConfirm = remember { mutableStateOf(false) }
    val undoBatchId = remember { mutableStateOf<String?>(null) }
    val showCommitConfirm = remember { mutableStateOf(false) }
    val showBulkCategoryDialog = remember { mutableStateOf(false) }
    val showChannelMapDialog = remember { mutableStateOf(false) }
    val bulkCategoryIds = remember { mutableStateOf<Set<String>>(emptySet()) }
    val linkRow = remember { mutableStateOf<ImportRowEntity?>(null) }
    val linkCandidates = remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    val recordWithdrawalFees = rememberSaveable { mutableStateOf(false) }
    return remember {
        ImportScreenUiHolder(
            list = ImportListUi(filter, query, page, editId, recordWithdrawalFees),
            batch = ImportBatchUi(busy, error, linkRow, linkCandidates),
            dialogs = ImportDialogUi(
                showUndoConfirm,
                undoBatchId,
                showCommitConfirm,
                showBulkCategoryDialog,
                showChannelMapDialog,
                bulkCategoryIds,
            ),
        )
    }
}

@Composable
fun ImportRoute(
    onBack: () -> Unit,
    onOpenBills: (batchId: String) -> Unit,
    viewModel: ImportViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ImportScreen(
        state = state,
        viewModel = viewModel,
        onBack = onBack,
        onOpenBills = onOpenBills,
    )
}

@Composable
fun ImportScreen(
    state: ImportUiState,
    viewModel: ImportViewModel,
    onBack: () -> Unit,
    onOpenBills: (batchId: String) -> Unit,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui = rememberImportScreenUi()
    val stage = runCatching { ImportStage.valueOf(viewModel.stageName) }.getOrDefault(ImportStage.PICK)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch { handlePickedImportFile(context, uri, viewModel, ui) }
    }

    val previewActions = remember(viewModel, state.categories, state.accounts) {
        buildImportPreviewActions(viewModel, ui, state.categories, state.accounts, scope)
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "导入账单",
            onBack = if (stage == ImportStage.PICK) onBack else {
                {
                    when (stage) {
                        ImportStage.PREVIEW -> {
                            viewModel.stageName = ImportStage.PICK.name
                            viewModel.plan = null
                            viewModel.rows = emptyList()
                        }
                        ImportStage.RESULT -> {
                            viewModel.stageName = ImportStage.PICK.name
                            viewModel.result = null
                        }
                        else -> onBack()
                    }
                }
            },
        )

        ImportStageContent(
            stage = stage,
            state = state,
            viewModel = viewModel,
            ui = ui,
            previewActions = previewActions,
            onPick = {
                picker.launch(
                    arrayOf(
                        "text/*",
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "*/*",
                    ),
                )
            },
            onOpenBills = onOpenBills,
        )
    }

    ImportDialogsHost(state, viewModel, ui, scope)
}

@Composable
private fun ImportStageContent(
    stage: ImportStage,
    state: ImportUiState,
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    previewActions: ImportPreviewActions,
    onPick: () -> Unit,
    onOpenBills: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    when (stage) {
        ImportStage.PICK -> PickStage(
            batches = state.batches,
            busy = ui.busy.value,
            error = ui.error.value,
            onPick = onPick,
            onUndoBatch = { batch -> ui.undoBatchId.value = batch.id; ui.showUndoConfirm.value = true },
            onContinueBatch = { batch ->
                scope.launch {
                    ui.busy.value = true
                    runCatching {
                        val stored = viewModel.importBatch(batch.id)
                        val storedRows = viewModel.importRows(batch.id)
                        if (stored != null) {
                            viewModel.plan = ImportPlan(stored, storedRows)
                            viewModel.rows = storedRows.map { row ->
                                if (needsImportFollowUp(row, storedRows)) row.copy(selected = true) else row
                            }
                            ui.filter.value = if (storedRows.any { needsImportFollowUp(it, storedRows) }) "pending" else "blocked"
                            ui.query.value = ""
                            ui.page.value = 0
                            viewModel.stageName = ImportStage.PREVIEW.name
                        }
                    }.onFailure { ui.error.value = it.message ?: "读取批次失败" }
                    ui.busy.value = false
                }
            },
        )
        ImportStage.PREVIEW -> {
            val currentPlan = viewModel.plan
            if (currentPlan == null) {
                LaunchedEffect(Unit) {
                    viewModel.stageName = ImportStage.PICK.name
                    viewModel.rows = emptyList()
                    ui.error.value = "预览已失效，请重新选择文件"
                }
            } else {
                PreviewStage(
                    model = ImportPreviewModel(
                        plan = currentPlan,
                        rows = viewModel.rows,
                        categories = state.categories,
                        accounts = state.accounts,
                        filter = ui.filter.value,
                        query = ui.query.value,
                        page = ui.page.value,
                        editId = ui.editId.value,
                        busy = ui.busy.value,
                        error = ui.error.value,
                        recordWithdrawalFees = ui.recordWithdrawalFees.value,
                    ),
                    actions = previewActions,
                )
            }
        }
        ImportStage.RESULT -> {
            val commit = viewModel.result
            if (commit == null) {
                LaunchedEffect(Unit) {
                    viewModel.stageName = ImportStage.PICK.name
                    ui.error.value = "结果页已失效，请在下方“最近导入”中核对是否已写入"
                }
            } else {
                ResultStage(
                    result = commit,
                    rows = viewModel.rows,
                    fileName = viewModel.plan?.batch?.fileName.orEmpty(),
                    platform = viewModel.plan?.batch?.sourcePlatform.orEmpty(),
                    busy = ui.busy.value,
                    error = ui.error.value,
                    onOpenBills = { onOpenBills(commit.batchId) },
                    onReview = { reviewFilter ->
                        ui.filter.value = reviewFilter
                        ui.query.value = ""
                        ui.page.value = 0
                        ui.editId.value = null
                        viewModel.stageName = ImportStage.PREVIEW.name
                    },
                    onUndo = { ui.undoBatchId.value = commit.batchId; ui.showUndoConfirm.value = true },
                    onAgain = {
                        viewModel.stageName = ImportStage.PICK.name
                        viewModel.result = null
                        viewModel.plan = null
                        viewModel.rows = emptyList()
                    },
                )
            }
        }
    }
}

@Composable
private fun ImportDialogsHost(
    state: ImportUiState,
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    ImportBatchDialogs(viewModel, ui, scope)
    ImportMappingDialogs(state, viewModel, ui, scope)
}

@Composable
private fun ImportBatchDialogs(
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    if (ui.showUndoConfirm.value) {
        UndoImportConfirmDialog(
            onConfirm = {
                ui.showUndoConfirm.value = false
                launchUndoImport(ui.undoBatchId.value, viewModel, ui, scope)
            },
            onDismiss = { ui.showUndoConfirm.value = false },
        )
    }
    if (ui.showCommitConfirm.value) {
        CommitImportConfirmDialog(
            rows = viewModel.rows,
            onConfirm = {
                ui.showCommitConfirm.value = false
                commitImportNow(viewModel, ui, scope)
            },
            onDismiss = { ui.showCommitConfirm.value = false },
        )
    }
}

private fun launchUndoImport(
    batchId: String?,
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    if (batchId == null || ui.busy.value) return
    scope.launch {
        ui.busy.value = true
        ui.error.value = null
        viewModel.undoImport(batchId)
            .onSuccess { count ->
                ui.error.value = "已撤销 $count 笔流水，账户余额未改变"
                viewModel.result = null
                viewModel.stageName = ImportStage.PICK.name
            }
            .onFailure { failure -> ui.error.value = failure.message ?: "撤销失败，请重试" }
        ui.busy.value = false
    }
}

@Composable
private fun ImportMappingDialogs(
    state: ImportUiState,
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    ui.linkRow.value?.let { target ->
        RefundLinkDialog(
            target = target,
            candidates = ui.linkCandidates.value,
            onSelect = { entry ->
                updateImportRow(viewModel, target) {
                    it.copy(linkedEntryId = entry.id, message = "已手动关联原消费", userModified = true)
                }
                ui.linkRow.value = null
            },
            onClear = {
                updateImportRow(viewModel, target) { it.copy(linkedEntryId = null) }
                ui.linkRow.value = null
            },
            onDismiss = { ui.linkRow.value = null },
        )
    }
    if (ui.showBulkCategoryDialog.value) {
        BulkCategoryDialog(
            rows = viewModel.rows,
            bulkCategoryIds = ui.bulkCategoryIds.value,
            categories = state.categories,
            onApplyCategory = { mode, category ->
                applyBulkCategoryToRows(viewModel, ui.bulkCategoryIds.value, mode, category)
                ui.showBulkCategoryDialog.value = false
            },
            onDismiss = { ui.showBulkCategoryDialog.value = false },
        )
    }
    if (ui.showChannelMapDialog.value) {
        ChannelMapDialog(
            rows = viewModel.rows,
            accounts = state.accounts,
            busy = ui.busy.value,
            onQuickCreateChannel = { quickCreateImportChannel(viewModel, ui, state.accounts, it, scope) },
            onMapChannel = { channel, targetAccountId -> mapImportChannelRows(viewModel, channel, targetAccountId) },
            onDismiss = { ui.showChannelMapDialog.value = false },
        )
    }
}

private fun applyBulkCategoryToRows(
    viewModel: ImportViewModel,
    bulkCategoryIds: Set<String>,
    mode: String,
    category: CategoryEntity,
) {
    viewModel.rows = viewModel.rows.map { row ->
        val eligible = row.id in bulkCategoryIds &&
            row.status != ImportStatus.IMPORTED &&
            row.normalizedType == mode
        if (eligible) row.copy(categoryId = category.id, suggestedCategoryName = category.name, userModified = true)
        else row
    }
}

private fun mapImportChannelRows(viewModel: ImportViewModel, channel: String, targetAccountId: String?) {
    val excluded = setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)
    viewModel.rows = viewModel.rows.map { row ->
        if (row.status != ImportStatus.IMPORTED && row.accountName == channel && row.normalizedType !in excluded) {
            row.copy(primaryAccountId = targetAccountId, userModified = true)
        } else {
            row
        }
    }
}

private suspend fun handlePickedImportFile(
    context: android.content.Context,
    uri: Uri,
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
) {
    ui.busy.value = true
    ui.error.value = null
    runCatching {
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "账单文件"
            val bytes = resolver.openInputStream(uri)?.use { FileLimits.readAtMost(it) } ?: error("读不到这个文件")
            require(bytes.size <= 12 * 1024 * 1024) { "文件超过 12 MiB，请先拆分" }
            name to bytes
        }
    }.onSuccess { (name, bytes) ->
        viewModel.planImport(name, bytes).onSuccess { p ->
            viewModel.plan = p
            viewModel.rows = p.rows
            if (p.fatalError != null) {
                ui.error.value = p.fatalError
            } else {
                viewModel.stageName = ImportStage.PREVIEW.name
                ui.filter.value = "all"
                ui.query.value = ""
                ui.page.value = 0
            }
        }.onFailure { ui.error.value = it.message }
    }.onFailure { ui.error.value = it.message ?: "读取文件失败" }
    ui.busy.value = false
}

private fun updateImportRow(
    viewModel: ImportViewModel,
    row: ImportRowEntity,
    transform: (ImportRowEntity) -> ImportRowEntity,
) {
    viewModel.rows = viewModel.rows.map { if (it.id == row.id) transform(it) else it }
}

private fun quickCreateImportChannel(
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    accounts: List<AccountWithBalance>,
    suggestion: UnmatchedChannelSuggestion,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    if (ui.busy.value) return
    ui.busy.value = true
    scope.launch {
        try {
            ui.error.value = null
            viewModel.createAccount(
                name = suggestion.accountName,
                type = suggestion.accountType,
                subtype = suggestion.accountSubtype,
                openingMinor = 0L,
            ).onSuccess { created ->
                val updatedAccounts = (accounts.map { it.account } + created).distinctBy { it.id }
                viewModel.rows = ImportPlanner.remapAccounts(
                    rows = viewModel.rows,
                    activeAccounts = updatedAccounts,
                    forceRemapChannels = setOf(suggestion.channelKey, suggestion.accountName),
                    sourcePlatform = viewModel.plan?.batch?.sourcePlatform.orEmpty(),
                )
            }.onFailure { ui.error.value = it.message ?: "新建账户失败" }
        } finally {
            ui.busy.value = false
        }
    }
}

private fun commitImportNow(
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val currentPlan = viewModel.plan ?: return
    if (ui.busy.value) return
    ui.busy.value = true
    scope.launch {
        try {
            ui.error.value = null
            viewModel.commitImport(
                currentPlan.batch,
                viewModel.rows,
                recordWithdrawalFees = ui.recordWithdrawalFees.value,
            ).onSuccess { commitResult ->
                viewModel.result = commitResult
                viewModel.rows = viewModel.importRows(currentPlan.batch.id)
                viewModel.plan = currentPlan.copy(rows = viewModel.rows)
                viewModel.stageName = ImportStage.RESULT.name
            }.onFailure { ui.error.value = it.message ?: "导入失败" }
        } finally {
            ui.busy.value = false
        }
    }
}

private fun buildImportPreviewActions(
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    categories: List<CategoryEntity>,
    accounts: List<AccountWithBalance>,
    scope: kotlinx.coroutines.CoroutineScope,
): ImportPreviewActions = ImportPreviewActions(
    onToggleRecordFees = { ui.recordWithdrawalFees.value = !ui.recordWithdrawalFees.value },
    onQuickCreateChannel = { quickCreateImportChannel(viewModel, ui, accounts, it, scope) },
    onFilter = { ui.filter.value = it; ui.page.value = 0 },
    onQuery = { ui.query.value = it; ui.page.value = 0 },
    onPage = { ui.page.value = it },
    onEdit = { ui.editId.value = if (ui.editId.value == it.id) null else it.id },
    onToggle = { toggleImportRowSelection(viewModel, it) },
    onSetType = { row, type -> applyRowTypeChange(viewModel, row, type, categories) },
    onSetCategory = { row, categoryId -> updateImportRowCategory(viewModel, row, categoryId, categories) },
    onApplyMerchantCategory = { row, categoryId -> applyMerchantCategoryToRows(viewModel, row, categoryId, categories) },
    onSetAccount = { row, primaryId, counterId -> updateImportRowAccounts(viewModel, row, primaryId, counterId, accounts) },
    onSetAmount = { row, value -> updateImportRowAmount(viewModel, row, value) },
    onSetDate = { row, value -> updateImportRowDate(viewModel, row, value) },
    onLinkRefund = { loadImportRefundCandidates(viewModel, ui, it, scope) },
    onSelectAll = { selectAllReadyVisibleRows(viewModel, it) },
    onSelectNone = { clearVisibleRowsSelection(viewModel, it) },
    onInvert = { invertVisibleRowsSelection(viewModel, it) },
    onBulkType = { type, filteredRows -> applyBulkRowType(viewModel, type, filteredRows, categories) },
    onOpenBulkCategory = { openBulkCategoryDialogForRows(ui, it) },
    onOpenChannelMap = { ui.showChannelMapDialog.value = true },
    onCommit = { ui.showCommitConfirm.value = true },
    onBack = {
        viewModel.stageName = ImportStage.PICK.name
        viewModel.plan = null
        viewModel.rows = emptyList()
    },
)

private fun toggleImportRowSelection(viewModel: ImportViewModel, row: ImportRowEntity) {
    if (normalizedImportStatus(row, viewModel.rows) == ImportStatus.DUPLICATE) return
    if (importRowSettlementIssue(row, viewModel.rows, System.currentTimeMillis()) != null) return
    updateImportRow(viewModel, row) { it.copy(selected = !it.selected) }
}

private fun updateImportRowCategory(
    viewModel: ImportViewModel,
    row: ImportRowEntity,
    categoryId: String?,
    categories: List<CategoryEntity>,
) {
    val catName = categories.firstOrNull { it.id == categoryId }?.name.orEmpty()
    updateImportRow(viewModel, row) {
        it.copy(categoryId = categoryId, suggestedCategoryName = catName, userModified = true)
    }
}

private fun updateImportRowAccounts(
    viewModel: ImportViewModel,
    row: ImportRowEntity,
    primaryAccountId: String?,
    counterAccountId: String?,
    accounts: List<AccountWithBalance>,
) {
    val primary = accounts.firstOrNull { it.account.id == primaryAccountId }?.account
    val counter = accounts.firstOrNull { it.account.id == counterAccountId }?.account
    updateImportRow(viewModel, row) {
        it.copy(
            primaryAccountId = primaryAccountId,
            counterAccountId = counterAccountId,
            accountName = primary?.name ?: counter?.name ?: it.accountName,
            userModified = true,
        )
    }
}

private fun updateImportRowAmount(viewModel: ImportViewModel, row: ImportRowEntity, value: String) {
    updateImportRow(viewModel, row) {
        val amount = Money.parsePositiveMinor(value) ?: 0L
        val next = it.copy(rawAmountText = value, normalizedAmountMinor = amount, userModified = true)
        next.copy(
            status = normalizedImportStatus(next, viewModel.rows),
            message = if (amount > 0L) "" else "请输入大于 0 的金额，单位为元",
        )
    }
}

private fun updateImportRowDate(viewModel: ImportViewModel, row: ImportRowEntity, value: String) {
    updateImportRow(viewModel, row) {
        val date = runCatching { LocalDate.parse(value) }.getOrNull()
        val timestamp = date?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        val next = it.copy(occurredAt = timestamp, timeKnown = false, userModified = true)
        val message = if (timestamp == null) {
            "日期格式应为 YYYY-MM-DD"
        } else {
            importRowSettlementIssue(next, viewModel.rows, System.currentTimeMillis()).orEmpty()
        }
        next.copy(status = normalizedImportStatus(next, viewModel.rows), message = message)
    }
}

private fun loadImportRefundCandidates(
    viewModel: ImportViewModel,
    ui: ImportScreenUiHolder,
    row: ImportRowEntity,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    ui.linkRow.value = row
    scope.launch {
        ui.linkCandidates.value = runCatching {
            viewModel.refundCandidates(row.normalizedAmountMinor, row.occurredAt ?: System.currentTimeMillis())
        }.getOrDefault(emptyList())
    }
}

private fun selectAllReadyVisibleRows(viewModel: ImportViewModel, visible: List<ImportRowEntity>) {
    val ids = visible.map { it.id }.toSet()
    viewModel.rows = viewModel.rows.map {
        if (it.id in ids && normalizedImportStatus(it, viewModel.rows) == ImportStatus.READY) it.copy(selected = true) else it
    }
}

private fun clearVisibleRowsSelection(viewModel: ImportViewModel, visible: List<ImportRowEntity>) {
    val ids = visible.map { it.id }.toSet()
    viewModel.rows = viewModel.rows.map {
        if (it.id in ids && it.status != ImportStatus.IMPORTED) it.copy(selected = false) else it
    }
}

private fun invertVisibleRowsSelection(viewModel: ImportViewModel, visible: List<ImportRowEntity>) {
    val ids = visible.map { it.id }.toSet()
    viewModel.rows = viewModel.rows.map {
        if (it.id in ids && it.status != ImportStatus.IMPORTED) it.copy(selected = !it.selected) else it
    }
}

private fun openBulkCategoryDialogForRows(ui: ImportScreenUiHolder, filteredRows: List<ImportRowEntity>) {
    ui.bulkCategoryIds.value = filteredRows
        .filter { it.selected && it.status != ImportStatus.IMPORTED && it.normalizedType in EntryType.normal }
        .map { it.id }
        .toSet()
    ui.showBulkCategoryDialog.value = true
}

private fun applyRowTypeChange(
    viewModel: ImportViewModel,
    row: ImportRowEntity,
    type: String,
    categories: List<CategoryEntity>,
) {
    val targetCatType = if (type == EntryType.INCOME) "income" else "expense"
    val fallbackId = if (type == EntryType.INCOME) "cat-other-income-other" else "cat-other-expense-other"
    val suggested = categories.firstOrNull { !it.archived && it.entryType == targetCatType && it.id == fallbackId }
        ?: categories.firstOrNull { !it.archived && it.entryType == targetCatType && it.parentId != null }
    updateImportRow(viewModel, row) {
        val next = it.copy(
            normalizedType = type,
            categoryId = if (type in setOf(EntryType.EXPENSE, EntryType.INCOME)) suggested?.id else null,
            suggestedCategoryName = if (type in setOf(EntryType.EXPENSE, EntryType.INCOME)) suggested?.name.orEmpty() else "",
            userModified = true,
        )
        next.copy(status = normalizedImportStatus(next, viewModel.rows))
    }
}

private fun applyMerchantCategoryToRows(
    viewModel: ImportViewModel,
    row: ImportRowEntity,
    categoryId: String,
    categories: List<CategoryEntity>,
) {
    val catName = categories.firstOrNull { it.id == categoryId }?.name.orEmpty()
    viewModel.rows = viewModel.rows.map { candidate ->
        val sameMerchant = candidate.status != ImportStatus.IMPORTED &&
            candidate.normalizedType == row.normalizedType &&
            candidate.merchant == row.merchant
        if (sameMerchant) {
            candidate.copy(categoryId = categoryId, suggestedCategoryName = catName, userModified = true)
        } else candidate
    }
    if (row.merchant.isNotBlank()) {
        viewModel.saveImportCategoryRule(row.normalizedType, row.merchant, categoryId)
    }
}

private fun applyBulkRowType(
    viewModel: ImportViewModel,
    type: String,
    filteredRows: List<ImportRowEntity>,
    categories: List<CategoryEntity>,
) {
    val ids = filteredRows.filter { it.selected && it.normalizedType == "unknown" }.map { it.id }.toSet()
    val fallbackCat = if (type in setOf(EntryType.EXPENSE, EntryType.INCOME)) {
        val fallbackId = if (type == EntryType.INCOME) "cat-other-income-other" else "cat-other-expense-other"
        categories.firstOrNull { it.id == fallbackId }
    } else null
    viewModel.rows = viewModel.rows.map {
        if (it.id in ids) {
            val next = it.copy(
                normalizedType = type,
                categoryId = it.categoryId ?: fallbackCat?.id,
                suggestedCategoryName = it.suggestedCategoryName.ifBlank { fallbackCat?.name.orEmpty() },
                userModified = true,
            )
            next.copy(status = normalizedImportStatus(next, viewModel.rows))
        } else it
    }
}
