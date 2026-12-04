package com.mochi.ledger.feature.entry

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryDraftStore
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryFormSaveStatus
import com.mochi.ledger.data.EntryTemplateStore
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MemoryStore
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.domain.EntryMemoryMatcher
import com.mochi.ledger.domain.EntryMemoryResult
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.ZoneId

@Composable
fun EntryRoute(
    input: EntryRouteInput,
    callbacks: EntryCallbacks,
    viewModel: EntryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val editingId = input.editingId
    if (editingId == null) {
        EntryScreen(
            state = uiState,
            viewModel = viewModel,
            initialDraft = input.initialDraft,
            editing = null,
            initialTagIds = emptyList(),
            undoMessage = input.undoMessage,
            callbacks = callbacks.copy(
                onSaved = {
                    if (input.fromQuickInput) viewModel.markQuickSaved()
                    callbacks.onSaved()
                },
            ),
        )
        return
    }
    var bundle by remember(editingId) { mutableStateOf(EntryEditingBundle()) }
    LaunchedEffect(editingId) { bundle = viewModel.loadEditingBundle(editingId) }
    val item = bundle.entry
    if (!bundle.loaded || item == null) {
        Text(
            stringResource(R.string.entry_loading_entry),
            style = MochiType.small,
            color = LocalTones.current.muted,
            modifier = Modifier.padding(20.dp),
        )
        return
    }
    EntryScreen(
        state = uiState,
        viewModel = viewModel,
        initialDraft = input.initialDraft,
        editing = item,
        initialTagIds = bundle.tagIds,
        undoMessage = input.undoMessage,
        callbacks = callbacks,
    )
}

