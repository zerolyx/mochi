package com.mochi.ledger.feature.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryDraftStore
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryTemplate
import com.mochi.ledger.data.EntryTemplateStore
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MemoryStore
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.TextInputDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.ZoneId

internal data class EntryOverlayContext(
    val state: EntryUiState,
    val viewModel: EntryViewModel,
    val editing: EntryEntity?,
    val formLedgerId: String?,
    val amounts: ComputedEntryAmounts,
    val categoryType: String,
    val topCategories: List<CategoryEntity>,
    val usableAccounts: List<AccountEntity>,
    val chosenTagIds: List<String>,
    val visibleAvailableTags: List<TagEntity>,
    val visibleChosenTagIds: List<String>,
    val excludeBudgetTagId: String?,
    val excludeFromBudget: Boolean,
    val isSaving: Boolean,
    val saveBlocked: Boolean,
    val saveOutcomeUnknown: Boolean,
    val dirty: Boolean,
    val scope: CoroutineScope,
    val zone: ZoneId,
)

internal data class EntryOverlayActions(
    val onConfirmCategory: (String) -> Unit,
    val onClearSaveOutcomeUnknown: () -> Unit,
    val onDirectTemplateSave: (EntryTemplate) -> Unit,
    val onClose: () -> Unit,
    val onSaved: () -> Unit,
)

@Composable
internal fun EntryOverlaysAndDialogs(
    form: EntryFormState,
    overlay: EntryOverlayContext,
    actions: EntryOverlayActions,
) {
    EntrySavingAndGuards(form = form, overlay = overlay, actions = actions)
    EntryTemplateAndAllocationDialogs(form = form, overlay = overlay, actions = actions)
    EntryCorePickers(form = form, overlay = overlay, onConfirmCategory = actions.onConfirmCategory)
    EntryNoteTagTemplateSection(form = form, overlay = overlay)
    if (form.confirmDelete && overlay.editing != null) {
        MochiAlertDialog(
            title = stringResource(R.string.entry_delete_title),
            text = stringResource(R.string.entry_delete_body),
            confirmLabel = stringResource(R.string.entry_delete),
            danger = true,
            onConfirm = {
                form.confirmDelete = false
                overlay.scope.launch {
                    val result = overlay.viewModel.deleteEntry(overlay.editing.id)
                    if (result.isSuccess) actions.onSaved() else form.error = result.exceptionOrNull()?.message
                }
            },
            onDismiss = { form.confirmDelete = false },
        )
    }
}

@Composable
private fun EntrySavingAndGuards(
    form: EntryFormState,
    overlay: EntryOverlayContext,
    actions: EntryOverlayActions,
) {
    val context = LocalContext.current
    val overlayCd = stringResource(R.string.entry_saving_overlay_cd)
    if (overlay.isSaving) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = .015f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .clearAndSetSemantics { contentDescription = overlayCd },
            )
        }
    }
    BackHandler(enabled = overlay.isSaving || (overlay.dirty && !form.confirmDiscard && !overlay.saveOutcomeUnknown)) {
        if (!overlay.isSaving) form.confirmDiscard = true
    }
    if (form.confirmDiscard && !overlay.isSaving) {
        MochiAlertDialog(
            title = stringResource(R.string.entry_discard_title),
            text = stringResource(R.string.entry_discard_body),
            confirmLabel = stringResource(R.string.entry_discard_confirm),
            dismissLabel = stringResource(R.string.entry_discard_dismiss),
            danger = true,
            onConfirm = {
                if (overlay.isSaving) return@MochiAlertDialog
                form.confirmDiscard = false
                overlay.formLedgerId?.let { EntryDraftStore.clear(context, it) }
                actions.onClose()
            },
            onDismiss = { form.confirmDiscard = false },
        )
    }
    if (overlay.saveOutcomeUnknown) {
        MochiAlertDialog(
            title = stringResource(R.string.entry_unknown_save_title),
            text = stringResource(R.string.entry_unknown_save_body),
            confirmLabel = stringResource(R.string.entry_unknown_save_confirm),
            dismissLabel = stringResource(R.string.entry_unknown_save_dismiss),
            danger = true,
            onConfirm = actions.onClearSaveOutcomeUnknown,
            onDismiss = { actions.onClearSaveOutcomeUnknown(); actions.onClose() },
        )
    }
}

