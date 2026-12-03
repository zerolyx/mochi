package com.mochi.ledger.ui.entry

import android.app.DatePickerDialog
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryTemplate
import com.mochi.ledger.data.EntryDraftStore
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.EntryTemplateStore
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.domain.AmountExpression
import com.mochi.ledger.domain.EntryMemoryMatcher
import com.mochi.ledger.domain.EntryMemoryResult
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.EntryFormTransfer
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.TextInputDialog
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private const val ENTRY_DRAFT_NULL = "\u0000entry-draft-null\u0000"

private val EntryFormDraftSaver = androidx.compose.runtime.saveable.Saver<QuickDraft?, Any>(
    save = { draft ->
        if (draft == null) {
            listOf(ENTRY_DRAFT_NULL)
        } else {
            listOf(
                "draft",
                draft.raw,
                draft.type,
                draft.amountMinor?.toString() ?: ENTRY_DRAFT_NULL,
                draft.amountText,
                draft.categoryId ?: ENTRY_DRAFT_NULL,
                draft.accountId ?: ENTRY_DRAFT_NULL,
                draft.occurredAt.toString(),
                draft.merchant,
                draft.note,
                draft.hints.joinToString("\u001F"),
                if (draft.timeKnown) "1" else "0",
                draft.currencyCode,
                draft.rateText,
                draft.counterAccountId ?: ENTRY_DRAFT_NULL,
                draft.counterAmountText,
                draft.counterRateText,
                draft.feeText,
                draft.splitsJson,
                draft.paymentsJson,
                draft.linkedOriginalId ?: ENTRY_DRAFT_NULL,
                draft.tagIds.joinToString("\u001F"),
                if (draft.expressionMode) "1" else "0",
                draft.expressionText,
                if (draft.accountTouched) "1" else "0",
                if (draft.counterTouched) "1" else "0",
            )
        }
    },
    restore = { raw ->
        val values = raw as? List<*> ?: return@Saver null
        val fields = values.map { it?.toString() ?: ENTRY_DRAFT_NULL }
        if (fields.firstOrNull() != "draft") return@Saver null
        fun field(index: Int) = fields.getOrNull(index)?.takeUnless { it == ENTRY_DRAFT_NULL }
        QuickDraft(
            raw = field(1).orEmpty(),
            type = field(2).orEmpty(),
            amountMinor = field(3)?.toLongOrNull(),
            amountText = field(4).orEmpty(),
            categoryId = field(5),
            accountId = field(6),
            occurredAt = field(7)?.toLongOrNull() ?: 0L,
            merchant = field(8).orEmpty(),
            note = field(9).orEmpty(),
            hints = field(10)?.split("\u001F")?.filter { it.isNotBlank() }.orEmpty(),
            timeKnown = field(11) != "0",
            currencyCode = field(12)?.takeIf(String::isNotBlank) ?: "CNY",
            rateText = field(13)?.takeIf(String::isNotBlank) ?: "1",
            counterAccountId = field(14),
            counterAmountText = field(15).orEmpty(),
            counterRateText = field(16)?.takeIf(String::isNotBlank) ?: "1",
            feeText = field(17).orEmpty(),
            splitsJson = field(18).orEmpty(),
            paymentsJson = field(19).orEmpty(),
            linkedOriginalId = field(20),
            tagIds = field(21)?.split("\u001F")?.filter { it.isNotBlank() }.orEmpty(),
            expressionMode = field(22) == "1",
            expressionText = field(23).orEmpty(),
            accountTouched = field(24) == "1",
            counterTouched = field(25) == "1",
        )
    },
)

