package com.mochi.ledger.feature.billimport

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.BuiltInCategoryCatalog
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.bill.BillParser
import com.mochi.ledger.data.bill.ImportPlan
import com.mochi.ledger.data.bill.ImportPlanner
import com.mochi.ledger.data.bill.UnmatchedChannelSuggestion
import com.mochi.ledger.data.bill.importRowSettlementIssue
import com.mochi.ledger.data.bill.needsImportFollowUp
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

@Immutable
internal data class ImportPreviewModel(
    val plan: ImportPlan,
    val rows: List<ImportRowEntity>,
    val categories: List<CategoryEntity>,
    val accounts: List<AccountWithBalance>,
    val filter: String,
    val query: String,
    val page: Int,
    val editId: String?,
    val busy: Boolean,
    val error: String?,
    val recordWithdrawalFees: Boolean,
)

@Immutable
internal data class ImportPreviewActions(
    val onToggleRecordFees: () -> Unit,
    val onQuickCreateChannel: (UnmatchedChannelSuggestion) -> Unit,
    val onFilter: (String) -> Unit,
    val onQuery: (String) -> Unit,
    val onPage: (Int) -> Unit,
    val onEdit: (ImportRowEntity) -> Unit,
    val onToggle: (ImportRowEntity) -> Unit,
    val onSetType: (ImportRowEntity, String) -> Unit,
    val onSetCategory: (ImportRowEntity, String?) -> Unit,
    val onApplyMerchantCategory: (ImportRowEntity, String) -> Unit,
    val onSetAccount: (ImportRowEntity, String?, String?) -> Unit,
    val onSetAmount: (ImportRowEntity, String) -> Unit,
    val onSetDate: (ImportRowEntity, String) -> Unit,
    val onLinkRefund: (ImportRowEntity) -> Unit,
    val onSelectAll: (List<ImportRowEntity>) -> Unit,
    val onSelectNone: (List<ImportRowEntity>) -> Unit,
    val onInvert: (List<ImportRowEntity>) -> Unit,
    val onBulkType: (String, List<ImportRowEntity>) -> Unit,
    val onOpenBulkCategory: (List<ImportRowEntity>) -> Unit,
    val onOpenChannelMap: () -> Unit,
    val onCommit: () -> Unit,
    val onBack: () -> Unit,
)

internal fun importBucket(
    row: ImportRowEntity,
    allRows: List<ImportRowEntity> = emptyList(),
    now: Long = System.currentTimeMillis(),
): String {
    val issue = importRowSettlementIssue(row, allRows, now)
    val norm = normalizedImportStatus(row, allRows)
    return when {
        row.selected && norm == ImportStatus.READY && issue == null -> "write"
        norm == ImportStatus.PENDING && issue == null -> "fix"
        else -> "skip"
    }
}

internal fun normalizedImportStatus(row: ImportRowEntity, allRows: List<ImportRowEntity> = emptyList()): String = when {
    row.status == ImportStatus.IMPORTED -> ImportStatus.IMPORTED
    row.status == ImportStatus.DUPLICATE -> ImportStatus.DUPLICATE
    row.normalizedAmountMinor <= 0 || row.occurredAt == null -> ImportStatus.PENDING
    row.normalizedType !in EntryType.all -> ImportStatus.PENDING
    importRowSettlementIssue(row, allRows, System.currentTimeMillis()) != null -> ImportStatus.PENDING
    else -> ImportStatus.READY
}

internal fun previewGroup(row: ImportRowEntity, allRows: List<ImportRowEntity> = emptyList()): String? = when {
    row.status == ImportStatus.IMPORTED -> null
    row.status == ImportStatus.DUPLICATE ||
        importRowSettlementIssue(row, allRows, System.currentTimeMillis()) != null -> "blocked"
    row.status == ImportStatus.FAILED || normalizedImportStatus(row, allRows) != ImportStatus.READY ||
        (row.normalizedType == EntryType.REFUND && row.linkedEntryId == null) -> "review"
    else -> "ready"
}

