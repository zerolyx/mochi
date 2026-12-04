package com.mochi.ledger.feature.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryPayment
import com.mochi.ledger.data.EntrySplit
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.ZoneId

@Composable
internal fun SplitEditorDialog(
    totalMinor: Long,
    categories: List<CategoryEntity>,
    initial: String,
    onSave: (String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var rows by remember(initial) {
        mutableStateOf(
            EntryMeta.splits(initial).map { AllocationRowState(it.categoryId.orEmpty(), Money.inputText(it.amountMinor)) },
        )
    }
    val categoryName: (String) -> String = { id ->
        val category = categories.firstOrNull { it.id == id }
        val parent = category?.parentId?.let { pid -> categories.firstOrNull { it.id == pid } }
        when {
            category == null -> "未分类"
            parent != null -> "${parent.name} / ${category.name}"
            else -> category.name
        }
    }
    AllocationEditorDialog(
        labels = AllocationDialogLabels(
            title = "拆分到多个分类",
            subtitle = "原单 ${Money.formatMinor(totalMinor)}；子项合计必须相等，账户仍只扣一次。",
            addLabel = "+ 添加分类",
            confirmLabel = "保存拆分",
            clearLabel = "清除拆分",
            emptyItemError = "至少添加一个子项",
            zeroAmountError = "每个子项都要有金额",
            mismatchError = "子项合计必须等于原单金额",
        ),
        totalMinor = totalMinor,
        rows = rows,
        labelOf = categoryName,
        candidates = categories.map { it.id to categoryName(it.id) },
        onRowsChange = { rows = it },
        onConfirmRows = { parts ->
            val encoded = EntryMeta.encodeSplits(parts.map { EntrySplit(it.id.ifBlank { null }, it.amountMinor) })
            onSave(encoded, parts.firstOrNull()?.id?.ifBlank { null })
        },
        onClear = { onSave("", null) },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun PaymentEditorDialog(
    totalMinor: Long,
    accounts: List<AccountEntity>,
    initial: String,
    onSave: (String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var rows by remember(initial) {
        mutableStateOf(EntryMeta.payments(initial).map { AllocationRowState(it.accountId, Money.inputText(it.amountMinor)) })
    }
    AllocationEditorDialog(
        labels = AllocationDialogLabels(
            title = "多账户付款",
            subtitle = "原单 ${Money.formatMinor(totalMinor)}；各账户扣款合计必须相等。",
            addLabel = "+ 添加账户",
            confirmLabel = "保存分配",
            clearLabel = "清除分配",
            emptyItemError = "至少添加一个账户",
            zeroAmountError = "每个账户都要有金额",
            mismatchError = "分配合计必须等于原单金额",
        ),
        totalMinor = totalMinor,
        rows = rows,
        labelOf = { id -> accounts.firstOrNull { it.id == id }?.name ?: "账户" },
        candidates = accounts.filter { a -> rows.none { it.id == a.id } }.map { it.id to it.name },
        onRowsChange = { rows = it },
        onConfirmRows = { parts ->
            val encoded = EntryMeta.encodePayments(parts.map { EntryPayment(it.id, it.amountMinor) })
            onSave(encoded, parts.firstOrNull()?.id)
        },
        onClear = { onSave("", null) },
        onDismiss = onDismiss,
    )
}

private data class AllocationDialogLabels(
    val title: String,
    val subtitle: String,
    val addLabel: String,
    val confirmLabel: String,
    val clearLabel: String,
    val emptyItemError: String,
    val zeroAmountError: String,
    val mismatchError: String,
)

private data class AllocationRowState(val id: String, val amountText: String)
private data class ParsedAllocation(val id: String, val amountMinor: Long)

@Composable
private fun AllocationEditorDialog(
    labels: AllocationDialogLabels,
    totalMinor: Long,
    rows: List<AllocationRowState>,
    labelOf: (String) -> String,
    candidates: List<Pair<String, String>>,
    onRowsChange: (List<AllocationRowState>) -> Unit,
    onConfirmRows: (List<ParsedAllocation>) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var picking by remember { mutableStateOf(rows.isEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val parsedTotal = rows.mapNotNull { Money.parsePositiveMinor(it.amountText) }.sum()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text(labels.title, style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(labels.subtitle, style = MochiType.note, color = tones.muted)
                Spacer(Modifier.height(8.dp))
                AllocationRowsList(rows = rows, labelOf = labelOf, onRowsChange = onRowsChange)
                Text(
                    "已分 ${Money.formatMinor(parsedTotal)} / ${Money.formatMinor(totalMinor)}",
                    style = MochiType.note,
                    color = if (parsedTotal == totalMinor && rows.isNotEmpty()) tones.pine else tones.muted,
                )
                Spacer(Modifier.height(6.dp))
                AllocationCandidateSection(
                    picking = picking,
                    addLabel = labels.addLabel,
                    candidates = candidates,
                    onStartPicking = { picking = true },
                    onPickCandidate = { id ->
                        val remaining = (totalMinor - parsedTotal).coerceAtLeast(0L)
                        val nextAmount = if (remaining > 0L) Money.inputText(remaining) else ""
                        onRowsChange(rows + AllocationRowState(id, nextAmount))
                        picking = false
                    },
                )
                if (error != null) Text(error.orEmpty(), style = MochiType.note, color = tones.coral)
            }
        },
        confirmButton = {
            Text(
                labels.confirmLabel,
                style = MochiType.small,
                color = tones.pine,
                modifier = Modifier.clickable {
                    val parts = rows.map { ParsedAllocation(it.id, Money.parsePositiveMinor(it.amountText) ?: 0L) }
                    val nextError = validateAllocationError(totalMinor, parts, labels)
                    error = nextError
                    if (nextError == null) onConfirmRows(parts)
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text(
                if (rows.isEmpty()) "取消" else labels.clearLabel,
                style = MochiType.small,
                color = tones.muted,
                modifier = Modifier.clickable { if (rows.isEmpty()) onDismiss() else onClear() }.padding(8.dp),
            )
        },
    )
}

@Composable
private fun AllocationRowsList(
    rows: List<AllocationRowState>,
    labelOf: (String) -> String,
    onRowsChange: (List<AllocationRowState>) -> Unit,
) {
    rows.forEachIndexed { index, row ->
        AllocationAmountRow(
            label = labelOf(row.id),
            amountText = row.amountText,
            onAmountChange = { text ->
                val clean = text.filter { c -> c.isDigit() || c == '.' }.take(12)
                onRowsChange(rows.toMutableList().also { it[index] = row.copy(amountText = clean) })
            },
            onRemove = { onRowsChange(rows.filterIndexed { i, _ -> i != index }) },
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun AllocationCandidateSection(
    picking: Boolean,
    addLabel: String,
    candidates: List<Pair<String, String>>,
    onStartPicking: () -> Unit,
    onPickCandidate: (String) -> Unit,
) {
    val tones = LocalTones.current
    if (!picking) {
        Text(
            addLabel,
            style = MochiType.small.copy(fontSize = 12.sp),
            color = tones.pine,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onStartPicking).padding(8.dp),
        )
        return
    }
    candidates.forEach { (id, name) ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPickCandidate(id) }
                .padding(horizontal = 8.dp, vertical = 9.dp),
        ) {
            Text(name, style = MochiType.body.copy(fontSize = 13.sp), color = tones.ink)
        }
    }
}

private fun validateAllocationError(
    totalMinor: Long,
    parts: List<ParsedAllocation>,
    labels: AllocationDialogLabels,
): String? = when {
    totalMinor <= 0L -> "先输入原单金额"
    parts.isEmpty() -> labels.emptyItemError
    parts.any { it.amountMinor <= 0L } -> labels.zeroAmountError
    parts.sumOf { it.amountMinor } != totalMinor -> labels.mismatchError
    else -> null
}

@Composable
private fun AllocationAmountRow(
    label: String,
    amountText: String,
    onAmountChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val tones = LocalTones.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MochiType.small.copy(fontSize = 11.sp), color = tones.ink, modifier = Modifier.weight(1f))
        MochiTextField(
            value = amountText,
            onValueChange = onAmountChange,
            label = "金额",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.width(120.dp),
        )
        Text(
            "×",
            style = MochiType.small,
            color = tones.coral,
            modifier = Modifier.clickable(onClick = onRemove).padding(8.dp),
        )
    }
}

@Composable
internal fun AccountPickerDialog(
    accounts: List<AccountEntity>,
    selectedId: String?,
    allowNone: Boolean,
    title: String,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text(title, style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 380.dp)) {
                Text(
                    "选真实账户才会改变余额；只记账不影响资产。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyColumn {
                    if (allowNone) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selectedId == null) tones.pineSoft else Color.Transparent)
                                    .clickable { onPick(null) }
                                    .padding(vertical = 11.dp, horizontal = 8.dp),
                            ) {
                                Text("仅记账，不影响资产", style = MochiType.body, color = tones.ink)
                            }
                        }
                    }
                    items(accounts) { account ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selectedId == account.id) tones.pineSoft else Color.Transparent)
                                .clickable { onPick(account.id) }
                                .padding(vertical = 11.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccountBrandIcon(
                                name = account.name,
                                type = account.type,
                                subtype = account.subtype,
                                tint = tones.pine,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(account.name, style = MochiType.body, color = tones.ink)
                                Text(
                                    AccountType.subtypeLabel(account.subtype) +
                                        if (account.type == AccountType.LIABILITY) " · 负债" else "",
                                    style = MochiType.note,
                                    color = tones.muted,
                                )
                            }
                            if (selectedId == account.id) {
                                MochiGlyph(
                                    key = "check",
                                    tint = tones.pine,
                                    modifier = Modifier.size(17.dp).semantics { contentDescription = "已选" },
                                    strokeWidthDp = 2f,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@Composable
internal fun RefundOriginalPickerDialog(
    candidates: List<EntryEntity>,
    loading: Boolean,
    selectedId: String?,
    onPick: (EntryEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val zone = ZoneId.systemDefault()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("选择原支出", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 420.dp)) {
                Text(
                    "退款会冲减原支出的金额和统计，不能超过还没退的部分。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                when {
                    loading -> Text("正在加载…", style = MochiType.note, color = tones.muted)
                    candidates.isEmpty() -> Text(
                        "还没有可关联的支出。先记一笔支出，或到支出详情页点「退款」。",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                    else -> LazyColumn {
                        items(candidates) { entry ->
                            RefundCandidateRow(entry, selectedId == entry.id, zone) { onPick(entry) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@Composable
private fun RefundCandidateRow(
    entry: EntryEntity,
    selected: Boolean,
    zone: ZoneId,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) tones.pineSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.merchant.ifBlank { entry.note.ifBlank { "支出" } },
                style = MochiType.body,
                color = tones.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(fullDateLabelOf(entry.occurredAt, zone, entry.timeKnown), style = MochiType.note, color = tones.muted)
        }
        Spacer(Modifier.width(8.dp))
        Text(Money.formatMinor(entry.amountMinor), style = MochiType.body, color = tones.ink)
        if (selected) {
            Spacer(Modifier.width(4.dp))
            MochiGlyph(
                key = "check",
                tint = tones.pine,
                modifier = Modifier.size(17.dp).semantics { contentDescription = "已选" },
                strokeWidthDp = 2f,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteDialog(
    merchant: String,
    note: String,
    merchantSuggestions: List<String> = emptyList(),
    noteSuggestions: List<String> = emptyList(),
    onPickMerchant: (String) -> Unit = {},
    onHideMerchant: (String) -> Unit = {},
    onHideNote: (String) -> Unit = {},
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var m by rememberSaveable { mutableStateOf(merchant) }
    var n by rememberSaveable { mutableStateOf(note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("商户与备注", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                MochiTextField(m, { m = it }, label = "商户 / 对象", placeholder = "例如：楼下小馆")
                if (merchantSuggestions.isNotEmpty()) {
                    SuggestionChipBlock(
                        title = "最近商户",
                        items = merchantSuggestions.take(12),
                        onPick = { picked -> m = picked; onPickMerchant(picked) },
                        onHide = onHideMerchant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                MochiTextField(n, { n = it }, label = "备注（可选）", placeholder = "例如：和同事午饭")
                if (noteSuggestions.isNotEmpty()) {
                    SuggestionChipBlock(
                        title = "备注候选",
                        items = noteSuggestions.take(10),
                        onPick = { n = it },
                        onHide = onHideNote,
                    )
                }
            }
        },
        confirmButton = {
            Text(
                "保存",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = tones.pine,
                modifier = Modifier.clickable { onSave(m.trim(), n.trim()) }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionChipBlock(
    title: String,
    items: List<String>,
    onPick: (String) -> Unit,
    onHide: (String) -> Unit,
) {
    val tones = LocalTones.current
    Spacer(Modifier.height(6.dp))
    Text(title, style = MochiType.label, color = tones.muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        items.forEach { value ->
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).background(tones.soft).padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    value,
                    style = MochiType.note.copy(fontSize = 10.5.sp),
                    color = tones.ink,
                    modifier = Modifier.clickable { onPick(value) }.padding(vertical = 6.dp),
                )
                Text(
                    "×",
                    style = MochiType.note.copy(fontSize = 9.sp),
                    color = tones.muted,
                    modifier = Modifier.clickable { onHide(value) }.padding(6.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagPickerDialog(
    tags: List<TagEntity>,
    selected: List<String>,
    onToggle: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var newTag by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("标签", style = MochiType.section, color = tones.ink) },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { tag -> Pill(tag.name, tag.id in selected, { onToggle(tag.id) }, small = true) }
                }
                Spacer(Modifier.height(12.dp))
                MochiTextField(newTag, { newTag = it }, label = "新建标签", placeholder = "例如：出差")
                Spacer(Modifier.height(8.dp))
                MochiButton("创建并选中", {
                    if (newTag.isNotBlank()) {
                        onCreate(newTag.trim())
                        newTag = ""
                    }
                }, primary = false)
            }
        },
        confirmButton = {
            Text("完成", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}