@Composable
internal fun EntryScreen(
    state: EntryUiState,
    viewModel: EntryViewModel,
    initialDraft: QuickDraft? = null,
    editing: EntryEntity? = null,
    initialTagIds: List<String> = emptyList(),
    undoMessage: String? = null,
    callbacks: EntryCallbacks,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts = state.accounts.map { it.account }

    var savedFormSnapshot by rememberSaveable(editing?.id, stateSaver = EntryFormDraftSaver) { mutableStateOf(null) }
    var saveOperationId by rememberSaveable(editing?.id) { mutableStateOf<String?>(null) }
    var saveOutcomeUnknown by rememberSaveable(editing?.id) { mutableStateOf(false) }
    var directTemplateSave by rememberSaveable(editing?.id) { mutableStateOf(false) }
    val formInitialDraft = savedFormSnapshot ?: initialDraft
    val form = remember(editing?.id) {
        EntryFormState(
            startType = formInitialDraft?.type ?: editing?.type ?: EntryType.EXPENSE,
            editing = editing,
            initialDraft = formInitialDraft,
            initialTagIds = initialTagIds,
            accounts = accounts,
            categories = state.categories,
            initialNow = System.currentTimeMillis(),
            context = context,
            selectedLedgerId = state.selectedLedgerId,
            initialContinuous = state.continuousEntry && editing == null,
        )
    }
    var formLedgerId by rememberSaveable(editing?.id) { mutableStateOf(state.selectedLedgerId) }
    LaunchedEffect(state.selectedLedgerId, editing?.id) {
        if (formLedgerId == null && state.selectedLedgerId != null) {
            formLedgerId = state.selectedLedgerId
        }
    }
    val chosenTagIds = remember(form.tagIdsText) { form.tagIdsText.split("|").filter { it.isNotBlank() } }
    val excludeBudgetTag = remember(state.tags) { state.tags.firstOrNull { it.name == PlanningRepository.EXCLUDE_BUDGET_TAG_NAME } }
    var excludeFromBudget by rememberSaveable(editing?.id) { mutableStateOf(false) }
    LaunchedEffect(excludeBudgetTag?.id, editing?.id) {
        if (excludeBudgetTag?.id in chosenTagIds) excludeFromBudget = true
    }
    var stagedAttachments by remember(editing?.id) { mutableStateOf<List<StagedReceiptImage>>(emptyList()) }
    var inlineParentId by rememberSaveable(editing?.id, form.type) { mutableStateOf<String?>(null) }
    val formScroll = rememberScrollState()
    val usableAccounts = remember(accounts, form.type) {
        if (form.type == EntryType.INCOME) accounts.filter { it.type == AccountType.ASSET } else accounts
    }
    val amounts = computeAmounts(form, accounts)
    val dirty = form.isDirty(amounts.amountMinor, chosenTagIds)

    TransferAccountInitEffect(form, usableAccounts)
    RefundCandidatesEffect(form, editing?.id, viewModel)
    AutoDefaultAccountEffect(form, usableAccounts, editing?.id, initialDraft == null, viewModel)
    SaveStatusMonitorEffect(
        saveOperationId = saveOperationId,
        saveStatus = saveOperationId?.let(state.saveStatuses::get),
        form = form,
        editing = editing,
        formLedgerId = formLedgerId,
        directTemplateSave = directTemplateSave,
        viewModel = viewModel,
        onSaveUnknown = { saveOperationId = null; saveOutcomeUnknown = true },
        onSaveSettled = { saveOperationId = null; directTemplateSave = false },
        onClearContinuous = {
            inlineParentId = null
            excludeFromBudget = false
            stagedAttachments = emptyList()
            savedFormSnapshot = form.toQuickDraft(null, emptyList())
        },
        onSaved = callbacks.onSaved,
    )
    DraftAutoSaveEffect(form, editing?.id, dirty, amounts.amountMinor, chosenTagIds, formLedgerId) { savedFormSnapshot = it }

    EntryScreenScaffold(
        model = EntryScaffoldModel(
            state = state,
            form = form,
            formScroll = formScroll,
            viewModel = viewModel,
            editing = editing,
            accounts = accounts,
            usableAccounts = usableAccounts,
            amounts = amounts,
            chosenTagIds = chosenTagIds,
            excludeBudgetTagId = excludeBudgetTag?.id,
            excludeFromBudget = excludeFromBudget,
            stagedAttachments = stagedAttachments,
            inlineParentId = inlineParentId,
            formLedgerId = formLedgerId,
            isSaving = form.saving || saveOperationId != null,
            saveOutcomeUnknown = saveOutcomeUnknown,
            dirty = dirty,
            undoMessage = undoMessage,
            scope = scope,
        ),
        scaffoldActions = EntryScaffoldActions(
            onInlineParentChange = { inlineParentId = it },
            onToggleExcludeBudget = { excludeFromBudget = !excludeFromBudget },
            onStagedAttachmentsChange = { stagedAttachments = it },
            onClearSaveOutcomeUnknown = { saveOutcomeUnknown = false; form.error = null },
            onStartSave = { opId, direct ->
                form.saving = true
                directTemplateSave = direct
                saveOperationId = opId
            },
            callbacks = callbacks,
        ),
    )
}

private data class EntryScaffoldModel(
    val state: EntryUiState,
    val form: EntryFormState,
    val formScroll: ScrollState,
    val viewModel: EntryViewModel,
    val editing: EntryEntity?,
    val accounts: List<AccountEntity>,
    val usableAccounts: List<AccountEntity>,
    val amounts: ComputedEntryAmounts,
    val chosenTagIds: List<String>,
    val excludeBudgetTagId: String?,
    val excludeFromBudget: Boolean,
    val stagedAttachments: List<StagedReceiptImage>,
    val inlineParentId: String?,
    val formLedgerId: String?,
    val isSaving: Boolean,
    val saveOutcomeUnknown: Boolean,
    val dirty: Boolean,
    val undoMessage: String?,
    val scope: CoroutineScope,
)

private data class EntryScaffoldActions(
    val onInlineParentChange: (String?) -> Unit,
    val onToggleExcludeBudget: () -> Unit,
    val onStagedAttachmentsChange: (List<StagedReceiptImage>) -> Unit,
    val onClearSaveOutcomeUnknown: () -> Unit,
    val onStartSave: (String, Boolean) -> Unit,
    val callbacks: EntryCallbacks,
)

private data class EntryResolvedCategoryAndMemory(
    val categoryType: String,
    val topCategories: List<CategoryEntity>,
    val recentSecondaryCategories: List<CategoryEntity>,
    val activeParent: CategoryEntity?,
    val children: List<CategoryEntity>,
    val selectedCategory: CategoryEntity?,
    val memoryHistory: List<EntryEntity>,
    val memoryResult: EntryMemoryResult,
)

