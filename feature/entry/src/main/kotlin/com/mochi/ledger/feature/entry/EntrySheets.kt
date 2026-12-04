package com.mochi.ledger.feature.entry

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.BuiltInCategoryCatalog
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryTemplate
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoryPickerSheet(
    form: EntryFormState,
    categoryType: String,
    topCategories: List<CategoryEntity>,
    categories: List<CategoryEntity>,
    onConfirmCategory: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = tones.card) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.entry_pick_category_title), style = MochiType.section, color = tones.ink)
            Text(
                if (form.type == EntryType.INCOME) "收入分类 · 点一级分类展开子类" else "支出分类 · 点一级分类展开子类",
                style = MochiType.small,
                color = tones.muted,
                modifier = Modifier.padding(top = 3.dp),
            )
            Spacer(Modifier.height(10.dp))
            MochiTextField(
                value = form.query,
                onValueChange = { form.query = it },
                placeholder = "搜分类，例如：夜宵",
                leading = { MochiGlyph("search", tones.muted, Modifier.size(17.dp), 1.8f) },
            )
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                if (form.query.isBlank()) {
                    CategoryPickerTree(
                        form = form,
                        topCategories = topCategories,
                        categories = categories,
                        onPick = { id -> onConfirmCategory(id); onDismiss() },
                    )
                } else {
                    CategoryPickerSearchHits(
                        query = form.query,
                        categoryType = categoryType,
                        categories = categories,
                        onPick = { id -> onConfirmCategory(id); form.query = ""; onDismiss() },
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPickerTree(
    form: EntryFormState,
    topCategories: List<CategoryEntity>,
    categories: List<CategoryEntity>,
    onPick: (String) -> Unit,
) {
    val tones = LocalTones.current
    topCategories.forEach { parent ->
        val parentChildren = categories.filter { it.parentId == parent.id && !it.archived }.sortedBy { it.sortOrder }
        val expanded = form.expandedCategoryId == parent.id
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                    if (parentChildren.isEmpty()) onPick(parent.id)
                    else form.expandedCategoryId = if (expanded) null else parent.id
                }
                .padding(horizontal = 8.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CategoryGlyph(parent.iconKey, tones.pine, Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                parent.name,
                style = MochiType.body.copy(fontSize = 14.sp),
                color = if (form.selectedCategoryId == parent.id) tones.pine else tones.ink,
                modifier = Modifier.weight(1f),
            )
            if (parentChildren.isNotEmpty()) {
                Text(
                    if (expanded) "收起" else "${parentChildren.size} 个子类",
                    style = MochiType.small.copy(fontSize = 11.sp),
                    color = tones.muted,
                )
            }
        }
        if (expanded) {
            ExpandedChildrenList(parent, parentChildren, form.selectedCategoryId, onPick)
        }
    }
}

@Composable
private fun ExpandedChildrenList(
    parent: CategoryEntity,
    children: List<CategoryEntity>,
    selectedId: String?,
    onPick: (String) -> Unit,
) {
    val tones = LocalTones.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 28.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tones.soft)
            .padding(vertical = 3.dp),
    ) {
        children.forEach { child ->
            val childTone = categoryTone(child, tones)
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onPick(child.id) }.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(childTone.bg), contentAlignment = Alignment.Center) {
                    CategoryGlyph(child.iconKey ?: parent.iconKey, childTone.fg, Modifier.size(14.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    child.name,
                    style = MochiType.body.copy(fontSize = 13.sp),
                    color = if (selectedId == child.id) tones.pine else tones.inkSoft,
                )
            }
        }
        Text(
            stringResource(R.string.entry_record_in_parent_format, parent.name),
            style = MochiType.small.copy(fontSize = 11.sp),
            color = tones.pine,
            modifier = Modifier.fillMaxWidth().clickable { onPick(parent.id) }.padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun CategoryPickerSearchHits(
    query: String,
    categoryType: String,
    categories: List<CategoryEntity>,
    onPick: (String) -> Unit,
) {
    val tones = LocalTones.current
    val trimmed = query.trim()
    val hits = categories.filter { cat ->
        cat.entryType == categoryType && !cat.archived &&
            (cat.name.contains(trimmed, true) ||
                BuiltInCategoryCatalog.aliasesByCategoryId[cat.id].orEmpty().any { it.contains(trimmed, true) })
    }.take(30)
    if (hits.isEmpty()) {
        Text("没有叫这个名字的分类。", style = MochiType.small, color = tones.muted)
        return
    }
    hits.forEach { hit ->
        val parent = hit.parentId?.let { id -> categories.firstOrNull { it.id == id } }
        val path = if (parent != null) "${parent.name} / ${hit.name}" else hit.name
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                .clickable { onPick(hit.id) }
                .padding(horizontal = 10.dp, vertical = 11.dp),
        ) {
            Text(path, style = MochiType.body.copy(fontSize = 13.sp), color = tones.ink)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryDateSheet(
    form: EntryFormState,
    context: Context,
    zone: ZoneId,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = tones.card) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.entry_pick_date_title), style = MochiType.section, color = tones.ink)
            val today = LocalDate.now(zone)
            val selectedDate = Instant.ofEpochMilli(form.occurredAt).atZone(zone).toLocalDate()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0L to stringResource(R.string.entry_today),
                    1L to stringResource(R.string.entry_yesterday),
                    2L to stringResource(R.string.entry_day_before),
                ).forEach { (offset, label) ->
                    val date = today.minusDays(offset)
                    val active = selectedDate == date
                    Text(
                        label,
                        style = MochiType.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = if (active) tones.card else tones.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) tones.pine else tones.soft)
                            .clickable {
                                val time = Instant.ofEpochMilli(form.occurredAt).atZone(zone).toLocalTime()
                                form.occurredAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
                                onDismiss()
                            }
                            .padding(vertical = 10.dp),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(tones.soft)
                    .clickable {
                        onDismiss()
                        showPlatformDatePicker(context, form, zone)
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MochiGlyph("calendar", tones.pine, Modifier.size(16.dp), 1.8f)
                Spacer(Modifier.width(10.dp))
                Text(
                    "选择其他日期 · ${fullDateLabelOf(form.occurredAt, zone, form.timeKnown)}",
                    style = MochiType.body.copy(fontSize = 13.5.sp),
                    color = tones.ink,
                    modifier = Modifier.weight(1f),
                )
                MochiGlyph("chevron-right", tones.muted, Modifier.size(14.dp), 1.8f)
            }
        }
    }
}

