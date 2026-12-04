package com.mochi.ledger.feature.entry

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.CurrencyUnits
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryFormTransfer
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryTemplate
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.AmountExpression
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

internal fun computeAmounts(
    form: EntryFormState,
    accounts: List<AccountEntity>,
): ComputedEntryAmounts {
    val selectedAccount = accounts.firstOrNull { it.id == form.selectedAccountId }
    val selectedCounter = accounts.firstOrNull { it.id == form.selectedCounterId }
    val crossCurrency = isCrossCurrencyTransfer(form.type, selectedAccount, selectedCounter)
    val counterCurrency = selectedCounter?.currency ?: "CNY"
    val counterOriginalMinor = if (crossCurrency) CurrencyUnits.parseOriginal(form.counterAmountText, counterCurrency) else null
    val counterRateMicros = parseRateMicros(form.counterRateText)
    val counterAmountMinor = computeCrossMinor(crossCurrency, counterOriginalMinor, counterRateMicros)
    val rateMicros = parseRateMicros(form.rateText)
    val hasInlineOperator = hasInlineMathOperator(form)
    val effectiveAmountText = if (hasInlineOperator) evaluateSimpleAmountExpression(form.amountText).orEmpty() else form.amountText
    val originalMinor = if (form.currencyCode == "CNY") null else CurrencyUnits.parseOriginal(effectiveAmountText, form.currencyCode)
    return ComputedEntryAmounts(
        amountMinor = resolvePrimaryAmountMinor(form, originalMinor, rateMicros, hasInlineOperator),
        originalMinor = originalMinor,
        rateMicros = rateMicros,
        counterAmountMinor = counterAmountMinor,
        counterOriginalMinor = counterOriginalMinor,
        counterRateMicros = counterRateMicros,
        hasInlineOperator = hasInlineOperator,
        crossCurrency = crossCurrency,
        counterCurrency = counterCurrency,
    )
}

private fun isCrossCurrencyTransfer(
    type: String,
    selectedAccount: AccountEntity?,
    selectedCounter: AccountEntity?,
): Boolean = type == EntryType.TRANSFER &&
    selectedAccount != null &&
    selectedCounter != null &&
    selectedAccount.currency != selectedCounter.currency

private fun computeCrossMinor(
    crossCurrency: Boolean,
    originalMinor: Long?,
    rateMicros: Long?,
): Long? = if (crossCurrency && originalMinor != null && rateMicros != null) {
    CurrencyUnits.baseMinor(originalMinor, rateMicros)
} else {
    null
}

private fun hasInlineMathOperator(form: EntryFormState): Boolean =
    !form.expressionMode && (form.amountText.contains('+') || form.amountText.contains('-') || form.amountText.contains('−'))

private fun resolvePrimaryAmountMinor(
    form: EntryFormState,
    originalMinor: Long?,
    rateMicros: Long?,
    hasInlineOperator: Boolean,
): Long? = when {
    form.currencyCode != "CNY" -> computeCrossMinor(originalMinor != null && originalMinor > 0L, originalMinor, rateMicros)
    form.expressionMode -> AmountExpression.evaluate(form.expressionText)
    hasInlineOperator -> AmountExpression.evaluate(form.amountText)?.takeIf { it > 0L }
    else -> Money.parsePositiveMinor(form.amountText)
}

private fun parseRateMicros(text: String): Long? = text.toBigDecimalOrNull()
    ?.multiply(BigDecimal(1_000_000))
    ?.setScale(0, RoundingMode.HALF_UP)
    ?.longValueExact()
    ?.takeIf { it > 0 }

@Composable
internal fun savePrerequisiteOf(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
    editing: EntryEntity?,
): String? = savePrerequisiteResId(form, amounts, editing)?.let { stringResource(it) }

private fun savePrerequisiteResId(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
    editing: EntryEntity?,
): Int? {
    if ((amounts.amountMinor ?: 0L) <= 0L) {
        return if (form.expressionMode) R.string.entry_prerequisite_expr else R.string.entry_prerequisite_amount
    }
    val hasCategory = form.selectedCategoryId != null || EntryMeta.splits(form.splitsJson).isNotEmpty()
    return when {
        form.type in EntryType.normal && !hasCategory -> R.string.entry_prerequisite_category
        form.type == EntryType.TRANSFER -> transferPrerequisiteResId(form, amounts)
        form.type == EntryType.REFUND && editing?.affectsAssets != false && form.linkedOriginalId == null ->
            R.string.entry_prerequisite_original_expense
        else -> null
    }
}

private fun transferPrerequisiteResId(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
): Int? = when {
    form.selectedAccountId == null || form.selectedCounterId == null || form.selectedAccountId == form.selectedCounterId ->
        R.string.entry_prerequisite_transfer_accounts
    amounts.crossCurrency && amounts.counterAmountMinor == null -> R.string.entry_prerequisite_fx
    else -> null
}

