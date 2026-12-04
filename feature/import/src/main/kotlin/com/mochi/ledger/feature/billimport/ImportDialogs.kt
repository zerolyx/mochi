package com.mochi.ledger.feature.billimport

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.bill.ImportPlanner
import com.mochi.ledger.data.bill.UnmatchedChannelSuggestion
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun UndoImportConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    MochiAlertDialog(
        title = "撤销这一批导入？",
        text = "只会删除这一批导入生成的账单；账户余额从未被这批导入改变。若之后手工改过这些记录，撤销会一并移除。",
        confirmLabel = "撤销",
        danger = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun RefundLinkDialog(
    target: ImportRowEntity,
    candidates: List<EntryEntity>,
    onSelect: (EntryEntity) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("关联原消费", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "退款 ${Money.formatMinor(target.normalizedAmountMinor)}；选择金额足够且时间相近的原消费。",
                    style = MochiType.note,
                    color = tones.muted,
                )
                if (candidates.isEmpty()) {
                    Text(
                        "没有找到可用原消费；可保留未关联状态。",
                        style = MochiType.note,
                        color = tones.coral,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                candidates.forEach { entry ->
                    val dayText = Instant.ofEpochMilli(entry.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { onSelect(entry) }
                            .padding(horizontal = 8.dp, vertical = 9.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.merchant.ifBlank { "未填写商户" }, style = MochiType.body.copy(fontSize = 12.sp), color = tones.ink)
                            Text(
                                "$dayText · ${Money.formatMinor(entry.amountMinor)}",
                                style = MochiType.note.copy(fontSize = 10.sp),
                                color = tones.muted,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text("关闭", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
        dismissButton = {
            Text("清除关联", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onClear).padding(8.dp))
        },
    )
}

@Composable
internal fun CommitImportConfirmDialog(
    rows: List<ImportRowEntity>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val now = System.currentTimeMillis()
    val uncommitted = rows.filter { it.status != ImportStatus.IMPORTED }
    val writeRows = uncommitted.filter { importBucket(it, rows, now) == "write" }
    val write = writeRows.size
    val fixCount = uncommitted.count { importBucket(it, rows, now) == "fix" }
    val skipRows = uncommitted.filter { importBucket(it, rows, now) == "skip" }
    val skip = skipRows.size
    val dup = skipRows.count { it.status == ImportStatus.DUPLICATE }
    val manualDup = skipRows.count { it.message.startsWith("疑似与手记重复") }
    val mapped = writeRows.count { it.primaryAccountId != null }
    val typeLine = writeRows.groupBy { it.normalizedType }
        .entries
        .sortedByDescending { it.value.size }
        .joinToString(" · ") { "${typeLabel(it.key)} ${it.value.size}" }
    val dupDetail = buildList {
        if (dup > 0) add("同交易号重复 $dup 笔")
        if (manualDup > 0) add("疑似与手记重复 $manualDup 笔")
    }.joinToString("、")
    val detailText = buildString {
        append("本次写入 $write 笔，修正后可写入 $fixCount 笔，本次跳过 $skip 笔")
        if (dupDetail.isNotEmpty()) append("（含$dupDetail）")
        append("。\n\n已映射账户 $mapped 笔；其余只写账本，所有资产账户余额保持不变。")
        if (typeLine.isNotEmpty()) append("\n\n本次写入构成：$typeLine")
    }
    MochiAlertDialog(
        title = "确认导入这批账单？",
        text = detailText,
        confirmLabel = "确认写入 $write 笔",
        dismissLabel = "再检查",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun BulkCategoryDialog(
    rows: List<ImportRowEntity>,
    bulkCategoryIds: Set<String>,
    categories: List<CategoryEntity>,
    onApplyCategory: (mode: String, category: CategoryEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val targetRows = rows.filter { it.id in bulkCategoryIds && it.status != ImportStatus.IMPORTED }
    val expenseCount = targetRows.count { it.normalizedType == EntryType.EXPENSE }
    val incomeCount = targetRows.count { it.normalizedType == EntryType.INCOME }
    var bulkMode by remember(bulkCategoryIds) {
        mutableStateOf(if (expenseCount >= incomeCount) EntryType.EXPENSE else EntryType.INCOME)
    }
    val catEntryType = if (bulkMode == EntryType.INCOME) "income" else "expense"
    val parents = categories.filter { !it.archived && it.entryType == catEntryType && it.parentId == null }
    var selectedParentId by remember(bulkMode, parents) { mutableStateOf(parents.firstOrNull()?.id) }
    val children = categories.filter { !it.archived && it.entryType == catEntryType && it.parentId == selectedParentId }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("批量修改分类", style = MochiType.section, color = tones.ink) },
        text = {
            BulkCategoryDialogBody(
                bulkMode = bulkMode,
                expenseCount = expenseCount,
                incomeCount = incomeCount,
                parents = parents,
                selectedParentId = selectedParentId,
                children = children,
                onSelectMode = { bulkMode = it },
                onSelectParent = { selectedParentId = it },
                onSelectChild = { onApplyCategory(bulkMode, it) },
            )
        },
        confirmButton = {
            parents.firstOrNull { it.id == selectedParentId }?.let { parent ->
                Text(
                    "按「${parent.name}」应用",
                    style = MochiType.small,
                    color = tones.pine,
                    modifier = Modifier.clickable { onApplyCategory(bulkMode, parent) }.padding(8.dp),
                )
            }
        },
        dismissButton = {
            Text(
                "关闭",
                style = MochiType.small,
                color = tones.muted,
                modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp),
            )
        },
    )
}

@Composable
private fun BulkCategoryDialogBody(
    bulkMode: String,
    expenseCount: Int,
    incomeCount: Int,
    parents: List<CategoryEntity>,
    selectedParentId: String?,
    children: List<CategoryEntity>,
    onSelectMode: (String) -> Unit,
    onSelectParent: (String) -> Unit,
    onSelectChild: (CategoryEntity) -> Unit,
) {
    val tones = LocalTones.current
    val (activeCount, typeText) = if (bulkMode == EntryType.INCOME) incomeCount to "收入" else expenseCount to "支出"
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        if (expenseCount > 0 && incomeCount > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Pill("支出（$expenseCount）", bulkMode == EntryType.EXPENSE, { onSelectMode(EntryType.EXPENSE) }, small = true)
                Pill("收入（$incomeCount）", bulkMode == EntryType.INCOME, { onSelectMode(EntryType.INCOME) }, small = true)
            }
        }
        Text("将应用于当前筛选已选中的 $activeCount 笔$typeText。", style = MochiType.note, color = tones.muted)
        Spacer(Modifier.height(8.dp))
        Text("一级分类", style = MochiType.label, color = tones.muted)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            parents.forEach { parent ->
                Pill(parent.name, selectedParentId == parent.id, { onSelectParent(parent.id) }, small = true)
            }
        }
        if (children.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("二级分类（点击立即应用）", style = MochiType.label, color = tones.muted)
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                children.forEach { child ->
                    Pill(child.name, false, { onSelectChild(child) }, small = true)
                }
            }
        }
    }
}

@Composable
internal fun ChannelMapDialog(
    rows: List<ImportRowEntity>,
    accounts: List<AccountWithBalance>,
    busy: Boolean,
    onQuickCreateChannel: (UnmatchedChannelSuggestion) -> Unit,
    onMapChannel: (channel: String, targetAccountId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val activeAccounts = accounts.filter { !it.account.archived }
    val unmatchedSuggestions = ImportPlanner.detectUnmatchedChannels(rows, activeAccounts.map { it.account })
    val excludedTypes = setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)
    val channelGroups = rows
        .filter { it.status != ImportStatus.IMPORTED && it.accountName.isNotBlank() && it.normalizedType !in excludedTypes }
        .groupBy { it.accountName }
        .entries
        .sortedByDescending { it.value.size }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("渠道批量映射账户", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("按原始支付渠道一键匹配或更改所属账户，只用于流水归属与统计，不修改任何真实余额。", style = MochiType.note, color = tones.muted)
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
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(tones.pineSoft)
                                    .clickable(enabled = !busy) { onQuickCreateChannel(suggestion) }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (channelGroups.isEmpty()) Text("当前没有可映射的支付渠道。", style = MochiType.note, color = tones.muted)
                channelGroups.forEach { (channel, groupRows) ->
                    val currentAccountId = groupRows.mapNotNull { it.primaryAccountId }
                        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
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
                        onSelect = { targetAccountId -> onMapChannel(channel, targetAccountId) },
                    )
                }
            }
        },
        confirmButton = {
            Text("完成", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}