@Composable
private fun EntryScreenScaffold(
    model: EntryScaffoldModel,
    scaffoldActions: EntryScaffoldActions,
) {
    val focusManager = LocalFocusManager.current
    val form = model.form
    val resolved = rememberCategoryAndMemory(
        state = model.state,
        form = model.form,
        isCreating = model.editing == null,
        accounts = model.accounts,
        inlineParentId = model.inlineParentId,
        viewModel = model.viewModel,
    )
    val pickImageLauncher = rememberImagePickerLauncher(form, model.stagedAttachments, scaffoldActions.onStagedAttachmentsChange)

    val prerequisite = savePrerequisiteOf(form, model.amounts, model.editing)
    val saveLabel = resolveSaveLabel(model.isSaving, model.saveOutcomeUnknown, prerequisite, model.editing != null, form.continuous)
    val selectedAccount = model.accounts.firstOrNull { it.id == form.selectedAccountId }
    val visibleAvailableTags = remember(model.state.tags) {
        model.state.tags.filter { it.name != PlanningRepository.EXCLUDE_BUDGET_TAG_NAME }
    }
    val visibleChosenTagIds = remember(model.chosenTagIds, model.excludeBudgetTagId) {
        val excl = model.excludeBudgetTagId
        if (excl == null) model.chosenTagIds else model.chosenTagIds.filterNot { it == excl }
    }
    val confirmCategory: (String) -> Unit = { id ->
        form.selectedCategoryId = id
        form.categoryTouched = true
        scaffoldActions.onInlineParentChange(null)
        form.error = null
        model.scope.launch { model.formScroll.scrollTo(0) }
    }

    EntryScreenLayout(
        model = model,
        resolved = resolved,
        selectedAccount = selectedAccount,
        visibleChosenTagIds = visibleChosenTagIds,
        prerequisite = prerequisite,
        saveLabel = saveLabel,
        confirmCategory = confirmCategory,
        onPickReceipt = { pickImageLauncher.launch(arrayOf("image/*")) },
        scaffoldActions = scaffoldActions,
    )

    EntryOverlaysAndDialogs(
        form = form,
        overlay = EntryOverlayContext(
            state = model.state, viewModel = model.viewModel, editing = model.editing, formLedgerId = model.formLedgerId,
            amounts = model.amounts, categoryType = resolved.categoryType, topCategories = resolved.topCategories,
            usableAccounts = model.usableAccounts, chosenTagIds = model.chosenTagIds,
            visibleAvailableTags = visibleAvailableTags, visibleChosenTagIds = visibleChosenTagIds,
            excludeBudgetTagId = model.excludeBudgetTagId, excludeFromBudget = model.excludeFromBudget,
            isSaving = model.isSaving, saveBlocked = model.isSaving || model.saveOutcomeUnknown,
            saveOutcomeUnknown = model.saveOutcomeUnknown, dirty = model.dirty, scope = model.scope,
            zone = ZoneId.systemDefault(),
        ),
        actions = EntryOverlayActions(
            onConfirmCategory = confirmCategory,
            onClearSaveOutcomeUnknown = scaffoldActions.onClearSaveOutcomeUnknown,
            onDirectTemplateSave = { template ->
                submitDirectTemplateSave(
                    form, template, model.formLedgerId, model.state.selectedLedgerId,
                    model.viewModel, model.formScroll, model.scope,
                )?.let { op ->
                    focusManager.clearFocus()
                    scaffoldActions.onStartSave(op, true)
                }
            },
            onClose = scaffoldActions.callbacks.onClose,
            onSaved = scaffoldActions.callbacks.onSaved,
        ),
    )
}

@Composable
private fun rememberImagePickerLauncher(
    form: EntryFormState,
    stagedAttachments: List<StagedReceiptImage>,
    onStagedAttachmentsChange: (List<StagedReceiptImage>) -> Unit,
): androidx.activity.result.ActivityResultLauncher<Array<String>> {
    val context = LocalContext.current
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        stagePickedImage(context, uri, stagedAttachments)?.let { next ->
            onStagedAttachmentsChange(next)
            form.error = null
        } ?: run {
            form.error = if (stagedAttachments.size >= 3) "单笔记账最多先附带 3 张小票图片" else "读取图片失败"
        }
    }
}