private class EntryFormState(
    startType: String,
    editing: EntryEntity?,
    initialDraft: QuickDraft?,
    initialTagIds: List<String>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    initialNow: Long,
    context: Context,
    selectedLedgerId: String?,
    initialContinuous: Boolean = false,
) {
    var type by mutableStateOf(startType)
    var currencyCode by mutableStateOf(initialDraft?.currencyCode ?: editing?.currency ?: "CNY")
    var rateText by mutableStateOf(
        initialDraft?.rateText
            ?: editing?.rateMicros?.let { java.math.BigDecimal(it).movePointLeft(6).stripTrailingZeros().toPlainString() }
            ?: "1",
    )
    val editingOriginalMinor = editing?.originalAmountMinor
    var amountText by mutableStateOf(
        when {
            initialDraft != null -> initialDraft.amountText
            editing == null -> ""
            editing.currency != "CNY" && editingOriginalMinor != null -> {
                val unit = com.mochi.ledger.data.CurrencyUnits.of(editing.currency)
                java.math.BigDecimal(editingOriginalMinor)
                    .movePointLeft(unit.decimals)
                    .setScale(unit.decimals)
                    .toPlainString()
            }
            else -> Money.inputText(editing.amountMinor)
        },
    )
    var expressionMode by mutableStateOf(initialDraft?.expressionMode ?: false)
    var expressionText by mutableStateOf(initialDraft?.expressionText.orEmpty())
    var splitsJson by mutableStateOf(initialDraft?.splitsJson ?: editing?.splitsJson.orEmpty())
    var paymentsJson by mutableStateOf(initialDraft?.paymentsJson ?: editing?.paymentsJson.orEmpty())
    var counterAmountText by mutableStateOf(
        initialDraft?.counterAmountText ?: editing?.counterOriginalAmountMinor?.let {
            val code = accounts.firstOrNull { a -> a.id == editing.counterAccountId }?.currency ?: "CNY"
            val unit = com.mochi.ledger.data.CurrencyUnits.of(code)
            java.math.BigDecimal(it).movePointLeft(unit.decimals).setScale(unit.decimals).toPlainString()
        }.orEmpty(),
    )
    var counterRateText by mutableStateOf(
        initialDraft?.counterRateText ?: editing?.counterRateMicros?.takeIf { it != 1_000_000L }
            ?.let { java.math.BigDecimal(it).movePointLeft(6).stripTrailingZeros().toPlainString() }
            ?: "1",
    )
    var merchant by mutableStateOf(initialDraft?.merchant ?: editing?.merchant.orEmpty())
    var note by mutableStateOf(initialDraft?.note ?: editing?.note.orEmpty())
    var feeText by mutableStateOf(initialDraft?.feeText.orEmpty())
    var occurredAt by mutableStateOf(initialDraft?.occurredAt ?: editing?.occurredAt ?: initialNow)
    var timeKnown by mutableStateOf(initialDraft?.timeKnown ?: editing?.timeKnown ?: true)
    var draftRaw by mutableStateOf(initialDraft?.raw.orEmpty())
    var draftHints by mutableStateOf(initialDraft?.hints.orEmpty())
    var tagIdsText by mutableStateOf((initialDraft?.tagIds ?: initialTagIds).distinct().joinToString("|"))
    var selectedCategoryId by mutableStateOf(
        if (initialDraft != null) initialDraft.categoryId?.takeIf { id -> categories.any { it.id == id } }
        else editing?.categoryId,
    )
    var selectedAccountId by mutableStateOf(if (initialDraft != null) initialDraft.accountId else editing?.primaryAccountId)
    var selectedCounterId by mutableStateOf(if (initialDraft != null) initialDraft.counterAccountId else editing?.counterAccountId)
    var accountTouched by mutableStateOf(editing != null || initialDraft?.accountTouched == true || initialDraft?.accountId != null)
    var counterTouched by mutableStateOf(editing?.counterAccountId != null || initialDraft?.counterTouched == true || initialDraft?.counterAccountId != null)
    var categoryTouched by mutableStateOf(editing != null || initialDraft?.categoryId != null)
    var remarkInput by mutableStateOf(listOf(merchant, note).filter { it.isNotBlank() }.joinToString(" · "))
    var remarkFocused by mutableStateOf(false)
    var continuous by mutableStateOf(initialContinuous)
    var showMoreSheet by mutableStateOf(false)
    var pickingDateSheet by mutableStateOf(false)
    var showMoreOptions by mutableStateOf(
        editing != null || initialTagIds.isNotEmpty() ||
            !initialDraft?.tagIds.isNullOrEmpty() ||
            !initialDraft?.splitsJson.isNullOrBlank() || !initialDraft?.paymentsJson.isNullOrBlank(),
    )
    var showCurrencyOptions by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var showSplits by mutableStateOf(false)
    var showPayments by mutableStateOf(false)
    var query by mutableStateOf("")
    var pickingAccount by mutableStateOf(false)
    var pickingCounter by mutableStateOf(false)
    var pickingNote by mutableStateOf(false)
    var pickingOriginal by mutableStateOf(false)
    var linkedOriginalId by mutableStateOf(if (initialDraft != null) initialDraft.linkedOriginalId else editing?.linkedEntryId)
    var refundCandidates by mutableStateOf<List<EntryEntity>>(emptyList())
    var refundCandidatesLoading by mutableStateOf(false)
    var pickingTags by mutableStateOf(false)
    var confirmDelete by mutableStateOf(false)
    var confirmDiscard by mutableStateOf(false)
    var pickingCategory by mutableStateOf(false)
    var expandedCategoryId by mutableStateOf<String?>(null)
    var templates by mutableStateOf(EntryTemplateStore.load(context, selectedLedgerId))
    var showSaveTemplate by mutableStateOf(false)
    var templateChoice by mutableStateOf<EntryTemplate?>(null)
    var merchantHints by mutableStateOf<List<String>>(emptyList())
    var noteHints by mutableStateOf<List<String>>(emptyList())
    var baseline by mutableStateOf(
        editing?.let { entry -> baselineForEditing(entry, initialTagIds, accounts) }
            ?: EntryBaseline(
                type = type,
                amountText = amountText,
                amountMinor = initialDraft?.amountMinor ?: Money.parsePositiveMinor(initialDraft?.amountText),
                categoryId = selectedCategoryId,
                accountId = selectedAccountId,
                counterAccountId = selectedCounterId,
                occurredAt = occurredAt,
                merchant = merchant.trim(),
                note = note.trim(),
                tagIds = tagIdsText.split("|").filter { it.isNotBlank() }.toSet(),
                feeMinor = Money.parsePositiveMinor(feeText) ?: 0,
                feeText = feeText,
                currencyCode = currencyCode,
                rateText = rateText,
                expressionMode = expressionMode,
                expressionText = expressionText,
                counterAmountText = counterAmountText,
                counterRateText = counterRateText,
                splitsJson = splitsJson,
                paymentsJson = paymentsJson,
                linkedOriginalId = linkedOriginalId,
                timeKnown = timeKnown,
                draftRaw = draftRaw,
                draftHints = draftHints,
            ),
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(
    vm: MochiViewModel,
    initialDraft: QuickDraft? = null,
    editing: EntryEntity? = null,
    initialTagIds: List<String> = emptyList(),
    undoMessage: String? = null,
    onUndo: () -> Unit = {},
    onDismissUndo: () -> Unit = {},
    onClose: () -> Unit,
    onSaved: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val config = LocalConfiguration.current
    val compactHeight = config.screenHeightDp < 600
    val largeText = config.fontScale >= 1.6f
    val categoryColumns = when {
        largeText -> 2
        config.fontScale >= 1.3f || config.screenWidthDp < 360 -> 3
        else -> 4
    }
    val subcategoryColumns = if (categoryColumns < 4) categoryColumns else 5
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accountRows by vm.accounts.collectAsStateWithLifecycle()
    val availableTags by vm.tags.collectAsStateWithLifecycle()
    val recentEntries by vm.recentEntries.collectAsStateWithLifecycle()
    val continuousPref by vm.continuousEntry.collectAsStateWithLifecycle()
    val accounts = accountRows.map { it.account }
    val selectedLedgerId by vm.selectedLedgerId.collectAsStateWithLifecycle()

    var savedFormSnapshot by rememberSaveable(editing?.id, stateSaver = EntryFormDraftSaver) {
        mutableStateOf<QuickDraft?>(null)
    }
    var saveOperationId by rememberSaveable(editing?.id) { mutableStateOf<String?>(null) }
    var saveOutcomeUnknown by rememberSaveable(editing?.id) { mutableStateOf(false) }
    var directTemplateSave by rememberSaveable(editing?.id) { mutableStateOf(false) }
    val saveStatuses by vm.entryFormSaveStatuses.collectAsStateWithLifecycle()
    val saveOperationStatus = saveOperationId?.let(saveStatuses::get)
    val formInitialDraft = savedFormSnapshot ?: initialDraft
    val startType = formInitialDraft?.type ?: editing?.type ?: EntryType.EXPENSE
    val initialNow = remember(editing?.id) { System.currentTimeMillis() }
    val form = remember(editing?.id) {
        EntryFormState(
            startType = startType,
            editing = editing,
            initialDraft = formInitialDraft,
            initialTagIds = initialTagIds,
            accounts = accounts,
            categories = categories,
            initialNow = initialNow,
            context = context,
            selectedLedgerId = selectedLedgerId,
            initialContinuous = continuousPref && editing == null,
        )
    }
    // 表单固定到打开时的账本；即使外部状态切换，也不会把这笔草稿写进另一本账。
    var formLedgerId by rememberSaveable(editing?.id) { mutableStateOf(selectedLedgerId) }
    with(form) {
    val currencyUnit = com.mochi.ledger.data.CurrencyUnits.of(currencyCode)
    val chosenTagIds = remember(tagIdsText) { tagIdsText.split("|").filter { it.isNotBlank() } }
    val excludeBudgetTag = remember(availableTags) {
        availableTags.firstOrNull { it.name == MochiRepository.EXCLUDE_BUDGET_TAG_NAME }
    }
    val visibleAvailableTags = remember(availableTags) {
        availableTags.filter { it.name != MochiRepository.EXCLUDE_BUDGET_TAG_NAME }
    }
    val visibleChosenTagIds = remember(chosenTagIds, excludeBudgetTag?.id) {
        val excludedId = excludeBudgetTag?.id
        if (excludedId == null) chosenTagIds else chosenTagIds.filterNot { it == excludedId }
    }
    var excludeFromBudget by rememberSaveable(editing?.id) { mutableStateOf(false) }
    LaunchedEffect(excludeBudgetTag?.id, editing?.id) {
        val excludedId = excludeBudgetTag?.id
        if (excludedId != null && excludedId in chosenTagIds) {
            excludeFromBudget = true
        }
    }
    var stagedAttachments by remember(editing?.id) { mutableStateOf<List<StagedReceiptImage>>(emptyList()) }
    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (stagedAttachments.size >= 3) {
            error = "单笔记账最多先附带 3 张小票图片"
            return@rememberLauncherForActivityResult
        }
        runCatching {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "小票_${stagedAttachments.size + 1}.jpg"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("无法读取图片")
            require(bytes.size <= MochiRepository.MAX_ATTACHMENT_BYTES) { "图片超过 8MB 上限" }
            stagedAttachments = stagedAttachments + StagedReceiptImage(name, mime, bytes)
            error = null
        }.onFailure {
            error = it.message ?: "读取图片失败"
        }
    }
    val formScroll = rememberScrollState()
    var inlineParentId by rememberSaveable(editing?.id, type) { mutableStateOf<String?>(null) }
    fun confirmCategory(id: String) {
        selectedCategoryId = id
        categoryTouched = true
        inlineParentId = null
        error = null
        scope.launch { formScroll.scrollTo(0) }
    }
    val categoryType = when (type) {
        EntryType.INCOME -> "income"
        EntryType.TRANSFER -> "expense"
        else -> "expense"
    }
    val topCategories = remember(categories, categoryType) {
        categories.filter { it.entryType == categoryType && it.parentId == null && !it.archived }
            .sortedBy { it.sortOrder }
    }
    val recentSecondaryCategories = remember(recentEntries, categories, topCategories, categoryType) {
        val activeParentIds = topCategories.map { it.id }.toSet()
        val byId = categories.associateBy { it.id }
        recentEntries.mapNotNull { entry -> entry.categoryId?.let(byId::get) }
            .filter { it.entryType == categoryType && !it.archived && it.parentId in activeParentIds }
            .distinctBy { it.id }
            .take(4)
    }
    val activeParent = topCategories.firstOrNull { it.id == inlineParentId && it.id == selectedCategoryId }
    val children = remember(categories, activeParent?.id) {
        categories.filter { it.parentId != null && it.parentId == activeParent?.id && !it.archived }.sortedBy { it.sortOrder }
    }
    val selectedCategory = categories.firstOrNull { it.id == selectedCategoryId }
    val categoryPath = selectedCategory?.let { child ->
        val parent = child.parentId?.let { id -> categories.firstOrNull { it.id == id } }
        if (parent != null) "${parent.name} / ${child.name}" else child.name
    }.orEmpty()

    val usableAccounts = remember(accounts, type) {
        when (type) {
            EntryType.INCOME -> accounts.filter { it.type == AccountType.ASSET }
            EntryType.TRANSFER -> accounts
            else -> accounts
        }
    }
    val selectedAccount = accounts.firstOrNull { it.id == selectedAccountId }
    val selectedCounter = accounts.firstOrNull { it.id == selectedCounterId }
    val crossCurrency = type == EntryType.TRANSFER &&
        selectedAccount != null && selectedCounter != null &&
        selectedAccount.currency != selectedCounter.currency
    val counterCurrency = selectedCounter?.currency ?: "CNY"
    val counterOriginalMinor = if (crossCurrency) {
        com.mochi.ledger.data.CurrencyUnits.parseOriginal(counterAmountText, counterCurrency)
    } else null
    val counterRateMicros = counterRateText.toBigDecimalOrNull()
        ?.multiply(java.math.BigDecimal(1_000_000))
        ?.setScale(0, java.math.RoundingMode.HALF_UP)
        ?.longValueExact()
        ?.takeIf { it > 0 }
    val counterAmountMinor = if (crossCurrency && counterOriginalMinor != null && counterRateMicros != null) {
        com.mochi.ledger.data.CurrencyUnits.baseMinor(counterOriginalMinor, counterRateMicros)
    } else null
    val zone = ZoneId.systemDefault()
    val rateMicros = rateText.toBigDecimalOrNull()
        ?.multiply(java.math.BigDecimal(1_000_000))
        ?.setScale(0, java.math.RoundingMode.HALF_UP)
        ?.longValueExact()
        ?.takeIf { it > 0 }
    val hasInlineOperator = !expressionMode &&
        (amountText.contains('+') || amountText.contains('-') || amountText.contains('−'))
    val effectiveAmountText = if (hasInlineOperator) evaluateSimpleAmountExpression(amountText).orEmpty() else amountText
    val originalMinor = if (currencyCode == "CNY") null else {
        com.mochi.ledger.data.CurrencyUnits.parseOriginal(effectiveAmountText, currencyCode)
    }
    val amountMinor = when {
        currencyCode != "CNY" -> {
            val original = originalMinor
            val rate = rateMicros
            if (original != null && original > 0 && rate != null) {
                com.mochi.ledger.data.CurrencyUnits.baseMinor(original, rate)
            } else {
                null
            }
        }
        expressionMode -> AmountExpression.evaluate(expressionText)
        hasInlineOperator -> AmountExpression.evaluate(amountText)?.takeIf { it > 0L }
        else -> Money.parsePositiveMinor(amountText)
    }
    val isSpecial = type !in EntryType.normal && type != EntryType.TRANSFER
    val showEntryFacts = type in EntryType.normal && selectedCategory != null && activeParent == null

    LaunchedEffect(type, usableAccounts) {
        if (usableAccounts.none { it.id == selectedAccountId }) {
            selectedAccountId = null
        }
        if (type == EntryType.TRANSFER) {
            if (selectedAccountId == null) selectedAccountId = usableAccounts.firstOrNull()?.id
            if (selectedCounterId == null || selectedCounterId == selectedAccountId) {
                selectedCounterId = usableAccounts.firstOrNull { it.id != selectedAccountId }?.id
            }
        }
    }

    // 退款的原支出候选：进页面就拉一次，便于回显已关联的原支出。
    LaunchedEffect(type, editing?.id) {
        if (type == EntryType.REFUND && refundCandidates.isEmpty()) {
            refundCandidatesLoading = true
            refundCandidates = vm.refundableExpenses()
            refundCandidatesLoading = false
        }
    }

    // 新记账默认落到“这个分类上次用的账户”；用户一旦手动改过账户就不再抢回。
    // 一句话记账没识别到账户时保持「仅记账」，不能替用户预选账户后悄悄动账。
    LaunchedEffect(editing?.id, type, selectedCategoryId, usableAccounts.size, accountTouched) {
            if (!accountTouched && editing == null && initialDraft == null &&
                type != EntryType.TRANSFER && usableAccounts.isNotEmpty()
            ) {
                val suggested = vm.defaultAccountFor(selectedCategoryId, type)
                if (suggested != null && usableAccounts.any { it.id == suggested }) {
                    selectedAccountId = suggested
                } else if (selectedAccountId == null || usableAccounts.none { it.id == selectedAccountId }) {
                    selectedAccountId = usableAccounts.firstOrNull()?.id
                }
                if (baseline.accountId == null) {
                    baseline = baseline.copy(accountId = selectedAccountId)
                }
            }
    }

    fun openDatePicker() {
        val zoned = Instant.ofEpochMilli(occurredAt).atZone(zone)
        DatePickerDialog(
            context,
            { _, year, month, day ->
                occurredAt = LocalDate.of(year, month + 1, day)
                    .atTime(zoned.toLocalTime())
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
                error = null
            },
            zoned.year,
            zoned.monthValue - 1,
            zoned.dayOfMonth,
        ).show()
    }

    fun currentDraft() = QuickDraft(
        raw = draftRaw,
        type = type,
        amountMinor = amountMinor,
        amountText = amountText,
        categoryId = selectedCategoryId,
        accountId = selectedAccountId,
        occurredAt = occurredAt,
        merchant = merchant.trim(),
        note = note.trim(),
        hints = draftHints,
        timeKnown = timeKnown,
        currencyCode = currencyCode,
        rateText = rateText,
        counterAccountId = selectedCounterId,
        counterAmountText = counterAmountText,
        counterRateText = counterRateText,
        feeText = feeText,
        splitsJson = splitsJson,
        paymentsJson = paymentsJson,
        linkedOriginalId = linkedOriginalId,
        tagIds = chosenTagIds,
        expressionMode = expressionMode,
        expressionText = expressionText,
        accountTouched = accountTouched,
        counterTouched = counterTouched,
    )

    fun completeSuccessfulSave(ledgerId: String) {
        EntryDraftStore.clear(context, ledgerId)
        vm.rememberLastAccount(selectedAccountId)
        if (continuous && editing == null) {
            inlineParentId = null
            amountText = ""
            expressionText = ""
            expressionMode = false
            merchant = ""
            note = ""
            remarkInput = ""
            categoryTouched = false
            feeText = ""
            tagIdsText = ""
            splitsJson = ""
            paymentsJson = ""
            counterAmountText = ""
            linkedOriginalId = null
            draftRaw = ""
            draftHints = emptyList()
            timeKnown = true
            excludeFromBudget = false
            stagedAttachments = emptyList()
            error = null
            baseline = EntryBaseline(
                type = type,
                amountText = amountText,
                amountMinor = null,
                categoryId = selectedCategoryId,
                accountId = selectedAccountId,
                counterAccountId = selectedCounterId,
                occurredAt = occurredAt,
                merchant = "",
                note = "",
                tagIds = emptySet(),
                feeMinor = 0,
                feeText = "",
                currencyCode = currencyCode,
                rateText = rateText,
                expressionMode = false,
                expressionText = "",
                counterAmountText = "",
                counterRateText = counterRateText,
                splitsJson = "",
                paymentsJson = "",
                linkedOriginalId = null,
                timeKnown = true,
                draftRaw = "",
                draftHints = emptyList(),
            )
            savedFormSnapshot = currentDraft()
        } else {
            onSaved()
        }
    }

    LaunchedEffect(saveOperationId, saveOperationStatus) {
        val operationId = saveOperationId ?: return@LaunchedEffect
        val status = saveOperationStatus ?: vm.entryFormSaveStatuses.value[operationId]
        if (status == null) {
            // 进程重建后无法确认 Room 是否已提交；要求用户核对后再显式授权重试。
            saving = false
            saveOperationId = null
            saveOutcomeUnknown = true
            error = "上次保存结果无法确认，请先核对流水，再决定是否重新保存"
            return@LaunchedEffect
        }
        if (status.inProgress) {
            saving = true
            return@LaunchedEffect
        }
        saving = false
        vm.acknowledgeEntryFormSave(operationId)
        saveOperationId = null
        if (status.succeeded == true) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (directTemplateSave) {
                directTemplateSave = false
                formLedgerId?.let { EntryDraftStore.clear(context, it) }
                vm.rememberLastAccount(selectedAccountId)
                onSaved()
            } else {
                formLedgerId?.let(::completeSuccessfulSave)
            }
        } else {
            directTemplateSave = false
            error = status.message ?: "保存失败"
        }
    }

    val isSaving = saving || saveOperationId != null
    val saveBlocked = isSaving || saveOutcomeUnknown
    val amountError = error in setOf("先把金额输进来", "算式没算对，检查符号或括号", "算式格式有误")
    val hasCategory = selectedCategoryId != null || com.mochi.ledger.data.EntryMeta.splits(splitsJson).isNotEmpty()
    val savePrerequisite = when {
        (amountMinor ?: 0L) <= 0L -> if (expressionMode) "先输入有效算式" else "先输入金额"
        type in EntryType.normal && !hasCategory -> "先选分类"
        type == EntryType.TRANSFER && (selectedAccountId == null || selectedCounterId == null || selectedAccountId == selectedCounterId) ->
            "先选不同的转出和转入账户"
        type == EntryType.TRANSFER && crossCurrency && counterAmountMinor == null -> "先填转入金额和汇率"
        type == EntryType.REFUND && editing?.affectsAssets != false && linkedOriginalId == null -> "先选择原支出"
        else -> null
    }
    val readyToSave = savePrerequisite == null
    val saveLabel = when {
        isSaving -> "正在保存…"
        saveOutcomeUnknown -> "核对流水后再继续"
        savePrerequisite != null -> savePrerequisite
        editing != null -> "保存修改"
        continuous -> "记账并继续"
        else -> "记账"
    }

    fun save() {
        // 读取可变状态本身：同一帧里的快速双击可能仍持有旧的组合快照。
        if (saving || saveOperationId != null || saveOutcomeUnknown) return
        val amount = amountMinor
        if (amount == null || amount <= 0) {
            error = if (expressionMode) "算式没算对，检查符号或括号" else "先把金额输进来"
            return
        }
        val splitParts = com.mochi.ledger.data.EntryMeta.splits(splitsJson)
        val paymentParts = com.mochi.ledger.data.EntryMeta.payments(paymentsJson)
        if (splitParts.isNotEmpty() && splitParts.sumOf { it.amountMinor } != amount) {
            error = "拆分合计必须等于 ${Money.formatMinor(amount)}"
            return
        }
        if (paymentParts.isNotEmpty() && paymentParts.sumOf { it.amountMinor } != amount) {
            error = "付款分配合计必须等于 ${Money.formatMinor(amount)}"
            return
        }
        if (type == EntryType.TRANSFER) {
            if (selectedAccountId == null || selectedCounterId == null || selectedAccountId == selectedCounterId) {
                error = "转出和转入要是两个不同的账户"
                return
            }
            if (crossCurrency && counterAmountMinor == null) {
                error = "跨币种转账需要填写转入金额和汇率"
                return
            }
        } else if (type in setOf(EntryType.EXPENSE, EntryType.INCOME) &&
            selectedCategoryId == null && splitParts.isEmpty()
        ) {
            error = "先选一个分类"
            return
        }
        val ledgerId = formLedgerId ?: run {
            error = "还没有选择账本"
            return
        }
        if (selectedLedgerId != ledgerId) {
            error = "当前账本已切换，请返回后重新打开这笔记账"
            return
        }
        if (type == EntryType.REFUND && editing?.affectsAssets != false && linkedOriginalId == null) {
            error = "退款要关联原支出：先选择退的是哪一笔"
            return
        }
        error = null
        val draft = NewEntry(
            ledgerId = ledgerId,
            type = type,
            amountMinor = amount,
            categoryId = if (type == EntryType.TRANSFER) null else (splitParts.firstOrNull()?.categoryId ?: selectedCategoryId),
            primaryAccountId = paymentParts.firstOrNull()?.accountId ?: selectedAccountId,
            counterAccountId = if (type == EntryType.TRANSFER) selectedCounterId else null,
            occurredAt = occurredAt,
            timeKnown = timeKnown,
            merchant = merchant.trim(),
            note = note.trim(),
            source = EntrySource.MANUAL,
            tagIds = chosenTagIds,
            currency = currencyCode,
            originalAmountMinor = if (currencyCode == "CNY") null else originalMinor,
            rateMicros = rateMicros ?: 1_000_000,
            splitsJson = com.mochi.ledger.data.EntryMeta.encodeSplits(splitParts),
            paymentsJson = com.mochi.ledger.data.EntryMeta.encodePayments(paymentParts),
            counterAmountMinor = counterAmountMinor,
            counterOriginalAmountMinor = counterOriginalMinor,
            counterRateMicros = counterRateMicros ?: 1_000_000,
            linkedEntryId = if (type == EntryType.REFUND) linkedOriginalId else null,
            platformStatus = editing?.platformStatus.orEmpty(),
        )
        val undoDraft = QuickDraft(
            raw = draftRaw,
            type = type,
            amountMinor = amount,
            amountText = Money.inputText(amount),
            categoryId = selectedCategoryId,
            accountId = selectedAccountId,
            occurredAt = occurredAt,
            merchant = merchant.trim(),
            note = note.trim(),
            hints = draftHints,
            timeKnown = timeKnown,
            currencyCode = currencyCode,
            rateText = rateText,
            counterAccountId = selectedCounterId,
            counterAmountText = counterAmountText,
            counterRateText = counterRateText,
            feeText = feeText,
            splitsJson = splitsJson,
            paymentsJson = paymentsJson,
            linkedOriginalId = linkedOriginalId,
            tagIds = chosenTagIds,
            expressionMode = expressionMode,
            expressionText = expressionText,
        )
        val transfer = if (editing == null && type == EntryType.TRANSFER) {
            EntryFormTransfer(
                fromAccountId = selectedAccountId!!,
                toAccountId = selectedCounterId!!,
                feeMinor = Money.parsePositiveMinor(feeText) ?: 0,
            )
        } else {
            null
        }
        val operationId = UUID.randomUUID().toString()
        focusManager.clearFocus()
        saving = true
        directTemplateSave = false
        saveOperationId = operationId
        vm.submitEntryFormSave(
            operationId = operationId,
            draft = draft,
            editingEntryId = editing?.id,
            undoDraft = if (editing == null && transfer == null) undoDraft else null,
            transfer = transfer,
            excludeFromBudget = excludeFromBudget && type == EntryType.EXPENSE,
            attachments = stagedAttachments.map { Triple(it.fileName, it.mime, it.bytes) },
        )
    }

    fun applyTemplate(template: EntryTemplate): Boolean {
        if (template.ledgerId.isNotBlank() && template.ledgerId != selectedLedgerId) {
            error = "这个模板属于其他账本"
            return false
        }
        if (template.categoryId != null &&
            categories.none { it.id == template.categoryId && !it.archived }
        ) {
            error = "模板分类已停用，请重新选择分类"
            return false
        }
        if (template.accountId != null &&
            accounts.none { it.id == template.accountId && !it.archived }
        ) {
            error = "模板账户已归档，请重新选择账户"
            return false
        }
        if (template.counterAccountId != null &&
            accounts.none { it.id == template.counterAccountId && !it.archived }
        ) {
            error = "模板的转入账户已归档，请重新选择"
            return false
        }
        type = template.type
        amountText = Money.inputText(template.amountMinor)
        expressionMode = false
        inlineParentId = null
        selectedCategoryId = template.categoryId
        scope.launch { formScroll.scrollTo(0) }
        selectedAccountId = template.accountId
        selectedCounterId = template.counterAccountId
        merchant = template.merchant
        note = template.note
        remarkInput = listOf(template.merchant, template.note).filter { it.isNotBlank() }.joinToString(" · ")
        tagIdsText = template.tagIds.joinToString("|")
        draftRaw = ""
        draftHints = emptyList()
        timeKnown = true
        categoryTouched = template.categoryId != null
        accountTouched = template.accountId != null
        error = null
        return true
    }

    fun saveTemplateDirect(template: EntryTemplate) {
        if (saving || saveOperationId != null || saveOutcomeUnknown) return
        if (!applyTemplate(template)) return
        val ledgerId = formLedgerId?.takeIf { it == selectedLedgerId } ?: run {
            error = "还没有选择账本"
            return
        }
        if (template.type == EntryType.TRANSFER &&
            (selectedAccountId == null || selectedCounterId == null || selectedAccountId == selectedCounterId)
        ) {
            error = "转账模板需要两个有效账户"
            return
        }
        val occurredAt = System.currentTimeMillis()
        val draft = NewEntry(
            ledgerId = ledgerId,
            type = template.type,
            amountMinor = template.amountMinor,
            categoryId = template.categoryId,
            primaryAccountId = template.accountId,
            counterAccountId = template.counterAccountId,
            occurredAt = occurredAt,
            merchant = template.merchant,
            note = template.note,
            source = EntrySource.MANUAL,
            tagIds = template.tagIds,
        )
        val transfer = if (template.type == EntryType.TRANSFER) {
            EntryFormTransfer(
                fromAccountId = selectedAccountId!!,
                toAccountId = selectedCounterId!!,
                feeMinor = 0,
            )
        } else {
            null
        }
        val operationId = UUID.randomUUID().toString()
        focusManager.clearFocus()
        saving = true
        directTemplateSave = true
        saveOperationId = operationId
        vm.submitEntryFormSave(
            operationId = operationId,
            draft = draft,
            transfer = transfer,
        )
    }

    // 真实改动：金额、分类、账户、日期、备注、标签、手续费任一发生变化才算脏；
    // 自动填入的默认账户和初始时间不参与判断。
    val currentFeeMinor = Money.parsePositiveMinor(feeText) ?: 0L
    val dirty = type != baseline.type ||
        amountText != baseline.amountText ||
        (amountMinor ?: -1L) != (baseline.amountMinor ?: -1L) ||
        selectedCategoryId != baseline.categoryId ||
        (accountTouched && selectedAccountId != baseline.accountId) ||
        (counterTouched && selectedCounterId != baseline.counterAccountId) ||
        occurredAt != baseline.occurredAt ||
        merchant.trim() != baseline.merchant ||
        note.trim() != baseline.note ||
        chosenTagIds.toSet() != baseline.tagIds ||
        currentFeeMinor != baseline.feeMinor ||
        feeText != baseline.feeText ||
        currencyCode != baseline.currencyCode ||
        rateText != baseline.rateText ||
        expressionMode != baseline.expressionMode ||
        expressionText != baseline.expressionText ||
        counterAmountText != baseline.counterAmountText ||
        counterRateText != baseline.counterRateText ||
        splitsJson != baseline.splitsJson ||
        paymentsJson != baseline.paymentsJson ||
        linkedOriginalId != baseline.linkedOriginalId ||
        timeKnown != baseline.timeKnown ||
        draftRaw != baseline.draftRaw ||
        draftHints != baseline.draftHints

    // 新建录入自动保存到打开时的账本；只有明确保存或放弃时才删除对应草稿。
    LaunchedEffect(
        editing?.id, dirty, amountText, type, selectedCategoryId, selectedAccountId,
        occurredAt, merchant, note, tagIdsText, currencyCode, rateText, expressionMode, expressionText,
        selectedCounterId, counterAmountText, counterRateText, feeText, linkedOriginalId,
        splitsJson, paymentsJson, timeKnown, draftRaw, draftHints, accountTouched, counterTouched,
    ) {
        val snapshot = currentDraft()
        savedFormSnapshot = snapshot
        val ledgerId = formLedgerId
        if (editing == null && dirty && ledgerId != null) {
            EntryDraftStore.save(
                context,
                ledgerId,
                snapshot.copy(raw = snapshot.raw.ifBlank { "本地草稿" }),
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable(enabled = !isSaving) {
                    if (dirty) confirmDiscard = true else onClose()
                },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(
                    key = "close",
                    tint = tones.inkSoft,
                    modifier = Modifier
                        .size(19.dp)
                        .semantics { contentDescription = "关闭" },
                    strokeWidthDp = 1.8f,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tones.soft)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (isSpecial) {
                    Text(
                        "${EntryType.label(type)} · 编辑特殊记录",
                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.pine,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                } else {
                    listOf(
                        EntryType.EXPENSE to "支出",
                        EntryType.INCOME to "收入",
                        EntryType.TRANSFER to "转账",
                    ).forEach { (value, label) ->
                        val on = type == value
                        Text(
                            label,
                            style = MochiType.small.copy(fontSize = 12.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (on) tones.ink else tones.muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (on) tones.card else tones.soft)
                                .clickable {
                                    if (editing == null) {
                                        type = value
                                        selectedCategoryId = null
                                        categoryTouched = false
                                        error = null
                                    }
                                }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
            if (editing != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "删除",
                    style = MochiType.small.copy(fontSize = 12.sp),
                    color = tones.coral,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(enabled = !isSaving) { confirmDelete = true }
                        .padding(6.dp),
                )
            }
        }

        if (!undoMessage.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(tones.ink)
                    .padding(start = 12.dp, end = 5.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    undoMessage,
                    style = MochiType.note.copy(fontSize = 10.5.sp),
                    color = tones.paper.copy(alpha = .88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "撤销",
                    style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.coral,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onUndo)
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                        .semantics { contentDescription = "撤销上一笔" },
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismissUndo)
                        .semantics { contentDescription = "关闭撤销提示" },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("close", tones.paper.copy(alpha = .68f), Modifier.size(14.dp), 1.8f)
                }
            }
        }

        // 金额紧跟类型出现：紧凑头部整合金额、币种、算式与连续记账开关。
        var recallHistory by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
        LaunchedEffect(selectedLedgerId, recentEntries.size) {
            recallHistory = vm.recentEntriesForRecall(150)
        }
        val memoryHistory = remember(recallHistory, recentEntries) {
            (recallHistory + recentEntries).distinctBy { it.id }
        }
        val memoryResult = remember(remarkInput, type, memoryHistory, categories, accounts) {
            if (editing == null && type in EntryType.normal) {
                EntryMemoryMatcher.match(remarkInput, type, memoryHistory, categories, accounts)
            } else {
                EntryMemoryResult(emptyList(), null)
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (editing != null) "修改金额" else "金额",
                    style = MochiType.label.copy(fontSize = 10.5.sp),
                    color = tones.muted,
                    modifier = Modifier.weight(1f),
                )
                if (editing == null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (continuous) tones.pineSoft else Color.Transparent)
                            .clickable { continuous = !continuous }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MochiGlyph(if (continuous) "check" else "replay", if (continuous) tones.pine else tones.muted, Modifier.size(12.dp), 1.8f)
                        Text("连记", style = MochiType.small.copy(fontSize = 10.5.sp), color = if (continuous) tones.pine else tones.muted)
                    }
                }
            }
            val amountDisplay: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(currencyUnit.symbol, style = MochiType.title.copy(fontSize = 18.sp), color = tones.pineDeep)
                        Spacer(Modifier.width(4.dp))
                        val shown = if (expressionMode) expressionText.ifEmpty { "0.00" } else amountText.ifEmpty { "0.00" }
                        Text(
                            shown,
                            style = MochiType.total.copy(fontSize = when {
                                compactHeight || largeText -> 28.sp
                                shown.length > 9 -> 30.sp
                                else -> 36.sp
                            }),
                            color = if (shown == "0.00") tones.muted else tones.ink,
                            maxLines = 1,
                        )
                    }
                    if (hasInlineOperator && amountMinor != null) {
                        Text(
                            "= ${Money.formatMinor(amountMinor)}",
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                            color = tones.pine,
                        )
                    }
                }
            }
            val amountActions: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${currencyUnit.code} ▾",
                        style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                        color = if (showCurrencyOptions) tones.pineDeep else tones.inkSoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (showCurrencyOptions) tones.pineSoft else tones.soft)
                            .clickable { showCurrencyOptions = !showCurrencyOptions }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                    if (currencyCode == "CNY") {
                        Text(
                            if (expressionMode) "收起算式" else "算式",
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                            color = if (expressionMode) tones.pineDeep else tones.muted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    if (!expressionMode) {
                                        expressionMode = true
                                        if (expressionText.isEmpty()) expressionText = amountText
                                        error = null
                                    } else {
                                        val evaluated = AmountExpression.evaluate(expressionText)
                                        if (evaluated == null || evaluated <= 0) {
                                            error = "算式格式有误"
                                        } else {
                                            amountText = Money.inputText(evaluated)
                                            expressionText = Money.inputText(evaluated)
                                            expressionMode = false
                                            error = null
                                        }
                                    }
                                }
                                .padding(horizontal = 7.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (largeText) {
                amountDisplay(Modifier.fillMaxWidth().clickable { focusManager.clearFocus() })
                amountActions()
            } else {
                Row(Modifier.fillMaxWidth().clickable { focusManager.clearFocus() }, verticalAlignment = Alignment.CenterVertically) {
                    amountDisplay(Modifier.weight(1f))
                    amountActions()
                }
            }
            if (amountError) {
                Text(
                    error.orEmpty(),
                    style = MochiType.note,
                    color = tones.coral,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (currencyCode != "CNY") {
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "1 ${currencyCode} ≈",
                        style = MochiType.note.copy(fontSize = 10.sp),
                        color = tones.muted,
                    )
                    Spacer(Modifier.width(6.dp))
                    MochiTextField(
                        value = rateText,
                        onValueChange = { input ->
                            rateText = input.filter { it.isDigit() || it == '.' }.take(12)
                            error = null
                        },
                        label = "汇率（CNY）",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f),
                    )
                    if (amountMinor != null && currencyCode != "CNY") {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "= ${Money.formatMinor(amountMinor)}",
                            style = MochiType.small.copy(fontSize = 11.sp),
                            color = tones.pine,
                        )
                    }
                }
            }
            if (showCurrencyOptions) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    com.mochi.ledger.data.CurrencyUnits.units.forEach { unit ->
                        Pill(unit.code, currencyCode == unit.code, {
                            currencyCode = unit.code
                            expressionMode = false
                            error = null
                            showCurrencyOptions = false
                        }, small = true)
                    }
                }
            }
            if (expressionMode) {
                Spacer(Modifier.height(4.dp))
                MochiTextField(
                    value = expressionText,
                    onValueChange = { expressionText = it.take(40); error = null },
                    label = "算式",
                    placeholder = "例如 12+8、100/4",
                    keyboardType = KeyboardType.Text,
                )
                val evaluated = AmountExpression.evaluate(expressionText)
                Text(
                    if (evaluated != null) "= ${Money.formatMinor(evaluated)}" else "输入数字与 + − × ÷ ( )",
                    style = MochiType.note,
                    color = if (evaluated != null) tones.pine else tones.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(formScroll)
                .padding(horizontal = 16.dp),
        ) {
            if (draftHints.isNotEmpty()) {
                Text(
                    draftHints.joinToString("；"),
                    style = MochiType.note,
                    color = tones.coral,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            if (showEntryFacts) {
                val splitCount = com.mochi.ledger.data.EntryMeta.splits(splitsJson).size
                val paymentCount = com.mochi.ledger.data.EntryMeta.payments(paymentsJson).size
                val categoryTint = categoryTone(selectedCategory, tones)
                MochiCard(Modifier.fillMaxWidth()) {
                    FactRow(
                        icon = { CategoryGlyph(selectedCategory.iconKey, categoryTint.fg, Modifier.size(17.dp)) },
                        label = "分类",
                        value = if (splitCount > 0) "已拆分 · ${splitCount} 个分类" else categoryPath,
                        onClick = {
                            focusManager.clearFocus()
                            if (splitCount > 0) showSplits = true else {
                                expandedCategoryId = selectedCategory.parentId ?: selectedCategory.id
                                pickingCategory = true
                            }
                        },
                    )
                    Hairline()
                    FactRow(
                        icon = { MochiGlyph("wallet", tones.pine, Modifier.size(16.dp)) },
                        label = "账户",
                        value = if (paymentCount > 0) "${paymentCount} 个付款账户" else selectedAccount?.name ?: "仅记账",
                        onClick = {
                            focusManager.clearFocus()
                            if (paymentCount > 0) showPayments = true else pickingAccount = true
                        },
                    )
                    Hairline()
                    FactRow(
                        icon = { MochiGlyph("calendar", tones.pine, Modifier.size(16.dp)) },
                        label = "日期",
                        value = shortDateLabelOf(occurredAt, zone),
                        onClick = {
                            focusManager.clearFocus()
                            pickingDateSheet = true
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
            } else if (type in EntryType.normal && activeParent != null) {
                val parentTone = categoryTone(activeParent, tones)
                MochiCard(Modifier.fillMaxWidth()) {
                    FactRow(
                        icon = { CategoryGlyph(activeParent.iconKey, parentTone.fg, Modifier.size(17.dp)) },
                        value = "记在「${activeParent.name}」",
                        onClick = { confirmCategory(activeParent.id) },
                    )
                    Hairline()
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val prioritizedChildren = (recentSecondaryCategories.filter { it.parentId == activeParent.id } + children)
                            .distinctBy { it.id }
                        prioritizedChildren.take(10).chunked(subcategoryColumns).forEach { rowChildren ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                rowChildren.forEach { child ->
                                    SubCategoryTile(
                                        child = child,
                                        parentIconKey = activeParent.iconKey,
                                        onClick = { confirmCategory(child.id) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(subcategoryColumns - rowChildren.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    FactRow(
                        icon = { MochiGlyph("more", tones.muted, Modifier.size(16.dp)) },
                        value = "全部分类",
                        onClick = {
                            expandedCategoryId = activeParent.id
                            pickingCategory = true
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
            } else if (type in EntryType.normal) {
                if (recentSecondaryCategories.isNotEmpty()) {
                    Text("最近用过的分类", style = MochiType.note, color = tones.muted)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        recentSecondaryCategories.forEach { category ->
                            Pill(
                                text = category.name,
                                selected = false,
                                onClick = {
                                    focusManager.clearFocus()
                                    confirmCategory(category.id)
                                },
                            )
                        }
                    }
                }
                val gridSlots: List<CategoryEntity?> = topCategories.take(7) + listOf<CategoryEntity?>(null)
                MochiCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        gridSlots.chunked(categoryColumns).forEach { rowSlots ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                rowSlots.forEach { parent ->
                                    if (parent == null) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { error = null; pickingCategory = true }
                                                .padding(vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(tones.soft),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                MochiGlyph("more", tones.inkSoft, Modifier.size(17.dp), 1.8f)
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                "全部分类",
                                                style = MochiType.small.copy(fontSize = 11.sp),
                                                color = tones.inkSoft,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    } else {
                                        val catTone = categoryTone(parent, tones)
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    focusManager.clearFocus()
                                                    confirmCategory(parent.id)
                                                    if (categories.any { it.parentId == parent.id && !it.archived }) {
                                                        inlineParentId = parent.id
                                                    }
                                                }
                                                .padding(vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(catTone.bg),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                CategoryGlyph(
                                                    parent.iconKey,
                                                    catTone.fg,
                                                    Modifier.size(18.dp),
                                                )
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                parent.name,
                                                style = MochiType.small.copy(fontSize = 11.sp),
                                                color = tones.inkSoft,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                }
                                repeat(categoryColumns - rowSlots.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        if (error == "先选一个分类") {
                            Text(
                                "请选择分类",
                                style = MochiType.note,
                                color = tones.coral,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (type == EntryType.TRANSFER || type == EntryType.REFUND) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, tones.line.copy(alpha = .6f), RoundedCornerShape(16.dp))
                        .background(tones.card)
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                ) {
                    if (type == EntryType.TRANSFER) {
                        FactRow(
                            icon = {
                                MochiGlyph(
                                    key = "swap",
                                    tint = tones.pine,
                                    modifier = Modifier.size(16.dp),
                                    strokeWidthDp = 1.9f,
                                )
                            },
                            label = "转出",
                            value = selectedAccount?.name ?: "选择账户",
                            onClick = { pickingAccount = true },
                        )
                        Hairline()
                        FactRow(
                            icon = {
                                MochiGlyph(
                                    key = "swap",
                                    tint = tones.sage,
                                    modifier = Modifier.size(16.dp),
                                    strokeWidthDp = 1.9f,
                                )
                            },
                            label = "转入",
                            value = selectedCounter?.name ?: "选择账户",
                            onClick = { pickingCounter = true },
                        )
                    }
                    if (type == EntryType.REFUND) {
                        val original = refundCandidates.firstOrNull { it.id == linkedOriginalId }
                        FactRow(
                            icon = {
                                MochiGlyph(
                                    key = "swap",
                                    tint = tones.pine,
                                    modifier = Modifier.size(16.dp),
                                    strokeWidthDp = 1.9f,
                                )
                            },
                            label = "原支出",
                            value = original?.let {
                                "${fullDateLabelOf(it.occurredAt, zone, it.timeKnown)} · " +
                                    "${it.merchant.ifBlank { it.note.ifBlank { "支出" } }} · ${Money.formatMinor(it.amountMinor)}"
                            } ?: if (linkedOriginalId != null) {
                                "已关联的支出已删除，请重新选择"
                            } else if (editing?.affectsAssets == false) {
                                "选择原单（可选）"
                            } else {
                                "必须选择一笔支出"
                            },
                            note = "退款会冲减这笔支出的统计",
                            onClick = { pickingOriginal = true },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (draftRaw.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text("原话", style = MochiType.label, color = tones.muted)
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(tones.soft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(draftRaw, style = MochiType.body.copy(fontSize = 12.5.sp), color = tones.inkSoft)
                }
            }

            if (templates.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    templates.forEach { template ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(tones.soft)
                                .clickable {
                                    templateChoice = template
                                }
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
                                modifier = Modifier.clip(RoundedCornerShape(5.dp)).clickable {
                                    val mutation = EntryTemplateStore.remove(context, template.id)
                                    templates = mutation.templates
                                    mutation.error?.let { error = it }
                                }.padding(start = 7.dp, end = 2.dp),
                            )
                        }
                    }
                }
            }

            if (type == EntryType.TRANSFER) {
                Spacer(Modifier.height(10.dp))
                if (crossCurrency) {
                    Text(
                        "跨币种转账：转入账户 ${selectedCounter?.currency}",
                        style = MochiType.label,
                        color = tones.pine,
                    )
                    Spacer(Modifier.height(4.dp))
                    MochiTextField(
                        value = counterAmountText,
                        onValueChange = { counterAmountText = it.filter { c -> c.isDigit() || c == '.' }.take(14); error = null },
                        label = "转入原币金额（$counterCurrency）",
                        keyboardType = KeyboardType.Decimal,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "1 $counterCurrency ≈",
                            style = MochiType.note.copy(fontSize = 10.sp),
                            color = tones.muted,
                        )
                        Spacer(Modifier.width(6.dp))
                        MochiTextField(
                            value = counterRateText,
                            onValueChange = { counterRateText = it.filter { c -> c.isDigit() || c == '.' }.take(12); error = null },
                            label = "转入汇率（CNY）",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.weight(1f),
                        )
                        if (counterAmountMinor != null) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "= ${Money.formatMinor(counterAmountMinor)}",
                                style = MochiType.small.copy(fontSize = 11.sp),
                                color = tones.pine,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                MochiTextField(
                    value = feeText,
                    onValueChange = { feeText = it.filter { c -> c.isDigit() || c == '.' }.take(10) },
                    label = "手续费（可选，单独记一笔支出）",
                    keyboardType = KeyboardType.Decimal,
                )
            }
            Spacer(Modifier.height(6.dp))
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
                    if (remarkInput.isBlank()) {
                        Text(
                            "添加备注",
                            style = MochiType.small.copy(fontSize = 12.sp),
                            color = tones.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = remarkInput,
                        onValueChange = { input ->
                            val clean = input.take(60)
                            remarkInput = clean
                            note = clean
                            if (clean.isBlank()) merchant = ""
                            if (editing == null && type in EntryType.normal) {
                                if (clean.isNotBlank()) {
                                    val live = EntryMemoryMatcher.match(clean, type, memoryHistory, categories, accounts)
                                    live.autoMatch?.let { m ->
                                        if (!categoryTouched) selectedCategoryId = m.categoryId
                                        if (!accountTouched && m.accountId != null) selectedAccountId = m.accountId
                                    }
                                } else {
                                    if (!categoryTouched) selectedCategoryId = null
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        textStyle = MochiType.body.copy(fontSize = 13.sp, color = tones.ink),
                        cursorBrush = SolidColor(tones.pine),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { remarkFocused = it.isFocused },
                    )
                }
                if (remarkInput.isNotBlank()) {
                    Text(
                        "×",
                        style = MochiType.small.copy(fontSize = 14.sp),
                        color = tones.muted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                remarkInput = ""
                                note = ""
                                merchant = ""
                                if (!categoryTouched && editing == null) selectedCategoryId = null
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            scope.launch {
                                val hiddenMerchants = com.mochi.ledger.data.MemoryStore.hiddenMerchants(context)
                                val hiddenNotes = com.mochi.ledger.data.MemoryStore.hiddenNotes(context)
                                merchantHints = vm.merchantSuggestions().filterNot { it in hiddenMerchants }
                                noteHints = vm.noteSuggestions().filterNot { it in hiddenNotes }
                                pickingNote = true
                            }
                        }
                        .semantics { contentDescription = "编辑商户与备注" },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.8f)
                }
            }

            Spacer(Modifier.height(7.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (type != EntryType.TRANSFER && !showEntryFacts) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(tones.soft)
                            .clickable { pickingAccount = true }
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
                            selectedAccount?.name ?: "仅记账",
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            maxLines = 1,
                        )
                    }
                }

                if (!showEntryFacts) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(tones.soft)
                            .clickable { pickingDateSheet = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        MochiGlyph("calendar", tones.pine, Modifier.size(14.dp), 1.8f)
                        Text(
                            shortDateLabelOf(occurredAt, zone),
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            maxLines = 1,
                        )
                    }
                }

                if (!isSpecial) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (visibleChosenTagIds.isNotEmpty()) tones.pineSoft else tones.soft)
                            .clickable { pickingTags = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MochiGlyph("tag", if (visibleChosenTagIds.isNotEmpty()) tones.pine else tones.muted, Modifier.size(13.dp), 1.8f)
                        Text(
                            if (visibleChosenTagIds.isEmpty()) "标签" else "标签 ${visibleChosenTagIds.size}",
                            style = MochiType.small.copy(fontSize = 11.5.sp),
                            color = if (visibleChosenTagIds.isNotEmpty()) tones.pineDeep else tones.inkSoft,
                        )
                    }
                }

                if (type == EntryType.EXPENSE) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (excludeFromBudget) tones.pineSoft else tones.soft)
                            .clickable { excludeFromBudget = !excludeFromBudget }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (excludeFromBudget) {
                            MochiGlyph("check", tones.pine, Modifier.size(12.dp), 2f)
                        }
                        Text(
                            "不计预算",
                            style = MochiType.small.copy(
                                fontSize = 11.5.sp,
                                fontWeight = if (excludeFromBudget) FontWeight.Medium else FontWeight.Normal,
                            ),
                            color = if (excludeFromBudget) tones.pineDeep else tones.inkSoft,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (stagedAttachments.isNotEmpty()) tones.pineSoft else tones.soft)
                        .clickable { pickImageLauncher.launch(arrayOf("image/*")) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MochiGlyph("image", if (stagedAttachments.isNotEmpty()) tones.pine else tones.muted, Modifier.size(13.dp), 1.8f)
                    Text(
                        if (stagedAttachments.isEmpty()) "小票" else "小票 ${stagedAttachments.size}",
                        style = MochiType.small.copy(fontSize = 11.5.sp),
                        color = if (stagedAttachments.isNotEmpty()) tones.pineDeep else tones.inkSoft,
                    )
                }

                if (type in EntryType.normal) {
                    val splitCount = com.mochi.ledger.data.EntryMeta.splits(splitsJson).size
                    val paymentCount = com.mochi.ledger.data.EntryMeta.payments(paymentsJson).size
                    val activeMoreCount = (if (splitCount > 0) 1 else 0) + (if (paymentCount > 0) 1 else 0)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (activeMoreCount > 0) tones.pineSoft else tones.soft)
                            .clickable { showMoreSheet = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MochiGlyph("tune", if (activeMoreCount > 0) tones.pine else tones.muted, Modifier.size(13.dp), 1.8f)
                        Text(
                            if (activeMoreCount > 0) "更多选项 $activeMoreCount" else "更多选项",
                            style = MochiType.small.copy(fontSize = 11.5.sp),
                            color = if (activeMoreCount > 0) tones.pineDeep else tones.inkSoft,
                        )
                    }
                }
            }
            if (stagedAttachments.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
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
                                .clickable {
                                    stagedAttachments = stagedAttachments.filterIndexed { i, _ -> i != index }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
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


            Spacer(Modifier.height(10.dp))
            if (editing == null && type in EntryType.normal) {
                if (memoryResult.candidates.isNotEmpty()) {
                    Text(
                        if (amountText.isBlank()) "套用最近账单 · 含金额" else "套用最近账单 · 保留已填金额",
                        style = MochiType.label,
                        color = tones.muted,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .horizontalScroll(rememberScrollState()),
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
                                        focusManager.clearFocus()
                                        if (amountText.isBlank()) {
                                            amountText = Money.inputText(candidate.amountMinor)
                                            expressionMode = false
                                        }
                                        val categoryId = candidate.categoryId
                                        if (categoryId != null) {
                                            confirmCategory(categoryId)
                                        } else {
                                            inlineParentId = null
                                            selectedCategoryId = null
                                            categoryTouched = false
                                        }
                                        if (candidate.accountId != null) {
                                            selectedAccountId = candidate.accountId
                                            accountTouched = true
                                        }
                                        merchant = candidate.merchant
                                        note = candidate.note
                                        remarkInput = listOf(candidate.merchant, candidate.note)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · ")
                                            .ifBlank { candidate.title }
                                        error = null
                                    }
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(candTone.fg))
                                Text(
                                    candidate.title,
                                    style = MochiType.small.copy(fontSize = 11.5.sp),
                                    color = tones.ink,
                                    maxLines = 1,
                                )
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


            Spacer(Modifier.height(10.dp))
        }

        Hairline()
        Column(
            Modifier
                .fillMaxWidth()
                .background(tones.card)
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 6.dp),
        ) {
            if (!expressionMode && !remarkFocused) {
                Keypad(
                    compact = compactHeight,
                    hasOperator = hasInlineOperator,
                    actionLabel = if (hasInlineOperator) "=" else if (editing != null) "保存" else "确定",
                    actionEnabled = hasInlineOperator || (!saveBlocked && readyToSave),
                    onDigit = { ch -> error = null; amountText = appendAmount(amountText, ch) },
                    onDot = {
                        error = null
                        amountText = appendDecimalDot(amountText)
                    },
                    onOperator = { op ->
                        error = null
                        amountText = appendAmountOperator(amountText, op)
                    },
                    onClear = {
                        error = null
                        amountText = ""
                    },
                    onBackspace = { error = null; amountText = amountText.dropLast(1) },
                    onAction = {
                        if (hasInlineOperator) {
                            val evaluated = evaluateSimpleAmountExpression(amountText)
                            if (evaluated == null) {
                                error = "算式格式有误"
                            } else {
                                amountText = evaluated
                                error = null
                            }
                        } else {
                            save()
                        }
                    },
                )
            }
            if (error != null && !amountError) {
                Text(
                    error.orEmpty(),
                    style = MochiType.note,
                    color = tones.coral,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .heightIn(min = if (compactHeight) 44.dp else 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        when {
                            saveBlocked -> tones.pine.copy(alpha = .55f)
                            readyToSave -> tones.pine
                            else -> tones.pineSoft
                        },
                    )
                    .clickable(enabled = !saveBlocked && readyToSave, role = Role.Button) { save() }
                    .semantics {
                        role = Role.Button
                        contentDescription = saveLabel
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MochiGlyph(
                    key = if (readyToSave) "check" else "pen",
                    tint = if (readyToSave || saveBlocked) tones.card else tones.pineDeep,
                    modifier = Modifier.size(15.dp),
                    strokeWidthDp = 2f,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    saveLabel,
                    style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = if (readyToSave || saveBlocked) tones.card else tones.pineDeep,
                )
            }
        }
    }

    if (isSaving) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = .015f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .clearAndSetSemantics {
                        contentDescription = "正在保存，请稍候"
                    },
            )
        }
    }

    BackHandler(enabled = isSaving || (dirty && !confirmDiscard && !saveOutcomeUnknown)) {
        if (!isSaving) confirmDiscard = true
    }
    if (confirmDiscard && !isSaving) {
        com.mochi.ledger.ui.components.MochiAlertDialog(
            title = "这一笔还没保存",
            text = "返回会丢掉刚填的内容。",
            confirmLabel = "放弃修改",
            dismissLabel = "继续填写",
            danger = true,
            onConfirm = {
                if (isSaving) return@MochiAlertDialog
                confirmDiscard = false
                formLedgerId?.let { EntryDraftStore.clear(context, it) }
                onClose()
            },
            onDismiss = { confirmDiscard = false },
        )
    }

    if (saveOutcomeUnknown) {
        com.mochi.ledger.ui.components.MochiAlertDialog(
            title = "上次保存结果未确认",
            text = "应用中断前，保存可能已经写入流水。请先返回流水核对，确认没有重复记录后，再回来继续填写。",
            confirmLabel = "我已核对，重新保存",
            dismissLabel = "返回流水核对",
            danger = true,
            onConfirm = {
                saveOutcomeUnknown = false
                error = null
            },
            onDismiss = {
                saveOutcomeUnknown = false
                onClose()
            },
        )
    }

    templateChoice?.let { template ->
        AlertDialog(
            onDismissRequest = { templateChoice = null },
            containerColor = tones.card,
            title = { Text(template.name, style = MochiType.section, color = tones.ink) },
            text = {
                Text(
                    "${Money.formatMinor(template.amountMinor)} · ${if (template.ledgerId.isBlank()) "通用模板" else "当前账本模板"}\n选择填入表单核对，或直接记入。",
                    style = MochiType.note,
                    color = tones.muted,
                )
            },
            confirmButton = {
                Text(
                    "填入表单",
                    style = MochiType.small,
                    color = tones.pine,
                    modifier = Modifier.clickable {
                        applyTemplate(template)
                        templateChoice = null
                    }.padding(8.dp),
                )
            },
            dismissButton = {
                Text(
                    "直接记一笔",
                    style = MochiType.small,
                    color = tones.coral,
                    modifier = Modifier.clickable {
                        templateChoice = null
                        saveTemplateDirect(template)
                    }.padding(8.dp),
                )
            },
        )
    }

    if (showSplits) {
        SplitEditorDialog(
            totalMinor = amountMinor ?: 0,
            categories = categories.filter { it.entryType == categoryType && !it.archived },
            initial = splitsJson,
            onSave = { encoded, firstCategory ->
                splitsJson = encoded
                firstCategory?.let { selectedCategoryId = it }
                showSplits = false
                error = null
            },
            onDismiss = { showSplits = false },
        )
    }
    if (showPayments) {
        PaymentEditorDialog(
            totalMinor = amountMinor ?: 0,
            accounts = usableAccounts,
            initial = paymentsJson,
            onSave = { encoded, firstAccount ->
                paymentsJson = encoded
                firstAccount?.let { selectedAccountId = it; accountTouched = true }
                showPayments = false
                error = null
            },
            onDismiss = { showPayments = false },
        )
    }

    if (pickingCategory) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { pickingCategory = false },
            sheetState = sheetState,
            containerColor = tones.card,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text("选择分类", style = MochiType.section, color = tones.ink)
                Text(
                    if (type == EntryType.INCOME) "收入分类 · 点一级分类展开子类" else "支出分类 · 点一级分类展开子类",
                    style = MochiType.small,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 3.dp),
                )
                Spacer(Modifier.height(10.dp))
                MochiTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜分类，例如：夜宵",
                    leading = { MochiGlyph("search", tones.muted, Modifier.size(17.dp), 1.8f) },
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (query.isBlank()) {
                        topCategories.forEach { parent ->
                            val parentChildren = categories
                                .filter { it.parentId == parent.id && !it.archived }
                                .sortedBy { it.sortOrder }
                            val expanded = expandedCategoryId == parent.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (parentChildren.isEmpty()) {
                                            confirmCategory(parent.id)
                                            pickingCategory = false
                                        } else {
                                            expandedCategoryId = if (expanded) null else parent.id
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CategoryGlyph(parent.iconKey, tones.pine, Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    parent.name,
                                    style = MochiType.body.copy(fontSize = 14.sp),
                                    color = if (selectedCategoryId == parent.id) tones.pine else tones.ink,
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
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 28.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(tones.soft)
                                        .padding(vertical = 3.dp),
                                ) {
                                    parentChildren.forEach { child ->
                                        val childTone = categoryTone(child, tones)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    confirmCategory(child.id)
                                                    pickingCategory = false
                                                }
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(childTone.bg),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                CategoryGlyph(
                                                    child.iconKey ?: parent.iconKey,
                                                    childTone.fg,
                                                    Modifier.size(14.dp),
                                                )
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                child.name,
                                                style = MochiType.body.copy(fontSize = 13.sp),
                                                color = if (selectedCategoryId == child.id) tones.pine else tones.inkSoft,
                                            )
                                        }
                                    }
                                    Text(
                                        "记在「${parent.name}」",
                                        style = MochiType.small.copy(fontSize = 11.sp),
                                        color = tones.pine,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                confirmCategory(parent.id)
                                                pickingCategory = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        val hits = categories.filter {
                            it.entryType == categoryType && !it.archived &&
                                (it.name.contains(query.trim(), true) ||
                                    com.mochi.ledger.data.BuiltInCategoryCatalog.aliasesByCategoryId[it.id].orEmpty()
                                        .any { alias -> alias.contains(query.trim(), true) })
                        }.take(30)
                        if (hits.isEmpty()) {
                            Text("没有叫这个名字的分类。", style = MochiType.small, color = tones.muted)
                        }
                        hits.forEach { hit ->
                            val parent = hit.parentId?.let { id -> categories.firstOrNull { it.id == id } }
                            val path = if (parent != null) "${parent.name} / ${hit.name}" else hit.name
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        confirmCategory(hit.id)
                                        query = ""
                                        pickingCategory = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 11.dp),
                            ) {
                                Text(path, style = MochiType.body.copy(fontSize = 13.sp), color = tones.ink)
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickingAccount) {
        AccountPickerDialog(
            accounts = usableAccounts,
            selectedId = selectedAccountId,
            allowNone = type != EntryType.TRANSFER,
            title = if (type == EntryType.TRANSFER) "选择转出账户" else "选择资金账户",
            onPick = { selectedAccountId = it; accountTouched = true; pickingAccount = false; error = null },
            onDismiss = { pickingAccount = false },
        )
    }
    if (pickingCounter) {
        AccountPickerDialog(
            accounts = usableAccounts.filter { it.id != selectedAccountId },
            selectedId = selectedCounterId,
            allowNone = false,
            title = "选择转入账户",
            onPick = { selectedCounterId = it; counterTouched = true; pickingCounter = false; error = null },
            onDismiss = { pickingCounter = false },
        )
    }
    if (pickingOriginal) {
        RefundOriginalPickerDialog(
            candidates = refundCandidates,
            loading = refundCandidatesLoading,
            selectedId = linkedOriginalId,
            onPick = { picked ->
                linkedOriginalId = picked.id
                pickingOriginal = false
                error = null
            },
            onDismiss = { pickingOriginal = false },
        )
    }
    if (pickingNote) {
        NoteDialog(
            merchant = merchant,
            note = note,
            merchantSuggestions = merchantHints,
            noteSuggestions = noteHints,
            onPickMerchant = { picked ->
                merchant = picked
                remarkInput = listOf(picked, note).filter { it.isNotBlank() }.joinToString(" · ")
                scope.launch {
                    vm.lastEntryForMerchant(picked)?.let { last ->
                        last.categoryId?.let { id ->
                            if (categories.any { it.id == id && !it.archived }) {
                                selectedCategoryId = id
                                categoryTouched = true
                            }
                        }
                        last.primaryAccountId?.let { id ->
                            if (accounts.any { it.id == id && !it.archived }) {
                                selectedAccountId = id
                                accountTouched = true
                            }
                        }
                    }
                }
            },
            onHideMerchant = { value ->
                com.mochi.ledger.data.MemoryStore.hideMerchant(context, value)
                merchantHints = merchantHints - value
            },
            onHideNote = { value ->
                com.mochi.ledger.data.MemoryStore.hideNote(context, value)
                noteHints = noteHints - value
            },
            onSave = { m, n ->
                merchant = m
                note = n
                remarkInput = listOf(m, n).filter { it.isNotBlank() }.joinToString(" · ")
                pickingNote = false
            },
            onDismiss = { pickingNote = false },
        )
    }
    if (pickingDateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { pickingDateSheet = false },
            sheetState = sheetState,
            containerColor = tones.card,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("选择日期", style = MochiType.section, color = tones.ink)
                val today = LocalDate.now(zone)
                val selectedDate = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0L to "今天", 1L to "昨天", 2L to "前天").forEach { (offset, label) ->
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
                                    val time = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalTime()
                                    occurredAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
                                    pickingDateSheet = false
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
                            pickingDateSheet = false
                            openDatePicker()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MochiGlyph("calendar", tones.pine, Modifier.size(16.dp), 1.8f)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "选择其他日期 · ${fullDateLabelOf(occurredAt, zone, timeKnown)}",
                        style = MochiType.body.copy(fontSize = 13.5.sp),
                        color = tones.ink,
                        modifier = Modifier.weight(1f),
                    )
                    MochiGlyph("chevron-right", tones.muted, Modifier.size(14.dp), 1.8f)
                }
            }
        }
    }

    if (showMoreSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val splitCount = com.mochi.ledger.data.EntryMeta.splits(splitsJson).size
        val paymentCount = com.mochi.ledger.data.EntryMeta.payments(paymentsJson).size
        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            sheetState = sheetState,
            containerColor = tones.card,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("更多选项", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
                    Text(
                        "完成",
                        style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showMoreSheet = false }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                FactRow(
                    icon = { MochiGlyph("pie", tones.pine, Modifier.size(16.dp), 1.8f) },
                    value = "拆分到多个分类",
                    note = if (splitCount > 0) "已拆分 $splitCount 项" else null,
                    onClick = { showMoreSheet = false; showSplits = true },
                )
                Hairline()
                FactRow(
                    icon = { MochiGlyph("wallet", tones.pine, Modifier.size(16.dp), 1.8f) },
                    value = "多账户付款",
                    note = if (paymentCount > 0) "已分配 $paymentCount 个账户" else null,
                    onClick = { showMoreSheet = false; showPayments = true },
                )
                Hairline()
                FactRow(
                    icon = { MochiGlyph("note-edit", tones.pine, Modifier.size(16.dp), 1.8f) },
                    value = "商户与备注",
                    note = listOf(merchant, note).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
                    onClick = {
                        showMoreSheet = false
                        scope.launch {
                            val hiddenMerchants = com.mochi.ledger.data.MemoryStore.hiddenMerchants(context)
                            val hiddenNotes = com.mochi.ledger.data.MemoryStore.hiddenNotes(context)
                            merchantHints = vm.merchantSuggestions().filterNot { it in hiddenMerchants }
                            noteHints = vm.noteSuggestions().filterNot { it in hiddenNotes }
                            pickingNote = true
                        }
                    },
                )
                if (amountMinor != null && amountMinor > 0) {
                    Hairline()
                    FactRow(
                        icon = { MochiGlyph("copy", tones.pine, Modifier.size(16.dp), 1.8f) },
                        label = "常用模板",
                        value = "存为模板",
                        onClick = { showMoreSheet = false; showSaveTemplate = true },
                    )
                }
            }
        }
    }

    if (pickingTags) {
        TagPickerDialog(
            tags = visibleAvailableTags,
            selected = visibleChosenTagIds,
            onToggle = { id ->
                val base = if (id in visibleChosenTagIds) (visibleChosenTagIds - id) else (visibleChosenTagIds + id)
                val excluded = excludeBudgetTag?.id?.takeIf { excludeFromBudget }
                tagIdsText = (if (excluded != null) base + excluded else base).distinct().joinToString("|")
            },
            onCreate = { name ->
                scope.launch {
                    vm.createTag(name).onSuccess { tag ->
                        tagIdsText = (chosenTagIds + tag.id).distinct().joinToString("|")
                    }
                }
            },
            onDismiss = { pickingTags = false },
        )
    }
    if (showSaveTemplate) {
        TextInputDialog(
            title = "存为模板",
            label = "模板名称",
            placeholder = "例如：工作日午餐",
            onConfirm = { name ->
                val amount = amountMinor
                if (!name.isBlank() && amount != null && amount > 0) {
                    val mutation = EntryTemplateStore.add(
                        context,
                        EntryTemplateStore.newTemplate(
                            name = name,
                            type = type,
                            amountMinor = amount,
                            categoryId = selectedCategoryId,
                            accountId = selectedAccountId,
                            merchant = merchant,
                            note = note,
                            ledgerId = selectedLedgerId.orEmpty(),
                            counterAccountId = if (type == EntryType.TRANSFER) selectedCounterId else null,
                            tagIds = chosenTagIds,
                        ),
                    )
                    templates = mutation.templates
                    error = mutation.error
                }
                showSaveTemplate = false
            },
            onDismiss = { showSaveTemplate = false },
        )
    }
    if (confirmDelete && editing != null) {
        com.mochi.ledger.ui.components.MochiAlertDialog(
            title = "删掉这一笔？",
            text = "有退款或报销关联的流水会被拦下；删除后统计与余额同步更新。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    val result = vm.deleteEntry(editing.id)
                    if (result.isSuccess) onSaved() else error = result.exceptionOrNull()?.message
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
    }
}

@Composable
private fun SubCategoryTile(
    child: CategoryEntity,
    parentIconKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val childTone = categoryTone(child, tones)
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(childTone.bg),
            contentAlignment = Alignment.Center,
        ) {
            CategoryGlyph(
                child.iconKey ?: parentIconKey,
                childTone.fg,
                Modifier.size(17.dp),
                strokeWidthDp = 1.75f,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            child.name,
            style = MochiType.small.copy(fontSize = 11.sp),
            color = tones.ink,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentEntryCopyRow(
    entries: List<EntryEntity>,
    categories: List<CategoryEntity>,
    onCopy: (EntryEntity) -> Unit,
) {
    if (entries.isEmpty()) return
    val tones = LocalTones.current
    Column(Modifier.padding(top = 10.dp, bottom = 3.dp)) {
        Text("最近几笔 · 点一下照抄", style = MochiType.label, color = tones.muted)
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            entries.forEach { entry ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .background(tones.soft)
                        .clickable { onCopy(entry) }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                ) {
                    Text(
                        entry.merchant.ifBlank { categories.firstOrNull { it.id == entry.categoryId }?.name ?: "上一笔" },
                        style = MochiType.small.copy(fontSize = 10.5.sp),
                        color = tones.inkSoft,
                        maxLines = 1,
                    )
                    Text(
                        Money.formatMinor(entry.amountMinor),
                        style = MochiType.subMoney.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.ink,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryTile(
    category: CategoryEntity,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Column(
        modifier = modifier
            .padding(vertical = 4.dp)
            .clickable { onClick() }
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(if (selected) tones.pine else tones.soft),
            contentAlignment = Alignment.Center,
        ) {
            CategoryGlyph(
                key = category.iconKey,
                tint = if (selected) tones.card else tones.pine,
                modifier = Modifier.size(24.dp),
                strokeWidthDp = 1.75f,
                contentDescription = category.name,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            category.name,
            style = MochiType.small.copy(fontSize = 11.sp),
            color = if (selected) tones.ink else tones.inkSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FactRow(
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
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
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
            if (note != null) {
                Text(note, style = MochiType.small.copy(fontSize = 10.sp), color = tones.muted)
            }
        }
        if (onClick != null) {
            MochiGlyph("chevron-right", tones.muted, Modifier.size(14.dp), strokeWidthDp = 1.8f)
        }
    }
}

private data class StagedReceiptImage(
    val fileName: String,
    val mime: String,
    val bytes: ByteArray,
)

@Composable
private fun Keypad(
    compact: Boolean = false,
    hasOperator: Boolean = false,
    actionLabel: String = "完成",
    actionEnabled: Boolean = true,
    onDigit: (Char) -> Unit,
    onDot: () -> Unit,
    onOperator: (Char) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    onAction: () -> Unit,
) {
    val tones = LocalTones.current
    val haptics = LocalHapticFeedback.current
    val rows = listOf(
        listOf("7", "8", "9", "+"),
        listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "back"),
        listOf("clear", "0", ".", "action"),
    )
    val keyHeight = if (compact) 34.dp else 44.dp
    val gap = if (compact) 5.dp else 6.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { key ->
                    val isOperator = key == "+" || key == "−"
                    val isAction = key == "action"
                    val bgColor = when {
                        isAction && hasOperator -> tones.pine
                        isAction && actionEnabled -> tones.pineSoft
                        isOperator -> tones.pineSoft
                        else -> tones.soft
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(keyHeight)
                            .clip(RoundedCornerShape(if (compact) 10.dp else 13.dp))
                            .background(bgColor)
                            .clickable(enabled = !isAction || actionEnabled) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (key) {
                                    "." -> onDot()
                                    "+" -> onOperator('+')
                                    "−" -> onOperator('-')
                                    "clear" -> onClear()
                                    "back" -> onBackspace()
                                    "action" -> onAction()
                                    else -> onDigit(key.first())
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (key) {
                            "back" -> MochiGlyph(
                                key = "backspace",
                                tint = tones.inkSoft,
                                modifier = Modifier
                                    .size(if (compact) 18.dp else 21.dp)
                                    .semantics { contentDescription = "退格" },
                                strokeWidthDp = 1.8f,
                            )
                            "clear" -> Text(
                                "C",
                                style = MochiType.title.copy(fontSize = if (compact) 16.sp else 18.sp),
                                color = tones.inkSoft,
                            )
                            "action" -> Text(
                                actionLabel,
                                style = MochiType.small.copy(
                                    fontSize = if (compact) 13.sp else 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = when {
                                    hasOperator -> tones.card
                                    actionEnabled -> tones.pineDeep
                                    else -> tones.muted
                                },
                            )
                            else -> Text(
                                key,
                                style = MochiType.title.copy(fontSize = if (compact) 18.sp else 21.sp),
                                color = if (isOperator) tones.pineDeep else tones.ink,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun evaluateSimpleAmountExpression(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val minor = AmountExpression.evaluate(trimmed) ?: return null
    if (minor <= 0L) return null
    return Money.inputText(minor)
}

private fun appendAmount(current: String, digit: Char): String {
    val lastOpIdx = maxOf(current.lastIndexOf('+'), current.lastIndexOf('-'), current.lastIndexOf('−'))
    val prefix = if (lastOpIdx >= 0) current.substring(0, lastOpIdx + 1) else ""
    val segment = if (lastOpIdx >= 0) current.substring(lastOpIdx + 1) else current
    val dot = segment.indexOf('.')
    if (dot >= 0 && segment.length - dot - 1 >= 2) return current
    if (dot < 0 && segment.length >= 9) return current
    val nextSegment = if (segment == "0") digit.toString() else segment + digit
    return prefix + nextSegment
}

private fun appendDecimalDot(current: String): String {
    val lastOpIdx = maxOf(current.lastIndexOf('+'), current.lastIndexOf('-'), current.lastIndexOf('−'))
    val segment = if (lastOpIdx >= 0) current.substring(lastOpIdx + 1) else current
    if (segment.contains('.')) return current
    return if (segment.isEmpty()) "${current}0." else "$current."
}

private fun appendAmountOperator(current: String, op: Char): String {
    if (current.isBlank()) return current
    val last = current.last()
    return when (last) {
        '+', '-', '−' -> current.dropLast(1) + op
        '.' -> current.dropLast(1) + op
        else -> current + op
    }
}

private data class SplitRow(val categoryId: String?, val amountText: String)
private data class PaymentRow(val accountId: String, val amountText: String)

@Composable
private fun SplitEditorDialog(
    totalMinor: Long,
    categories: List<CategoryEntity>,
    initial: String,
    onSave: (String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var rows by remember(initial) {
        mutableStateOf(
            com.mochi.ledger.data.EntryMeta.splits(initial)
                .map { SplitRow(it.categoryId, Money.inputText(it.amountMinor)) },
        )
    }
    var picking by remember { mutableStateOf(rows.isEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    fun nameOf(id: String?): String {
        val category = categories.firstOrNull { it.id == id } ?: return "未分类"
        val parent = category.parentId?.let { pid -> categories.firstOrNull { it.id == pid } }
        return if (parent != null) "${parent.name} / ${category.name}" else category.name
    }
    fun parsedTotal(): Long = rows.mapNotNull { Money.parsePositiveMinor(it.amountText) }.sum()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("拆分到多个分类", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "原单 ${Money.formatMinor(totalMinor)}；子项合计必须相等，账户仍只扣一次。",
                    style = MochiType.note,
                    color = tones.muted,
                )
                Spacer(Modifier.height(8.dp))
                rows.forEachIndexed { index, row ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            nameOf(row.categoryId),
                            style = MochiType.small.copy(fontSize = 11.sp),
                            color = tones.ink,
                            modifier = Modifier.weight(1f),
                        )
                        MochiTextField(
                            value = row.amountText,
                            onValueChange = { text ->
                                rows = rows.toMutableList().also {
                                    it[index] = row.copy(amountText = text.filter { c -> c.isDigit() || c == '.' }.take(12))
                                }
                            },
                            label = "金额",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.width(120.dp),
                        )
                        Text(
                            "×",
                            style = MochiType.small,
                            color = tones.coral,
                            modifier = Modifier
                                .clickable { rows = rows.filterIndexed { i, _ -> i != index } }
                                .padding(8.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    "已分 ${Money.formatMinor(parsedTotal())} / ${Money.formatMinor(totalMinor)}",
                    style = MochiType.note,
                    color = if (parsedTotal() == totalMinor && rows.isNotEmpty()) tones.pine else tones.muted,
                )
                Spacer(Modifier.height(6.dp))
                if (picking) {
                    categories.forEach { category ->
                        val parent = category.parentId?.let { pid -> categories.firstOrNull { it.id == pid } }
                        val path = if (parent != null) "${parent.name} / ${category.name}" else category.name
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                                val remaining = (totalMinor - parsedTotal()).coerceAtLeast(0)
                                rows = rows + SplitRow(
                                    category.id,
                                    if (remaining > 0) Money.inputText(remaining) else "",
                                )
                                picking = false
                            }.padding(horizontal = 8.dp, vertical = 9.dp),
                        ) {
                            Text(path, style = MochiType.body.copy(fontSize = 13.sp), color = tones.ink)
                        }
                    }
                } else {
                    Text(
                        "+ 添加分类",
                        style = MochiType.small.copy(fontSize = 12.sp),
                        color = tones.pine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { picking = true }
                            .padding(8.dp),
                    )
                }
                if (error != null) Text(error!!, style = MochiType.note, color = tones.coral)
            }
        },
        confirmButton = {
            Text(
                "保存拆分",
                style = MochiType.small,
                color = tones.pine,
                modifier = Modifier.clickable {
                    val parts = rows.map { row ->
                        com.mochi.ledger.data.EntrySplit(row.categoryId, Money.parsePositiveMinor(row.amountText) ?: 0)
                    }
                    when {
                        totalMinor <= 0 -> error = "先输入原单金额"
                        parts.isEmpty() -> error = "至少添加一个子项"
                        parts.any { it.amountMinor <= 0 } -> error = "每个子项都要有金额"
                        parts.sumOf { it.amountMinor } != totalMinor -> error = "子项合计必须等于原单金额"
                        else -> onSave(com.mochi.ledger.data.EntryMeta.encodeSplits(parts), parts.firstOrNull()?.categoryId)
                    }
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text(
                if (rows.isEmpty()) "取消" else "清除拆分",
                style = MochiType.small,
                color = tones.muted,
                modifier = Modifier.clickable {
                    if (rows.isEmpty()) onDismiss() else onSave("", null)
                }.padding(8.dp),
            )
        },
    )
}

@Composable
private fun PaymentEditorDialog(
    totalMinor: Long,
    accounts: List<AccountEntity>,
    initial: String,
    onSave: (String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var rows by remember(initial) {
        mutableStateOf(
            com.mochi.ledger.data.EntryMeta.payments(initial)
                .map { PaymentRow(it.accountId, Money.inputText(it.amountMinor)) },
        )
    }
    var picking by remember { mutableStateOf(rows.isEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    fun nameOf(id: String): String = accounts.firstOrNull { it.id == id }?.name ?: "账户"
    fun parsedTotal(): Long = rows.mapNotNull { Money.parsePositiveMinor(it.amountText) }.sum()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("多账户付款", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "原单 ${Money.formatMinor(totalMinor)}；各账户扣款合计必须相等。",
                    style = MochiType.note,
                    color = tones.muted,
                )
                Spacer(Modifier.height(8.dp))
                rows.forEachIndexed { index, row ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            nameOf(row.accountId),
                            style = MochiType.small.copy(fontSize = 11.sp),
                            color = tones.ink,
                            modifier = Modifier.weight(1f),
                        )
                        MochiTextField(
                            value = row.amountText,
                            onValueChange = { text ->
                                rows = rows.toMutableList().also {
                                    it[index] = row.copy(amountText = text.filter { c -> c.isDigit() || c == '.' }.take(12))
                                }
                            },
                            label = "金额",
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier.width(120.dp),
                        )
                        Text(
                            "×",
                            style = MochiType.small,
                            color = tones.coral,
                            modifier = Modifier
                                .clickable { rows = rows.filterIndexed { i, _ -> i != index } }
                                .padding(8.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    "已分 ${Money.formatMinor(parsedTotal())} / ${Money.formatMinor(totalMinor)}",
                    style = MochiType.note,
                    color = if (parsedTotal() == totalMinor && rows.isNotEmpty()) tones.pine else tones.muted,
                )
                Spacer(Modifier.height(6.dp))
                if (picking) {
                    accounts.filter { account -> rows.none { it.accountId == account.id } }.forEach { account ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                                val remaining = (totalMinor - parsedTotal()).coerceAtLeast(0)
                                rows = rows + PaymentRow(
                                    account.id,
                                    if (remaining > 0) Money.inputText(remaining) else "",
                                )
                                picking = false
                            }.padding(horizontal = 8.dp, vertical = 9.dp),
                        ) {
                            Text(account.name, style = MochiType.body.copy(fontSize = 13.sp), color = tones.ink)
                        }
                    }
                } else {
                    Text(
                        "+ 添加账户",
                        style = MochiType.small.copy(fontSize = 12.sp),
                        color = tones.pine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { picking = true }
                            .padding(8.dp),
                    )
                }
                if (error != null) Text(error!!, style = MochiType.note, color = tones.coral)
            }
        },
        confirmButton = {
            Text(
                "保存分配",
                style = MochiType.small,
                color = tones.pine,
                modifier = Modifier.clickable {
                    val parts = rows.map { row ->
                        com.mochi.ledger.data.EntryPayment(row.accountId, Money.parsePositiveMinor(row.amountText) ?: 0)
                    }
                    when {
                        totalMinor <= 0 -> error = "先输入原单金额"
                        parts.isEmpty() -> error = "至少添加一个账户"
                        parts.any { it.amountMinor <= 0 } -> error = "每个账户都要有金额"
                        parts.sumOf { it.amountMinor } != totalMinor -> error = "分配合计必须等于原单金额"
                        else -> onSave(com.mochi.ledger.data.EntryMeta.encodePayments(parts), parts.firstOrNull()?.accountId)
                    }
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text(
                if (rows.isEmpty()) "取消" else "清除分配",
                style = MochiType.small,
                color = tones.muted,
                modifier = Modifier.clickable {
                    if (rows.isEmpty()) onDismiss() else onSave("", null)
                }.padding(8.dp),
            )
        },
    )
}

@Composable
private fun AccountPickerDialog(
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
                androidx.compose.foundation.lazy.LazyColumn {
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
                                    modifier = Modifier
                                        .size(17.dp)
                                        .semantics { contentDescription = "已选" },
                                    strokeWidthDp = 2f,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@Composable
private fun RefundOriginalPickerDialog(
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
                    else -> androidx.compose.foundation.lazy.LazyColumn {
                        items(candidates) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selectedId == entry.id) tones.pineSoft else Color.Transparent)
                                    .clickable { onPick(entry) }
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
                                    Text(
                                        fullDateLabelOf(entry.occurredAt, zone, entry.timeKnown),
                                        style = MochiType.note,
                                        color = tones.muted,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(Money.formatMinor(entry.amountMinor), style = MochiType.body, color = tones.ink)
                                if (selectedId == entry.id) {
                                    Spacer(Modifier.width(4.dp))
                                    MochiGlyph(
                                        key = "check",
                                        tint = tones.pine,
                                        modifier = Modifier
                                            .size(17.dp)
                                            .semantics { contentDescription = "已选" },
                                        strokeWidthDp = 2f,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteDialog(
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
                    Spacer(Modifier.height(6.dp))
                    Text("最近商户", style = MochiType.label, color = tones.muted)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        merchantSuggestions.take(12).forEach { value ->
                            Row(
                                Modifier.clip(RoundedCornerShape(8.dp)).background(tones.soft).padding(start = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    value,
                                    style = MochiType.note.copy(fontSize = 10.5.sp),
                                    color = tones.ink,
                                    modifier = Modifier.clickable {
                                        m = value
                                        onPickMerchant(value)
                                    }.padding(vertical = 6.dp),
                                )
                                Text(
                                    "×",
                                    style = MochiType.note.copy(fontSize = 9.sp),
                                    color = tones.muted,
                                    modifier = Modifier.clickable { onHideMerchant(value) }.padding(6.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                MochiTextField(n, { n = it }, label = "备注（可选）", placeholder = "例如：和同事午饭")
                if (noteSuggestions.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("备注候选", style = MochiType.label, color = tones.muted)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        noteSuggestions.take(10).forEach { value ->
                            Row(
                                Modifier.clip(RoundedCornerShape(8.dp)).background(tones.soft).padding(start = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    value,
                                    style = MochiType.note.copy(fontSize = 10.5.sp),
                                    color = tones.ink,
                                    modifier = Modifier.clickable { n = value }.padding(vertical = 6.dp),
                                )
                                Text(
                                    "×",
                                    style = MochiType.note.copy(fontSize = 9.sp),
                                    color = tones.muted,
                                    modifier = Modifier.clickable { onHideNote(value) }.padding(6.dp),
                                )
                            }
                        }
                    }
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
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagPickerDialog(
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
                    tags.forEach { tag ->
                        Pill(tag.name, tag.id in selected, { onToggle(tag.id) }, small = true)
                    }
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
            Text("完成", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

private data class EntryBaseline(
    val type: String,
    val amountText: String,
    val amountMinor: Long?,
    val categoryId: String?,
    val accountId: String?,
    val counterAccountId: String?,
    val occurredAt: Long,
    val merchant: String,
    val note: String,
    val tagIds: Set<String>,
    val feeMinor: Long,
    val feeText: String,
    val currencyCode: String,
    val rateText: String,
    val expressionMode: Boolean,
    val expressionText: String,
    val counterAmountText: String,
    val counterRateText: String,
    val splitsJson: String,
    val paymentsJson: String,
    val linkedOriginalId: String?,
    val timeKnown: Boolean,
    val draftRaw: String,
    val draftHints: List<String>,
)

private fun baselineForEditing(
    entry: EntryEntity,
    tagIds: List<String>,
    accounts: List<AccountEntity>,
): EntryBaseline {
    val originalMinor = entry.originalAmountMinor
    val amountText = if (entry.currency != "CNY" && originalMinor != null) {
        val unit = com.mochi.ledger.data.CurrencyUnits.of(entry.currency)
        java.math.BigDecimal(originalMinor).movePointLeft(unit.decimals).setScale(unit.decimals).toPlainString()
    } else {
        Money.inputText(entry.amountMinor)
    }
    val counterCurrency = accounts.firstOrNull { it.id == entry.counterAccountId }?.currency ?: "CNY"
    val counterAmountText = entry.counterOriginalAmountMinor?.let {
        val unit = com.mochi.ledger.data.CurrencyUnits.of(counterCurrency)
        java.math.BigDecimal(it).movePointLeft(unit.decimals).setScale(unit.decimals).toPlainString()
    }.orEmpty()
    val rateText = java.math.BigDecimal(entry.rateMicros).movePointLeft(6).stripTrailingZeros().toPlainString()
    val counterRateText = entry.counterRateMicros.takeIf { it != 1_000_000L }
        ?.let { java.math.BigDecimal(it).movePointLeft(6).stripTrailingZeros().toPlainString() }
        ?: "1"
    return EntryBaseline(
        type = entry.type,
        amountText = amountText,
        amountMinor = entry.amountMinor,
        categoryId = entry.categoryId,
        accountId = entry.primaryAccountId,
        counterAccountId = entry.counterAccountId,
        occurredAt = entry.occurredAt,
        merchant = entry.merchant.trim(),
        note = entry.note.trim(),
        tagIds = tagIds.toSet(),
        feeMinor = 0,
        feeText = "",
        currencyCode = entry.currency,
        rateText = rateText,
        expressionMode = false,
        expressionText = "",
        counterAmountText = counterAmountText,
        counterRateText = counterRateText,
        splitsJson = entry.splitsJson,
        paymentsJson = entry.paymentsJson,
        linkedOriginalId = entry.linkedEntryId,
        timeKnown = entry.timeKnown,
        draftRaw = "",
        draftHints = emptyList(),
    )
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun fullDateLabelOf(millis: Long, zone: ZoneId, timeKnown: Boolean = true): String {
    val zoned = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val prefix = when (zoned.toLocalDate()) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> zoned.format(DateTimeFormatter.ofPattern("M月d日"))
    }
    val weekday = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[zoned.dayOfWeek.value - 1]
    return if (timeKnown) "$prefix $weekday ${zoned.format(TIME_FORMAT)}" else "$prefix $weekday"
}

private fun shortDateLabelOf(millis: Long, zone: ZoneId): String {
    val date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> date.format(DateTimeFormatter.ofPattern("M月d日"))
    }
}
