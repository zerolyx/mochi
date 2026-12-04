package com.mochi.ledger.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.DisplayStyle
import com.mochi.ledger.domain.QuickDraft
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

data class MonthTotals(
    val expenseMinor: Long = 0,
    val incomeMinor: Long = 0,
    val refundMinor: Long = 0,
) {
    val netMinor: Long get() = incomeMinor - (expenseMinor - refundMinor).coerceAtLeast(0)
    val effectiveExpenseMinor: Long get() = (expenseMinor - refundMinor).coerceAtLeast(0)
}

/** 首页月份标题、流水与汇总必须来自同一个账本/月查询结果。 */
data class MonthEntriesSnapshot(
    val ledgerId: String?,
    val month: YearMonth,
    val entries: List<EntryEntity>,
    val totals: MonthTotals,
)

fun monthTotalsFor(entries: List<EntryEntity>): MonthTotals {
    val expense = entries.asSequence().filter { it.type == EntryType.EXPENSE }.sumOf { it.amountMinor }
    val income = entries.asSequence().filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor }
    val expenseIds = entries.asSequence().filter { it.type == EntryType.EXPENSE }.map { it.id }.toSet()
    val refund = entries.asSequence()
        .filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
        .sumOf { it.amountMinor }
    return MonthTotals(expense, income, refund)
}

data class EntryFormSaveStatus(
    val inProgress: Boolean,
    val succeeded: Boolean? = null,
    val message: String? = null,
)

data class EntryFormTransfer(
    val fromAccountId: String,
    val toAccountId: String,
    val feeMinor: Long,
)

data class EntryUndoPrompt(
    val entryId: String,
    val message: String,
    val draft: QuickDraft? = null,
)

data class TrashUndoPrompt(
    val groupKeys: List<String>,
    val message: String,
)

/**
 * Across-feature session state shared between legacy MochiViewModel and Phase 3+ Hilt feature ViewModels.
 */
