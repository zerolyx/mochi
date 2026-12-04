package com.mochi.ledger.feature.entry

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.CurrencyUnits
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryTemplate
import com.mochi.ledger.data.EntryTemplateStore
import com.mochi.ledger.domain.AmountExpression
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.QuickDraftCodec
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val EntryFormDraftSaver: Saver<QuickDraft?, Any> = Saver(
    save = { draft -> draft?.let(QuickDraftCodec::encode) ?: "" },
    restore = { raw -> QuickDraftCodec.decodeOrNull(raw as? String) },
)

internal class EntryFormState(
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
            ?: editing?.rateMicros?.let { BigDecimal(it).movePointLeft(6).stripTrailingZeros().toPlainString() }
            ?: "1",
    )
    val editingOriginalMinor = editing?.originalAmountMinor
    var amountText by mutableStateOf(initialAmountText(editing, initialDraft, editingOriginalMinor))
    var expressionMode by mutableStateOf(initialDraft?.expressionMode ?: false)
    var expressionText by mutableStateOf(initialDraft?.expressionText.orEmpty())
    var splitsJson by mutableStateOf(initialDraft?.splitsJson ?: editing?.splitsJson.orEmpty())
    var paymentsJson by mutableStateOf(initialDraft?.paymentsJson ?: editing?.paymentsJson.orEmpty())
    var counterAmountText by mutableStateOf(initialCounterAmountText(editing, initialDraft, accounts))
    var counterRateText by mutableStateOf(
        initialDraft?.counterRateText ?: editing?.counterRateMicros?.takeIf { it != 1_000_000L }
            ?.let { BigDecimal(it).movePointLeft(6).stripTrailingZeros().toPlainString() }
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
    var counterTouched by mutableStateOf(
        editing?.counterAccountId != null || initialDraft?.counterTouched == true || initialDraft?.counterAccountId != null,
    )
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

    fun toQuickDraft(amountMinor: Long?, chosenTagIds: List<String>): QuickDraft = QuickDraft(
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

    fun resetForContinuous() {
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
    }

    fun isDirty(amountMinor: Long?, chosenTagIds: List<String>): Boolean =
        isCoreDirty(amountMinor, chosenTagIds) || isCurrencyOrAllocationDirty() || isExpressionOrDraftDirty()

    private fun isCoreDirty(amountMinor: Long?, chosenTagIds: List<String>): Boolean =
        type != baseline.type ||
            amountText != baseline.amountText ||
            (amountMinor ?: -1L) != (baseline.amountMinor ?: -1L) ||
            selectedCategoryId != baseline.categoryId ||
            (accountTouched && selectedAccountId != baseline.accountId) ||
            (counterTouched && selectedCounterId != baseline.counterAccountId) ||
            occurredAt != baseline.occurredAt ||
            merchant.trim() != baseline.merchant ||
            note.trim() != baseline.note ||
            chosenTagIds.toSet() != baseline.tagIds

    private fun isCurrencyOrAllocationDirty(): Boolean {
        val currentFeeMinor = Money.parsePositiveMinor(feeText) ?: 0L
        return currentFeeMinor != baseline.feeMinor ||
            feeText != baseline.feeText ||
            currencyCode != baseline.currencyCode ||
            rateText != baseline.rateText ||
            splitsJson != baseline.splitsJson ||
            paymentsJson != baseline.paymentsJson
    }

    private fun isExpressionOrDraftDirty(): Boolean =
        expressionMode != baseline.expressionMode ||
            expressionText != baseline.expressionText ||
            counterAmountText != baseline.counterAmountText ||
            counterRateText != baseline.counterRateText ||
            linkedOriginalId != baseline.linkedOriginalId ||
            timeKnown != baseline.timeKnown ||
            draftRaw != baseline.draftRaw ||
            draftHints != baseline.draftHints
}

internal data class ComputedEntryAmounts(
    val amountMinor: Long?,
    val originalMinor: Long?,
    val rateMicros: Long?,
    val counterAmountMinor: Long?,
    val counterOriginalMinor: Long?,
    val counterRateMicros: Long?,
    val hasInlineOperator: Boolean,
    val crossCurrency: Boolean,
    val counterCurrency: String,
)

private fun initialAmountText(
    editing: EntryEntity?,
    initialDraft: QuickDraft?,
    editingOriginalMinor: Long?,
): String = when {
    initialDraft != null -> initialDraft.amountText
    editing == null -> ""
    editing.currency != "CNY" && editingOriginalMinor != null -> {
        val unit = CurrencyUnits.of(editing.currency)
        BigDecimal(editingOriginalMinor).movePointLeft(unit.decimals).setScale(unit.decimals).toPlainString()
    }
    else -> Money.inputText(editing.amountMinor)
}

private fun initialCounterAmountText(
    editing: EntryEntity?,
    initialDraft: QuickDraft?,
    accounts: List<AccountEntity>,
): String = initialDraft?.counterAmountText ?: editing?.counterOriginalAmountMinor?.let {
    val code = accounts.firstOrNull { a -> a.id == editing.counterAccountId }?.currency ?: "CNY"
    val unit = CurrencyUnits.of(code)
    BigDecimal(it).movePointLeft(unit.decimals).setScale(unit.decimals).toPlainString()
}.orEmpty()

internal data class StagedReceiptImage(
    val fileName: String,
    val mime: String,
    val bytes: ByteArray,
)

@Immutable
internal data class EntryBaseline(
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

internal fun baselineForEditing(
    entry: EntryEntity,
    tagIds: List<String>,
    accounts: List<AccountEntity>,
): EntryBaseline {
    val originalMinor = entry.originalAmountMinor
    val amountText = if (entry.currency != "CNY" && originalMinor != null) {
        val unit = CurrencyUnits.of(entry.currency)
        BigDecimal(originalMinor).movePointLeft(unit.decimals).setScale(unit.decimals).toPlainString()
    } else {
        Money.inputText(entry.amountMinor)
    }
    val counterCurrency = accounts.firstOrNull { it.id == entry.counterAccountId }?.currency ?: "CNY"
    val counterAmountText = entry.counterOriginalAmountMinor?.let {
        val unit = CurrencyUnits.of(counterCurrency)
        BigDecimal(it).movePointLeft(unit.decimals).setScale(unit.decimals).toPlainString()
    }.orEmpty()
    val rateText = BigDecimal(entry.rateMicros).movePointLeft(6).stripTrailingZeros().toPlainString()
    val counterRateText = entry.counterRateMicros.takeIf { it != 1_000_000L }
        ?.let { BigDecimal(it).movePointLeft(6).stripTrailingZeros().toPlainString() }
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

fun evaluateSimpleAmountExpression(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val minor = AmountExpression.evaluate(trimmed) ?: return null
    if (minor <= 0L) return null
    return Money.inputText(minor)
}

internal fun appendAmount(current: String, digit: Char): String {
    val lastOpIdx = maxOf(current.lastIndexOf('+'), current.lastIndexOf('-'), current.lastIndexOf('−'))
    val prefix = if (lastOpIdx >= 0) current.substring(0, lastOpIdx + 1) else ""
    val segment = if (lastOpIdx >= 0) current.substring(lastOpIdx + 1) else current
    val dot = segment.indexOf('.')
    if (dot >= 0 && segment.length - dot - 1 >= 2) return current
    if (dot < 0 && segment.length >= 9) return current
    val nextSegment = if (segment == "0") digit.toString() else segment + digit
    return prefix + nextSegment
}

internal fun appendDecimalDot(current: String): String {
    val lastOpIdx = maxOf(current.lastIndexOf('+'), current.lastIndexOf('-'), current.lastIndexOf('−'))
    val segment = if (lastOpIdx >= 0) current.substring(lastOpIdx + 1) else current
    if (segment.contains('.')) return current
    return if (segment.isEmpty()) "${current}0." else "$current."
}

internal fun appendAmountOperator(current: String, op: Char): String {
    if (current.isBlank()) return current
    return when (current.last()) {
        '+', '-', '−', '.' -> current.dropLast(1) + op
        else -> current + op
    }
}

private val ENTRY_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun fullDateLabelOf(millis: Long, zone: ZoneId, timeKnown: Boolean = true): String {
    val zoned = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val prefix = when (zoned.toLocalDate()) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> zoned.format(DateTimeFormatter.ofPattern("M月d日"))
    }
    val weekday = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[zoned.dayOfWeek.value - 1]
    return if (timeKnown) "$prefix $weekday ${zoned.format(ENTRY_TIME_FORMAT)}" else "$prefix $weekday"
}

internal fun shortDateLabelOf(millis: Long, zone: ZoneId): String {
    val date = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> date.format(DateTimeFormatter.ofPattern("M月d日"))
    }
}