private fun filterPreviewRows(
    rows: List<ImportRowEntity>,
    filter: String,
    query: String,
    followUpIds: Set<String>,
    now: Long,
): List<ImportRowEntity> = rows.filter { row ->
    val group = previewGroup(row, rows)
    val bucket = importBucket(row, rows, now)
    val typeOk = matchesPreviewFilter(row, filter, group, bucket, rows, followUpIds)
    val queryOk = query.isBlank() ||
        listOf(row.merchant, row.rawLine, row.suggestedCategoryName, row.accountName, row.rawTransactionId)
            .any { it.contains(query, true) }
    typeOk && queryOk
}

private fun matchesPreviewFilter(
    row: ImportRowEntity,
    filter: String,
    group: String?,
    bucket: String,
    allRows: List<ImportRowEntity>,
    followUpIds: Set<String>,
): Boolean = when (filter) {
    "all" -> true
    "pending" -> row.status != ImportStatus.IMPORTED && (row.id in followUpIds || needsImportFollowUp(row, allRows))
    "write", "fix", "skip" -> row.status != ImportStatus.IMPORTED && bucket == filter
    "ready", "review", "blocked" -> group == filter
    else -> matchesTypeOrCategoryFilter(row, filter)
}

private fun matchesTypeOrCategoryFilter(row: ImportRowEntity, filter: String): Boolean = when (filter) {
    "expense" -> row.normalizedType == EntryType.EXPENSE
    "income" -> row.normalizedType == EntryType.INCOME
    "other" -> row.normalizedType in EntryType.normal &&
        (row.categoryId == null || row.categoryId == "cat-other-expense-other" || row.categoryId == "cat-other-income-other")
    "special" -> row.normalizedType in EntryType.special
    "unknown" -> row.status == ImportStatus.PENDING || row.normalizedType == "unknown"
    "duplicate" -> row.status == ImportStatus.DUPLICATE
    else -> true
}