internal fun stagePickedImage(
    context: Context,
    uri: Uri,
    current: List<StagedReceiptImage>,
): List<StagedReceiptImage>? {
    if (current.size >= 3) return null
    return runCatching {
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        val name = context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null } ?: "小票_${current.size + 1}.jpg"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("无法读取图片")
        require(bytes.size <= EntryRepository.MAX_ATTACHMENT_BYTES) { "图片超过 8MB 上限" }
        current + StagedReceiptImage(name, mime, bytes)
    }.getOrNull()
}

internal fun submitSaveIfValid(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
    chosenTagIds: List<String>,
    editing: EntryEntity?,
    formLedgerId: String?,
    selectedLedgerId: String?,
    excludeFromBudget: Boolean,
    stagedAttachments: List<StagedReceiptImage>,
    viewModel: EntryViewModel,
): String? {
    val amount = amounts.amountMinor
    val validationError = validateEntrySaveError(form, amounts, editing, formLedgerId, selectedLedgerId)
    if (validationError != null || amount == null) {
        form.error = validationError
        return null
    }
    val ledgerId = formLedgerId ?: return null
    val splitParts = EntryMeta.splits(form.splitsJson)
    val paymentParts = EntryMeta.payments(form.paymentsJson)
    form.error = null
    val draft = buildEntryDraft(form, amounts, chosenTagIds, editing, ledgerId, splitParts, paymentParts, amount)
    val undoDraft = form.toQuickDraft(amount, chosenTagIds).copy(amountText = Money.inputText(amount))
    val transfer = buildTransferSpec(editing, form)
    val operationId = UUID.randomUUID().toString()
    viewModel.submitEntryFormSave(
        operationId = operationId,
        draft = draft,
        editingEntryId = editing?.id,
        undoDraft = if (editing == null && transfer == null) undoDraft else null,
        transfer = transfer,
        excludeFromBudget = excludeFromBudget && form.type == EntryType.EXPENSE,
        attachments = stagedAttachments.map { Triple(it.fileName, it.mime, it.bytes) },
    )
    return operationId
}

private fun validateEntrySaveError(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
    editing: EntryEntity?,
    formLedgerId: String?,
    selectedLedgerId: String?,
): String? = validateAmountAndAllocations(form, amounts.amountMinor)
    ?: validateTypeAndLedgerError(form, amounts, editing, formLedgerId, selectedLedgerId)

private fun validateAmountAndAllocations(
    form: EntryFormState,
    amount: Long?,
): String? {
    if (amount == null || amount <= 0L) {
        return if (form.expressionMode) "算式没算对，检查符号或括号" else "先把金额输进来"
    }
    val splitParts = EntryMeta.splits(form.splitsJson)
    if (splitParts.isNotEmpty() && splitParts.sumOf { it.amountMinor } != amount) {
        return "拆分合计必须等于 ${Money.formatMinor(amount)}"
    }
    val paymentParts = EntryMeta.payments(form.paymentsJson)
    if (paymentParts.isNotEmpty() && paymentParts.sumOf { it.amountMinor } != amount) {
        return "付款分配合计必须等于 ${Money.formatMinor(amount)}"
    }
    return null
}

private fun validateTypeAndLedgerError(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
    editing: EntryEntity?,
    formLedgerId: String?,
    selectedLedgerId: String?,
): String? = validateTransferOrCategoryError(form, amounts)
    ?: validateLedgerOrRefundError(form, editing, formLedgerId, selectedLedgerId)

private fun validateTransferOrCategoryError(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
): String? {
    val hasCategory = form.selectedCategoryId != null || EntryMeta.splits(form.splitsJson).isNotEmpty()
    val invalidTransfer = form.selectedAccountId == null ||
        form.selectedCounterId == null ||
        form.selectedAccountId == form.selectedCounterId
    return when {
        form.type == EntryType.TRANSFER && invalidTransfer -> "转出和转入要是两个不同的账户"
        form.type == EntryType.TRANSFER && amounts.crossCurrency && amounts.counterAmountMinor == null ->
            "跨币种转账需要填写转入金额和汇率"
        form.type in EntryType.normal && !hasCategory -> "先选一个分类"
        else -> null
    }
}

private fun validateLedgerOrRefundError(
    form: EntryFormState,
    editing: EntryEntity?,
    formLedgerId: String?,
    selectedLedgerId: String?,
): String? = when {
    formLedgerId == null -> "还没有选择账本"
    selectedLedgerId != formLedgerId -> "当前账本已切换，请返回后重新打开这笔记账"
    form.type == EntryType.REFUND && editing?.affectsAssets != false && form.linkedOriginalId == null ->
        "退款要关联原支出：先选择退的是哪一笔"
    else -> null
}