@Composable
private fun EntryScreenLayout(
    model: EntryScaffoldModel,
    resolved: EntryResolvedCategoryAndMemory,
    selectedAccount: AccountEntity?,
    visibleChosenTagIds: List<String>,
    prerequisite: String?,
    saveLabel: String,
    confirmCategory: (String) -> Unit,
    onPickReceipt: () -> Unit,
    scaffoldActions: EntryScaffoldActions,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val config = LocalConfiguration.current
    val zone = ZoneId.systemDefault()
    val form = model.form
    val isSpecial = form.type !in EntryType.normal && form.type != EntryType.TRANSFER
    val showEntryFacts = form.type in EntryType.normal && resolved.selectedCategory != null && resolved.activeParent == null
    val amountError = form.error in setOf("先把金额输进来", "算式没算对，检查符号或括号", "算式格式有误")
    Column(Modifier.fillMaxSize().background(tones.paper).statusBarsPadding().navigationBarsPadding().imePadding()) {
        EntryTopBar(form, model.editing != null, isSpecial, model.isSaving, model.dirty, scaffoldActions.callbacks.onClose) {
            form.confirmDelete = true
        }
        if (!model.undoMessage.isNullOrBlank()) {
            EntryUndoBanner(model.undoMessage, scaffoldActions.callbacks.onUndo, scaffoldActions.callbacks.onDismissUndo)
        }
        EntryAmountHeader(
            form = form,
            editing = model.editing != null,
            compactHeight = config.screenHeightDp < 600,
            largeText = config.fontScale >= 1.6f,
            hasInlineOperator = model.amounts.hasInlineOperator,
            amountMinor = model.amounts.amountMinor,
            amountError = amountError,
            onClearFocus = { focusManager.clearFocus() },
        )
        EntryScrollableBody(
            form = form,
            formScroll = model.formScroll,
            editingAffectsAssets = model.editing?.affectsAssets,
            categoryDisplay = CategoryDisplayState(
                showEntryFacts = showEntryFacts,
                activeParent = resolved.activeParent,
                selectedCategory = resolved.selectedCategory,
                categoryPath = buildCategoryPath(resolved.selectedCategory, model.state.categories),
                topCategories = resolved.topCategories,
                recentSecondaryCategories = resolved.recentSecondaryCategories,
                children = resolved.children,
                selectedAccount = selectedAccount,
            ),
            selectedCounter = model.accounts.firstOrNull { it.id == form.selectedCounterId },
            amounts = model.amounts,
            remarkState = RemarkSectionState(
                editing = model.editing != null, showEntryFacts = showEntryFacts, isSpecial = isSpecial,
                selectedAccount = selectedAccount, visibleChosenTagIds = visibleChosenTagIds,
                excludeFromBudget = model.excludeFromBudget, stagedAttachments = model.stagedAttachments,
                categories = model.state.categories, accounts = model.accounts,
                memoryHistory = resolved.memoryHistory, zone = zone,
            ),
            memoryResult = resolved.memoryResult,
            actions = ScrollableBodyActions(
                onConfirmCategory = confirmCategory,
                onSelectTopCategory = { parent ->
                    confirmCategory(parent.id)
                    if (model.state.categories.any { it.parentId == parent.id && !it.archived }) {
                        scaffoldActions.onInlineParentChange(parent.id)
                    }
                },
                onToggleExcludeBudget = scaffoldActions.onToggleExcludeBudget,
                onPickReceipt = onPickReceipt,
                onRemoveReceiptAt = { idx ->
                    scaffoldActions.onStagedAttachmentsChange(model.stagedAttachments.filterIndexed { i, _ -> i != idx })
                },
                onRemoveTemplate = { id ->
                    val m = EntryTemplateStore.remove(context, id)
                    form.templates = m.templates; m.error?.let { form.error = it }
                },
                onOpenNoteDialog = {
                    model.scope.launch {
                        val hiddenM = MemoryStore.hiddenMerchants(context)
                        val hiddenN = MemoryStore.hiddenNotes(context)
                        form.merchantHints = model.viewModel.merchantSuggestions().filterNot { it in hiddenM }
                        form.noteHints = model.viewModel.noteSuggestions().filterNot { it in hiddenN }
                        form.pickingNote = true
                    }
                },
                onClearFocus = { focusManager.clearFocus() },
            ),
            modifier = Modifier.weight(1f),
        )
        EntryKeypadSection(
            form = form,
            editing = model.editing != null,
            compactHeight = config.screenHeightDp < 600,
            hasInlineOperator = model.amounts.hasInlineOperator,
            saveBlocked = model.isSaving || model.saveOutcomeUnknown,
            readyToSave = prerequisite == null,
            amountError = amountError,
            saveLabel = saveLabel,
            onSave = {
                submitSaveIfValid(
                    form, model.amounts, model.chosenTagIds, model.editing, model.formLedgerId,
                    model.state.selectedLedgerId, model.excludeFromBudget, model.stagedAttachments, model.viewModel,
                )?.let { op -> focusManager.clearFocus(); scaffoldActions.onStartSave(op, false) }
            },
        )
    }
}