@Composable
internal fun PreviewStage(
    model: ImportPreviewModel,
    actions: ImportPreviewActions,
) {
    val rows = model.rows
    val now = remember(rows) { System.currentTimeMillis() }
    val followUpIds = remember(model.plan.rows) {
        model.plan.rows.filter { needsImportFollowUp(it, model.plan.rows) }.mapTo(mutableSetOf()) { it.id }
    }
    val filtered = remember(rows, model.filter, model.query, followUpIds, now) {
        filterPreviewRows(rows, model.filter, model.query, followUpIds, now)
    }
    val pageSize = 25
    val maxPage = ((filtered.size - 1).coerceAtLeast(0)) / pageSize
    val currentPage = model.page.coerceIn(0, maxPage)
    val visible = filtered.drop(currentPage * pageSize).take(pageSize)
    val importableRows = rows.filter { it.status != ImportStatus.IMPORTED }
    val sameMerchantCounts = remember(rows) {
        rows.filter { it.status != ImportStatus.IMPORTED && it.merchant.isNotBlank() }
            .groupingBy { it.normalizedType to it.merchant }
            .eachCount()
    }
    val activeAccountEntities = remember(model.accounts) { model.accounts.filter { !it.account.archived }.map { it.account } }
    val unmatchedChannels = remember(rows, activeAccountEntities) {
        ImportPlanner.detectUnmatchedChannels(rows, activeAccountEntities)
    }
    val detectedFeeMinor = remember(model.plan.totalWithdrawalFeeMinor, rows) {
        val fromRows = rows.filter { it.status != ImportStatus.IMPORTED && it.normalizedType == EntryType.TRANSFER }
            .sumOf { BillParser.extractFeeMinor(it.note) }
        maxOf(model.plan.totalWithdrawalFeeMinor, fromRows)
    }
    val writeRows = importableRows.filter { importBucket(it, rows, now) == "write" }
    val bucketCounts = remember(rows, now) { importableRows.groupingBy { importBucket(it, rows, now) }.eachCount() }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, top = 6.dp, end = 20.dp, bottom = 8.dp),
        ) {
            item(key = "file") {
                PreviewFileSummaryCard(
                    plan = model.plan,
                    detectedFeeMinor = detectedFeeMinor,
                    recordWithdrawalFees = model.recordWithdrawalFees,
                    unmatchedChannels = unmatchedChannels,
                    busy = model.busy,
                    onToggleRecordFees = actions.onToggleRecordFees,
                    onQuickCreateChannel = actions.onQuickCreateChannel,
                    onBack = actions.onBack,
                )
            }
            item(key = "summary") {
                PreviewBucketSummaryRow(
                    filter = model.filter,
                    filteredSize = filtered.size,
                    bucketCounts = bucketCounts,
                    importableRows = importableRows,
                    allRows = rows,
                    now = now,
                    onFilter = actions.onFilter,
                )
            }
            item(key = "tools") {
                PreviewToolbarSection(
                    model = model,
                    filtered = filtered,
                    hasChannels = rows.any { it.status != ImportStatus.IMPORTED && it.accountName.isNotBlank() },
                    actions = actions,
                )
            }
            item(key = "rowsHead") {
                Text(
                    if (maxPage > 0) "第 ${currentPage + 1} / ${maxPage + 1} 页 · 当前筛选 ${filtered.size} 条"
                    else "当前筛选 ${filtered.size} 条",
                    style = MochiType.note,
                    color = LocalTones.current.muted,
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
                    categories = model.categories,
                    accounts = model.accounts,
                    sameMerchantOtherCount = sameMerchantOthers,
                    expanded = model.editId == row.id,
                    actions = actions,
                )
            }
            if (maxPage > 0) {
                item(key = "pager") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
                        MochiButton(
                            "上一页",
                            { actions.onPage((currentPage - 1).coerceAtLeast(0)) },
                            primary = false,
                            enabled = currentPage > 0,
                        )
                        Spacer(Modifier.width(8.dp))
                        MochiButton(
                            "下一页",
                            { actions.onPage((currentPage + 1).coerceAtMost(maxPage)) },
                            primary = false,
                            enabled = currentPage < maxPage,
                        )
                    }
                }
            }
        }
        PreviewCommitFooter(
            ready = writeRows.size,
            fixCount = bucketCounts["fix"] ?: 0,
            skipCount = bucketCounts["skip"] ?: 0,
            importedCount = rows.count { it.status == ImportStatus.IMPORTED },
            expense = writeRows.filter { it.normalizedType == EntryType.EXPENSE }.sumOf { it.normalizedAmountMinor },
            income = writeRows.filter { it.normalizedType == EntryType.INCOME }.sumOf { it.normalizedAmountMinor },
            busy = model.busy,
            error = model.error,
            onCommit = actions.onCommit,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewFileSummaryCard(
    plan: ImportPlan,
    detectedFeeMinor: Long,
    recordWithdrawalFees: Boolean,
    unmatchedChannels: List<UnmatchedChannelSuggestion>,
    busy: Boolean,
    onToggleRecordFees: () -> Unit,
    onQuickCreateChannel: (UnmatchedChannelSuggestion) -> Unit,
    onBack: () -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MochiGlyph(
                key = "file",
                tint = tones.pine,
                modifier = Modifier.size(20.dp).semantics { contentDescription = "导入文件" },
                strokeWidthDp = 1.8f,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    plan.batch.fileName,
                    style = MochiType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${platformLabel(plan.batch.sourcePlatform)} · 解析 ${plan.batch.totalRows} 行",
                    style = MochiType.note,
                    color = tones.muted,
                )
            }
            Text(
                "更换",
                style = MochiType.note,
                color = tones.pine,
                modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable(onClick = onBack).padding(6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("本次导入只增加账单和统计；不会修改微信、支付宝、银行卡的真实余额。", style = MochiType.note, color = tones.pine)
        if (detectedFeeMinor > 0L) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (recordWithdrawalFees) tones.pineSoft else tones.soft)
                    .clickable(onClick = onToggleRecordFees)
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
                    color = tones.pine,
                )
            }
        }
        if (unmatchedChannels.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewBucketSummaryRow(
    filter: String,
    filteredSize: Int,
    bucketCounts: Map<String, Int>,
    importableRows: List<ImportRowEntity>,
    allRows: List<ImportRowEntity>,
    now: Long,
    onFilter: (String) -> Unit,
) {
    val tones = LocalTones.current
    Spacer(Modifier.height(6.dp))
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (filter == "pending") Pill("待处理 $filteredSize", true, { onFilter("all") }, small = true)
        listOf("write" to "本次写入", "fix" to "修正后可写入", "skip" to "本次跳过").forEach { (key, label) ->
            Pill("$label ${bucketCounts[key] ?: 0}", filter == key, { onFilter(if (filter == key) "all" else key) }, small = true)
        }
    }
    val hasUnlinkedRefund = importableRows.any {
        it.normalizedType == EntryType.REFUND &&
            it.linkedEntryId == null &&
            importRowSettlementIssue(it, allRows, now) == null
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewToolbarSection(
    model: ImportPreviewModel,
    filtered: List<ImportRowEntity>,
    hasChannels: Boolean,
    actions: ImportPreviewActions,
) {
    val tones = LocalTones.current
    val selectedUnknownInFilter = filtered.count {
        it.selected && it.status != ImportStatus.IMPORTED && it.normalizedType == "unknown"
    }
    val selectedNormalInFilter = filtered.count {
        it.selected && it.status != ImportStatus.IMPORTED && it.normalizedType in EntryType.normal
    }
    MochiTextField(
        value = model.query,
        onValueChange = actions.onQuery,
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
            "all" to "全部", "pending" to "待处理", "other" to "其他/未分类",
            "expense" to "支出", "income" to "收入", "special" to "特殊",
        ).forEach { (value, label) -> Pill(label, model.filter == value, { actions.onFilter(value) }, small = true) }
    }
    Spacer(Modifier.height(6.dp))
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ToolbarActionLink("当前筛选全选", tones.pine) { actions.onSelectAll(filtered) }
        if (filtered.any { it.selected }) {
            ToolbarActionLink("取消选择", tones.inkSoft) { actions.onSelectNone(filtered) }
            ToolbarActionLink("反选", tones.inkSoft) { actions.onInvert(filtered) }
        }
        if (selectedNormalInFilter > 0) {
            ToolbarActionLink("批量改分类（$selectedNormalInFilter）", tones.pine) { actions.onOpenBulkCategory(filtered) }
        }
        if (hasChannels) ToolbarActionLink("渠道批量映射", tones.pine, actions.onOpenChannelMap)
        if (selectedUnknownInFilter > 0) {
            ToolbarActionLink("未识别→支出（$selectedUnknownInFilter）", tones.pine) {
                actions.onBulkType(EntryType.EXPENSE, filtered)
            }
            ToolbarActionLink("未识别→收入（$selectedUnknownInFilter）", tones.pine) {
                actions.onBulkType(EntryType.INCOME, filtered)
            }
        }
    }
}