@Composable
private fun EntryTemplateAndAllocationDialogs(
    form: EntryFormState,
    overlay: EntryOverlayContext,
    actions: EntryOverlayActions,
) {
    val state = overlay.state
    form.templateChoice?.let { template ->
        TemplateChoiceDialog(
            template = template,
            onApply = {
                applyTemplateToForm(form, template, state.categories, state.accounts.map { it.account }, state.selectedLedgerId)
                form.templateChoice = null
            },
            onSaveDirect = { form.templateChoice = null; if (!overlay.saveBlocked) actions.onDirectTemplateSave(template) },
            onDismiss = { form.templateChoice = null },
        )
    }
    if (form.showSplits) {
        SplitEditorDialog(
            totalMinor = overlay.amounts.amountMinor ?: 0L,
            categories = state.categories.filter { it.entryType == overlay.categoryType && !it.archived },
            initial = form.splitsJson,
            onSave = { encoded, firstCat ->
                form.splitsJson = encoded
                firstCat?.let { form.selectedCategoryId = it }
                form.showSplits = false
                form.error = null
            },
            onDismiss = { form.showSplits = false },
        )
    }
    if (form.showPayments) {
        PaymentEditorDialog(
            totalMinor = overlay.amounts.amountMinor ?: 0L,
            accounts = overlay.usableAccounts,
            initial = form.paymentsJson,
            onSave = { encoded, firstAcc ->
                form.paymentsJson = encoded
                firstAcc?.let { form.selectedAccountId = it; form.accountTouched = true }
                form.showPayments = false
                form.error = null
            },
            onDismiss = { form.showPayments = false },
        )
    }
}

@Composable
private fun EntryCorePickers(
    form: EntryFormState,
    overlay: EntryOverlayContext,
    onConfirmCategory: (String) -> Unit,
) {
    val context = LocalContext.current
    if (form.pickingCategory) {
        CategoryPickerSheet(
            form = form,
            categoryType = overlay.categoryType,
            topCategories = overlay.topCategories,
            categories = overlay.state.categories,
            onConfirmCategory = onConfirmCategory,
            onDismiss = { form.pickingCategory = false },
        )
    }
    if (form.pickingAccount) {
        AccountPickerDialog(
            accounts = overlay.usableAccounts,
            selectedId = form.selectedAccountId,
            allowNone = form.type != EntryType.TRANSFER,
            title = if (form.type == EntryType.TRANSFER) "选择转出账户" else "选择资金账户",
            onPick = { form.selectedAccountId = it; form.accountTouched = true; form.pickingAccount = false; form.error = null },
            onDismiss = { form.pickingAccount = false },
        )
    }
    if (form.pickingCounter) {
        AccountPickerDialog(
            accounts = overlay.usableAccounts.filter { it.id != form.selectedAccountId },
            selectedId = form.selectedCounterId,
            allowNone = false,
            title = "选择转入账户",
            onPick = { form.selectedCounterId = it; form.counterTouched = true; form.pickingCounter = false; form.error = null },
            onDismiss = { form.pickingCounter = false },
        )
    }
    if (form.pickingOriginal) {
        RefundOriginalPickerDialog(
            candidates = form.refundCandidates,
            loading = form.refundCandidatesLoading,
            selectedId = form.linkedOriginalId,
            onPick = { picked -> form.linkedOriginalId = picked.id; form.pickingOriginal = false; form.error = null },
            onDismiss = { form.pickingOriginal = false },
        )
    }
    if (form.pickingDateSheet) EntryDateSheet(form, context, overlay.zone) { form.pickingDateSheet = false }
    if (form.showMoreSheet) {
        EntryMoreOptionsSheet(form, overlay.amounts.amountMinor, onOpenNoteDialog = {
            overlay.scope.launch {
                val hiddenMerchants = MemoryStore.hiddenMerchants(context)
                val hiddenNotes = MemoryStore.hiddenNotes(context)
                form.merchantHints = overlay.viewModel.merchantSuggestions().filterNot { it in hiddenMerchants }
                form.noteHints = overlay.viewModel.noteSuggestions().filterNot { it in hiddenNotes }
                form.pickingNote = true
            }
        }) { form.showMoreSheet = false }
    }
}

