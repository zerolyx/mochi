package com.mochi.ledger.ui.import

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.bill.BillParser
import com.mochi.ledger.data.bill.ImportPlan
import com.mochi.ledger.data.bill.ImportPlanner
import com.mochi.ledger.data.bill.UnmatchedChannelSuggestion
import com.mochi.ledger.data.bill.importRowSettlementIssue
import com.mochi.ledger.data.bill.needsImportFollowUp
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ImportStage { PICK, PREVIEW, RESULT }

@Composable
fun ImportScreen(vm: MochiViewModel, onBack: () -> Unit, onOpenBills: (batchId: String) -> Unit) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val batches by vm.observeImportBatches().collectAsStateWithLifecycle(initialValue = emptyList())
    val session: ImportSessionViewModel = viewModel()
    val stage = runCatching { ImportStage.valueOf(session.stageName) }.getOrDefault(ImportStage.PICK)
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf(0) }
    var editId by remember { mutableStateOf<String?>(null) }
    var showUndoConfirm by remember { mutableStateOf(false) }
    var undoBatchId by remember { mutableStateOf<String?>(null) }
    var showCommitConfirm by remember { mutableStateOf(false) }
    var showBulkCategoryDialog by remember { mutableStateOf(false) }
    var showChannelMapDialog by remember { mutableStateOf(false) }
    var bulkCategoryIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var linkRow by remember { mutableStateOf<ImportRowEntity?>(null) }
    var linkCandidates by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var recordWithdrawalFees by rememberSaveable { mutableStateOf(false) }

    fun update(row: ImportRowEntity, transform: (ImportRowEntity) -> ImportRowEntity) {
        session.rows = session.rows.map { if (it.id == row.id) transform(it) else it }
    }

    fun normalizedStatus(row: ImportRowEntity, allRows: List<ImportRowEntity> = session.rows): String =
        normalized(row, allRows)

    fun quickCreateChannel(suggestion: UnmatchedChannelSuggestion) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                error = null
                vm.createAccount(
                    name = suggestion.accountName,
                    type = suggestion.accountType,
                    subtype = suggestion.accountSubtype,
                    openingMinor = 0L,
                ).onSuccess { created ->
                    val updatedAccounts = (accounts.map { it.account } + created).distinctBy { it.id }
                    session.rows = ImportPlanner.remapAccounts(
                        rows = session.rows,
                        activeAccounts = updatedAccounts,
                        forceRemapChannels = setOf(suggestion.channelKey, suggestion.accountName),
                        sourcePlatform = session.plan?.batch?.sourcePlatform.orEmpty(),
                    )
                }.onFailure { error = it.message ?: "新建账户失败" }
            } finally {
                busy = false
            }
        }
    }

    fun commitNow() {
        val currentPlan = session.plan ?: return
        if (busy) return
        busy = true
        scope.launch {
            // busy 即提交中标志：按钮 enabled = !busy，且上方 if (busy) return 拦截重复提交；finally 保证异常时也能释放。
            try {
                error = null
                vm.commitImport(currentPlan.batch, session.rows, recordWithdrawalFees = recordWithdrawalFees)
                    .onSuccess {
                        session.result = it
                        // 提交后把行状态换成本次落库后的真实状态，结果页的构成/状态才与写入一致。
                        session.rows = vm.importRows(currentPlan.batch.id)
                        session.plan = currentPlan.copy(rows = session.rows)
                        session.stageName = ImportStage.RESULT.name
                    }
                    .onFailure { error = it.message ?: "导入失败" }
            } finally {
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            error = null
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: "账单文件"
                    val bytes = resolver.openInputStream(uri)?.use {
                        com.mochi.ledger.data.FileLimits.readAtMost(it)
                    } ?: error("读不到这个文件")
                    require(bytes.size <= 12 * 1024 * 1024) { "文件超过 12 MiB，请先拆分" }
                    name to bytes
                }
            }.onSuccess { (name, bytes) ->
                val planned = vm.planImport(name, bytes)
                planned.onSuccess { p ->
                    session.plan = p
                    session.rows = p.rows
                    if (p.fatalError != null) {
                        error = p.fatalError
                    } else {
                        session.stageName = ImportStage.PREVIEW.name
                        filter = "all"
                        query = ""
                        page = 0
                    }
                }.onFailure { error = it.message }
            }.onFailure { error = it.message ?: "读取文件失败" }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "导入账单",
            onBack = if (stage == ImportStage.PICK) onBack else {
                {
                    when (stage) {
                        ImportStage.PREVIEW -> { session.stageName = ImportStage.PICK.name; session.plan = null; session.rows = emptyList() }
                        ImportStage.RESULT -> { session.stageName = ImportStage.PICK.name; session.result = null }
                        else -> onBack()
                    }
                }
            },
        )

        when (stage) {
            ImportStage.PICK -> PickStage(
                vm = vm,
                batches = batches,
                busy = busy,
                error = error,
                onPick = { picker.launch(arrayOf("text/*", "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "*/*")) },
                onUndoBatch = { batch -> undoBatchId = batch.id; showUndoConfirm = true },
                onContinueBatch = { batch ->
                    scope.launch {
                        busy = true
                        runCatching {
                            val stored = vm.importBatch(batch.id)
                            val storedRows = vm.importRows(batch.id)
                            if (stored != null) {
                                session.plan = ImportPlan(stored, storedRows)
                                session.rows = storedRows.map { row ->
                                    if (needsImportFollowUp(row, storedRows)) row.copy(selected = true) else row
                                }
                                filter = if (storedRows.any { needsImportFollowUp(it, storedRows) }) "pending" else "blocked"
                                query = ""
                                page = 0
                                session.stageName = ImportStage.PREVIEW.name
                            }
                        }.onFailure { error = it.message ?: "读取批次失败" }
                        busy = false
                    }
                },
            )
            ImportStage.PREVIEW -> {
                val currentPlan = session.plan
                if (currentPlan == null) {
                    // 防御性回退：没有导入会话时始终回到选择页，避免空白预览。
                    LaunchedEffect(Unit) {
                        session.stageName = ImportStage.PICK.name
                        session.rows = emptyList()
                        error = "预览已失效，请重新选择文件"
                    }
                    return@Column
                }
                PreviewStage(
                    plan = currentPlan,
                    rows = session.rows,
                    categories = categories,
                    accounts = accounts,
                    filter = filter,
                    query = query,
                    page = page,
                    editId = editId,
                    busy = busy,
                    error = error,
                    recordWithdrawalFees = recordWithdrawalFees,
                    onToggleRecordFees = { recordWithdrawalFees = !recordWithdrawalFees },
                    onQuickCreateChannel = ::quickCreateChannel,
                    onFilter = { filter = it; page = 0 },
                    onQuery = { query = it; page = 0 },
                    onPage = { page = it },
                    onEdit = { editId = if (editId == it.id) null else it.id },
                    onToggle = { row ->
                        if (normalized(row, session.rows) != ImportStatus.DUPLICATE &&
                            importRowSettlementIssue(row, session.rows, System.currentTimeMillis()) == null
                        ) {
                            update(row) { it.copy(selected = !it.selected) }
                        }
                    },
                    onSetType = { row, type ->
                        val suggested = categories.firstOrNull {
                            !it.archived && it.entryType == (if (type == EntryType.INCOME) "income" else "expense") &&
                                it.id == (if (type == EntryType.INCOME) "cat-other-income-other" else "cat-other-expense-other")
                        } ?: categories.firstOrNull {
                            !it.archived && it.entryType == (if (type == EntryType.INCOME) "income" else "expense") &&
                                it.parentId != null
                        }
                        update(row) {
                            val next = it.copy(
                                normalizedType = type,
                                categoryId = if (type in setOf(EntryType.EXPENSE, EntryType.INCOME)) suggested?.id else null,
                                suggestedCategoryName = if (type in setOf(EntryType.EXPENSE, EntryType.INCOME)) suggested?.name.orEmpty() else "",
                                userModified = true,
                            )
                            next.copy(status = normalizedStatus(next))
                        }
                    },
                    onSetCategory = { row, categoryId ->
                        val catName = categories.firstOrNull { it.id == categoryId }?.name.orEmpty()
                        update(row) {
                            it.copy(
                                categoryId = categoryId,
                                suggestedCategoryName = catName,
                                userModified = true,
                            )
                        }
                    },
                    onApplyMerchantCategory = { row, categoryId ->
                        val catName = categories.firstOrNull { it.id == categoryId }?.name.orEmpty()
                        session.rows = session.rows.map { candidate ->
                            if (candidate.status != ImportStatus.IMPORTED &&
                                candidate.normalizedType == row.normalizedType &&
                                candidate.merchant == row.merchant
                            ) {
                                candidate.copy(
                                    categoryId = categoryId,
                                    suggestedCategoryName = catName,
                                    userModified = true,
                                )
                            } else {
                                candidate
                            }
                        }
                        if (row.merchant.isNotBlank()) {
                            vm.saveImportCategoryRule(row.normalizedType, row.merchant, categoryId)
                        }
                    },
                    onSetAccount = { row, primaryAccountId, counterAccountId ->
                        val primary = accounts.firstOrNull { it.account.id == primaryAccountId }?.account
                        val counter = accounts.firstOrNull { it.account.id == counterAccountId }?.account
                        update(row) {
                            it.copy(
                                primaryAccountId = primaryAccountId,
                                counterAccountId = counterAccountId,
                                accountName = primary?.name ?: counter?.name ?: it.accountName,
                                userModified = true,
                            )
                        }
                    },
                    onSetAmount = { row, value ->
                        update(row) {
                            val amount = Money.parsePositiveMinor(value) ?: 0L
                            val next = it.copy(rawAmountText = value, normalizedAmountMinor = amount, userModified = true)
                            next.copy(
                                status = normalizedStatus(next),
                                message = if (amount > 0L) "" else "请输入大于 0 的金额，单位为元",
                            )
                        }
                    },
                    onSetDate = { row, value ->
                        update(row) {
                            val date = runCatching { java.time.LocalDate.parse(value) }.getOrNull()
                            val timestamp = date?.atStartOfDay(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
                            val next = it.copy(occurredAt = timestamp, timeKnown = false, userModified = true)
                            next.copy(
                                status = normalizedStatus(next),
                                message = if (timestamp == null) "日期格式应为 YYYY-MM-DD"
                                    else importRowSettlementIssue(next, session.rows, System.currentTimeMillis()).orEmpty(),
                            )
                        }
                    },
                    onLinkRefund = { row ->
                        linkRow = row
                        scope.launch {
                            linkCandidates = runCatching {
                                vm.refundCandidates(
                                    row.normalizedAmountMinor,
                                    row.occurredAt ?: System.currentTimeMillis(),
                                )
                            }.getOrDefault(emptyList())
                        }
                    },
                    onSelectAll = { visible ->
                        val ids = visible.map { it.id }.toSet()
                        session.rows = session.rows.map { if (it.id in ids && normalized(it, session.rows) == ImportStatus.READY) it.copy(selected = true) else it }
                    },
                    onSelectNone = { visible ->
                        val ids = visible.map { it.id }.toSet()
                        session.rows = session.rows.map { if (it.id in ids && it.status != ImportStatus.IMPORTED) it.copy(selected = false) else it }
                    },
                    onInvert = { visible ->
                        val ids = visible.map { it.id }.toSet()
                        session.rows = session.rows.map { if (it.id in ids && it.status != ImportStatus.IMPORTED) it.copy(selected = !it.selected) else it }
                    },
                    onBulkType = { type, filteredRows ->
                        val ids = filteredRows
                            .filter { it.selected && it.normalizedType == "unknown" }
                            .map { it.id }
                            .toSet()
                        val fallbackCat = if (type in setOf(EntryType.EXPENSE, EntryType.INCOME)) {
                            val fallbackId = if (type == EntryType.INCOME) "cat-other-income-other" else "cat-other-expense-other"
                            categories.firstOrNull { it.id == fallbackId }
                        } else null
                        session.rows = session.rows.map {
                            if (it.id in ids) {
                                val next = it.copy(
                                    normalizedType = type,
                                    categoryId = it.categoryId ?: fallbackCat?.id,
                                    suggestedCategoryName = it.suggestedCategoryName.ifBlank { fallbackCat?.name.orEmpty() },
                                    userModified = true,
                                )
                                next.copy(status = normalizedStatus(next))
                            } else it
                        }
                    },
                    onOpenBulkCategory = { filteredRows ->
                        bulkCategoryIds = filteredRows
                            .filter { it.selected && it.status != ImportStatus.IMPORTED && it.normalizedType in EntryType.normal }
                            .map { it.id }
                            .toSet()
                        showBulkCategoryDialog = true
                    },
                    onOpenChannelMap = { showChannelMapDialog = true },
                    onCommit = { showCommitConfirm = true },
                    onBack = { session.stageName = ImportStage.PICK.name; session.plan = null; session.rows = emptyList() },
                )
            }
            ImportStage.RESULT -> {
                val commit = session.result
                if (commit == null) {
                    // 防御性回退：无结果会话时回到选择页，避免显示空的“导入完成”。
                    LaunchedEffect(Unit) {
                        session.stageName = ImportStage.PICK.name
                        error = "结果页已失效，请在下方“最近导入”中核对是否已写入"
                    }
                    return@Column
                }
                ResultStage(
                    result = commit,
                    rows = session.rows,
                    fileName = session.plan?.batch?.fileName.orEmpty(),
                    platform = session.plan?.batch?.sourcePlatform.orEmpty(),
                    onOpenBills = { onOpenBills(commit.batchId) },
                    onReview = { reviewFilter ->
                        filter = reviewFilter; query = ""; page = 0; editId = null
                        session.stageName = ImportStage.PREVIEW.name
                    },
                    busy = busy,
                    error = error,
                    onUndo = { commit?.let { undoBatchId = it.batchId; showUndoConfirm = true } },
                    onAgain = { session.stageName = ImportStage.PICK.name; session.result = null; session.plan = null; session.rows = emptyList() },
                )
            }
        }
    }

    if (showUndoConfirm) {
        val batchId = undoBatchId
        MochiAlertDialog(
            title = "撤销这一批导入？",
            text = "只会删除这一批导入生成的账单；账户余额从未被这批导入改变。若之后手工改过这些记录，撤销会一并移除。",
            confirmLabel = "撤销",
            danger = true,
            onConfirm = {
                showUndoConfirm = false
                if (batchId != null && !busy) {
                    scope.launch {
                        busy = true
                        error = null
                        vm.undoImport(batchId)
                            .onSuccess { count ->
                                error = "已撤销 $count 笔流水，账户余额未改变"
                                session.result = null
                                session.stageName = ImportStage.PICK.name
                            }
                            .onFailure { failure -> error = failure.message ?: "撤销失败，请重试" }
                        busy = false
                    }
                }
            },
            onDismiss = { showUndoConfirm = false },
        )
    }

    linkRow?.let { target ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { linkRow = null },
            containerColor = LocalTones.current.card,
            title = { Text("关联原消费", style = MochiType.section, color = LocalTones.current.ink) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "退款 ${Money.formatMinor(target.normalizedAmountMinor)}；选择金额足够且时间相近的原消费。",
                        style = MochiType.note,
                        color = LocalTones.current.muted,
                    )
                    if (linkCandidates.isEmpty()) {
                        Text("没有找到可用原消费；可保留未关联状态。", style = MochiType.note, color = LocalTones.current.coral, modifier = Modifier.padding(top = 8.dp))
                    }
                    linkCandidates.forEach { entry ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                                update(target) {
                                    it.copy(
                                        linkedEntryId = entry.id,
                                        message = "已手动关联原消费",
                                        userModified = true,
                                    )
                                }
                                linkRow = null
                            }.padding(horizontal = 8.dp, vertical = 9.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.merchant.ifBlank { "未填写商户" },
                                    style = MochiType.body.copy(fontSize = 12.sp),
                                    color = LocalTones.current.ink,
                                )
                                Text(
                                    java.time.Instant.ofEpochMilli(entry.occurredAt)
                                        .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() +
                                        " · " + Money.formatMinor(entry.amountMinor),
                                    style = MochiType.note.copy(fontSize = 10.sp),
                                    color = LocalTones.current.muted,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Text("关闭", style = MochiType.small, color = LocalTones.current.pine, modifier = Modifier.clickable { linkRow = null }.padding(8.dp))
            },
            dismissButton = {
                Text("清除关联", style = MochiType.small, color = LocalTones.current.muted, modifier = Modifier.clickable {
                    update(target) { it.copy(linkedEntryId = null) }
                    linkRow = null
                }.padding(8.dp))
            },
        )
    }

    if (showCommitConfirm) {
        val now = System.currentTimeMillis()
        val uncommitted = session.rows.filter { it.status != ImportStatus.IMPORTED }
        val writeRows = uncommitted.filter { importBucket(it, session.rows, now) == "write" }
        val write = writeRows.size
        val fixCount = uncommitted.count { importBucket(it, session.rows, now) == "fix" }
        val skipRows = uncommitted.filter { importBucket(it, session.rows, now) == "skip" }
        val skip = skipRows.size
        val dup = skipRows.count { it.status == ImportStatus.DUPLICATE }
        val manualDup = skipRows.count { it.message.startsWith("疑似与手记重复") }
        val mapped = writeRows.count { it.primaryAccountId != null }
        // 构成只统计真正会写入的行，修正后可写入与跳过行单独计数。
        val typeLine = writeRows.groupBy { it.normalizedType }
            .entries
            .sortedByDescending { it.value.size }
            .joinToString(" · ") { "${typeLabel(it.key)} ${it.value.size}" }
        val dupDetail = buildList {
            if (dup > 0) add("同交易号重复 $dup 笔")
            if (manualDup > 0) add("疑似与手记重复 $manualDup 笔")
        }.joinToString("、")
        MochiAlertDialog(
            title = "确认导入这批账单？",
            text = "本次写入 $write 笔，修正后可写入 $fixCount 笔，本次跳过 $skip 笔" +
                (if (dupDetail.isNotEmpty()) "（含$dupDetail）" else "") +
                "。\n\n已映射账户 $mapped 笔；其余只写账本，所有资产账户余额保持不变。" +
                if (typeLine.isNotEmpty()) "\n\n本次写入构成：$typeLine" else "",
            confirmLabel = "确认写入 $write 笔",
            dismissLabel = "再检查",
            onConfirm = {
                showCommitConfirm = false
                commitNow()
            },
            onDismiss = { showCommitConfirm = false },
        )
    }

    if (showBulkCategoryDialog) {
        val targetRows = session.rows.filter { it.id in bulkCategoryIds && it.status != ImportStatus.IMPORTED }
        val expenseCount = targetRows.count { it.normalizedType == EntryType.EXPENSE }
        val incomeCount = targetRows.count { it.normalizedType == EntryType.INCOME }
        var bulkMode by remember(showBulkCategoryDialog) {
            mutableStateOf(if (expenseCount >= incomeCount) EntryType.EXPENSE else EntryType.INCOME)
        }
        val catEntryType = if (bulkMode == EntryType.INCOME) "income" else "expense"
        val parents = categories.filter { !it.archived && it.entryType == catEntryType && it.parentId == null }
        var selectedParentId by remember(bulkMode, parents) { mutableStateOf(parents.firstOrNull()?.id) }
        val children = categories.filter { !it.archived && it.entryType == catEntryType && it.parentId == selectedParentId }

        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showBulkCategoryDialog = false },
            containerColor = tones.card,
            title = { Text("批量修改分类", style = MochiType.section, color = tones.ink) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (expenseCount > 0 && incomeCount > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            Pill("支出（$expenseCount）", bulkMode == EntryType.EXPENSE, { bulkMode = EntryType.EXPENSE }, small = true)
                            Pill("收入（$incomeCount）", bulkMode == EntryType.INCOME, { bulkMode = EntryType.INCOME }, small = true)
                        }
                    }
                    Text(
                        "将应用于当前筛选已选中的 ${if (bulkMode == EntryType.INCOME) incomeCount else expenseCount} 笔${if (bulkMode == EntryType.INCOME) "收入" else "支出"}。",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("一级分类", style = MochiType.label, color = tones.muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        parents.forEach { parent ->
                            Pill(parent.name, selectedParentId == parent.id, { selectedParentId = parent.id }, small = true)
                        }
                    }
                    if (children.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("二级分类（点击立即应用）", style = MochiType.label, color = tones.muted)
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            children.forEach { child ->
                                Pill(child.name, false, {
                                    session.rows = session.rows.map { row ->
                                        if (row.id in bulkCategoryIds && row.status != ImportStatus.IMPORTED && row.normalizedType == bulkMode) {
                                            row.copy(categoryId = child.id, suggestedCategoryName = child.name, userModified = true)
                                        } else row
                                    }
                                    showBulkCategoryDialog = false
                                }, small = true)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val parent = parents.firstOrNull { it.id == selectedParentId }
                if (parent != null) {
                    Text(
                        "按「${parent.name}」应用",
                        style = MochiType.small,
                        color = tones.pine,
                        modifier = Modifier.clickable {
                            session.rows = session.rows.map { row ->
                                if (row.id in bulkCategoryIds && row.status != ImportStatus.IMPORTED && row.normalizedType == bulkMode) {
                                    row.copy(categoryId = parent.id, suggestedCategoryName = parent.name, userModified = true)
                                } else row
                            }
                            showBulkCategoryDialog = false
                        }.padding(8.dp),
                    )
                }
            },
            dismissButton = {
                Text("关闭", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { showBulkCategoryDialog = false }.padding(8.dp))
            },
        )
    }

    if (showChannelMapDialog) {
        val activeAccounts = accounts.filter { !it.account.archived }
        val unmatchedSuggestions = ImportPlanner.detectUnmatchedChannels(session.rows, activeAccounts.map { it.account })
        val channelGroups = session.rows
            .filter { it.status != ImportStatus.IMPORTED && it.accountName.isNotBlank() && it.normalizedType !in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY) }
            .groupBy { it.accountName }
            .entries
            .sortedByDescending { it.value.size }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showChannelMapDialog = false },
            containerColor = tones.card,
            title = { Text("渠道批量映射账户", style = MochiType.section, color = tones.ink) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "按原始支付渠道一键匹配或更改所属账户，只用于流水归属与统计，不修改任何真实余额。",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                    if (unmatchedSuggestions.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("发现未建户的高频渠道", style = MochiType.label, color = tones.pine)
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            unmatchedSuggestions.forEach { suggestion ->
                                Text(
                                    "＋ 新建「${suggestion.accountName}」(${suggestion.affectedRowsCount}笔)",
                                    style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                                    color = tones.pineDeep,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tones.pineSoft)
                                        .clickable(enabled = !busy) { quickCreateChannel(suggestion) }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (channelGroups.isEmpty()) {
                        Text("当前没有可映射的支付渠道。", style = MochiType.note, color = tones.muted)
                    }
                    channelGroups.forEach { (channel, groupRows) ->
                        val currentAccountId = groupRows.mapNotNull { it.primaryAccountId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                        Text(
                            "$channel（${groupRows.size} 笔）",
                            style = MochiType.small.copy(fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        AccountMappingRow(
                            label = "目标账户",
                            accounts = activeAccounts,
                            selectedId = currentAccountId,
                            onSelect = { targetAccountId ->
                                session.rows = session.rows.map { row ->
                                    if (row.status != ImportStatus.IMPORTED &&
                                        row.accountName == channel &&
                                        row.normalizedType !in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)
                                    ) {
                                        row.copy(primaryAccountId = targetAccountId, userModified = true)
                                    } else row
                                }
                            },
                        )
                    }
                }
            },
            confirmButton = {
                Text("完成", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable { showChannelMapDialog = false }.padding(8.dp))
            },
        )
    }
}

@Composable
private fun PickStage(
    vm: MochiViewModel,
    batches: List<ImportBatchEntity>,
    busy: Boolean,
    error: String?,
    onPick: () -> Unit,
    onUndoBatch: (ImportBatchEntity) -> Unit,
    onContinueBatch: (ImportBatchEntity) -> Unit = {},
) {
    val tones = LocalTones.current
    var rulesOpen by rememberSaveable { mutableStateOf(false) }
    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    ) {
        item(key = "promise") {
            Text(
                "在本机预览，确认后导入。导入仅计入账单，账户余额保持原值。",
                style = MochiType.note,
                color = tones.muted,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        item(key = "pick") {
            Column(Modifier.padding(top = 14.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (busy) tones.pine.copy(alpha = .45f) else tones.pine)
                        .clickable(enabled = !busy) { onPick() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (busy) "解析中…" else "选择文件",
                        style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.card,
                    )
                }
                Text(
                    "微信 / 支付宝 CSV、XLSX · 单个文件不超过 12MB",
                    style = MochiType.small.copy(fontSize = 10.5.sp),
                    color = tones.muted,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (error != null) {
                    Text(
                        error,
                        style = MochiType.note,
                        color = tones.coral,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        item(key = "rules") {
            Column(Modifier.padding(top = 18.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(tones.soft)
                        .clickable { rulesOpen = !rulesOpen }
                        .padding(horizontal = 13.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "导入会怎么处理？",
                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = tones.ink,
                    )
                    Spacer(Modifier.weight(1f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            if (rulesOpen) "收起" else "展开",
                            style = MochiType.small.copy(fontSize = 10.5.sp),
                            color = tones.pine,
                        )
                        MochiGlyph(
                            key = if (rulesOpen) "chevron-up" else "chevron-down",
                            tint = tones.pine,
                            modifier = Modifier.size(11.dp),
                            strokeWidthDp = 2f,
                        )
                    }
                }
                if (rulesOpen) {
                    MochiCard(Modifier.padding(top = 8.dp)) {
                        listOf(
                            "来源有明确收/支方向：按来源方向。",
                            "来源没有方向：负金额算支出，正金额算收入。",
                            "转账、退款、报销、借贷本金保留专用类型，不伪装成普通收支。",
                            "无法判断方向的行留在预览里，行内选支出/收入。",
                            "同一交易号的疑似重复只提示，不静默删除。",
                            "确认导入只写账单和统计；账户余额保持不变。",
                        ).forEach { rule ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text("·", style = MochiType.small, color = tones.pine, modifier = Modifier.width(10.dp))
                                Text(rule, style = MochiType.note, color = tones.muted)
                            }
                        }
                    }
                }
            }
        }
        if (batches.isNotEmpty()) {
            item(key = "historyHead") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("最近导入", style = MochiType.section, color = tones.ink)
                    Spacer(Modifier.weight(1f))
                    Text("${batches.size} 次", style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.muted)
                }
            }
            val shown = if (showAllHistory) batches else batches.take(3)
            items(shown, key = { it.id }) { batch ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 7.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(tones.card)
                        .padding(horizontal = 13.dp, vertical = 11.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            batch.fileName.ifBlank { "未命名文件" },
                            style = MochiType.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            statusLabel(batch.status),
                            style = MochiType.small.copy(fontSize = 10.sp),
                            color = if (batch.status == ImportStatus.BATCH_UNDONE) tones.muted else tones.pine,
                        )
                    }
                    Text(
                        "${formatDate(batch.createdAt)} · 导入 ${batch.importedRows} · 跳过 ${batch.skippedRows} · 待确认 ${batch.pendingRows} · 重复 ${batch.duplicateRows}",
                        style = MochiType.small.copy(fontSize = 10.sp),
                        color = tones.muted,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                    if (batch.status != ImportStatus.BATCH_UNDONE) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (batch.status == ImportStatus.BATCH_PARTIAL && (batch.pendingRows > 0 || batch.failedRows > 0)) {
                                Text(
                                    "继续处理剩余 ${batch.pendingRows + batch.failedRows} 行",
                                    style = MochiType.small.copy(fontSize = 10.5.sp),
                                    color = tones.pine,
                                    modifier = Modifier
                                        .padding(top = 4.dp, end = 10.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onContinueBatch(batch) }
                                        .padding(vertical = 3.dp),
                                )
                            }
                            Text(
                                "撤销这批导入",
                                style = MochiType.small.copy(fontSize = 10.5.sp),
                                color = tones.coral,
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onUndoBatch(batch) }
                                    .padding(vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            if (batches.size > 3 && !showAllHistory) {
                item(key = "historyMore") {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showAllHistory = true }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "查看全部 ${batches.size} 次",
                            style = MochiType.small.copy(fontSize = 11.sp),
                            color = tones.pine,
                        )
                        MochiGlyph("chevron-down", tones.pine, Modifier.size(11.dp), 2f)
                    }
                }
            }
        } else {
            item(key = "historyEmpty") {
                Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                    Text("还没有导入批次", style = MochiType.small.copy(fontSize = 11.sp), color = tones.muted)
                    Text(
                        "导入完成后，可在这里按批次撤销该批流水。",
                        style = MochiType.small.copy(fontSize = 10.sp),
                        color = tones.muted.copy(alpha = .8f),
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewStage(
    plan: ImportPlan,
    rows: List<ImportRowEntity>,
    categories: List<CategoryEntity>,
    accounts: List<AccountWithBalance>,
    filter: String,
    query: String,
    page: Int,
    editId: String?,
    busy: Boolean,
    error: String?,
    recordWithdrawalFees: Boolean,
    onToggleRecordFees: () -> Unit,
    onQuickCreateChannel: (UnmatchedChannelSuggestion) -> Unit,
    onFilter: (String) -> Unit,
    onQuery: (String) -> Unit,
    onPage: (Int) -> Unit,
    onEdit: (ImportRowEntity) -> Unit,
    onToggle: (ImportRowEntity) -> Unit,
    onSetType: (ImportRowEntity, String) -> Unit,
    onSetCategory: (ImportRowEntity, String?) -> Unit,
    onApplyMerchantCategory: (ImportRowEntity, String) -> Unit,
    onSetAccount: (ImportRowEntity, String?, String?) -> Unit,
    onSetAmount: (ImportRowEntity, String) -> Unit,
    onSetDate: (ImportRowEntity, String) -> Unit,
    onLinkRefund: (ImportRowEntity) -> Unit = {},
    onSelectAll: (List<ImportRowEntity>) -> Unit,
    onSelectNone: (List<ImportRowEntity>) -> Unit,
    onInvert: (List<ImportRowEntity>) -> Unit,
    onBulkType: (String, List<ImportRowEntity>) -> Unit,
    onOpenBulkCategory: (List<ImportRowEntity>) -> Unit,
    onOpenChannelMap: () -> Unit,
    onCommit: () -> Unit,
    onBack: () -> Unit,
) {
    val tones = LocalTones.current
    val now = remember(rows) { System.currentTimeMillis() }
    val followUpIds = remember(plan.rows) {
        plan.rows.filter { needsImportFollowUp(it, plan.rows) }.mapTo(mutableSetOf()) { it.id }
    }
    val filtered = remember(rows, filter, query, followUpIds, now) {
        rows.filter { row ->
            val group = previewGroup(row, rows)
            val bucket = importBucket(row, rows, now)
            val typeOk = when (filter) {
                "all" -> true
                "pending" -> row.status != ImportStatus.IMPORTED &&
                    (row.id in followUpIds || needsImportFollowUp(row, rows))
                "write", "fix", "skip" -> row.status != ImportStatus.IMPORTED && bucket == filter
                "ready", "review", "blocked" -> group == filter
                "expense" -> row.normalizedType == EntryType.EXPENSE
                "income" -> row.normalizedType == EntryType.INCOME
                "other" -> row.normalizedType in EntryType.normal &&
                    (row.categoryId == null || row.categoryId == "cat-other-expense-other" || row.categoryId == "cat-other-income-other")
                "special" -> row.normalizedType in EntryType.special
                "unknown" -> row.status == ImportStatus.PENDING || row.normalizedType == "unknown"
                "duplicate" -> row.status == ImportStatus.DUPLICATE
                else -> true
            }
            val queryOk = query.isBlank() || listOf(row.merchant, row.rawLine, row.suggestedCategoryName, row.accountName, row.rawTransactionId)
                .any { it.contains(query, true) }
            typeOk && queryOk
        }
    }
    val pageSize = 25
    val maxPage = ((filtered.size - 1).coerceAtLeast(0)) / pageSize
    val currentPage = page.coerceIn(0, maxPage)
    val visible = filtered.drop(currentPage * pageSize).take(pageSize)
    val importableRows = rows.filter { it.status != ImportStatus.IMPORTED }
    val selected = importableRows.count { it.selected }
    val selectedUnknownInFilter = filtered.count { it.selected && it.status != ImportStatus.IMPORTED && it.normalizedType == "unknown" }
    val selectedNormalInFilter = filtered.count { it.selected && it.status != ImportStatus.IMPORTED && it.normalizedType in EntryType.normal }
    val hasChannels = rows.any { it.status != ImportStatus.IMPORTED && it.accountName.isNotBlank() }
    val sameMerchantCounts = remember(rows) {
        rows.filter { it.status != ImportStatus.IMPORTED && it.merchant.isNotBlank() }
            .groupingBy { it.normalizedType to it.merchant }
            .eachCount()
    }
    val activeAccountEntities = remember(accounts) { accounts.filter { !it.account.archived }.map { it.account } }
    val unmatchedChannels = remember(rows, activeAccountEntities) {
        ImportPlanner.detectUnmatchedChannels(rows, activeAccountEntities)
    }
    val detectedFeeMinor = remember(plan.totalWithdrawalFeeMinor, rows) {
        val fromRows = rows.filter { it.status != ImportStatus.IMPORTED && it.normalizedType == EntryType.TRANSFER }
            .sumOf { BillParser.extractFeeMinor(it.note) }
        maxOf(plan.totalWithdrawalFeeMinor, fromRows)
    }
    val writeRows = importableRows.filter { importBucket(it, rows, now) == "write" }
    val ready = writeRows.size
    val bucketCounts = remember(rows, now) {
        importableRows.groupingBy { importBucket(it, rows, now) }.eachCount()
    }
    val imported = rows.count { it.status == ImportStatus.IMPORTED }
    val expense = writeRows.filter { it.normalizedType == EntryType.EXPENSE }.sumOf { it.normalizedAmountMinor }
    val income = writeRows.filter { it.normalizedType == EntryType.INCOME }.sumOf { it.normalizedAmountMinor }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, top = 6.dp, end = 20.dp, bottom = 8.dp),
        ) {
            item(key = "file") {
                MochiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MochiGlyph(
                            key = "file",
                            tint = tones.pine,
                            modifier = Modifier
                                .size(20.dp)
                                .semantics { contentDescription = "导入文件" },
                            strokeWidthDp = 1.8f,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(plan.batch.fileName, style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${platformLabel(plan.batch.sourcePlatform)} · 解析 ${plan.batch.totalRows} 行",
                                style = MochiType.note,
                                color = tones.muted,
                            )
                        }
                        Text("更换", style = MochiType.note, color = tones.pine, modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable { onBack() }.padding(6.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "本次导入只增加账单和统计；不会修改微信、支付宝、银行卡的真实余额。",
                        style = MochiType.note,
                        color = tones.pine,
                    )
                    if (detectedFeeMinor > 0L) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (recordWithdrawalFees) tones.pineSoft else tones.soft)
                                .clickable { onToggleRecordFees() }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "提现服务费共 ${Money.formatMinor(detectedFeeMinor)}",
                                style = MochiType.note,
                                color = if (recordWithdrawalFees) tones.pineDeep else tones.inkSoft,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (recordWithdrawalFees) "✓ 单独记入手续费支出" else "不单独记账（点此开启）",
                                style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                                color = if (recordWithdrawalFees) tones.pine else tones.pine,
                            )
                        }
                    }
                    if (unmatchedChannels.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("一键建户：", style = MochiType.note, color = tones.inkSoft)
                            unmatchedChannels.take(3).forEach { suggestion ->
                                Text(
                                    "＋ 新建「${suggestion.accountName}」(${suggestion.affectedRowsCount}笔)",
                                    style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                                    color = tones.pineDeep,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tones.pineSoft)
                                        .clickable(enabled = !busy) { onQuickCreateChannel(suggestion) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
            item(key = "summary") {
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (filter == "pending") {
                        Pill("待处理 ${filtered.size}", true, { onFilter("all") }, small = true)
                    }
                    listOf(
                        "write" to "本次写入",
                        "fix" to "修正后可写入",
                        "skip" to "本次跳过",
                    ).forEach { (key, label) ->
                        Pill("$label ${bucketCounts[key] ?: 0}", filter == key, { onFilter(if (filter == key) "all" else key) }, small = true)
                    }
                }
                val hasUnlinkedRefund = importableRows.any {
                    it.normalizedType == EntryType.REFUND &&
                        it.linkedEntryId == null &&
                        importRowSettlementIssue(it, rows, now) == null
                }
                if (hasUnlinkedRefund) {
                    Text(
                        "「待关联原单」的退款也可先写入账本，关联原单后才会自动冲减对应支出。",
                        style = MochiType.note,
                        color = tones.inkSoft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            item(key = "tools") {
                MochiTextField(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = "搜索商户、原始行或交易号",
                    leading = { MochiGlyph("search", tones.muted, Modifier.size(17.dp), 1.8f) },
                )
                Spacer(Modifier.height(7.dp))
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "all" to "全部",
                        "pending" to "待处理",
                        "other" to "其他/未分类",
                        "expense" to "支出",
                        "income" to "收入",
                        "special" to "特殊",
                    ).forEach { (value, label) -> Pill(label, filter == value, { onFilter(value) }, small = true) }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("当前筛选全选", style = MochiType.note.copy(fontWeight = FontWeight.Medium), color = tones.pine, modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable { onSelectAll(filtered) }.padding(horizontal = 6.dp, vertical = 5.dp))
                    if (filtered.any { it.selected }) {
                        Text("取消选择", style = MochiType.note.copy(fontWeight = FontWeight.Medium), color = tones.inkSoft, modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable { onSelectNone(filtered) }.padding(horizontal = 6.dp, vertical = 5.dp))
                        Text("反选", style = MochiType.note.copy(fontWeight = FontWeight.Medium), color = tones.inkSoft, modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable { onInvert(filtered) }.padding(horizontal = 6.dp, vertical = 5.dp))
                    }
                    if (selectedNormalInFilter > 0) Text(
                        "批量改分类（$selectedNormalInFilter）",
                        style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp))
                            .clickable { onOpenBulkCategory(filtered) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                    )
                    if (hasChannels) Text(
                        "渠道批量映射",
                        style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp))
                            .clickable { onOpenChannelMap() }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                    )
                    if (selectedUnknownInFilter > 0) Text(
                        "未识别→支出（$selectedUnknownInFilter）",
                        style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp))
                            .clickable { onBulkType(EntryType.EXPENSE, filtered) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                    )
                    if (selectedUnknownInFilter > 0) Text(
                        "未识别→收入（$selectedUnknownInFilter）",
                        style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp))
                            .clickable { onBulkType(EntryType.INCOME, filtered) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                    )
                }
            }
            item(key = "rowsHead") {
                Text(
                    if (maxPage > 0) "第 ${currentPage + 1} / ${maxPage + 1} 页 · 当前筛选 ${filtered.size} 条"
                    else "当前筛选 ${filtered.size} 条",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
            items(visible, key = { it.id }) { row ->
                val sameMerchantOthers = if (row.merchant.isBlank()) 0 else {
                    ((sameMerchantCounts[row.normalizedType to row.merchant] ?: 1) - 1).coerceAtLeast(0)
                }
                ImportRowCard(
                    row = row,
                    allRows = rows,
                    categories = categories,
                    accounts = accounts,
                    sameMerchantOtherCount = sameMerchantOthers,
                    expanded = editId == row.id,
                    onToggle = { if (row.status != ImportStatus.IMPORTED) onToggle(row) },
                    onEdit = { if (row.status != ImportStatus.IMPORTED) onEdit(row) },
                    onSetType = { onSetType(row, it) },
                    onSetCategory = { onSetCategory(row, it) },
                    onApplyMerchantCategory = { onApplyMerchantCategory(row, it) },
                    onSetAccount = { primary, counter -> onSetAccount(row, primary, counter) },
                    onSetAmount = { value -> onSetAmount(row, value) },
                    onSetDate = { value -> onSetDate(row, value) },
                    onLinkRefund = { onLinkRefund(row) },
                )
            }
            if (maxPage > 0) item(key = "pager") {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
                    MochiButton("上一页", { onPage((currentPage - 1).coerceAtLeast(0)) }, primary = false, enabled = currentPage > 0)
                    Spacer(Modifier.width(8.dp))
                    MochiButton("下一页", { onPage((currentPage + 1).coerceAtMost(maxPage)) }, primary = false, enabled = currentPage < maxPage)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tones.card)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "本次写入 $ready 笔",
                    style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                    color = tones.ink,
                )
                Text(
                    buildList {
                        val fixCount = bucketCounts["fix"] ?: 0
                        val skipCount = bucketCounts["skip"] ?: 0
                        if (fixCount > 0) add("修正后可写入 $fixCount 笔")
                        if (skipCount > 0) add("本次跳过 $skipCount 笔")
                        if (imported > 0) add("已入账 $imported")
                        add("支出 ${Money.formatMinor(expense)}")
                        add("收入 ${Money.formatMinor(income)}")
                    }.joinToString(" · "),
                    style = MochiType.note,
                    color = tones.inkSoft,
                )
                if (error != null) Text(error, style = MochiType.note, color = tones.coral)
            }
            MochiButton(if (busy) "导入中…" else "确认写入 $ready 笔", onCommit, enabled = !busy && ready > 0)
        }
    }
}

private fun importBucket(
    row: ImportRowEntity,
    allRows: List<ImportRowEntity> = emptyList(),
    now: Long = System.currentTimeMillis(),
): String {
    val issue = importRowSettlementIssue(row, allRows, now)
    val norm = normalized(row, allRows)
    return when {
        row.selected && norm == ImportStatus.READY && issue == null -> "write"
        norm == ImportStatus.PENDING && issue == null -> "fix"
        else -> "skip"
    }
}

private fun normalized(row: ImportRowEntity, allRows: List<ImportRowEntity> = emptyList()): String = when {
    row.status == ImportStatus.IMPORTED -> ImportStatus.IMPORTED
    row.status == ImportStatus.DUPLICATE -> ImportStatus.DUPLICATE
    row.normalizedAmountMinor <= 0 || row.occurredAt == null -> ImportStatus.PENDING
    row.normalizedType !in EntryType.all -> ImportStatus.PENDING
    importRowSettlementIssue(row, allRows, System.currentTimeMillis()) != null -> ImportStatus.PENDING
    else -> ImportStatus.READY
}

private fun previewGroup(row: ImportRowEntity, allRows: List<ImportRowEntity> = emptyList()): String? = when {
    row.status == ImportStatus.IMPORTED -> null
    row.status == ImportStatus.DUPLICATE ||
        importRowSettlementIssue(row, allRows, System.currentTimeMillis()) != null -> "blocked"
    row.status == ImportStatus.FAILED || normalized(row, allRows) != ImportStatus.READY ||
        row.normalizedType == EntryType.REFUND && row.linkedEntryId == null -> "review"
    else -> "ready"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportRowCard(
    row: ImportRowEntity,
    allRows: List<ImportRowEntity>,
    categories: List<CategoryEntity>,
    accounts: List<AccountWithBalance>,
    sameMerchantOtherCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onSetType: (String) -> Unit,
    onSetCategory: (String?) -> Unit,
    onApplyMerchantCategory: (String) -> Unit,
    onSetAccount: (String?, String?) -> Unit,
    onSetAmount: (String) -> Unit,
    onSetDate: (String) -> Unit,
    onLinkRefund: () -> Unit = {},
) {
    val tones = LocalTones.current
    val now = System.currentTimeMillis()
    val status = normalized(row, allRows)
    val settlementIssue = importRowSettlementIssue(row, allRows, now)
    val editable = row.status != ImportStatus.IMPORTED && status != ImportStatus.DUPLICATE && settlementIssue == null
    val selectable = editable
    val unlinkedRefund = row.normalizedType == EntryType.REFUND && row.linkedEntryId == null && settlementIssue == null
    val suspectedManualDuplicate = row.message.startsWith("疑似与手记重复")
    var amountText by remember(row.id) {
        mutableStateOf(row.rawAmountText.ifBlank { Money.inputText(row.normalizedAmountMinor) })
    }
    val initialDate = row.occurredAt?.let {
        java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
    }.orEmpty()
    var dateText by remember(row.id) { mutableStateOf(initialDate) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(tones.card)
            .padding(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(21.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (row.selected) tones.pine else tones.soft)
                    .clickable(enabled = selectable) { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                if (row.selected) {
                    MochiGlyph(
                        key = "check",
                        tint = tones.card,
                        modifier = Modifier
                            .size(14.dp)
                            .semantics { contentDescription = "已选" },
                        strokeWidthDp = 2.2f,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(row.merchant.ifBlank { "未填写商户" }, style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${formatRowDate(row.occurredAt, row.timeKnown)} · 原始行 ${row.rowIndex}${if (row.accountName.isNotBlank()) " · ${row.accountName}" else ""}",
                    style = MochiType.note,
                    color = tones.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (row.normalizedAmountMinor > 0) Money.formatForType(row.normalizedType, row.normalizedAmountMinor) else row.rawAmountText,
                    style = MochiType.subMoney.copy(fontSize = 13.sp),
                    color = when (row.normalizedType) {
                        EntryType.INCOME, EntryType.REFUND, EntryType.REIMBURSEMENT -> tones.sage
                        else -> tones.coral
                    },
                )
                Text(
                    typeLabel(row.normalizedType),
                    style = MochiType.note.copy(fontSize = 9.sp),
                    color = if (status == ImportStatus.PENDING) tones.coral else tones.muted,
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (unlinkedRefund) {
                    Text(
                        "待关联原单",
                        style = MochiType.note.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        color = tones.ink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(tones.gold.copy(alpha = 0.16f))
                            .border(0.8.dp, tones.gold.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (suspectedManualDuplicate) {
                    Text(
                        "疑似与手记重复",
                        style = MochiType.note.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        color = tones.coral,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(tones.coralSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (row.suggestedCategoryName.isNotBlank()) {
                    Text(row.suggestedCategoryName, style = MochiType.note.copy(fontSize = 10.sp), color = tones.inkSoft)
                }
                if (status == ImportStatus.DUPLICATE) {
                    Text(
                        "同交易号重复",
                        style = MochiType.note.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        color = tones.coral,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(tones.coralSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    row.status == ImportStatus.IMPORTED -> "已入账"
                    !editable -> "本次跳过"
                    else -> "编辑"
                },
                style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                color = if (editable) tones.pine else tones.inkSoft,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = editable) { onEdit() }.padding(5.dp),
            )
        }
        if (row.message.isNotBlank()) {
            Text(row.message, style = MochiType.note.copy(fontSize = 9.5.sp), color = tones.coral, modifier = Modifier.padding(top = 2.dp))
        }
        if (expanded) {
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiTextField(
                    value = amountText,
                    onValueChange = { value ->
                        amountText = value.filter { it.isDigit() || it == '.' }
                        onSetAmount(amountText)
                    },
                    label = "金额（元）",
                    placeholder = "0.00",
                    modifier = Modifier.weight(1f),
                    keyboardType = KeyboardType.Decimal,
                )
                MochiTextField(
                    value = dateText,
                    onValueChange = { value ->
                        dateText = value.filter { it.isDigit() || it == '-' }.take(10)
                        onSetDate(dateText)
                    },
                    label = "日期",
                    placeholder = "YYYY-MM-DD",
                    modifier = Modifier.weight(1.35f),
                )
            }
            Text("交易类型", style = MochiType.label, color = tones.muted)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    EntryType.EXPENSE to "支出",
                    EntryType.INCOME to "收入",
                    EntryType.TRANSFER to "转账",
                    EntryType.REFUND to "退款",
                    EntryType.REIMBURSEMENT to "报销",
                    EntryType.LOAN_OUT to "借出",
                    EntryType.LOAN_IN to "借入",
                    EntryType.LOAN_REPAY to "还款",
                ).forEach { (value, label) -> Pill(label, row.normalizedType == value, { onSetType(value) }, small = true) }
            }
            Text(
                "导入只写入账本；不会创建、修改或删除任何资产流水。",
                style = MochiType.note.copy(fontSize = 9.5.sp),
                color = tones.muted,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (row.normalizedType == EntryType.REFUND) {
                Text("原消费关联", style = MochiType.label, color = tones.muted, modifier = Modifier.padding(top = 6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        row.linkedEntryId?.let { "已关联 $it" } ?: "未关联（净额不会自动冲减）",
                        style = MochiType.note.copy(fontSize = 10.sp),
                        color = if (row.linkedEntryId == null) tones.muted else tones.pine,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "选择",
                        style = MochiType.note,
                        color = tones.pine,
                        modifier = Modifier.clickable { onLinkRefund() }.padding(6.dp),
                    )
                }
            }
            if (row.normalizedType in setOf(EntryType.EXPENSE, EntryType.INCOME)) {
                val expectedType = if (row.normalizedType == EntryType.INCOME) "income" else "expense"
                val pool = categories.filter { !it.archived && it.entryType == expectedType }
                val parents = pool.filter { it.parentId == null }
                val currentCat = pool.firstOrNull { it.id == row.categoryId }
                val activeParentId = currentCat?.let { it.parentId ?: it.id }
                val children = if (activeParentId != null) pool.filter { it.parentId == activeParentId } else emptyList()
                var categoryQuery by remember(row.id) { mutableStateOf("") }

                Text("分类", style = MochiType.label, color = tones.muted, modifier = Modifier.padding(top = 6.dp))
                MochiTextField(categoryQuery, { categoryQuery = it }, placeholder = "搜索分类")
                if (categoryQuery.isBlank()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        parents.forEach { category ->
                            Pill(category.name, activeParentId == category.id, { onSetCategory(category.id) }, small = true)
                        }
                    }
                    if (children.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            children.forEach { child ->
                                Pill(child.name, row.categoryId == child.id, { onSetCategory(child.id) }, small = true)
                            }
                        }
                    }
                } else {
                    val term = categoryQuery.trim()
                    val matches = pool.filter { category ->
                        category.name.contains(term, ignoreCase = true) ||
                            com.mochi.ledger.data.BuiltInCategoryCatalog.aliasesByCategoryId[category.id].orEmpty()
                                .any { it.contains(term, ignoreCase = true) }
                    }
                    if (matches.isEmpty()) Text("没有找到分类", style = MochiType.note, color = tones.muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        matches.forEach { category ->
                            val name = parents.firstOrNull { it.id == category.parentId }?.let { "${it.name} / ${category.name}" } ?: category.name
                            Pill(name, row.categoryId == category.id, { onSetCategory(category.id); categoryQuery = "" }, small = true)
                        }
                    }
                }
                val rowCategoryId = row.categoryId
                if (row.merchant.isNotBlank() && rowCategoryId != null) {
                    Text(
                        if (sameMerchantOtherCount > 0) "同步同商户其余 $sameMerchantOtherCount 笔并记住规则" else "记住该商户分类规则",
                        style = MochiType.note.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(tones.pineSoft)
                            .clickable { onApplyMerchantCategory(rowCategoryId) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }
            if (row.normalizedType in setOf(
                    EntryType.EXPENSE,
                    EntryType.INCOME,
                    EntryType.TRANSFER,
                    EntryType.LOAN_OUT,
                    EntryType.LOAN_IN,
                    EntryType.LOAN_REPAY,
                )
            ) {
                Text("账户映射（可选）", style = MochiType.label, color = tones.muted, modifier = Modifier.padding(top = 8.dp))
                Text(
                    when (row.normalizedType) {
                        EntryType.TRANSFER -> "选择转出/转入账户；关联用于筛选，账户余额保持原值。"
                        EntryType.LOAN_REPAY -> "选择还款账户和借入账户；关联用于筛选，账户余额保持原值。"
                        EntryType.LOAN_OUT -> "选择借出账户；关联用于筛选，账户余额保持原值。"
                        EntryType.LOAN_IN -> "选择借入账户；关联用于筛选，账户余额保持原值。"
                        EntryType.INCOME -> "选择收款账户；关联用于筛选，账户余额保持原值。"
                        else -> "选择支付账户；关联用于筛选，账户余额保持原值。"
                    },
                    style = MochiType.note.copy(fontSize = 9.5.sp),
                    color = tones.muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
                val activeAccounts = accounts.filter { !it.account.archived }
                val paired = row.normalizedType in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)
                AccountMappingRow(
                    label = if (paired) "转出 / 还款账户" else "账户",
                    accounts = activeAccounts,
                    selectedId = row.primaryAccountId,
                    onSelect = { onSetAccount(it, row.counterAccountId) },
                )
                if (paired) {
                    AccountMappingRow(
                        label = "转入 / 借入账户",
                        accounts = activeAccounts,
                        selectedId = row.counterAccountId,
                        onSelect = { onSetAccount(row.primaryAccountId, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountMappingRow(
    label: String,
    accounts: List<AccountWithBalance>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    val tones = LocalTones.current
    Text(label, style = MochiType.note.copy(fontSize = 9.5.sp), color = tones.muted, modifier = Modifier.padding(top = 5.dp))
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(if (selectedId == null) tones.pineSoft else tones.soft)
                .clickable { onSelect(null) }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("仅账本", style = MochiType.note, color = if (selectedId == null) tones.pine else tones.muted)
        }
        accounts.forEach { item ->
            val selected = selectedId == item.account.id
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) tones.pineSoft else tones.soft)
                    .clickable { onSelect(item.account.id) }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountBrandIcon(
                    name = item.account.name,
                    type = item.account.type,
                    subtype = item.account.subtype,
                    tint = tones.pine,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    item.account.name,
                    style = MochiType.note,
                    color = if (selected) tones.pine else tones.inkSoft,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultStage(
    result: MochiRepository.ImportCommitResult?,
    rows: List<ImportRowEntity>,
    fileName: String,
    platform: String,
    busy: Boolean,
    error: String?,
    onOpenBills: () -> Unit,
    onReview: (String) -> Unit,
    onUndo: () -> Unit,
    onAgain: () -> Unit,
) {
    val tones = LocalTones.current
    val now = remember(rows) { System.currentTimeMillis() }
    val fixRemaining = rows.count { needsImportFollowUp(it, rows, now) }
    val skipRemaining = rows.count { it.status != ImportStatus.IMPORTED && !needsImportFollowUp(it, rows, now) }
    val importedCounts = rows.filter { it.status == ImportStatus.IMPORTED }.groupingBy { it.normalizedType }.eachCount()
    val writtenCount = importedCounts.values.sum()
    Column(Modifier.fillMaxSize().background(tones.paper).verticalScroll(rememberScrollState()).padding(20.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(tones.pineSoft),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(
                    key = if (fixRemaining > 0) "info" else "check",
                    tint = tones.pine,
                    modifier = Modifier
                        .size(28.dp)
                        .semantics { contentDescription = if (fixRemaining > 0) "仍需核对" else "导入完成" },
                    strokeWidthDp = 1.9f,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(if (fixRemaining > 0) "部分账单修正后可写入" else "这次导入完成", style = MochiType.section, color = tones.ink)
            Text(
                if (result == null) "" else buildList {
                    add("本次写入 $writtenCount")
                    if (fixRemaining > 0) add("修正后可写入 $fixRemaining")
                    if (skipRemaining > 0) add("本次跳过 $skipRemaining")
                    if (result.duplicates > 0) add("其中重复 ${result.duplicates}")
                }.joinToString(" · "),
                style = MochiType.small,
                color = tones.inkSoft,
                modifier = Modifier.padding(top = 5.dp),
            )
            Text("本次写入账单，账户余额保持不变。", style = MochiType.note, color = tones.pine, modifier = Modifier.padding(top = 5.dp))
        }
        Spacer(Modifier.height(12.dp))
        MochiCard {
            Text("本批构成", style = MochiType.section, color = tones.ink)
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    EntryType.EXPENSE, EntryType.INCOME, EntryType.TRANSFER,
                    EntryType.REFUND, EntryType.REIMBURSEMENT,
                    EntryType.LOAN_OUT, EntryType.LOAN_IN, EntryType.LOAN_REPAY,
                ).forEach { type ->
                    val count = importedCounts[type] ?: 0
                    if (count > 0) {
                        Text(
                            "${typeLabel(type)} $count",
                            style = MochiType.small.copy(fontSize = 10.sp),
                            color = tones.inkSoft,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(tones.soft)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                val unknown = importedCounts["unknown"] ?: 0
                if (unknown > 0) {
                    Text(
                        "待确认 $unknown",
                        style = MochiType.small.copy(fontSize = 10.sp),
                        color = tones.coral,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(tones.coralSoft).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                "来源 ${platformLabel(platform)} · $fileName",
                style = MochiType.small.copy(fontSize = 10.5.sp),
                color = tones.muted,
                modifier = Modifier.padding(top = 7.dp),
            )
            if (fixRemaining > 0) {
                Text(
                    "也可以稍后从「最近导入」继续核对。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        if (error != null) {
            Text(error, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(bottom = 8.dp))
        }
        if (fixRemaining > 0) {
            MochiButton("继续处理 $fixRemaining 笔（修正后可写入）", { onReview("pending") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
            Spacer(Modifier.height(8.dp))
        }
        MochiButton("查看导入账单", onOpenBills, modifier = Modifier.fillMaxWidth(), primary = fixRemaining == 0)
        Spacer(Modifier.height(8.dp))
        if (skipRemaining > 0) {
            MochiButton("查看 $skipRemaining 笔本次跳过", { onReview("skip") }, modifier = Modifier.fillMaxWidth(), primary = false, enabled = !busy)
            Spacer(Modifier.height(8.dp))
        }
        MochiButton("继续导入", onAgain, modifier = Modifier.fillMaxWidth(), primary = false)
        Spacer(Modifier.height(8.dp))
        MochiButton(if (busy) "正在撤销…" else "撤销本次导入", onUndo, modifier = Modifier.fillMaxWidth(), primary = false, enabled = !busy)
    }
}

private fun typeLabel(type: String): String = when (type) {
    EntryType.EXPENSE -> "支出"
    EntryType.INCOME -> "收入"
    EntryType.TRANSFER -> "转账"
    EntryType.REFUND -> "退款"
    EntryType.REIMBURSEMENT -> "报销"
    EntryType.LOAN_OUT -> "借出"
    EntryType.LOAN_IN -> "借入"
    EntryType.LOAN_REPAY -> "还款"
    else -> "待确认"
}

private fun platformLabel(platform: String): String = when (platform) {
    "wechat" -> "微信"
    "alipay" -> "支付宝"
    "bank" -> "银行"
    "ledger" -> "记账导出"
    else -> "通用账单"
}

private fun statusLabel(status: String): String = when (status) {
    ImportStatus.BATCH_COMMITTED -> "已导入"
    ImportStatus.BATCH_PARTIAL -> "部分导入"
    ImportStatus.BATCH_UNDONE -> "已撤销"
    else -> status
}

private fun formatDate(millis: Long?): String {
    if (millis == null) return "缺少时间"
    return SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(millis))
}

private fun formatRowDate(millis: Long?, timeKnown: Boolean): String {
    if (millis == null) return "缺少时间"
    if (!timeKnown) return SimpleDateFormat("M月d日", Locale.CHINA).format(Date(millis)) + " · 仅日期"
    return SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(millis))
}
