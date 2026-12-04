package com.mochi.ledger.feature.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryTemplateStore
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.EntryMemoryMatcher
import com.mochi.ledger.domain.EntryMemoryResult
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import java.time.ZoneId

@Immutable
internal data class CategoryDisplayState(
    val showEntryFacts: Boolean,
    val activeParent: CategoryEntity?,
    val selectedCategory: CategoryEntity?,
    val categoryPath: String,
    val topCategories: List<CategoryEntity>,
    val recentSecondaryCategories: List<CategoryEntity>,
    val children: List<CategoryEntity>,
    val selectedAccount: AccountEntity?,
)

@Composable
internal fun EntryCategorySection(
    form: EntryFormState,
    display: CategoryDisplayState,
    onConfirmCategory: (String) -> Unit,
    onSelectTopCategory: (CategoryEntity) -> Unit,
    onClearFocus: () -> Unit,
) {
    val config = LocalConfiguration.current
    val categoryColumns = when {
        config.fontScale >= 1.6f -> 2
        config.fontScale >= 1.3f || config.screenWidthDp < 360 -> 3
        else -> 4
    }
    val subcategoryColumns = if (categoryColumns < 4) categoryColumns else 5
    when {
        display.showEntryFacts && display.selectedCategory != null -> EntryFactsCard(
            form = form,
            selectedCategory = display.selectedCategory,
            categoryPath = display.categoryPath,
            selectedAccount = display.selectedAccount,
            zone = ZoneId.systemDefault(),
            onClearFocus = onClearFocus,
        )
        form.type in EntryType.normal && display.activeParent != null -> EntrySubCategoryDrawer(
            form = form,
            activeParent = display.activeParent,
            children = display.children,
            recentSecondaryCategories = display.recentSecondaryCategories,
            subcategoryColumns = subcategoryColumns,
            onConfirmCategory = onConfirmCategory,
        )
        form.type in EntryType.normal -> EntryTopCategoryGrid(
            form = form,
            topCategories = display.topCategories,
            recentSecondaryCategories = display.recentSecondaryCategories,
            categoryColumns = categoryColumns,
            onConfirmCategory = onConfirmCategory,
            onSelectTopCategory = onSelectTopCategory,
            onClearFocus = onClearFocus,
        )
    }
}