@Composable
private fun rememberCategoryAndMemory(
    state: EntryUiState,
    form: EntryFormState,
    isCreating: Boolean,
    accounts: List<AccountEntity>,
    inlineParentId: String?,
    viewModel: EntryViewModel,
): EntryResolvedCategoryAndMemory {
    val categoryType = if (form.type == EntryType.INCOME) "income" else "expense"
    val topCategories = remember(state.categories, categoryType) {
        state.categories.filter { it.entryType == categoryType && it.parentId == null && !it.archived }.sortedBy { it.sortOrder }
    }
    val recentSecondaryCategories = rememberRecentSecondaryCategories(state, topCategories, categoryType)
    val activeParent = topCategories.firstOrNull { it.id == inlineParentId && it.id == form.selectedCategoryId }
    val children = remember(state.categories, activeParent?.id) {
        state.categories.filter { it.parentId != null && it.parentId == activeParent?.id && !it.archived }
            .sortedBy { it.sortOrder }
    }
    val selectedCategory = state.categories.firstOrNull { it.id == form.selectedCategoryId }
    var recallHistory by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    LaunchedEffect(state.selectedLedgerId, state.recentEntries.size) { recallHistory = viewModel.recentEntriesForRecall(150) }
    val memoryHistory = remember(recallHistory, state.recentEntries) { (recallHistory + state.recentEntries).distinctBy { it.id } }
    val memoryResult = remember(form.remarkInput, form.type, memoryHistory, state.categories, accounts) {
        if (isCreating && form.type in EntryType.normal) {
            EntryMemoryMatcher.match(form.remarkInput, form.type, memoryHistory, state.categories, accounts)
        } else {
            EntryMemoryResult(emptyList(), null)
        }
    }
    return EntryResolvedCategoryAndMemory(
        categoryType = categoryType,
        topCategories = topCategories,
        recentSecondaryCategories = recentSecondaryCategories,
        activeParent = activeParent,
        children = children,
        selectedCategory = selectedCategory,
        memoryHistory = memoryHistory,
        memoryResult = memoryResult,
    )
}

@Composable
private fun TransferAccountInitEffect(form: EntryFormState, usableAccounts: List<AccountEntity>) {
    LaunchedEffect(form.type, usableAccounts) {
        if (usableAccounts.none { it.id == form.selectedAccountId }) form.selectedAccountId = null
        if (form.type == EntryType.TRANSFER) {
            if (form.selectedAccountId == null) form.selectedAccountId = usableAccounts.firstOrNull()?.id
            if (form.selectedCounterId == null || form.selectedCounterId == form.selectedAccountId) {
                form.selectedCounterId = usableAccounts.firstOrNull { it.id != form.selectedAccountId }?.id
            }
        }
    }
}