@Composable
private fun ToolbarActionLink(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Text(
        text,
        style = MochiType.note.copy(fontWeight = FontWeight.Medium),
        color = color,
        modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 5.dp),
    )
}

@Composable
private fun PreviewCommitFooter(
    ready: Int,
    fixCount: Int,
    skipCount: Int,
    importedCount: Int,
    expense: Long,
    income: Long,
    busy: Boolean,
    error: String?,
    onCommit: () -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().background(tones.card).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("本次写入 $ready 笔", style = MochiType.small.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
            Text(
                buildList {
                    if (fixCount > 0) add("修正后可写入 $fixCount 笔")
                    if (skipCount > 0) add("本次跳过 $skipCount 笔")
                    if (importedCount > 0) add("已入账 $importedCount")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportRowCard(
    row: ImportRowEntity,
    allRows: List<ImportRowEntity>,
    categories: List<CategoryEntity>,
    accounts: List<AccountWithBalance>,
    sameMerchantOtherCount: Int,
    expanded: Boolean,
    actions: ImportPreviewActions,
) {
    val tones = LocalTones.current
    val now = System.currentTimeMillis()
    val status = normalizedImportStatus(row, allRows)
    val settlementIssue = importRowSettlementIssue(row, allRows, now)
    val editable = row.status != ImportStatus.IMPORTED && status != ImportStatus.DUPLICATE && settlementIssue == null
    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(13.dp)).background(tones.card).padding(11.dp),
    ) {
        ImportRowHeader(row = row, status = status, selectable = editable, onToggle = {
            if (row.status != ImportStatus.IMPORTED) actions.onToggle(row)
        })
        Spacer(Modifier.height(5.dp))
        ImportRowStatusBar(
            row = row,
            status = status,
            settlementIssue = settlementIssue,
            editable = editable,
            onEdit = { if (row.status != ImportStatus.IMPORTED) actions.onEdit(row) },
        )
        if (row.message.isNotBlank()) {
            Text(row.message, style = MochiType.note.copy(fontSize = 9.5.sp), color = tones.coral, modifier = Modifier.padding(top = 2.dp))
        }
        if (expanded) {
            ImportRowExpandedEditor(
                row = row,
                categories = categories,
                accounts = accounts,
                sameMerchantOtherCount = sameMerchantOtherCount,
                actions = actions,
            )
        }
    }
}

@Composable
private fun ImportRowHeader(
    row: ImportRowEntity,
    status: String,
    selectable: Boolean,
    onToggle: () -> Unit,
) {
    val tones = LocalTones.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(21.dp).clip(RoundedCornerShape(6.dp))
                .background(if (row.selected) tones.pine else tones.soft)
                .clickable(enabled = selectable, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            if (row.selected) {
                MochiGlyph(
                    key = "check",
                    tint = tones.card,
                    modifier = Modifier.size(14.dp).semantics { contentDescription = "已选" },
                    strokeWidthDp = 2.2f,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                row.merchant.ifBlank { "未填写商户" },
                style = MochiType.body.copy(fontWeight = FontWeight.SemiBold),
                color = tones.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val channelSuffix = if (row.accountName.isNotBlank()) " · ${row.accountName}" else ""
            Text(
                "${formatRowDate(row.occurredAt, row.timeKnown)} · 原始行 ${row.rowIndex}$channelSuffix",
                style = MochiType.note,
                color = tones.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            val amtText = if (row.normalizedAmountMinor > 0) Money.formatForType(row.normalizedType, row.normalizedAmountMinor)
            else row.rawAmountText
            Text(
                amtText,
                style = MochiType.subMoney.copy(fontSize = 13.sp),
                color = if (row.normalizedType in setOf(EntryType.INCOME, EntryType.REFUND, EntryType.REIMBURSEMENT)) {
                    tones.sage
                } else {
                    tones.coral
                },
            )
            Text(
                typeLabel(row.normalizedType),
                style = MochiType.note.copy(fontSize = 9.sp),
                color = if (status == ImportStatus.PENDING) tones.coral else tones.muted,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportRowStatusBar(
    row: ImportRowEntity,
    status: String,
    settlementIssue: String?,
    editable: Boolean,
    onEdit: () -> Unit,
) {
    val tones = LocalTones.current
    val unlinkedRefund = row.normalizedType == EntryType.REFUND && row.linkedEntryId == null && settlementIssue == null
    val suspectedManualDuplicate = row.message.startsWith("疑似与手记重复")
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
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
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
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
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
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .background(tones.coralSoft)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        val actionText = when {
            row.status == ImportStatus.IMPORTED -> "已入账"
            !editable -> "本次跳过"
            else -> "编辑"
        }
        Text(
            actionText,
            style = MochiType.note.copy(fontWeight = FontWeight.Medium),
            color = if (editable) tones.pine else tones.inkSoft,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = editable, onClick = onEdit).padding(5.dp),
        )
    }
}

@Composable
private fun ImportRowExpandedEditor(
    row: ImportRowEntity,
    categories: List<CategoryEntity>,
    accounts: List<AccountWithBalance>,
    sameMerchantOtherCount: Int,
    actions: ImportPreviewActions,
) {
    val tones = LocalTones.current
    var amountText by remember(row.id) { mutableStateOf(row.rawAmountText.ifBlank { Money.inputText(row.normalizedAmountMinor) }) }
    val initialDate = row.occurredAt?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }.orEmpty()
    var dateText by remember(row.id) { mutableStateOf(initialDate) }

    Spacer(Modifier.height(7.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MochiTextField(
            value = amountText,
            onValueChange = { value ->
                amountText = value.filter { it.isDigit() || it == '.' }
                actions.onSetAmount(row, amountText)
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
                actions.onSetDate(row, dateText)
            },
            label = "日期",
            placeholder = "YYYY-MM-DD",
            modifier = Modifier.weight(1.35f),
        )
    }
    Text("交易类型", style = MochiType.label, color = tones.muted)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
            EntryType.EXPENSE to "支出", EntryType.INCOME to "收入", EntryType.TRANSFER to "转账",
            EntryType.REFUND to "退款", EntryType.REIMBURSEMENT to "报销", EntryType.LOAN_OUT to "借出",
            EntryType.LOAN_IN to "借入", EntryType.LOAN_REPAY to "还款",
        ).forEach { (value, label) -> Pill(label, row.normalizedType == value, { actions.onSetType(row, value) }, small = true) }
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
                modifier = Modifier.clickable { actions.onLinkRefund(row) }.padding(6.dp),
            )
        }
    }
    if (row.normalizedType in setOf(EntryType.EXPENSE, EntryType.INCOME)) {
        ImportRowCategoryPicker(row, categories, sameMerchantOtherCount, actions)
    }
    val accountTypes = setOf(
        EntryType.EXPENSE, EntryType.INCOME, EntryType.TRANSFER,
        EntryType.LOAN_OUT, EntryType.LOAN_IN, EntryType.LOAN_REPAY,
    )
    if (row.normalizedType in accountTypes) {
        ImportRowAccountSection(row, accounts, actions)
    }
}

@Composable
private fun ImportRowCategoryPicker(
    row: ImportRowEntity,
    categories: List<CategoryEntity>,
    sameMerchantOtherCount: Int,
    actions: ImportPreviewActions,
) {
    val tones = LocalTones.current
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
        ImportRowCategoryBrowse(row, parents, children, activeParentId, actions)
    } else {
        ImportRowCategorySearch(
            row = row,
            pool = pool,
            parents = parents,
            query = categoryQuery,
            onPicked = { categoryId ->
                actions.onSetCategory(row, categoryId)
                categoryQuery = ""
            },
        )
    }
    row.categoryId?.takeIf { row.merchant.isNotBlank() }?.let { rowCategoryId ->
        Text(
            if (sameMerchantOtherCount > 0) "同步同商户其余 $sameMerchantOtherCount 笔并记住规则" else "记住该商户分类规则",
            style = MochiType.note.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
            color = tones.pine,
            modifier = Modifier
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(tones.pineSoft)
                .clickable { actions.onApplyMerchantCategory(row, rowCategoryId) }
                .padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun ImportRowCategoryBrowse(
    row: ImportRowEntity,
    parents: List<CategoryEntity>,
    children: List<CategoryEntity>,
    activeParentId: String?,
    actions: ImportPreviewActions,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        parents.forEach { category ->
            Pill(category.name, activeParentId == category.id, { actions.onSetCategory(row, category.id) }, small = true)
        }
    }
    if (children.isNotEmpty()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            children.forEach { child ->
                Pill(child.name, row.categoryId == child.id, { actions.onSetCategory(row, child.id) }, small = true)
            }
        }
    }
}

@Composable
private fun ImportRowCategorySearch(
    row: ImportRowEntity,
    pool: List<CategoryEntity>,
    parents: List<CategoryEntity>,
    query: String,
    onPicked: (String) -> Unit,
) {
    val tones = LocalTones.current
    val term = query.trim()
    val matches = pool.filter { category ->
        category.name.contains(term, ignoreCase = true) ||
            BuiltInCategoryCatalog.aliasesByCategoryId[category.id].orEmpty().any { it.contains(term, ignoreCase = true) }
    }
    if (matches.isEmpty()) Text("没有找到分类", style = MochiType.note, color = tones.muted)
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        matches.forEach { category ->
            val name = parents.firstOrNull { it.id == category.parentId }?.let { "${it.name} / ${category.name}" } ?: category.name
            Pill(name, row.categoryId == category.id, { onPicked(category.id) }, small = true)
        }
    }
}

@Composable
private fun ImportRowAccountSection(
    row: ImportRowEntity,
    accounts: List<AccountWithBalance>,
    actions: ImportPreviewActions,
) {
    val tones = LocalTones.current
    Text("账户映射（可选）", style = MochiType.label, color = tones.muted, modifier = Modifier.padding(top = 8.dp))
    val hint = when (row.normalizedType) {
        EntryType.TRANSFER -> "选择转出/转入账户；关联用于筛选，账户余额保持原值。"
        EntryType.LOAN_REPAY -> "选择还款账户和借入账户；关联用于筛选，账户余额保持原值。"
        EntryType.LOAN_OUT -> "选择借出账户；关联用于筛选，账户余额保持原值。"
        EntryType.LOAN_IN -> "选择借入账户；关联用于筛选，账户余额保持原值。"
        EntryType.INCOME -> "选择收款账户；关联用于筛选，账户余额保持原值。"
        else -> "选择支付账户；关联用于筛选，账户余额保持原值。"
    }
    Text(hint, style = MochiType.note.copy(fontSize = 9.5.sp), color = tones.muted, modifier = Modifier.padding(top = 2.dp))
    val activeAccounts = accounts.filter { !it.account.archived }
    val paired = row.normalizedType in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)
    AccountMappingRow(
        label = if (paired) "转出 / 还款账户" else "账户",
        accounts = activeAccounts,
        selectedId = row.primaryAccountId,
        onSelect = { actions.onSetAccount(row, it, row.counterAccountId) },
    )
    if (paired) {
        AccountMappingRow(
            label = "转入 / 借入账户",
            accounts = activeAccounts,
            selectedId = row.counterAccountId,
            onSelect = { actions.onSetAccount(row, row.primaryAccountId, it) },
        )
    }
}