private fun showPlatformDatePicker(context: Context, form: EntryFormState, zone: ZoneId) {
    val zoned = Instant.ofEpochMilli(form.occurredAt).atZone(zone)
    DatePickerDialog(
        context,
        { _, year, month, day ->
            form.occurredAt = LocalDate.of(year, month + 1, day)
                .atTime(zoned.toLocalTime())
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            form.error = null
        },
        zoned.year,
        zoned.monthValue - 1,
        zoned.dayOfMonth,
    ).show()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryMoreOptionsSheet(
    form: EntryFormState,
    amountMinor: Long?,
    onOpenNoteDialog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val splitCount = EntryMeta.splits(form.splitsJson).size
    val paymentCount = EntryMeta.payments(form.paymentsJson).size
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = tones.card) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.entry_more_options),
                    style = MochiType.section,
                    color = tones.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.entry_done),
                    style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = tones.pine,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            FactRow(
                icon = { MochiGlyph("pie", tones.pine, Modifier.size(16.dp), 1.8f) },
                value = stringResource(R.string.entry_split_categories),
                note = if (splitCount > 0) stringResource(R.string.entry_split_note_format, splitCount) else null,
                onClick = { onDismiss(); form.showSplits = true },
            )
            Hairline()
            FactRow(
                icon = { MochiGlyph("wallet", tones.pine, Modifier.size(16.dp), 1.8f) },
                value = stringResource(R.string.entry_multi_account_pay),
                note = if (paymentCount > 0) stringResource(R.string.entry_payment_note_format, paymentCount) else null,
                onClick = { onDismiss(); form.showPayments = true },
            )
            Hairline()
            FactRow(
                icon = { MochiGlyph("note-edit", tones.pine, Modifier.size(16.dp), 1.8f) },
                value = stringResource(R.string.entry_merchant_note_title),
                note = listOf(form.merchant, form.note).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
                onClick = { onDismiss(); onOpenNoteDialog() },
            )
            if (amountMinor != null && amountMinor > 0) {
                Hairline()
                FactRow(
                    icon = { MochiGlyph("copy", tones.pine, Modifier.size(16.dp), 1.8f) },
                    label = stringResource(R.string.entry_save_template_section),
                    value = stringResource(R.string.entry_save_template),
                    onClick = { onDismiss(); form.showSaveTemplate = true },
                )
            }
        }
    }
}

@Composable
internal fun TemplateChoiceDialog(
    template: EntryTemplate,
    onApply: () -> Unit,
    onSaveDirect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text(template.name, style = MochiType.section, color = tones.ink) },
        text = {
            Text(
                "${Money.formatMinor(template.amountMinor)} · " +
                    "${if (template.ledgerId.isBlank()) "通用模板" else "当前账本模板"}\n选择填入表单核对，或直接记入。",
                style = MochiType.note,
                color = tones.muted,
            )
        },
        confirmButton = {
            Text(
                "填入表单",
                style = MochiType.small,
                color = tones.pine,
                modifier = Modifier.clickable(onClick = onApply).padding(8.dp),
            )
        },
        dismissButton = {
            Text(
                "直接记一笔",
                style = MochiType.small,
                color = tones.coral,
                modifier = Modifier.clickable(onClick = onSaveDirect).padding(8.dp),
            )
        },
    )
}