@Composable
private fun RefundCandidatesEffect(form: EntryFormState, editingId: String?, viewModel: EntryViewModel) {
    LaunchedEffect(form.type, editingId) {
        if (form.type == EntryType.REFUND && form.refundCandidates.isEmpty()) {
            form.refundCandidatesLoading = true
            form.refundCandidates = viewModel.refundableExpenses()
            form.refundCandidatesLoading = false
        }
    }
}

@Composable
private fun AutoDefaultAccountEffect(
    form: EntryFormState,
    usableAccounts: List<AccountEntity>,
    editingId: String?,
    noInitialDraft: Boolean,
    viewModel: EntryViewModel,
) {
    LaunchedEffect(editingId, form.type, form.selectedCategoryId, usableAccounts.size, form.accountTouched) {
        val autoEligible = !form.accountTouched && editingId == null && noInitialDraft && form.type != EntryType.TRANSFER
        if (autoEligible && usableAccounts.isNotEmpty()) {
            val suggested = viewModel.defaultAccountFor(form.selectedCategoryId, form.type)
            form.selectedAccountId = suggested?.takeIf { id -> usableAccounts.any { it.id == id } }
                ?: form.selectedAccountId?.takeIf { id -> usableAccounts.any { it.id == id } }
                ?: usableAccounts.firstOrNull()?.id
            if (form.baseline.accountId == null) form.baseline = form.baseline.copy(accountId = form.selectedAccountId)
        }
    }
}

@Composable
private fun SaveStatusMonitorEffect(
    saveOperationId: String?,
    saveStatus: EntryFormSaveStatus?,
    form: EntryFormState,
    editing: EntryEntity?,
    formLedgerId: String?,
    directTemplateSave: Boolean,
    viewModel: EntryViewModel,
    onSaveUnknown: () -> Unit,
    onSaveSettled: () -> Unit,
    onClearContinuous: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(saveOperationId, saveStatus) {
        val opId = saveOperationId ?: return@LaunchedEffect
        if (saveStatus == null) {
            form.saving = false
            onSaveUnknown()
            form.error = "上次保存结果无法确认，请先核对流水，再决定是否重新保存"
            return@LaunchedEffect
        }
        if (saveStatus.inProgress) {
            form.saving = true
            return@LaunchedEffect
        }
        form.saving = false
        viewModel.acknowledgeEntryFormSave(opId)
        onSaveSettled()
        if (saveStatus.succeeded == true) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            formLedgerId?.let { EntryDraftStore.clear(context, it) }
            viewModel.rememberLastAccount(form.selectedAccountId)
            if (!directTemplateSave && form.continuous && editing == null) {
                form.resetForContinuous()
                onClearContinuous()
            } else {
                onSaved()
            }
        } else {
            form.error = saveStatus.message ?: "保存失败"
        }
    }
}

@Composable
private fun DraftAutoSaveEffect(
    form: EntryFormState,
    editingId: String?,
    dirty: Boolean,
    amountMinor: Long?,
    chosenTagIds: List<String>,
    formLedgerId: String?,
    onSnapshotChange: (QuickDraft) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(
        editingId, dirty, form.amountText, form.type, form.selectedCategoryId, form.selectedAccountId,
        form.occurredAt, form.merchant, form.note, form.tagIdsText, form.currencyCode, form.rateText,
        form.expressionMode, form.expressionText, form.selectedCounterId, form.counterAmountText,
        form.counterRateText, form.feeText, form.linkedOriginalId, form.splitsJson, form.paymentsJson,
        form.timeKnown, form.draftRaw, form.draftHints, form.accountTouched, form.counterTouched,
    ) {
        val snapshot = form.toQuickDraft(amountMinor, chosenTagIds)
        onSnapshotChange(snapshot)
        if (editingId == null && dirty && formLedgerId != null) {
            EntryDraftStore.save(context, formLedgerId, snapshot.copy(raw = snapshot.raw.ifBlank { "本地草稿" }))
        }
    }
}

@Composable
private fun rememberRecentSecondaryCategories(
    state: EntryUiState,
    topCategories: List<CategoryEntity>,
    categoryType: String,
): List<CategoryEntity> = remember(state.recentEntries, state.categories, topCategories, categoryType) {
    val activeParentIds = topCategories.map { it.id }.toSet()
    val byId = state.categories.associateBy { it.id }
    state.recentEntries.mapNotNull { it.categoryId?.let(byId::get) }
        .filter { it.entryType == categoryType && !it.archived && it.parentId in activeParentIds }
        .distinctBy { it.id }
        .take(4)
}