@Singleton
class MochiSessionState @Inject constructor(
    @ApplicationContext context: Context,
    private val widgetRefresher: WidgetRefresher,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _selectedLedgerId = MutableStateFlow<String?>(null)
    val selectedLedgerId: StateFlow<String?> = _selectedLedgerId.asStateFlow()

    private val _monthStartDay = MutableStateFlow(readMonthStartDay())
    val monthStartDay: StateFlow<Int> = _monthStartDay.asStateFlow()

    private val _weekStartMonday = MutableStateFlow(prefs.getBoolean(KEY_WEEK_START_MONDAY, true))
    val weekStartMonday: StateFlow<Boolean> = _weekStartMonday.asStateFlow()

    private val _month = MutableStateFlow(
        BillingCycle.currentBillingMonth(LocalDate.now(), _monthStartDay.value),
    )
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM))
    val themeMode: StateFlow<Int> = _themeMode.asStateFlow()

    private val _showDecimals = MutableStateFlow(prefs.getBoolean(KEY_AMOUNT_DECIMALS, true))
    val showDecimals: StateFlow<Boolean> = _showDecimals.asStateFlow()

    private val _isoDates = MutableStateFlow(prefs.getBoolean(KEY_ISO_DATES, false))
    val isoDates: StateFlow<Boolean> = _isoDates.asStateFlow()

    private val _maskAmounts = MutableStateFlow(prefs.getBoolean(KEY_MASK_AMOUNTS, false))
    val maskAmounts: StateFlow<Boolean> = _maskAmounts.asStateFlow()

    private val _appLock = MutableStateFlow(prefs.getBoolean(KEY_APP_LOCK, false))
    val appLock: StateFlow<Boolean> = _appLock.asStateFlow()

    private val _defaultAccountId = MutableStateFlow(prefs.getString(KEY_DEFAULT_ACCOUNT_ID, null))
    val defaultAccountId: StateFlow<String?> = _defaultAccountId.asStateFlow()

    private val _continuousEntry = MutableStateFlow(prefs.getBoolean(KEY_CONTINUOUS_ENTRY, false))
    val continuousEntry: StateFlow<Boolean> = _continuousEntry.asStateFlow()

    private val _sessionUnlocked = MutableStateFlow(false)
    val sessionUnlocked: StateFlow<Boolean> = _sessionUnlocked.asStateFlow()

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _statsRevision = MutableStateFlow(0)
    val statsRevision: StateFlow<Int> = _statsRevision.asStateFlow()

    private val _quickSavedNonce = MutableStateFlow(0)
    val quickSavedNonce: StateFlow<Int> = _quickSavedNonce.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _undoPrompts = MutableSharedFlow<EntryUndoPrompt>(extraBufferCapacity = 4)
    val undoPrompts: SharedFlow<EntryUndoPrompt> = _undoPrompts.asSharedFlow()

    private val _trashUndoPrompts = MutableSharedFlow<TrashUndoPrompt>(extraBufferCapacity = 4)
    val trashUndoPrompts: SharedFlow<TrashUndoPrompt> = _trashUndoPrompts.asSharedFlow()

    init {
        syncDisplayStyle()
    }

    private fun readMonthStartDay(): Int = prefs.getInt(KEY_MONTH_START_DAY, 1).coerceIn(1, 28)

    private fun syncDisplayStyle() {
        DisplayStyle.showDecimals = _showDecimals.value
        DisplayStyle.isoDates = _isoDates.value
        DisplayStyle.maskAmounts = _maskAmounts.value
    }

    fun savedLedgerId(): String? = prefs.getString(KEY_SELECTED_LEDGER, null)

    fun setSelectedLedgerIdInMemory(id: String?) {
        _selectedLedgerId.value = id
    }

    fun markReady(ledgerId: String?) {
        _selectedLedgerId.value = ledgerId
        _ready.value = true
    }

    fun selectLedger(id: String) {
        _selectedLedgerId.value = id
        prefs.edit().putString(KEY_SELECTED_LEDGER, id).apply()
    }

    fun previousMonth() {
        _month.value = _month.value.minusMonths(1)
    }

    fun nextMonth() {
        _month.value = _month.value.plusMonths(1)
    }

    fun goToMonth(target: YearMonth) {
        _month.value = target
    }

    fun goToCurrentMonth() {
        _month.value = BillingCycle.currentBillingMonth(LocalDate.now(), _monthStartDay.value)
    }

    fun invalidateStats() {
        _statsRevision.update { it + 1 }
    }

    fun notifyDataMutated() {
        invalidateStats()
        widgetRefresher.refresh()
    }

    fun markQuickSaved() {
        _quickSavedNonce.update { it + 1 }
    }

    suspend fun emitMessage(message: String) {
        _messages.emit(message)
    }

    fun tryEmitMessage(message: String) {
        _messages.tryEmit(message)
    }

    suspend fun emitUndoPrompt(prompt: EntryUndoPrompt) {
        _undoPrompts.emit(prompt)
    }

    suspend fun emitTrashUndoPrompt(prompt: TrashUndoPrompt) {
        _trashUndoPrompts.emit(prompt)
    }

    fun lastAccountId(): String? = prefs.getString(KEY_LAST_ACCOUNT, null)

    fun rememberLastAccount(accountId: String?) {
        if (accountId == null) return
        prefs.edit().putString(KEY_LAST_ACCOUNT, accountId).apply()
    }

    fun setThemeMode(mode: Int) {
        _themeMode.value = mode
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply()
    }

    fun setShowDecimals(show: Boolean) {
        _showDecimals.value = show
        DisplayStyle.showDecimals = show
        prefs.edit().putBoolean(KEY_AMOUNT_DECIMALS, show).apply()
    }

    fun setIsoDates(iso: Boolean) {
        _isoDates.value = iso
        DisplayStyle.isoDates = iso
        prefs.edit().putBoolean(KEY_ISO_DATES, iso).apply()
    }

    fun setMaskAmounts(mask: Boolean) {
        _maskAmounts.value = mask
        DisplayStyle.maskAmounts = mask
        prefs.edit().putBoolean(KEY_MASK_AMOUNTS, mask).apply()
        widgetRefresher.refresh()
    }

    fun setAppLock(enabled: Boolean) {
        _appLock.value = enabled
        _sessionUnlocked.value = !enabled
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply()
        widgetRefresher.refresh()
    }

    fun setMonthStartDay(day: Int) {
        val oldStart = _monthStartDay.value
        val clamped = day.coerceIn(1, 28)
        val today = LocalDate.now()
        val wasCurrent = _month.value == BillingCycle.currentBillingMonth(today, oldStart)
        _monthStartDay.value = clamped
        prefs.edit().putInt(KEY_MONTH_START_DAY, clamped).apply()
        if (wasCurrent) {
            _month.value = BillingCycle.currentBillingMonth(today, clamped)
        }
        invalidateStats()
    }

    fun setWeekStartMonday(monday: Boolean) {
        _weekStartMonday.value = monday
        prefs.edit().putBoolean(KEY_WEEK_START_MONDAY, monday).apply()
        invalidateStats()
    }

    fun setDefaultAccountId(accountId: String?) {
        _defaultAccountId.value = accountId
        prefs.edit().apply {
            if (accountId == null) remove(KEY_DEFAULT_ACCOUNT_ID) else putString(KEY_DEFAULT_ACCOUNT_ID, accountId)
        }.apply()
    }

    fun setContinuousEntry(enabled: Boolean) {
        _continuousEntry.value = enabled
        prefs.edit().putBoolean(KEY_CONTINUOUS_ENTRY, enabled).apply()
    }

    fun unlockSession() {
        _sessionUnlocked.value = true
    }

    fun lockSession() {
        _sessionUnlocked.value = false
    }

    fun reloadPreferences() {
        _themeMode.value = prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM)
        _showDecimals.value = prefs.getBoolean(KEY_AMOUNT_DECIMALS, true)
        _isoDates.value = prefs.getBoolean(KEY_ISO_DATES, false)
        _maskAmounts.value = prefs.getBoolean(KEY_MASK_AMOUNTS, false)
        _appLock.value = prefs.getBoolean(KEY_APP_LOCK, false)
        _monthStartDay.value = readMonthStartDay()
        _weekStartMonday.value = prefs.getBoolean(KEY_WEEK_START_MONDAY, true)
        _defaultAccountId.value = prefs.getString(KEY_DEFAULT_ACCOUNT_ID, null)
        _continuousEntry.value = prefs.getBoolean(KEY_CONTINUOUS_ENTRY, false)
        syncDisplayStyle()
    }

    @VisibleForTesting
    fun resetForTests() {
        reloadPreferences()
        _selectedLedgerId.value = null
        _month.value = BillingCycle.currentBillingMonth(LocalDate.now(), _monthStartDay.value)
        _ready.value = false
        _statsRevision.value = 0
        _quickSavedNonce.value = 0
        _sessionUnlocked.value = false
    }

    companion object {
        const val PREFS_NAME = "mochi_prefs"
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SELECTED_LEDGER = "selected_ledger"
        private const val KEY_AMOUNT_DECIMALS = "amount_decimals"
        private const val KEY_ISO_DATES = "iso_dates"
        private const val KEY_MASK_AMOUNTS = "mask_amounts"
        private const val KEY_APP_LOCK = "app_lock"
        private const val KEY_LAST_ACCOUNT = "last_account"
        private const val KEY_MONTH_START_DAY = "month_start_day"
        private const val KEY_WEEK_START_MONDAY = "week_start_monday"
        private const val KEY_DEFAULT_ACCOUNT_ID = "default_account_id"
        private const val KEY_CONTINUOUS_ENTRY = "continuous_entry"
    }
}