@Composable
private fun EntryFactsCard(
    form: EntryFormState,
    selectedCategory: CategoryEntity,
    categoryPath: String,
    selectedAccount: AccountEntity?,
    zone: ZoneId,
    onClearFocus: () -> Unit,
) {
    val tones = LocalTones.current
    val splitCount = EntryMeta.splits(form.splitsJson).size
    val paymentCount = EntryMeta.payments(form.paymentsJson).size
    val categoryTint = categoryTone(selectedCategory, tones)
    MochiCard(Modifier.fillMaxWidth()) {
        FactRow(
            icon = { CategoryGlyph(selectedCategory.iconKey, categoryTint.fg, Modifier.size(17.dp)) },
            label = stringResource(R.string.entry_fact_category),
            value = if (splitCount > 0) stringResource(R.string.entry_split_summary_format, splitCount) else categoryPath,
            onClick = {
                onClearFocus()
                if (splitCount > 0) form.showSplits = true else {
                    form.expandedCategoryId = selectedCategory.parentId ?: selectedCategory.id
                    form.pickingCategory = true
                }
            },
        )
        Hairline()
        FactRow(
            icon = { MochiGlyph("wallet", tones.pine, Modifier.size(16.dp)) },
            label = stringResource(R.string.entry_fact_account),
            value = if (paymentCount > 0) {
                stringResource(R.string.entry_payment_summary_format, paymentCount)
            } else {
                selectedAccount?.name ?: stringResource(R.string.entry_account_none)
            },
            onClick = {
                onClearFocus()
                if (paymentCount > 0) form.showPayments = true else form.pickingAccount = true
            },
        )
        Hairline()
        FactRow(
            icon = { MochiGlyph("calendar", tones.pine, Modifier.size(16.dp)) },
            label = stringResource(R.string.entry_fact_date),
            value = shortDateLabelOf(form.occurredAt, zone),
            onClick = {
                onClearFocus()
                form.pickingDateSheet = true
            },
        )
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun EntrySubCategoryDrawer(
    form: EntryFormState,
    activeParent: CategoryEntity,
    children: List<CategoryEntity>,
    recentSecondaryCategories: List<CategoryEntity>,
    subcategoryColumns: Int,
    onConfirmCategory: (String) -> Unit,
) {
    val tones = LocalTones.current
    val parentTone = categoryTone(activeParent, tones)
    MochiCard(Modifier.fillMaxWidth()) {
        FactRow(
            icon = { CategoryGlyph(activeParent.iconKey, parentTone.fg, Modifier.size(17.dp)) },
            value = stringResource(R.string.entry_record_in_parent_format, activeParent.name),
            onClick = { onConfirmCategory(activeParent.id) },
        )
        Hairline()
        Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val prioritized = (recentSecondaryCategories.filter { it.parentId == activeParent.id } + children).distinctBy { it.id }
            prioritized.take(10).chunked(subcategoryColumns).forEach { rowChildren ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    rowChildren.forEach { child ->
                        SubCategoryTile(
                            child = child,
                            parentIconKey = activeParent.iconKey,
                            onClick = { onConfirmCategory(child.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(subcategoryColumns - rowChildren.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        FactRow(
            icon = { MochiGlyph("more", tones.muted, Modifier.size(16.dp)) },
            value = stringResource(R.string.entry_all_categories),
            onClick = {
                form.expandedCategoryId = activeParent.id
                form.pickingCategory = true
            },
        )
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun EntryTopCategoryGrid(
    form: EntryFormState,
    topCategories: List<CategoryEntity>,
    recentSecondaryCategories: List<CategoryEntity>,
    categoryColumns: Int,
    onConfirmCategory: (String) -> Unit,
    onSelectTopCategory: (CategoryEntity) -> Unit,
    onClearFocus: () -> Unit,
) {
    val tones = LocalTones.current
    if (recentSecondaryCategories.isNotEmpty()) {
        Text(stringResource(R.string.entry_recent_categories), style = MochiType.note, color = tones.muted)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            recentSecondaryCategories.forEach { category ->
                Pill(text = category.name, selected = false, onClick = { onClearFocus(); onConfirmCategory(category.id) })
            }
        }
    }
    val gridSlots: List<CategoryEntity?> = topCategories.take(7) + listOf<CategoryEntity?>(null)
    MochiCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            gridSlots.chunked(categoryColumns).forEach { rowSlots ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowSlots.forEach { parent ->
                        if (parent == null) {
                            AllCategoriesGridTile(
                                onClick = { form.error = null; form.pickingCategory = true },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            TopCategoryGridTile(
                                category = parent,
                                onClick = {
                                    onClearFocus()
                                    onSelectTopCategory(parent)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    repeat(categoryColumns - rowSlots.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (form.error == "先选一个分类") {
                Text(stringResource(R.string.entry_please_pick_category), style = MochiType.note, color = tones.coral)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun AllCategoriesGridTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    Column(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(38.dp).clip(CircleShape).background(tones.soft), contentAlignment = Alignment.Center) {
            MochiGlyph("more", tones.inkSoft, Modifier.size(17.dp), 1.8f)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.entry_all_categories),
            style = MochiType.small.copy(fontSize = 11.sp),
            color = tones.inkSoft,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TopCategoryGridTile(
    category: CategoryEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val catTone = categoryTone(category, tones)
    Column(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(38.dp).clip(CircleShape).background(catTone.bg), contentAlignment = Alignment.Center) {
            CategoryGlyph(category.iconKey, catTone.fg, Modifier.size(18.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            category.name,
            style = MochiType.small.copy(fontSize = 11.sp),
            color = tones.inkSoft,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun EntryTransferAccountCard(
    form: EntryFormState,
    editingAffectsAssets: Boolean?,
    selectedAccount: AccountEntity?,
    selectedCounter: AccountEntity?,
    crossCurrency: Boolean,
    counterCurrency: String,
    counterAmountMinor: Long?,
    zone: ZoneId,
) {
    val tones = LocalTones.current
    if (form.type == EntryType.TRANSFER || form.type == EntryType.REFUND) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, tones.line.copy(alpha = .6f), RoundedCornerShape(16.dp))
                .background(tones.card)
                .padding(horizontal = 12.dp, vertical = 2.dp),
        ) {
            if (form.type == EntryType.TRANSFER) {
                TransferAccountRows(form, selectedAccount, selectedCounter)
            } else {
                RefundOriginalRow(form, editingAffectsAssets, zone)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    if (form.type == EntryType.TRANSFER) {
        Spacer(Modifier.height(4.dp))
        if (crossCurrency) {
            TransferCrossCurrencyInputs(form, selectedCounter, counterCurrency, counterAmountMinor)
        }
        MochiTextField(
            value = form.feeText,
            onValueChange = { form.feeText = it.filter { c -> c.isDigit() || c == '.' }.take(10) },
            label = "手续费（可选，单独记一笔支出）",
            keyboardType = KeyboardType.Decimal,
        )
    }
}

@Composable
private fun TransferAccountRows(
    form: EntryFormState,
    selectedAccount: AccountEntity?,
    selectedCounter: AccountEntity?,
) {
    val tones = LocalTones.current
    val chooseAccountText = stringResource(R.string.entry_choose_account)
    FactRow(
        icon = { MochiGlyph("swap", tones.pine, Modifier.size(16.dp), strokeWidthDp = 1.9f) },
        label = stringResource(R.string.entry_transfer_from),
        value = selectedAccount?.name ?: chooseAccountText,
        onClick = { form.pickingAccount = true },
    )
    Hairline()
    FactRow(
        icon = { MochiGlyph("swap", tones.sage, Modifier.size(16.dp), strokeWidthDp = 1.9f) },
        label = stringResource(R.string.entry_transfer_to),
        value = selectedCounter?.name ?: chooseAccountText,
        onClick = { form.pickingCounter = true },
    )
}

@Composable
private fun RefundOriginalRow(
    form: EntryFormState,
    editingAffectsAssets: Boolean?,
    zone: ZoneId,
) {
    val tones = LocalTones.current
    val original = form.refundCandidates.firstOrNull { it.id == form.linkedOriginalId }
    val expenseDefault = stringResource(R.string.entry_type_expense)
    val valueText = original?.let {
        "${fullDateLabelOf(it.occurredAt, zone, it.timeKnown)} · " +
            "${it.merchant.ifBlank { it.note.ifBlank { expenseDefault } }} · ${Money.formatMinor(it.amountMinor)}"
    } ?: when {
        form.linkedOriginalId != null -> stringResource(R.string.entry_refund_deleted_original)
        editingAffectsAssets == false -> stringResource(R.string.entry_refund_optional_original)
        else -> stringResource(R.string.entry_refund_required_original)
    }
    FactRow(
        icon = { MochiGlyph("swap", tones.pine, Modifier.size(16.dp), strokeWidthDp = 1.9f) },
        label = stringResource(R.string.entry_refund_original),
        value = valueText,
        note = stringResource(R.string.entry_refund_note),
        onClick = { form.pickingOriginal = true },
    )
}

@Composable
private fun TransferCrossCurrencyInputs(
    form: EntryFormState,
    selectedCounter: AccountEntity?,
    counterCurrency: String,
    counterAmountMinor: Long?,
) {
    val tones = LocalTones.current
    Text("跨币种转账：转入账户 ${selectedCounter?.currency}", style = MochiType.label, color = tones.pine)
    Spacer(Modifier.height(4.dp))
    MochiTextField(
        value = form.counterAmountText,
        onValueChange = { form.counterAmountText = it.filter { c -> c.isDigit() || c == '.' }.take(14); form.error = null },
        label = "转入原币金额（$counterCurrency）",
        keyboardType = KeyboardType.Decimal,
    )
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("1 $counterCurrency ≈", style = MochiType.note.copy(fontSize = 10.sp), color = tones.muted)
        Spacer(Modifier.width(6.dp))
        MochiTextField(
            value = form.counterRateText,
            onValueChange = { form.counterRateText = it.filter { c -> c.isDigit() || c == '.' }.take(12); form.error = null },
            label = "转入汇率（CNY）",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f),
        )
        if (counterAmountMinor != null) {
            Spacer(Modifier.width(8.dp))
            Text("= ${Money.formatMinor(counterAmountMinor)}", style = MochiType.small.copy(fontSize = 11.sp), color = tones.pine)
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Immutable
internal data class RemarkSectionState(
    val editing: Boolean,
    val showEntryFacts: Boolean,
    val isSpecial: Boolean,
    val selectedAccount: AccountEntity?,
    val visibleChosenTagIds: List<String>,
    val excludeFromBudget: Boolean,
    val stagedAttachments: List<StagedReceiptImage>,
    val categories: List<CategoryEntity>,
    val accounts: List<AccountEntity>,
    val memoryHistory: List<EntryEntity>,
    val zone: ZoneId,
)

@Immutable
internal data class RemarkSectionActions(
    val onToggleExcludeBudget: () -> Unit,
    val onPickReceipt: () -> Unit,
    val onRemoveReceiptAt: (Int) -> Unit,
    val onOpenNoteDialog: () -> Unit,
    val onClearFocus: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryRemarkAndChipsSection(
    form: EntryFormState,
    state: RemarkSectionState,
    actions: RemarkSectionActions,
) {
    Spacer(Modifier.height(6.dp))
    RemarkInputRow(form = form, state = state, actions = actions)
    Spacer(Modifier.height(7.dp))
    EntryOptionChipsRow(form = form, state = state, actions = actions)
    if (state.stagedAttachments.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        StagedAttachmentsRow(state.stagedAttachments, actions.onRemoveReceiptAt)
    }
}

@Composable
private fun RemarkInputRow(
    form: EntryFormState,
    state: RemarkSectionState,
    actions: RemarkSectionActions,
) {
    val tones = LocalTones.current
    val editNoteCd = stringResource(R.string.entry_edit_merchant_note_cd)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(tones.soft)
            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiGlyph("note-edit", tones.muted, Modifier.size(15.dp), 1.75f)
        Spacer(Modifier.width(7.dp))
        Box(Modifier.weight(1f)) {
            if (form.remarkInput.isBlank()) {
                Text(
                    stringResource(R.string.entry_remark_placeholder),
                    style = MochiType.small.copy(fontSize = 12.sp),
                    color = tones.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = form.remarkInput,
                onValueChange = { input -> applyRemarkInputChange(form, input, state) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { actions.onClearFocus() }),
                textStyle = MochiType.body.copy(fontSize = 13.sp, color = tones.ink),
                cursorBrush = SolidColor(tones.pine),
                modifier = Modifier.fillMaxWidth().onFocusChanged { form.remarkFocused = it.isFocused },
            )
        }
        if (form.remarkInput.isNotBlank()) {
            Text(
                "×",
                style = MochiType.small.copy(fontSize = 14.sp),
                color = tones.muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        form.remarkInput = ""
                        form.note = ""
                        form.merchant = ""
                        if (!form.categoryTouched && !state.editing) form.selectedCategoryId = null
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = actions.onOpenNoteDialog)
                .semantics { contentDescription = editNoteCd },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.8f)
        }
    }
}

private fun applyRemarkInputChange(form: EntryFormState, input: String, state: RemarkSectionState) {
    val clean = input.take(60)
    form.remarkInput = clean
    form.note = clean
    if (clean.isBlank()) form.merchant = ""
    if (state.editing || form.type !in EntryType.normal) return
    if (clean.isBlank()) {
        if (!form.categoryTouched) form.selectedCategoryId = null
        return
    }
    val live = EntryMemoryMatcher.match(clean, form.type, state.memoryHistory, state.categories, state.accounts)
    live.autoMatch?.let { m ->
        if (!form.categoryTouched) form.selectedCategoryId = m.categoryId
        if (!form.accountTouched && m.accountId != null) form.selectedAccountId = m.accountId
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StagedAttachmentsRow(
    stagedAttachments: List<StagedReceiptImage>,
    onRemoveReceiptAt: (Int) -> Unit,
) {
    val tones = LocalTones.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        stagedAttachments.forEachIndexed { index, item ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(tones.soft)
                    .clickable { onRemoveReceiptAt(index) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${item.fileName} ×",
                    style = MochiType.note,
                    color = tones.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryOptionChipsRow(
    form: EntryFormState,
    state: RemarkSectionState,
    actions: RemarkSectionActions,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (form.type != EntryType.TRANSFER && !state.showEntryFacts) {
            AccountChip(selectedAccount = state.selectedAccount, onClick = { form.pickingAccount = true })
        }
        if (!state.showEntryFacts) {
            EntryChipBadge(
                glyph = "calendar",
                label = shortDateLabelOf(form.occurredAt, state.zone),
                active = false,
                usePineGlyph = true,
                onClick = { form.pickingDateSheet = true },
            )
        }
        if (!state.isSpecial) {
            val tagCount = state.visibleChosenTagIds.size
            EntryChipBadge(
                glyph = "tag",
                label = if (tagCount == 0) stringResource(R.string.entry_tag)
                else stringResource(R.string.entry_tag_count_format, tagCount),
                active = tagCount > 0,
                onClick = { form.pickingTags = true },
            )
        }
        if (form.type == EntryType.EXPENSE) {
            EntryChipBadge(
                glyph = if (state.excludeFromBudget) "check" else null,
                label = stringResource(R.string.entry_exclude_budget),
                active = state.excludeFromBudget,
                onClick = actions.onToggleExcludeBudget,
            )
        }
        val receiptCount = state.stagedAttachments.size
        EntryChipBadge(
            glyph = "image",
            label = if (receiptCount == 0) stringResource(R.string.entry_receipt)
            else stringResource(R.string.entry_receipt_count_format, receiptCount),
            active = receiptCount > 0,
            onClick = actions.onPickReceipt,
        )
        if (form.type in EntryType.normal) {
            val activeMoreCount = (if (EntryMeta.splits(form.splitsJson).isNotEmpty()) 1 else 0) +
                (if (EntryMeta.payments(form.paymentsJson).isNotEmpty()) 1 else 0)
            EntryChipBadge(
                glyph = "tune",
                label = if (activeMoreCount > 0) stringResource(R.string.entry_more_options_count_format, activeMoreCount)
                else stringResource(R.string.entry_more_options),
                active = activeMoreCount > 0,
                onClick = { form.showMoreSheet = true },
            )
        }
    }
}

@Composable
private fun EntryChipBadge(
    glyph: String?,
    label: String,
    active: Boolean,
    usePineGlyph: Boolean = false,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) tones.pineSoft else tones.soft)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (glyph != null) {
            val tint = if (active || usePineGlyph) tones.pine else tones.muted
            MochiGlyph(glyph, tint, Modifier.size(13.dp), 1.8f)
        }
        Text(
            label,
            style = MochiType.small.copy(fontSize = 11.5.sp),
            color = if (active) tones.pineDeep else tones.inkSoft,
            maxLines = 1,
        )
    }
}

@Composable
private fun AccountChip(selectedAccount: AccountEntity?, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tones.soft)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (selectedAccount != null) {
            AccountBrandIcon(
                name = selectedAccount.name,
                type = selectedAccount.type,
                subtype = selectedAccount.subtype,
                tint = tones.pine,
                modifier = Modifier.size(15.dp),
            )
        } else {
            MochiGlyph("wallet", tones.pine, Modifier.size(14.dp), 1.8f)
        }
        Text(
            selectedAccount?.name ?: stringResource(R.string.entry_account_none),
            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
            color = tones.ink,
            maxLines = 1,
        )
    }
}

@Composable
internal fun EntryTemplatesAndRecall(
    form: EntryFormState,
    editing: Boolean,
    categories: List<CategoryEntity>,
    memoryResult: EntryMemoryResult,
    onRemoveTemplate: (String) -> Unit,
    onConfirmCategory: (String) -> Unit,
    onClearFocus: () -> Unit,
) {
    val tones = LocalTones.current
    if (form.templates.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            form.templates.forEach { template ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(tones.soft)
                        .clickable { form.templateChoice = template }
                        .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(template.name, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.ink)
                        Text(
                            Money.formatMinor(template.amountMinor),
                            style = MochiType.subMoney.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = tones.inkSoft,
                        )
                    }
                    Text(
                        "×",
                        style = MochiType.small.copy(fontSize = 12.sp),
                        color = tones.muted,
                        modifier = Modifier.clip(RoundedCornerShape(5.dp))
                            .clickable { onRemoveTemplate(template.id) }
                            .padding(start = 7.dp, end = 2.dp),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    if (!editing && form.type in EntryType.normal && memoryResult.candidates.isNotEmpty()) {
        Text(
            stringResource(if (form.amountText.isBlank()) R.string.entry_recall_with_amount else R.string.entry_recall_keep_amount),
            style = MochiType.label,
            color = tones.muted,
            modifier = Modifier.padding(bottom = 5.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            memoryResult.candidates.forEach { candidate ->
                val candCategory = candidate.categoryId?.let { id -> categories.firstOrNull { it.id == id } }
                val candTone = categoryTone(candCategory, tones)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(tones.soft)
                        .clickable {
                            onClearFocus()
                            if (form.amountText.isBlank()) {
                                form.amountText = Money.inputText(candidate.amountMinor)
                                form.expressionMode = false
                            }
                            if (candidate.categoryId != null) {
                                onConfirmCategory(candidate.categoryId!!)
                            } else {
                                form.selectedCategoryId = null
                                form.categoryTouched = false
                            }
                            if (candidate.accountId != null) {
                                form.selectedAccountId = candidate.accountId
                                form.accountTouched = true
                            }
                            form.merchant = candidate.merchant
                            form.note = candidate.note
                            form.remarkInput = listOf(candidate.merchant, candidate.note)
                                .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { candidate.title }
                            form.error = null
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(candTone.fg))
                    Text(candidate.title, style = MochiType.small.copy(fontSize = 11.5.sp), color = tones.ink, maxLines = 1)
                    Text(
                        Money.formatMinor(candidate.amountMinor),
                        style = MochiType.subMoney.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.pineDeep,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SubCategoryTile(
    child: CategoryEntity,
    parentIconKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val childTone = categoryTone(child, tones)
    Column(
        modifier = modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(childTone.bg), contentAlignment = Alignment.Center) {
            CategoryGlyph(child.iconKey ?: parentIconKey, childTone.fg, Modifier.size(17.dp), strokeWidthDp = 1.75f)
        }
        Spacer(Modifier.height(4.dp))
        Text(child.name, style = MochiType.small.copy(fontSize = 11.sp), color = tones.ink, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun FactRow(
    icon: @Composable () -> Unit,
    label: String? = null,
    value: String,
    note: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(8.dp))
        if (label != null) {
            Text(
                label,
                style = MochiType.small.copy(fontSize = 11.sp),
                color = tones.muted,
                modifier = Modifier.width(if (LocalConfiguration.current.fontScale >= 1.6f) 74.dp else 52.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(value, style = MochiType.small.copy(fontSize = 12.sp), color = tones.ink)
            if (note != null) Text(note, style = MochiType.small.copy(fontSize = 10.sp), color = tones.muted)
        }
        if (onClick != null) MochiGlyph("chevron-right", tones.muted, Modifier.size(14.dp), strokeWidthDp = 1.8f)
    }
}