@Composable
private fun EntryNoteTagTemplateSection(
    form: EntryFormState,
    overlay: EntryOverlayContext,
) {
    val context = LocalContext.current
    if (form.pickingNote) {
        NoteDialog(
            merchant = form.merchant,
            note = form.note,
            merchantSuggestions = form.merchantHints,
            noteSuggestions = form.noteHints,
            onPickMerchant = { picked -> applyMerchantAutofill(form, picked, overlay) },
            onHideMerchant = { value -> MemoryStore.hideMerchant(context, value); form.merchantHints = form.merchantHints - value },
            onHideNote = { value -> MemoryStore.hideNote(context, value); form.noteHints = form.noteHints - value },
            onSave = { m, n ->
                form.merchant = m
                form.note = n
                form.remarkInput = listOf(m, n).filter { it.isNotBlank() }.joinToString(" · ")
                form.pickingNote = false
            },
            onDismiss = { form.pickingNote = false },
        )
    }
    if (form.pickingTags) {
        TagPickerDialog(
            tags = overlay.visibleAvailableTags,
            selected = overlay.visibleChosenTagIds,
            onToggle = { id -> toggleChosenTag(form, id, overlay) },
            onCreate = { name ->
                overlay.scope.launch {
                    overlay.viewModel.createTag(name).onSuccess { tag ->
                        form.tagIdsText = (overlay.chosenTagIds + tag.id).distinct().joinToString("|")
                    }
                }
            },
            onDismiss = { form.pickingTags = false },
        )
    }
    if (form.showSaveTemplate) {
        TextInputDialog(
            title = stringResource(R.string.entry_save_template),
            label = "模板名称",
            placeholder = "例如：工作日午餐",
            onConfirm = { name -> saveFormAsTemplate(context, form, name, overlay) },
            onDismiss = { form.showSaveTemplate = false },
        )
    }
}

private fun applyMerchantAutofill(form: EntryFormState, picked: String, overlay: EntryOverlayContext) {
    form.merchant = picked
    form.remarkInput = listOf(picked, form.note).filter { it.isNotBlank() }.joinToString(" · ")
    overlay.scope.launch {
        val last = overlay.viewModel.lastEntryForMerchant(picked) ?: return@launch
        last.categoryId?.let { id ->
            if (overlay.state.categories.any { it.id == id && !it.archived }) {
                form.selectedCategoryId = id
                form.categoryTouched = true
            }
        }
        last.primaryAccountId?.let { id ->
            if (overlay.usableAccounts.any { it.id == id && !it.archived }) {
                form.selectedAccountId = id
                form.accountTouched = true
            }
        }
    }
}

private fun toggleChosenTag(form: EntryFormState, id: String, overlay: EntryOverlayContext) {
    val base = if (id in overlay.visibleChosenTagIds) overlay.visibleChosenTagIds - id else overlay.visibleChosenTagIds + id
    val excluded = overlay.excludeBudgetTagId?.takeIf { overlay.excludeFromBudget }
    form.tagIdsText = (if (excluded != null) base + excluded else base).distinct().joinToString("|")
}

private fun saveFormAsTemplate(
    context: android.content.Context,
    form: EntryFormState,
    name: String,
    overlay: EntryOverlayContext,
) {
    val amount = overlay.amounts.amountMinor
    if (name.isNotBlank() && amount != null && amount > 0L) {
        val mutation = EntryTemplateStore.add(
            context,
            EntryTemplateStore.newTemplate(
                name = name,
                type = form.type,
                amountMinor = amount,
                categoryId = form.selectedCategoryId,
                accountId = form.selectedAccountId,
                merchant = form.merchant,
                note = form.note,
                ledgerId = overlay.state.selectedLedgerId.orEmpty(),
                counterAccountId = if (form.type == EntryType.TRANSFER) form.selectedCounterId else null,
                tagIds = overlay.chosenTagIds,
            ),
        )
        form.templates = mutation.templates
        form.error = mutation.error
    }
    form.showSaveTemplate = false
}