private fun buildEntryDraft(
    form: EntryFormState,
    amounts: ComputedEntryAmounts,
    chosenTagIds: List<String>,
    editing: EntryEntity?,
    ledgerId: String,
    splitParts: List<com.mochi.ledger.data.EntrySplit>,
    paymentParts: List<com.mochi.ledger.data.EntryPayment>,
    amount: Long,
): NewEntry = NewEntry(
    ledgerId = ledgerId,
    type = form.type,
    amountMinor = amount,
    categoryId = if (form.type == EntryType.TRANSFER) null else (splitParts.firstOrNull()?.categoryId ?: form.selectedCategoryId),
    primaryAccountId = paymentParts.firstOrNull()?.accountId ?: form.selectedAccountId,
    counterAccountId = if (form.type == EntryType.TRANSFER) form.selectedCounterId else null,
    occurredAt = form.occurredAt,
    timeKnown = form.timeKnown,
    merchant = form.merchant.trim(),
    note = form.note.trim(),
    source = EntrySource.MANUAL,
    tagIds = chosenTagIds,
    currency = form.currencyCode,
    originalAmountMinor = if (form.currencyCode == "CNY") null else amounts.originalMinor,
    rateMicros = amounts.rateMicros ?: 1_000_000,
    splitsJson = EntryMeta.encodeSplits(splitParts),
    paymentsJson = EntryMeta.encodePayments(paymentParts),
    counterAmountMinor = amounts.counterAmountMinor,
    counterOriginalAmountMinor = amounts.counterOriginalMinor,
    counterRateMicros = amounts.counterRateMicros ?: 1_000_000,
    linkedEntryId = if (form.type == EntryType.REFUND) form.linkedOriginalId else null,
    platformStatus = editing?.platformStatus.orEmpty(),
)

private fun buildTransferSpec(editing: EntryEntity?, form: EntryFormState): EntryFormTransfer? =
    if (editing == null && form.type == EntryType.TRANSFER) {
        EntryFormTransfer(
            fromAccountId = form.selectedAccountId!!,
            toAccountId = form.selectedCounterId!!,
            feeMinor = Money.parsePositiveMinor(form.feeText) ?: 0L,
        )
    } else {
        null
    }

internal fun applyTemplateToForm(
    form: EntryFormState,
    template: EntryTemplate,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    selectedLedgerId: String?,
): Boolean {
    if (template.ledgerId.isNotBlank() && template.ledgerId != selectedLedgerId) {
        form.error = "这个模板属于其他账本"
        return false
    }
    if (template.categoryId != null && categories.none { it.id == template.categoryId && !it.archived }) {
        form.error = "模板分类已停用，请重新选择分类"
        return false
    }
    if (template.accountId != null && accounts.none { it.id == template.accountId && !it.archived }) {
        form.error = "模板账户已归档，请重新选择账户"
        return false
    }
    if (template.counterAccountId != null && accounts.none { it.id == template.counterAccountId && !it.archived }) {
        form.error = "模板的转入账户已归档，请重新选择"
        return false
    }
    form.type = template.type
    form.amountText = Money.inputText(template.amountMinor)
    form.expressionMode = false
    form.selectedCategoryId = template.categoryId
    form.selectedAccountId = template.accountId
    form.selectedCounterId = template.counterAccountId
    form.merchant = template.merchant
    form.note = template.note
    form.remarkInput = listOf(template.merchant, template.note).filter { it.isNotBlank() }.joinToString(" · ")
    form.tagIdsText = template.tagIds.joinToString("|")
    form.draftRaw = ""
    form.draftHints = emptyList()
    form.timeKnown = true
    form.categoryTouched = template.categoryId != null
    form.accountTouched = template.accountId != null
    form.error = null
    return true
}

internal fun submitDirectTemplateSave(
    form: EntryFormState,
    template: EntryTemplate,
    formLedgerId: String?,
    selectedLedgerId: String?,
    viewModel: EntryViewModel,
    formScroll: ScrollState,
    scope: CoroutineScope,
): String? {
    val accounts = viewModel.uiState.value.accounts.map { it.account }
    val categories = viewModel.uiState.value.categories
    if (!applyTemplateToForm(form, template, categories, accounts, selectedLedgerId)) return null
    scope.launch { formScroll.scrollTo(0) }
    val ledgerId = formLedgerId?.takeIf { it == selectedLedgerId } ?: run {
        form.error = "还没有选择账本"
        return null
    }
    if (hasInvalidTransferAccounts(template.type, form.selectedAccountId, form.selectedCounterId)) {
        form.error = "转账模板需要两个有效账户"
        return null
    }
    val draft = NewEntry(
        ledgerId = ledgerId,
        type = template.type,
        amountMinor = template.amountMinor,
        categoryId = template.categoryId,
        primaryAccountId = template.accountId,
        counterAccountId = template.counterAccountId,
        occurredAt = System.currentTimeMillis(),
        merchant = template.merchant,
        note = template.note,
        source = EntrySource.MANUAL,
        tagIds = template.tagIds,
    )
    val transfer = if (template.type == EntryType.TRANSFER) {
        EntryFormTransfer(form.selectedAccountId!!, form.selectedCounterId!!, 0L)
    } else {
        null
    }
    val opId = UUID.randomUUID().toString()
    viewModel.submitEntryFormSave(operationId = opId, draft = draft, transfer = transfer)
    return opId
}

private fun hasInvalidTransferAccounts(type: String, accountId: String?, counterId: String?): Boolean =
    type == EntryType.TRANSFER && (accountId == null || counterId == null || accountId == counterId)