private fun buildCategoryPath(selectedCategory: CategoryEntity?, categories: List<CategoryEntity>): String =
    selectedCategory?.let { child ->
        val parent = child.parentId?.let { id -> categories.firstOrNull { it.id == id } }
        if (parent != null) "${parent.name} / ${child.name}" else child.name
    }.orEmpty()

@Composable
private fun resolveSaveLabel(
    isSaving: Boolean,
    saveOutcomeUnknown: Boolean,
    prerequisite: String?,
    editing: Boolean,
    continuous: Boolean,
): String = when {
    isSaving -> stringResource(R.string.entry_saving)
    saveOutcomeUnknown -> stringResource(R.string.entry_check_entries_before_continue)
    prerequisite != null -> prerequisite
    editing -> stringResource(R.string.entry_save_changes)
    continuous -> stringResource(R.string.entry_save_and_continue)
    else -> stringResource(R.string.entry_save_submit)
}

private data class ScrollableBodyActions(
    val onConfirmCategory: (String) -> Unit,
    val onSelectTopCategory: (CategoryEntity) -> Unit,
    val onToggleExcludeBudget: () -> Unit,
    val onPickReceipt: () -> Unit,
    val onRemoveReceiptAt: (Int) -> Unit,
    val onRemoveTemplate: (String) -> Unit,
    val onOpenNoteDialog: () -> Unit,
    val onClearFocus: () -> Unit,
)

@Composable
private fun EntryScrollableBody(
    form: EntryFormState,
    formScroll: ScrollState,
    editingAffectsAssets: Boolean?,
    categoryDisplay: CategoryDisplayState,
    selectedCounter: AccountEntity?,
    amounts: ComputedEntryAmounts,
    remarkState: RemarkSectionState,
    memoryResult: EntryMemoryResult,
    actions: ScrollableBodyActions,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Column(modifier = modifier.verticalScroll(formScroll).padding(horizontal = 16.dp)) {
        if (form.draftHints.isNotEmpty()) {
            Text(form.draftHints.joinToString("；"), style = MochiType.note, color = tones.coral, modifier = Modifier.padding(bottom = 8.dp))
        }
        EntryCategorySection(
            form = form,
            display = categoryDisplay,
            onConfirmCategory = actions.onConfirmCategory,
            onSelectTopCategory = actions.onSelectTopCategory,
            onClearFocus = actions.onClearFocus,
        )
        EntryTransferAccountCard(
            form = form,
            editingAffectsAssets = editingAffectsAssets,
            selectedAccount = categoryDisplay.selectedAccount,
            selectedCounter = selectedCounter,
            crossCurrency = amounts.crossCurrency,
            counterCurrency = amounts.counterCurrency,
            counterAmountMinor = amounts.counterAmountMinor,
            zone = remarkState.zone,
        )
        if (form.draftRaw.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.entry_raw_draft), style = MochiType.label, color = tones.muted)
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tones.soft).padding(12.dp, 10.dp)) {
                Text(form.draftRaw, style = MochiType.body.copy(fontSize = 12.5.sp), color = tones.inkSoft)
            }
        }
        EntryRemarkAndChipsSection(
            form = form,
            state = remarkState,
            actions = RemarkSectionActions(
                onToggleExcludeBudget = actions.onToggleExcludeBudget,
                onPickReceipt = actions.onPickReceipt,
                onRemoveReceiptAt = actions.onRemoveReceiptAt,
                onOpenNoteDialog = actions.onOpenNoteDialog,
                onClearFocus = actions.onClearFocus,
            ),
        )
        EntryTemplatesAndRecall(
            form = form,
            editing = remarkState.editing,
            categories = remarkState.categories,
            memoryResult = memoryResult,
            onRemoveTemplate = actions.onRemoveTemplate,
            onConfirmCategory = actions.onConfirmCategory,
            onClearFocus = actions.onClearFocus,
        )
        Spacer(Modifier.height(10.dp))
    }
}