@Composable
internal fun AccountMappingRow(
    label: String,
    accounts: List<AccountWithBalance>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    val tones = LocalTones.current
    Text(label, style = MochiType.note.copy(fontSize = 9.5.sp), color = tones.muted, modifier = Modifier.padding(top = 5.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.clip(RoundedCornerShape(9.dp))
                .background(if (selectedId == null) tones.pineSoft else tones.soft)
                .clickable { onSelect(null) }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Text("仅账本", style = MochiType.note, color = if (selectedId == null) tones.pine else tones.muted) }
        accounts.forEach { item ->
            val selected = selectedId == item.account.id
            Row(
                modifier = Modifier.clip(RoundedCornerShape(9.dp))
                    .background(if (selected) tones.pineSoft else tones.soft)
                    .clickable { onSelect(item.account.id) }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccountBrandIcon(item.account.name, item.account.type, item.account.subtype, tones.pine, Modifier.size(22.dp))
                Spacer(Modifier.width(5.dp))
                Text(item.account.name, style = MochiType.note, color = if (selected) tones.pine else tones.inkSoft, maxLines = 1)
            }
        }
    }
}

internal fun typeLabel(type: String): String = when (type) {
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

internal fun platformLabel(platform: String): String = when (platform) {
    "wechat" -> "微信"
    "alipay" -> "支付宝"
    "bank" -> "银行"
    "ledger" -> "记账导出"
    else -> "通用账单"
}

internal fun statusLabel(status: String): String = when (status) {
    ImportStatus.BATCH_COMMITTED -> "已导入"
    ImportStatus.BATCH_PARTIAL -> "部分导入"
    ImportStatus.BATCH_UNDONE -> "已撤销"
    else -> status
}

internal fun formatDate(millis: Long?): String {
    if (millis == null) return "缺少时间"
    return SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(millis))
}

internal fun formatRowDate(millis: Long?, timeKnown: Boolean): String {
    if (millis == null) return "缺少时间"
    if (!timeKnown) return SimpleDateFormat("M月d日", Locale.CHINA).format(Date(millis)) + " · 仅日期"
    return SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(millis))
}
