package com.mochi.ledger.feature.bills

import android.app.DatePickerDialog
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BillFilterSheet(
    initialFilter: BillsFilter,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    tags: List<TagEntity>,
    importBatches: List<ImportBatchEntity>,
    initialBatchId: String?,
    onApply: (BillsFilter, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var working by remember(initialFilter) { mutableStateOf(initialFilter) }
    var batchId by remember(initialBatchId) { mutableStateOf(initialBatchId) }
    var categoryQuery by remember { mutableStateOf("") }
    var minText by remember(initialFilter) { mutableStateOf(initialFilter.amountMinMinor?.let(Money::inputText).orEmpty()) }
    var maxText by remember(initialFilter) { mutableStateOf(initialFilter.amountMaxMinor?.let(Money::inputText).orEmpty()) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = tones.card) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("高级筛选", style = MochiType.title.copy(fontSize = 17.sp), color = tones.ink)
                Text(
                    "重置",
                    style = MochiType.small,
                    color = tones.coral,
                    modifier = Modifier.clickable {
                        working = BillsFilter()
                        batchId = null
                        minText = ""
                        maxText = ""
                        categoryQuery = ""
                    }.padding(4.dp),
                )
            }
            FilterTimeAndSourceSection(working = working, onChange = { working = it })
            FilterAmountInputs(
                minText = minText,
                maxText = maxText,
                onMinChange = { minText = it },
                onMaxChange = { maxText = it },
            )
            FilterCategoryPicker(
                categories = categories,
                selectedId = working.categoryId,
                search = categoryQuery,
                onSearchChange = { categoryQuery = it },
                onSelect = { working = working.copy(categoryId = if (working.categoryId == it) null else it) },
            )
            FilterAccountTagBatchSection(
                working = working,
                accounts = accounts,
                tags = tags,
                importBatches = importBatches,
                selectedBatchId = batchId,
                onChangeFilter = { working = it },
                onChangeBatch = { batchId = it },
            )
            MochiButton(
                text = "应用筛选",
                onClick = {
                    val finalized = working.copy(
                        amountMinMinor = Money.parsePositiveMinor(minText),
                        amountMaxMinor = Money.parsePositiveMinor(maxText),
                    )
                    onApply(finalized, batchId)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterTimeAndSourceSection(working: BillsFilter, onChange: (BillsFilter) -> Unit) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy/MM/dd") }
    Text("时间范围", style = MochiType.label, color = tones.muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pill("当前周期", !working.allTime && working.startDate == null, {
            onChange(working.copy(allTime = false, startDate = null, endDate = null))
        }, small = true)
        Pill("全部时间", working.allTime && working.startDate == null, {
            onChange(working.copy(allTime = true, startDate = null, endDate = null))
        }, small = true)
        Pill(
            working.startDate?.format(fmt)?.let { "起始 $it" } ?: "开始日期",
            working.startDate != null,
            {
                val init = working.startDate ?: LocalDate.now(zone)
                DatePickerDialog(context, { _, y, m, d ->
                    onChange(working.copy(allTime = true, startDate = LocalDate.of(y, m + 1, d)))
                }, init.year, init.monthValue - 1, init.dayOfMonth).show()
            },
            small = true,
        )
        Pill(
            working.endDate?.format(fmt)?.let { "截止 $it" } ?: "结束日期",
            working.endDate != null,
            {
                val init = working.endDate ?: LocalDate.now(zone)
                DatePickerDialog(context, { _, y, m, d ->
                    onChange(working.copy(allTime = true, endDate = LocalDate.of(y, m + 1, d)))
                }, init.year, init.monthValue - 1, init.dayOfMonth).show()
            },
            small = true,
        )
    }
    Text("记录来源", style = MochiType.label, color = tones.muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(null to "不限", EntrySource.MANUAL to "手动", EntrySource.IMPORT to "导入", EntrySource.RECURRING to "固定").forEach { (s, label) ->
            Pill(label, working.source == s, { onChange(working.copy(source = s)) }, small = true)
        }
    }
}

@Composable
private fun FilterAmountInputs(
    minText: String,
    maxText: String,
    onMinChange: (String) -> Unit,
    onMaxChange: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MochiTextField(
            value = minText,
            onValueChange = { onMinChange(it.filter { c -> c.isDigit() || c == '.' }.take(12)) },
            label = "最小金额",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f),
        )
        MochiTextField(
            value = maxText,
            onValueChange = { onMaxChange(it.filter { c -> c.isDigit() || c == '.' }.take(12)) },
            label = "最大金额",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterCategoryPicker(
    categories: List<CategoryEntity>,
    selectedId: String?,
    search: String,
    onSearchChange: (String) -> Unit,
    onSelect: (String) -> Unit,
) {
    val tones = LocalTones.current
    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val active = remember(categories, search) {
        val q = search.trim().lowercase()
        categories.filter { !it.archived }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) }
            .take(24)
    }
    Text("按分类", style = MochiType.label, color = tones.muted)
    MochiTextField(
        value = search,
        onValueChange = onSearchChange,
        placeholder = "搜索分类",
        modifier = Modifier.testTag("bill_filter_category_search"),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        active.forEach { cat ->
            val label = billsCategoryPath(cat, categoryMap)
            Pill(label, selectedId == cat.id, { onSelect(cat.id) }, small = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterAccountTagBatchSection(
    working: BillsFilter,
    accounts: List<AccountEntity>,
    tags: List<TagEntity>,
    importBatches: List<ImportBatchEntity>,
    selectedBatchId: String?,
    onChangeFilter: (BillsFilter) -> Unit,
    onChangeBatch: (String?) -> Unit,
) {
    val tones = LocalTones.current
    if (accounts.isNotEmpty()) {
        Text("按账户", style = MochiType.label, color = tones.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.filter { !it.archived }.forEach { acc ->
                Pill(
                    acc.name,
                    working.accountId == acc.id,
                    { onChangeFilter(working.copy(accountId = if (working.accountId == acc.id) null else acc.id)) },
                    small = true,
                )
            }
        }
    }
    if (tags.isNotEmpty()) {
        Text("按标签", style = MochiType.label, color = tones.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { tag ->
                Pill(
                    tag.name,
                    working.tagId == tag.id,
                    { onChangeFilter(working.copy(tagId = if (working.tagId == tag.id) null else tag.id)) },
                    small = true,
                )
            }
        }
    }
    if (importBatches.isNotEmpty()) {
        Text("按导入批次", style = MochiType.label, color = tones.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            importBatches.take(10).forEach { batch ->
                Pill(
                    batch.fileName,
                    selectedBatchId == batch.id,
                    { onChangeBatch(if (selectedBatchId == batch.id) null else batch.id) },
                    small = true,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatchCategoryDialog(
    categories: List<CategoryEntity>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var entryType by remember { mutableStateOf(EntryType.EXPENSE) }
    val filtered = remember(categories, entryType) {
        categories.filter { !it.archived && it.entryType == entryType }.sortedBy { it.sortOrder }
    }
    var pickedId by remember(entryType, filtered) { mutableStateOf(filtered.firstOrNull()?.id) }
    val catMap = remember(categories) { categories.associateBy { it.id } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("批量修改分类", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("支出", entryType == EntryType.EXPENSE, { entryType = EntryType.EXPENSE }, small = true)
                    Pill("收入", entryType == EntryType.INCOME, { entryType = EntryType.INCOME }, small = true)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    filtered.forEach { cat ->
                        Pill(billsCategoryPath(cat, catMap), pickedId == cat.id, { pickedId = cat.id }, small = true)
                    }
                }
            }
        },
        confirmButton = {
            Text(
                "应用",
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { pickedId?.let(onConfirm) }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatchEditDialog(
    accounts: List<AccountEntity>,
    onConfirm: (accountId: String?, dateMillis: Long?, merchant: String?, note: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    var pickedAccountId by remember { mutableStateOf<String?>(null) }
    var pickedDateMillis by remember { mutableStateOf<Long?>(null) }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val fmt = remember { DateTimeFormatter.ofPattern("yyyy/MM/dd") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("批量修正流水", style = MochiType.section, color = tones.ink) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("留空的字段会保留原值", style = MochiType.note, color = tones.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("不改账户", pickedAccountId == null, { pickedAccountId = null }, small = true)
                    accounts.filter { !it.archived }.forEach { acc ->
                        Pill(acc.name, pickedAccountId == acc.id, { pickedAccountId = acc.id }, small = true)
                    }
                }
                val dateLabel = pickedDateMillis?.let {
                    Instant.ofEpochMilli(it).atZone(zone).toLocalDate().format(fmt)
                } ?: "选择新日期（可选）"
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tones.soft).clickable {
                        val today = LocalDate.now(zone)
                        DatePickerDialog(context, { _, y, m, d ->
                            pickedDateMillis = LocalDate.of(y, m + 1, d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                        }, today.year, today.monthValue - 1, today.dayOfMonth).show()
                    }.padding(10.dp),
                ) {
                    Text(dateLabel, style = MochiType.small, color = tones.ink)
                }
                MochiTextField(value = merchant, onValueChange = { merchant = it }, label = "统一商户（可选）")
                MochiTextField(value = note, onValueChange = { note = it }, label = "统一备注（可选）")
            }
        },
        confirmButton = {
            Text(
                "应用修正",
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    onConfirm(
                        pickedAccountId,
                        pickedDateMillis,
                        merchant.trim().takeIf { it.isNotEmpty() },
                        note.trim().takeIf { it.isNotEmpty() },
                    )
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BatchTagDialog(
    tags: List<TagEntity>,
    onConfirm: (addTagIds: Set<String>, removeTagIds: Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var addMode by remember { mutableStateOf(true) }
    var chosenIds by remember { mutableStateOf(emptySet<String>()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("批量管理标签", style = MochiType.section, color = tones.ink) },
        text = {
            Column(
                Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("添加标签", addMode, { addMode = true }, small = true)
                    Pill("移除标签", !addMode, { addMode = false }, small = true)
                }
                if (tags.isEmpty()) {
                    Text("当前账本还没有标签。", style = MochiType.note, color = tones.muted)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.forEach { tag ->
                            val selected = tag.id in chosenIds
                            Pill(
                                tag.name,
                                selected,
                                { chosenIds = if (selected) chosenIds - tag.id else chosenIds + tag.id },
                                small = true,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text(
                "应用",
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    if (addMode) onConfirm(chosenIds, emptySet()) else onConfirm(emptySet(), chosenIds)
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@Composable
internal fun BatchDeleteConfirmDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    MochiAlertDialog(
        title = stringResource(R.string.bills_batch_delete_title_format, count),
        text = stringResource(R.string.bills_batch_delete_body),
        confirmLabel = stringResource(R.string.bills_move_to_trash),
        dismissLabel = stringResource(R.string.bills_cancel),
        danger = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
