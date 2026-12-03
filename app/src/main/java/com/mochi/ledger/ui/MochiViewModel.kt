package com.mochi.ledger.ui

import android.app.Application
import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.data.UpcomingBill
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.StatsRange
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.domain.StatsWindow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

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

private fun monthTotalsFor(entries: List<EntryEntity>): MonthTotals {
    val expense = entries.asSequence().filter { it.type == EntryType.EXPENSE }.sumOf { it.amountMinor }
    val income = entries.asSequence().filter { it.type == EntryType.INCOME }.sumOf { it.amountMinor }
    val expenseIds = entries.asSequence().filter { it.type == EntryType.EXPENSE }.map { it.id }.toSet()
    val refund = entries.asSequence()
        .filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
        .sumOf { it.amountMinor }
    return MonthTotals(expense, income, refund)
}

data class StatsSnapshot(
    val window: StatsWindow,
    val current: List<EntryEntity>,
    val previous: List<EntryEntity>,
    val refunds: List<EntryEntity>,
    val categories: List<CategoryEntity>,
    val budgetTotalMinor: Long?,
    val accountNames: Map<String, String> = emptyMap(),
    val entryTags: Map<String, List<String>> = emptyMap(),
    val knownExpenseIds: Set<String> = emptySet(),
)

/** 完整源快照参与 equals；只允许同账本、同周期、同筛选、同数据内容复用分析结果。 */
data class StatsAnalysisCacheKey(
    val ledgerId: String?,
    val range: StatsRange,
    val zoneId: String,
    val sourceSnapshot: StatsSnapshot,
    val type: String,
    val categoryId: String?,
    val accountId: String?,
    val source: String?,
    val amountMinMinor: Long?,
    val amountMaxMinor: Long?,
    val monthStartDay: Int = 1,
    val weekStartMonday: Boolean = true,
)

data class CachedStatsAnalysis(
    val snapshot: StatsSnapshot,
    val result: StatsResult,
)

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

data class LedgerOverviewStats(
    val entryCount: Int = 0,
    val activeDays: Int = 0,
    val streakDays: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MochiViewModel(application: Application) : AndroidViewModel(application) {
    /** 测试直接构造 ViewModel 时没有 ViewModelStore 负责清理；显式停止 Eagerly 收集。 */
    @VisibleForTesting
    fun stopForTest() {
        viewModelScope.cancel()
    }

    private val database = (application as MochiApplication).database
    private val repo = (application as MochiApplication).repository
    private val preferencesDataSource = (application as MochiApplication).preferencesDataSource
    private val prefs = application.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
    private val zone = ZoneId.systemDefault()
    // 单条有界缓存：内容严格相等才命中，避免切 Tab 后重复跑聚合；源查询仍会重新确认数据。
    private var lastStatsAnalysis: Pair<StatsAnalysisCacheKey, CachedStatsAnalysis>? = null

    val ledgers: StateFlow<List<LedgerEntity>> = repo.observeLedgers()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _selectedLedgerId = MutableStateFlow<String?>(null)
    val selectedLedgerId: StateFlow<String?> = _selectedLedgerId.asStateFlow()

    private val _entryFormSaveStatuses = MutableStateFlow<Map<String, EntryFormSaveStatus>>(emptyMap())
    val entryFormSaveStatuses: StateFlow<Map<String, EntryFormSaveStatus>> = _entryFormSaveStatuses.asStateFlow()

    val selectedLedger: StateFlow<LedgerEntity?> = combine(ledgers, _selectedLedgerId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val initialMonthStartDay = prefs.getInt(KEY_MONTH_START_DAY, 1).coerceIn(1, 28)
    private val _monthStartDay = MutableStateFlow(initialMonthStartDay)
    val monthStartDay: StateFlow<Int> = _monthStartDay.asStateFlow()

    private val _weekStartMonday = MutableStateFlow(prefs.getBoolean(KEY_WEEK_START_MONDAY, true))
    val weekStartMonday: StateFlow<Boolean> = _weekStartMonday.asStateFlow()

    private val _month = MutableStateFlow(
        com.mochi.ledger.domain.BillingCycle.currentBillingMonth(LocalDate.now(), initialMonthStartDay),
    )
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    val accounts: StateFlow<List<AccountWithBalance>> = repo.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repo.observeCategories()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val tags: StateFlow<List<TagEntity>> = _selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeTags(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private data class MonthBounds(
        val ledgerId: String?,
        val month: YearMonth,
        val startMillis: Long,
        val endExclusiveMillis: Long,
    )

    private val monthBounds: Flow<MonthBounds> =
        combine(_selectedLedgerId, _month, _monthStartDay) { id, month, startDay ->
            val (start, endInclusive) = com.mochi.ledger.domain.BillingCycle.monthRange(month, startDay)
            MonthBounds(
                ledgerId = id,
                month = month,
                startMillis = start.atStartOfDay(zone).toInstant().toEpochMilli(),
                endExclusiveMillis = endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            )
        }

    val monthEntriesSnapshot: StateFlow<MonthEntriesSnapshot?> = monthBounds.flatMapLatest { bounds ->
        val emptySnapshot = MonthEntriesSnapshot(bounds.ledgerId, bounds.month, emptyList(), MonthTotals())
        if (bounds.ledgerId == null) {
            flowOf(emptySnapshot)
        } else {
            flow<MonthEntriesSnapshot?> {
                // 等待 Room 的第一条结果时，界面显示读取状态。
                emit(null)
                emitAll(
                    repo.observeEntries(listOf(bounds.ledgerId), bounds.startMillis, bounds.endExclusiveMillis).map { entries ->
                        MonthEntriesSnapshot(bounds.ledgerId, bounds.month, entries, monthTotalsFor(entries))
                    },
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val monthEntries: StateFlow<List<EntryEntity>> = monthEntriesSnapshot
        .map { it?.entries.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 账单页净额辅助：同一时间窗内的全部退款，用来冲减被筛选出的已关联支出。 */
    fun billsRefunds(
        allTime: Boolean = false,
        customStart: LocalDate? = null,
        customEnd: LocalDate? = null,
    ): Flow<List<EntryEntity>> = monthBounds.flatMapLatest { bounds ->
        val ledgerId = bounds.ledgerId ?: return@flatMapLatest flowOf(emptyList())
        val start = when {
            customStart != null -> dayStart(customStart)
            allTime -> 0L
            else -> bounds.startMillis
        }
        val end = when {
            customEnd != null -> dayStart(customEnd.plusDays(1))
            allTime -> Long.MAX_VALUE
            else -> bounds.endExclusiveMillis
        }
        repo.observeEntrySearch(
            listOf(ledgerId), start, end, EntryType.REFUND,
            categoryId = null, accountId = null, source = null,
            minMinor = null, maxMinor = null, tagId = null, query = "",
        )
    }

    /**
     * 账单页专用：数据库级窗口查询，首屏只取 limit 条，避免 1 万条流水一次性进入组合。
     * 搜索/筛选仍由调用方在已加载窗口上做，加载更多时扩大窗口。
     */
    fun entryWindow(limit: Int): Flow<List<EntryEntity>> = monthBounds.flatMapLatest { bounds ->
        val id = bounds.ledgerId
        if (id == null) flowOf(emptyList()) else repo.observeEntriesPage(listOf(id), bounds.startMillis, bounds.endExclusiveMillis, limit)
    }

    /** 账单页多条件筛选：下推到数据库，避免搜索时把整月流水全部读进内存。 */
    fun billsEntries(
        type: String,
        categoryId: String?,
        accountId: String?,
        source: String?,
        minMinor: Long?,
        maxMinor: Long?,
        query: String,
        tagId: String? = null,
        allTime: Boolean = false,
        customStart: LocalDate? = null,
        customEnd: LocalDate? = null,
        importBatchId: String? = null,
    ): Flow<List<EntryEntity>> = monthBounds.flatMapLatest { bounds ->
        val ledgerId = bounds.ledgerId ?: return@flatMapLatest flowOf(emptyList())
        val start = when {
            customStart != null -> dayStart(customStart)
            allTime || importBatchId != null -> 0L
            else -> bounds.startMillis
        }
        val end = when {
            customEnd != null -> dayStart(customEnd.plusDays(1))
            allTime || importBatchId != null -> Long.MAX_VALUE
            else -> bounds.endExclusiveMillis
        }
        repo.observeEntrySearch(
            listOf(ledgerId),
            start,
            end,
            type,
            categoryId,
            accountId,
            source,
            minMinor,
            maxMinor,
            tagId,
            query.trim(),
            importBatchId,
        )
    }

    val recentEntries: StateFlow<List<EntryEntity>> = _selectedLedgerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repo.observeRecentEntries(listOf(id), 5)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val monthTotals: StateFlow<MonthTotals> = monthEntriesSnapshot
        .map { it?.totals ?: MonthTotals() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, MonthTotals())

    private val _netWorthMinor = MutableStateFlow(0L)
    val netWorthMinor: StateFlow<Long> = _netWorthMinor.asStateFlow()

    private val _assetTotalMinor = MutableStateFlow(0L)
    val assetTotalMinor: StateFlow<Long> = _assetTotalMinor.asStateFlow()

    private val _liabilityTotalMinor = MutableStateFlow(0L)
    val liabilityTotalMinor: StateFlow<Long> = _liabilityTotalMinor.asStateFlow()

    private val _statsRevision = MutableStateFlow(0)
    val statsRevision: StateFlow<Int> = _statsRevision.asStateFlow()

    private fun invalidateStats() {
        _statsRevision.update { it + 1 }
    }

    fun cachedStatsAnalysis(key: StatsAnalysisCacheKey): CachedStatsAnalysis? = synchronized(this) {
        lastStatsAnalysis?.takeIf { it.first == key }?.second
    }

    fun rememberStatsAnalysis(key: StatsAnalysisCacheKey, value: CachedStatsAnalysis) {
        synchronized(this) {
            lastStatsAnalysis = key to value
        }
    }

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

    /**
     * 本次进程内的解锁状态：放在 ViewModel 里，旋转/分屏重建 Activity 不会反复上锁，
     * 进程被杀后自然回到锁定态。不写入 SharedPreferences，避免“解锁一次永久放行”。
     */
    private val _sessionUnlocked = MutableStateFlow(false)
    val sessionUnlocked: StateFlow<Boolean> = _sessionUnlocked.asStateFlow()

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    /** 保存成功后的可撤销提示；携带原始草稿，撤销后可继续修改。 */
    data class EntryUndoPrompt(
        val entryId: String,
        val message: String,
        val draft: QuickDraft? = null,
    )

    private val _undoPrompts = MutableSharedFlow<EntryUndoPrompt>(extraBufferCapacity = 4)
    val undoPrompts = _undoPrompts.asSharedFlow()

    /** 移入回收站后的可撤销提示；携带回收分组键，撤销时整组写回（含关联退款）。 */
    data class TrashUndoPrompt(
        val groupKeys: List<String>,
        val message: String,
    )

    private val _trashUndoPrompts = MutableSharedFlow<TrashUndoPrompt>(extraBufferCapacity = 4)
    val trashUndoPrompts = _trashUndoPrompts.asSharedFlow()

    init {
        com.mochi.ledger.domain.DisplayStyle.showDecimals = _showDecimals.value
        com.mochi.ledger.domain.DisplayStyle.isoDates = _isoDates.value
        com.mochi.ledger.domain.DisplayStyle.maskAmounts = _maskAmounts.value
        viewModelScope.launch {
            accounts.collect { list ->
                val counted = list.filter { !it.account.archived && it.account.includeInNetWorth }
                val asset = counted.filter { it.account.type == com.mochi.ledger.data.AccountType.ASSET }.sumOf { it.balanceMinor }
                val liability = counted.filter { it.account.type == com.mochi.ledger.data.AccountType.LIABILITY }.sumOf { it.balanceMinor }
                _assetTotalMinor.value = asset
                _liabilityTotalMinor.value = liability
                _netWorthMinor.value = asset - liability
            }
        }
        viewModelScope.launch {
            runCatching { repo.ensureSeed() }
                .onFailure { _messages.emit(it.message ?: "初始化账本失败") }
            val list = runCatching { repo.ledgersNow() }.getOrDefault(emptyList())
            val saved = prefs.getString(KEY_SELECTED_LEDGER, null)
            _selectedLedgerId.value = saved?.takeIf { id -> list.any { it.id == id } }
                ?: list.firstOrNull()?.id
            _ready.value = true
            refreshNetWorth()
        }
    }

    // ---------------------------------------------------------------- 账本

    fun selectLedger(id: String) {
        _selectedLedgerId.value = id
        prefs.edit().putString(KEY_SELECTED_LEDGER, id).apply()
    }

    fun createLedger(name: String, onDone: (Result<LedgerEntity>) -> Unit = {}) {
        viewModelScope.launch {
            val result = runCatching { repo.createLedger(name) }
            result.onSuccess { selectLedger(it.id); _messages.emit("已新建账本「${it.name}」") }
                .onFailure { _messages.emit(it.message ?: "新建账本失败") }
            onDone(result)
        }
    }

    fun renameLedger(id: String, name: String) {
        viewModelScope.launch {
            runCatching { repo.renameLedger(id, name) }
                .onSuccess { _messages.emit("账本已改名") }
                .onFailure { _messages.emit(it.message ?: "改名失败") }
        }
    }

    fun archiveLedger(id: String) {
        viewModelScope.launch {
            runCatching { repo.archiveLedger(id) }
                .onSuccess {
                    if (_selectedLedgerId.value == id) {
                        _selectedLedgerId.value = ledgers.value.firstOrNull { it.id != id }?.id
                        _selectedLedgerId.value?.let { selectLedger(it) }
                    }
                    _messages.emit("账本已归档，流水仍保留")
                }
                .onFailure { _messages.emit(it.message ?: "归档失败") }
        }
    }

    // ---------------------------------------------------------------- 月份

    fun previousMonth() {
        _month.value = _month.value.minusMonths(1)
    }

    fun nextMonth() {
        _month.value = _month.value.plusMonths(1)
    }

    fun goToMonth(month: YearMonth) {
        _month.value = month
    }

    fun goToCurrentMonth() {
        _month.value = com.mochi.ledger.domain.BillingCycle.currentBillingMonth(LocalDate.now(), _monthStartDay.value)
    }

    // ---------------------------------------------------------------- 资产

    suspend fun accountMovements(id: String, limit: Int = 100, offset: Int = 0) =
        repo.accountMovements(id, limit, offset)

    suspend fun accountIdsWithMovements(ids: List<String>) = repo.accountIdsWithMovements(ids)

    suspend fun accountAdjustments(id: String) = repo.accountAdjustments(id)

    suspend fun accountFlowTotals(id: String, from: Long, to: Long) = repo.accountFlowTotals(id, from, to)

    // ---------------------------------------------------------------- 管理页

    val archivedLedgers: StateFlow<List<LedgerEntity>> = repo.observeAllLedgers()
        .map { list -> list.filter { it.archived } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun restoreLedger(id: String) {
        viewModelScope.launch {
            runCatching { repo.restoreLedger(id) }
                .onSuccess { _messages.emit("账本已恢复") }
                .onFailure { _messages.emit(it.message ?: "恢复失败") }
        }
    }

    suspend fun createCategory(
        parentId: String?,
        entryType: String,
        name: String,
        iconKey: String? = null,
    ): Result<CategoryEntity> =
        runCatching { repo.createCategory(parentId, entryType, name, iconKey) }
            .onSuccess { _messages.emit("分类已添加") }
            .onFailure { _messages.emit(it.message ?: "添加分类失败") }

    suspend fun renameCategory(id: String, name: String): Result<Unit> =
        runCatching { repo.renameCategory(id, name) }
            .onSuccess { _messages.emit("分类已改名") }
            .onFailure { _messages.emit(it.message ?: "改名失败") }

    suspend fun updateCategory(id: String, name: String, iconKey: String?): Result<Unit> =
        runCatching { repo.updateCategory(id, name, iconKey) }
            .onSuccess { _messages.emit("分类已更新") }
            .onFailure { _messages.emit(it.message ?: "更新分类失败") }

    suspend fun mergeCategory(sourceId: String, targetId: String): Result<Pair<Int, Int>> = runCatching {
        repo.mergeCategory(sourceId, targetId)
    }.onSuccess { _messages.emit("已合并 ${it.first} 笔流水") }
        .onFailure { _messages.emit(it.message ?: "合并失败") }

    suspend fun countCategoryUsage(categoryId: String): Int =
        runCatching { repo.countCategoryUsage(categoryId) }.getOrDefault(0)

    suspend fun archiveCategory(id: String): Result<Unit> =
        runCatching { repo.archiveCategory(id) }
            .onSuccess { _messages.emit("分类已停用") }
            .onFailure { _messages.emit(it.message ?: "停用失败") }

    suspend fun restoreCategory(id: String): Result<Unit> =
        runCatching { repo.restoreCategory(id) }
            .onSuccess { _messages.emit("分类已恢复") }
            .onFailure { _messages.emit(it.message ?: "恢复失败") }

    suspend fun moveCategory(id: String, direction: Int): Result<Unit> =
        runCatching { repo.moveCategory(id, direction) }
            .onFailure { _messages.emit(it.message ?: "排序失败") }

    suspend fun tagUsage(id: String): Int = repo.tagUsage(id)

    suspend fun ledgerEntryCount(id: String): Int = repo.ledgerEntryCount(id)

    val recurring: StateFlow<List<com.mochi.ledger.data.RecurringRuleEntity>> = _selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeRecurring(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun createRecurring(
        name: String,
        type: String,
        amountMinor: Long,
        categoryId: String?,
        accountId: String?,
        frequency: String,
        startDate: LocalDate,
        dayOfMonth: Int,
        endDate: LocalDate?,
        reminderDaysBefore: Int,
        intervalUnit: String = "month",
        intervalCount: Int = 1,
        autoPost: Boolean = false,
    ): Result<Unit> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.createRecurring(
            ledgerId, name, type, amountMinor, categoryId, accountId,
            frequency, startDate, dayOfMonth, endDate, reminderDaysBefore,
            intervalUnit, intervalCount, autoPost,
        )
        Unit
    }.onSuccess { _messages.emit("固定开销已创建") }
        .onFailure { _messages.emit(it.message ?: "创建失败") }

    suspend fun setRecurringEnabled(ruleId: String, enabled: Boolean) = runCatching {
        repo.setRecurringEnabled(ruleId, enabled)
    }.onFailure { _messages.emit(it.message ?: "更新失败") }

    suspend fun deleteRecurring(ruleId: String) = runCatching { repo.deleteRecurring(ruleId) }
        .onSuccess { _messages.emit("规则已删除") }
        .onFailure { _messages.emit(it.message ?: "删除失败") }

    suspend fun confirmRecurring(ruleId: String, periodKey: String): Result<String> = runCatching {
        repo.confirmRecurring(ruleId, periodKey).also { refreshNetWorth() }
    }.onSuccess { _messages.emit("本期已确认入账") }
        .onFailure { _messages.emit(it.message ?: "确认失败") }

    suspend fun skipRecurring(ruleId: String, periodKey: String) = runCatching {
        repo.skipRecurring(ruleId, periodKey)
    }.onSuccess { _messages.emit("本期已跳过") }
        .onFailure { _messages.emit(it.message ?: "跳过失败") }

    suspend fun recurringOccurrences(ruleId: String) = repo.recurringOccurrences(ruleId)

    val savings: StateFlow<List<com.mochi.ledger.data.SavingsGoalWithSaved>> = _selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeSavings(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun createSavingsGoal(
        name: String,
        targetMinor: Long,
        accountId: String,
        targetDate: LocalDate?,
    ): Result<Unit> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.createSavingsGoal(ledgerId, name, targetMinor, accountId, targetDate)
        Unit
    }.onSuccess { _messages.emit("储蓄目标已创建") }
        .onFailure { _messages.emit(it.message ?: "创建失败") }

    suspend fun allocateSavings(goalId: String, sourceAccountId: String, amountMinor: Long, deposit: Boolean): Result<Unit> =
        runCatching {
            repo.allocateSavings(goalId, sourceAccountId, amountMinor, deposit).also { refreshNetWorth() }
            Unit
        }.onSuccess { _messages.emit(if (deposit) "已存入目标" else "已从目标取出") }
            .onFailure { _messages.emit(it.message ?: "划拨失败") }

    suspend fun updateSavingsGoal(goal: com.mochi.ledger.data.SavingsGoalEntity): Result<Unit> =
        runCatching { repo.updateSavingsGoal(goal) }
            .onFailure { _messages.emit(it.message ?: "更新失败") }

    val loans: StateFlow<List<com.mochi.ledger.data.LoanWithPaid>> = _selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeLoans(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun createLoan(
        counterparty: String,
        direction: String,
        principalMinor: Long,
        accountId: String,
        dueDate: LocalDate?,
        note: String,
    ): Result<Unit> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.createLoan(ledgerId, counterparty, direction, principalMinor, accountId, dueDate = dueDate, note = note)
            .also { refreshNetWorth() }
        Unit
    }.onSuccess { _messages.emit("借贷已记下") }
        .onFailure { _messages.emit(it.message ?: "创建失败") }

    suspend fun payLoan(
        loanId: String,
        principalMinor: Long,
        interestMinor: Long,
        accountId: String,
    ): Result<Unit> = runCatching {
        repo.payLoan(loanId, principalMinor, interestMinor, accountId).also { refreshNetWorth() }
        Unit
    }.onSuccess { _messages.emit("还款已记下") }
        .onFailure { _messages.emit(it.message ?: "还款失败") }

    suspend fun deleteLoan(loanId: String): Result<Unit> = runCatching {
        repo.deleteLoan(loanId).also { refreshNetWorth() }
    }.onSuccess { _messages.emit("借贷已删除，流水与余额已撤销") }
        .onFailure { _messages.emit(it.message ?: "删除失败") }

    val reimbursements: StateFlow<List<com.mochi.ledger.data.ReimbursementEntity>> = _selectedLedgerId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeReimbursements(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    suspend fun cancelReimbursement(claimId: String): Result<Unit> = runCatching {
        repo.cancelReimbursement(claimId)
    }.onSuccess { _messages.emit("报销已取消") }
        .onFailure { _messages.emit(it.message ?: "取消失败") }

    suspend fun planImport(fileName: String, bytes: ByteArray): Result<com.mochi.ledger.data.bill.ImportPlan> =
        runCatching {
            val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
            val hash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
            val table = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                com.mochi.ledger.data.bill.TableReader.read(bytes, fileName)
            }
            val customRules = com.mochi.ledger.data.ImportRuleStore.load(getApplication())
            val recentEntries = repo.recentEntries(listOf(ledgerId), 2000)
            val historyHints = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                buildHistoryCategoryHints(recentEntries)
            }
            val parsed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                com.mochi.ledger.data.bill.BillParser.parse(
                    table = table,
                    categories = categories.value,
                    fileHash = hash,
                    historyHints = historyHints,
                    customRules = customRules,
                )
            }
            val keys = parsed.rows.mapNotNull { it.externalKey }
            val existing = repo.existingExternalKeys(ledgerId, keys)
            com.mochi.ledger.data.bill.ImportPlanner.build(
                parsed = parsed,
                fileName = fileName,
                fileHash = hash,
                ledgerId = ledgerId,
                existingKeys = existing,
                accounts = accounts.value.map { it.account },
                existingManualEntries = recentEntries.filter { it.source != com.mochi.ledger.data.EntrySource.IMPORT },
            )
        }.onFailure { _messages.emit(it.message ?: "解析账单失败") }

    fun saveImportCategoryRule(entryType: String, merchant: String, categoryId: String) {
        if (entryType !in EntryType.normal || merchant.isBlank() || categoryId.isBlank()) return
        com.mochi.ledger.data.ImportRuleStore.upsert(
            context = getApplication(),
            entryType = entryType,
            merchantPattern = merchant,
            categoryId = categoryId,
        )
    }

    private fun buildHistoryCategoryHints(entries: List<EntryEntity>): Map<String, String> {
        val ignoredCats = setOf("cat-other-expense-other", "cat-other-income-other")
        val counts = HashMap<String, MutableMap<String, Int>>()
        entries.forEach { entry ->
            val catId = entry.categoryId ?: return@forEach
            if (catId in ignoredCats) return@forEach
            if (entry.type !in EntryType.normal) return@forEach
            val merchant = entry.merchant.trim()
            if (merchant.isBlank() || merchant == "未填写商户") return@forEach
            if (entry.note.isNotBlank()) {
                val itemKey = com.mochi.ledger.data.bill.BillCategoryClassifier.historyKey(entry.type, merchant, entry.note)
                val map = counts.getOrPut(itemKey) { mutableMapOf() }
                map[catId] = (map[catId] ?: 0) + 1
            }
            if (!com.mochi.ledger.data.bill.BillCategoryClassifier.isAggregatorMerchant(merchant)) {
                val merchantKey = com.mochi.ledger.data.bill.BillCategoryClassifier.historyKey(entry.type, merchant)
                val map = counts.getOrPut(merchantKey) { mutableMapOf() }
                map[catId] = (map[catId] ?: 0) + 1
            }
        }
        return counts.mapValues { (_, freq) -> freq.maxByOrNull { it.value }?.key.orEmpty() }
            .filterValues { it.isNotBlank() }
    }

    suspend fun commitImport(
        batch: com.mochi.ledger.data.ImportBatchEntity,
        rows: List<com.mochi.ledger.data.ImportRowEntity>,
        recordWithdrawalFees: Boolean = false,
    ): Result<MochiRepository.ImportCommitResult> = runCatching {
        repo.commitImport(batch, rows, recordWithdrawalFees = recordWithdrawalFees).also { refreshNetWorth() }
    }.onFailure { _messages.emit(it.message ?: "导入失败") }

    suspend fun undoImport(batchId: String): Result<Int> = runCatching {
        repo.undoImport(batchId).also { refreshNetWorth() }
    }.onSuccess { _messages.emit("已撤销这一批导入，资产余额未改变") }
        .onFailure { _messages.emit(it.message ?: "撤销失败") }

    suspend fun importRows(batchId: String) = repo.importRows(batchId)

    suspend fun importBatch(batchId: String) = repo.importBatch(batchId)

    fun observeImportBatches(): Flow<List<com.mochi.ledger.data.ImportBatchEntity>> =
        _selectedLedgerId.flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repo.observeImportBatches(id)
        }

    suspend fun monthlyBudget(month: YearMonth) = _selectedLedgerId.value?.let {
        repo.monthlyBudget(it, month)
    }

    suspend fun categoryBudgets(month: YearMonth) = _selectedLedgerId.value?.let {
        repo.categoryBudgets(it, month)
    }.orEmpty()

    suspend fun budgetExcludedEntryIds(ledgerId: String? = _selectedLedgerId.value): Set<String> =
        if (ledgerId.isNullOrBlank()) emptySet() else repo.budgetExcludedEntryIds(ledgerId)

    suspend fun copyBudgetFromPrevious(month: YearMonth): Result<Unit> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.copyBudgetFromPrevious(ledgerId, month)
        invalidateStats()
        _messages.emit("已沿用上月预算")
    }.onFailure { _messages.emit(it.message ?: "沿用失败") }

    suspend fun budgetCarryover(month: YearMonth): Long? =
        _selectedLedgerId.value?.let { repo.budgetCarryover(it, month, _monthStartDay.value) }

    suspend fun setMonthlyBudget(month: YearMonth, totalMinor: Long): Result<Unit> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.setMonthlyBudget(ledgerId, month, totalMinor)
        invalidateStats()
    }.onSuccess { _messages.emit("预算已更新") }
        .onFailure { _messages.emit(it.message ?: "保存预算失败") }

    suspend fun setCategoryBudget(month: YearMonth, categoryId: String, limitMinor: Long): Result<Unit> =
        runCatching {
            val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
            repo.setCategoryBudget(ledgerId, month, categoryId, limitMinor)
            invalidateStats()
        }.onSuccess { _messages.emit("分类预算已更新") }
            .onFailure { _messages.emit(it.message ?: "保存分类预算失败") }

    suspend fun removeCategoryBudget(month: YearMonth, categoryId: String): Result<Unit> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.removeCategoryBudget(ledgerId, month, categoryId)
        invalidateStats()
    }.onFailure { _messages.emit(it.message ?: "移除失败") }

    suspend fun exportCsv(): String? {
        val id = _selectedLedgerId.value ?: return null
        val entries = repo.entriesBetween(listOf(id), 0, Long.MAX_VALUE)
        if (entries.isEmpty()) return null
        val categories = repo.categoriesNow().associateBy { it.id }
        val accounts = repo.accountsNow().associateBy { it.id }
        return com.mochi.ledger.data.CsvExporter.entries(
            entries = entries,
            categories = categories,
            accounts = accounts,
            tags = repo.entryTagNames(),
        )
    }

    suspend fun exportCurrentMonthCsv(): String? {
        val ledgerId = _selectedLedgerId.value ?: return null
        return exportEntriesCsv(repo.entriesForMonth(ledgerId, month.value, startDay = _monthStartDay.value))
    }

    suspend fun exportEntriesCsv(entries: List<EntryEntity>): String? {
        if (entries.isEmpty()) return null
        return com.mochi.ledger.data.CsvExporter.entries(
            entries = entries,
            categories = repo.categoriesNow().associateBy { it.id },
            accounts = repo.accountsNow().associateBy { it.id },
            tags = repo.entryTagNames(),
        )
    }

    val externalBackupTree: StateFlow<String?> = preferencesDataSource.externalBackupTree
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val externalBackupStatus: StateFlow<String?> = preferencesDataSource.externalBackupStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    suspend fun updateExternalBackupResult(treeUri: String, status: String) {
        preferencesDataSource.updateExternalBackupResult(treeUri, status)
    }

    suspend fun setExternalBackupStatus(status: String) {
        preferencesDataSource.setExternalBackupStatus(status)
    }

    fun exportBackup(passphrase: CharArray? = null): com.mochi.ledger.data.backup.BackupPayload =
        com.mochi.ledger.data.backup.MochiBackup.export(
            database,
            passphrase = passphrase,
            context = getApplication(),
        )

    suspend fun restoreBackup(
        bytes: ByteArray,
        passphrase: CharArray? = null,
    ): Result<com.mochi.ledger.data.backup.RestoreResult> =
        runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.mochi.ledger.data.backup.MochiBackup.restore(
                    database,
                    String(bytes, Charsets.UTF_8),
                    passphrase,
                    getApplication(),
                )
            }
        }.onSuccess {
            val list = runCatching { repo.ledgersNow() }.getOrDefault(emptyList())
            _selectedLedgerId.value = list.firstOrNull()?.id
            _selectedLedgerId.value?.let { id -> selectLedger(id) }
            reloadPreferences()
            refreshNetWorth()
            _messages.emit("备份已恢复：${it.tableCount} 张表 / ${it.rowCount} 行")
        }.onFailure { _messages.emit(it.message ?: "恢复失败，原账本未改变") }

    suspend fun importLegacyBackup(
        bytes: ByteArray,
        passphrase: CharArray? = null,
    ): Result<com.mochi.ledger.data.backup.LegacyImportReport> =
        runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.mochi.ledger.data.backup.LegacyBackupImporter.import(
                    database,
                    String(bytes, Charsets.UTF_8),
                    passphrase,
                )
            }
        }.onSuccess {
            val list = runCatching { repo.ledgersNow() }.getOrDefault(emptyList())
            _selectedLedgerId.value = list.firstOrNull()?.id
            _selectedLedgerId.value?.let { id -> selectLedger(id) }
            reloadPreferences()
            refreshNetWorth()
            _messages.emit("旧备份已导入：${it.tableCounts.values.sum()} 行，旧文件未修改")
        }.onFailure { _messages.emit(it.message ?: "旧备份导入失败，当前账本未改变") }

    suspend fun refreshNetWorth() {
        invalidateStats()
        val assets = runCatching { repo.assetTotalNow() }.getOrDefault(0)
        val liabilities = runCatching { repo.liabilityTotalNow() }.getOrDefault(0)
        _assetTotalMinor.value = assets
        _liabilityTotalMinor.value = liabilities
        _netWorthMinor.value = assets - liabilities
        refreshWidget()
    }

    private fun refreshWidget() {
        runCatching { com.mochi.ledger.widget.MochiWidgetProvider.refresh(getApplication()) }
    }

    // ---------------------------------------------------------------- 记账

    /**
     * EntryScreen 的保存由 ViewModel 持有，Activity 配置变更时不会取消正在执行的数据库事务。
     * operationId 同时作为 UI 恢复令牌，重复提交同一令牌只会观察原操作。
     */
    fun submitEntryFormSave(
        operationId: String,
        draft: NewEntry,
        editingEntryId: String? = null,
        undoDraft: QuickDraft? = null,
        transfer: EntryFormTransfer? = null,
        excludeFromBudget: Boolean = false,
        attachments: List<Triple<String, String, ByteArray>> = emptyList(),
    ) {
        if (_entryFormSaveStatuses.value.containsKey(operationId)) return
        updateEntryFormSaveStatus(operationId, EntryFormSaveStatus(inProgress = true))
        viewModelScope.launch {
            val result: Result<*> = try {
                val resolvedDraft = if (transfer == null) {
                    val existingExcludeId = repo.excludeBudgetTagIdOrNull(draft.ledgerId)
                    val baseTags = if (existingExcludeId != null) {
                        draft.tagIds.filterNot { it == existingExcludeId }
                    } else {
                        draft.tagIds
                    }
                    val finalTags = if (excludeFromBudget && draft.type == EntryType.EXPENSE) {
                        val excludeId = existingExcludeId ?: repo.ensureExcludeBudgetTagId(draft.ledgerId)
                        (baseTags + excludeId).distinct()
                    } else {
                        baseTags
                    }
                    draft.copy(tagIds = finalTags)
                } else {
                    draft
                }
                val saveRes = when {
                    transfer != null -> addTransfer(
                        fromAccountId = transfer.fromAccountId,
                        toAccountId = transfer.toAccountId,
                        amountMinor = resolvedDraft.amountMinor,
                        occurredAt = resolvedDraft.occurredAt,
                        note = resolvedDraft.note,
                        feeMinor = transfer.feeMinor,
                        counterAmountMinor = resolvedDraft.counterAmountMinor,
                        counterOriginalAmountMinor = resolvedDraft.counterOriginalAmountMinor,
                        counterRateMicros = resolvedDraft.counterRateMicros,
                        forLedgerId = resolvedDraft.ledgerId,
                    )
                    editingEntryId != null -> updateEntry(editingEntryId, resolvedDraft)
                    else -> addEntry(resolvedDraft, undoDraft)
                }
                if (saveRes.isSuccess && attachments.isNotEmpty()) {
                    val savedEntryId = editingEntryId ?: (saveRes.getOrNull() as? String)
                    if (!savedEntryId.isNullOrBlank()) {
                        attachments.forEach { (fileName, mime, bytes) ->
                            repo.addAttachment(savedEntryId, fileName, mime, bytes)
                        }
                    }
                }
                saveRes
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                Result.failure<Any?>(failure)
            }
            updateEntryFormSaveStatus(
                operationId,
                EntryFormSaveStatus(
                    inProgress = false,
                    succeeded = result.isSuccess,
                    message = result.exceptionOrNull()?.message,
                ),
            )
        }
    }

    fun acknowledgeEntryFormSave(operationId: String) {
        _entryFormSaveStatuses.update { it - operationId }
    }

    private fun updateEntryFormSaveStatus(operationId: String, status: EntryFormSaveStatus) {
        _entryFormSaveStatuses.update { current ->
            val next = current + (operationId to status)
            val running = next.filterValues { it.inProgress }
            val completed = next.entries
                .filterNot { it.value.inProgress }
                .takeLast(12)
                .associate { it.toPair() }
            running + completed
        }
    }

    suspend fun addEntry(draft: NewEntry, undoDraft: QuickDraft? = null): Result<String> = runCatching {
        repo.addEntry(draft).also { id ->
            refreshNetWorth()
            if (undoDraft != null) {
                _undoPrompts.emit(
                    EntryUndoPrompt(
                        entryId = id,
                        message = "已记 ${Money.formatMinor(draft.amountMinor)}",
                        draft = undoDraft,
                    ),
                )
            } else {
                _messages.emit("已记")
            }
        }
    }.onFailure { _messages.emit(it.message ?: "记录未保存") }

    /** 撤销刚保存的一笔：删除账本行与资金流水，余额恢复。 */
    suspend fun undoEntry(prompt: EntryUndoPrompt): Result<Unit> = runCatching {
        repo.deleteEntry(prompt.entryId)
        refreshNetWorth()
        _messages.emit("已撤销")
    }.onFailure { _messages.emit(it.message ?: "撤销失败") }

    suspend fun updateEntry(entryId: String, draft: NewEntry): Result<Unit> = runCatching {
        repo.updateEntry(entryId, draft)
        refreshNetWorth()
        _messages.emit("已保存")
    }.onFailure { _messages.emit(it.message ?: "保存失败") }

    suspend fun deleteEntry(entryId: String): Result<Unit> = runCatching {
        val groupKey = repo.deleteEntry(entryId)
        refreshNetWorth()
        if (groupKey == null) {
            _messages.emit("已删除")
        } else {
            _trashUndoPrompts.emit(TrashUndoPrompt(listOf(groupKey), "已移入回收站 1 笔"))
        }
    }.onFailure { _messages.emit(it.message ?: "删除失败") }

    /** 撤销刚移入回收站的流水：逐组整组写回。单组失败不影响其余组，失败组仍留在回收站可手动恢复。 */
    suspend fun undoTrash(prompt: TrashUndoPrompt): Result<Unit> = runCatching {
        var restored = 0
        var failed = 0
        prompt.groupKeys.forEach { key ->
            runCatching { repo.restoreTrashGroup(key) }
                .onSuccess { restored++ }
                .onFailure { failed++ }
        }
        refreshNetWorth()
        if (failed == 0) {
            _messages.emit("已撤销删除")
        } else {
            _messages.emit("已恢复 $restored 组，$failed 组仍在回收站，可去回收站手动恢复")
        }
    }

    suspend fun batchSetCategory(ids: Collection<String>, categoryId: String): Result<MochiRepository.BatchOutcome> =
        runCatching { repo.batchSetCategory(ids, categoryId).also { invalidateStats() } }
            .onSuccess { _messages.emit(it.message) }
            .onFailure { _messages.emit(it.message ?: "批量改分类失败") }

    suspend fun batchDelete(ids: Collection<String>): Result<MochiRepository.BatchOutcome> =
        runCatching {
            repo.batchDelete(ids).also { refreshNetWorth() }
        }.onSuccess { outcome ->
            if (outcome.groupKeys.isEmpty()) {
                _messages.emit(outcome.message)
            } else {
                _trashUndoPrompts.emit(
                    TrashUndoPrompt(
                        groupKeys = outcome.groupKeys,
                        message = if (outcome.skipped == 0) {
                            "已移入回收站 ${outcome.changed} 笔"
                        } else {
                            "已移入回收站 ${outcome.changed} 笔 · 保留 ${outcome.skipped} 笔"
                        },
                    ),
                )
            }
        }.onFailure { _messages.emit(it.message ?: "批量删除失败") }

    suspend fun batchCorrect(
        ids: Collection<String>,
        accountId: String?,
        occurredAt: Long?,
        merchant: String?,
        note: String?,
    ): Result<MochiRepository.BatchCorrectionOutcome> = runCatching {
        repo.batchCorrect(ids, accountId, occurredAt, merchant, note).also { invalidateStats() }
    }.onSuccess {
        _messages.emit("已改 ${it.changed} 笔，跳过 ${it.skipped} 笔")
    }.onFailure { _messages.emit(it.message ?: "批量修正失败") }

    suspend fun addTransfer(
        fromAccountId: String,
        toAccountId: String,
        amountMinor: Long,
        occurredAt: Long,
        note: String,
        feeMinor: Long,
        counterAmountMinor: Long? = null,
        counterOriginalAmountMinor: Long? = null,
        counterRateMicros: Long = 1_000_000,
        forLedgerId: String? = null,
    ): Result<String> = runCatching {
        val ledgerId = forLedgerId ?: _selectedLedgerId.value ?: error("请先选择账本")
        repo.addTransfer(
            ledgerId, fromAccountId, toAccountId, amountMinor, occurredAt, note, feeMinor,
            counterAmountMinor, counterOriginalAmountMinor, counterRateMicros,
        ).also {
            refreshNetWorth()
            _messages.emit("已转账")
        }
    }.onFailure { _messages.emit(it.message ?: "转账失败") }

    suspend fun recalibrate(accountId: String, actualMinor: Long, note: String): Result<Long> = runCatching {
        repo.recalibrate(accountId, actualMinor, note).also {
            refreshNetWorth()
            _messages.emit("已生成调整记录")
        }
    }.onFailure { _messages.emit(it.message ?: "盘点失败") }

    suspend fun createAccount(name: String, type: String, subtype: String, openingMinor: Long) = runCatching {
        repo.createAccount(name, type, subtype, openingMinor).also {
            refreshNetWorth()
            _messages.emit("账户已创建")
        }
    }.onFailure { _messages.emit(it.message ?: "创建账户失败") }

    suspend fun archiveAccount(id: String) = runCatching {
        repo.archiveAccount(id).also {
            refreshNetWorth()
            _messages.emit("账户已归档")
        }
    }.onFailure { _messages.emit(it.message ?: "归档失败") }

    suspend fun renameAccount(id: String, name: String) = runCatching {
        repo.renameAccount(id, name)
        _messages.emit("账户已改名")
    }.onFailure { _messages.emit(it.message ?: "改名失败") }

    // ---------------------------------------------------------------- 统计

    suspend fun statsSnapshot(ledgerId: String?, range: StatsRange, today: LocalDate = LocalDate.now()): StatsSnapshot {
        val id = ledgerId
        val startDay = _monthStartDay.value
        val weekMonday = _weekStartMonday.value
        if (id == null) {
            val window = range.window(today, startDay, weekMonday)
            return StatsSnapshot(window, emptyList(), emptyList(), emptyList(), categories.value, null)
        }
        val window = range.window(today, startDay, weekMonday)
        val current = repo.entriesBetween(listOf(id), window.startMillis(zone), window.endExclusiveMillis(zone))
        val previous = repo.entriesBetween(listOf(id), window.previousStartMillis(zone), window.previousEndExclusiveMillis(zone))
        // current/previous 两个窗口首尾相接，直接从已取回的数据提取退款，避免第三次重复扫同一时间窗。
        val refunds = (previous.asSequence() + current.asSequence())
            .filter { it.type == EntryType.REFUND }
            .toList()
        val budgetMonth = com.mochi.ledger.domain.BillingCycle.billingMonthForWindow(window, startDay)
        val budget = try {
            budgetMonth?.let { month -> repo.monthlyBudget(id, month)?.totalMinor }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val accountNames = accounts.value.associate { it.account.id to it.account.name }
        val entryTags: Map<String, List<String>> = try {
            repo.entryTagNames(listOf(id), window.previousStartMillis(zone), window.endExclusiveMillis(zone))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyMap()
        }
        val knownExpenseIds = (current.asSequence() + previous.asSequence())
            .filter { it.type == EntryType.EXPENSE }
            .map { it.id }
            .toSet()
        return StatsSnapshot(window, current, previous, refunds, categories.value, budget, accountNames, entryTags, knownExpenseIds)
    }

    // ---------------------------------------------------------------- 标签

    suspend fun upcomingRecurring(withinDays: Int = 30): List<UpcomingBill> {
        val id = _selectedLedgerId.value ?: return emptyList()
        return runCatching { repo.upcomingRecurring(id, withinDays = withinDays) }.getOrDefault(emptyList())
    }

    suspend fun allEntries(): List<EntryEntity> {
        val id = _selectedLedgerId.value ?: return emptyList()
        return repo.entriesBetween(listOf(id), 0, Long.MAX_VALUE)
    }

    suspend fun entriesForRange(
        start: LocalDate,
        endInclusive: LocalDate,
        ledgerId: String? = _selectedLedgerId.value,
    ): List<EntryEntity> {
        val id = ledgerId ?: return emptyList()
        return repo.entriesBetween(
            listOf(id),
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    /** 手记退款时的原支出候选：当前账本最近的支出。 */
    suspend fun refundableExpenses(limit: Int = 30): List<EntryEntity> {
        val id = _selectedLedgerId.value ?: return emptyList()
        return runCatching { repo.refundableExpenses(id, limit) }.getOrDefault(emptyList())
    }

    /**
     * 记账页默认账户：先看同一分类最近用过的账户，再看全局上次账户，最后落到第一个可用资产账户。
     * 只作为建议，用户仍可选“仅记账”。
     */
    suspend fun defaultAccountFor(categoryId: String?, type: String): String? {
        val ledgerId = _selectedLedgerId.value ?: return null
        if (type == EntryType.TRANSFER) return null
        val usable = accounts.value.filter { !it.account.archived }
        val allowed = if (type == EntryType.INCOME) {
            usable.filter { it.account.type == com.mochi.ledger.data.AccountType.ASSET }
        } else {
            usable
        }
        if (allowed.isEmpty()) return null
        val recent = runCatching { repo.recentEntries(listOf(ledgerId), limit = 40) }.getOrDefault(emptyList())
        val selectedCategory = categories.value.firstOrNull { it.id == categoryId }
        val parentId = selectedCategory?.parentId
        val categoryGroup = categories.value.filter { category ->
            category.id == categoryId ||
                (parentId != null && (category.id == parentId || category.parentId == parentId)) ||
                (parentId == null && category.parentId == categoryId)
        }.mapTo(mutableSetOf()) { it.id }
        val byCategory = recent.firstOrNull {
            it.type == type && it.categoryId in categoryGroup && it.primaryAccountId != null
        }?.primaryAccountId
        val explicitDefault = _defaultAccountId.value
        val last = prefs.getString(KEY_LAST_ACCOUNT, null)
        return listOf(explicitDefault, byCategory, last).firstOrNull { candidate ->
            candidate != null && allowed.any { it.account.id == candidate }
        } ?: allowed.firstOrNull { it.account.type == com.mochi.ledger.data.AccountType.ASSET }?.account?.id
            ?: allowed.first().account.id
    }

    fun rememberLastAccount(accountId: String?) {
        if (accountId == null) return
        prefs.edit().putString(KEY_LAST_ACCOUNT, accountId).apply()
    }

    suspend fun entry(id: String): EntryEntity? = repo.entry(id)
    suspend fun loanPayments(loanId: String) = repo.loanPayments(loanId)
    suspend fun attachments(entryId: String) = repo.attachments(entryId)
    suspend fun addAttachment(entryId: String, fileName: String, mime: String, bytes: ByteArray) =
        repo.addAttachment(entryId, fileName, mime, bytes)
    suspend fun deleteAttachment(entryId: String, attachmentId: String) =
        repo.deleteAttachment(entryId, attachmentId)
    suspend fun merchantSuggestions(): List<String> =
        _selectedLedgerId.value?.let { repo.merchantSuggestions(it) }.orEmpty()

    suspend fun noteSuggestions(): List<String> =
        _selectedLedgerId.value?.let { repo.noteSuggestions(it) }.orEmpty()

    suspend fun lastEntryForMerchant(merchant: String): EntryEntity? =
        _selectedLedgerId.value?.let { repo.lastEntryForMerchant(it, merchant) }

    suspend fun recentEntriesForRecall(limit: Int = 150): List<EntryEntity> =
        _selectedLedgerId.value?.let { repo.recentEntries(listOf(it), limit) }.orEmpty()

    suspend fun refundCandidates(amountMinor: Long, occurredAt: Long): List<EntryEntity> =
        _selectedLedgerId.value?.let { repo.refundCandidates(it, amountMinor, occurredAt) }.orEmpty()

    suspend fun trashEntries() = repo.trashEntries()
    suspend fun restoreTrash(trashId: String): Result<String> = runCatching {
        repo.restoreTrash(trashId).also {
            refreshNetWorth()
            _messages.emit("已恢复流水")
        }
    }.onFailure { _messages.emit(it.message ?: "恢复失败") }

    suspend fun purgeTrash(trashId: String): Result<Unit> = runCatching {
        repo.purgeTrash(trashId)
        _messages.emit("已彻底删除")
    }.onFailure { _messages.emit(it.message ?: "删除失败") }

    suspend fun operationLog(limit: Int = 50) = repo.recentOperations(limit)
    suspend fun invariantIssues() = repo.invariantIssues()

    suspend fun createInstallmentPlan(
        mode: String,
        title: String,
        totalMinor: Long,
        periods: Int,
        feeMinor: Long,
        startDate: Long,
        accountId: String? = null,
        creditAccountId: String? = null,
        categoryId: String? = null,
    ): Result<Unit> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.createInstallmentPlan(
            ledgerId, mode, title, totalMinor, periods, feeMinor, startDate,
            accountId, creditAccountId, categoryId,
        )
        _messages.emit("分期计划已创建")
    }.onFailure { _messages.emit(it.message ?: "创建分期失败") }

    suspend fun payInstallmentItem(planId: String, itemId: String): Result<String?> = runCatching {
        repo.payInstallmentItem(planId, itemId).also { refreshNetWorth() }
    }.onSuccess { _messages.emit(if (it == null) "请先为计划选择还款账户" else "本期已入账") }
        .onFailure { _messages.emit(it.message ?: "分期入账失败") }

    suspend fun installmentPlans(): List<com.mochi.ledger.data.InstallmentPlanEntity> =
        _selectedLedgerId.value?.let { repo.installmentPlans(it) }.orEmpty()
    suspend fun installmentItems(planId: String) = repo.installmentItems(planId)

    suspend fun setInstallmentStatus(planId: String, status: String): Result<Unit> = runCatching {
        repo.setInstallmentStatus(planId, status)
    }.onSuccess { _messages.emit("分期状态已更新") }
        .onFailure { _messages.emit(it.message ?: "更新失败") }

    suspend fun updateAccountPreferences(
        id: String,
        hidden: Boolean,
        includeInNetWorth: Boolean,
        statementDay: Int,
        dueDay: Int,
    ): Result<Unit> = runCatching {
        repo.updateAccountPreferences(id, hidden, includeInNetWorth, statementDay, dueDay)
        refreshNetWorth()
        _messages.emit("账户设置已保存")
    }.onFailure { _messages.emit(it.message ?: "保存账户设置失败") }

    suspend fun moveAccount(id: String, delta: Int): Result<Unit> = runCatching {
        repo.moveAccount(id, delta)
    }.onFailure { _messages.emit(it.message ?: "排序失败") }

    suspend fun creditCardCycle(accountId: String) = repo.creditCardCycle(accountId)
    suspend fun reconcileAccount(accountId: String, date: LocalDate) = repo.reconcileAccount(accountId, date)
    suspend fun dailyBalances(accountId: String, days: Int = 30) = repo.dailyBalances(accountId, days)
    suspend fun netWorthHistory(days: Int = 30) = repo.netWorthHistory(days)

    suspend fun linkedEntries(id: String): List<EntryEntity> = repo.linkedEntries(id)

    suspend fun createReimbursement(
        originalEntryId: String,
        title: String,
        amountMinor: Long,
        targetAccountId: String? = null,
    ): Result<String> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.createReimbursement(ledgerId, originalEntryId, title, amountMinor, targetAccountId).id
    }.onSuccess { _messages.emit("报销已挂账，等待到账") }
        .onFailure { _messages.emit(it.message ?: "创建报销失败") }

    suspend fun receiveReimbursement(claimId: String, amountMinor: Long, accountId: String): Result<String> =
        runCatching {
            repo.receiveReimbursement(claimId, amountMinor, accountId).also { refreshNetWorth() }
        }.onSuccess { _messages.emit("报销已入账") }
            .onFailure { _messages.emit(it.message ?: "登记到账失败") }

    suspend fun reimbursements(): List<com.mochi.ledger.data.ReimbursementEntity> {
        val ledgerId = _selectedLedgerId.value ?: return emptyList()
        return runCatching { repo.observeReimbursements(ledgerId).first() }.getOrDefault(emptyList())
    }

    suspend fun tagsNow(): List<TagEntity> = _selectedLedgerId.value?.let { repo.tagsNow(it) }.orEmpty()

    suspend fun createTag(name: String): Result<TagEntity> = runCatching {
        val ledgerId = _selectedLedgerId.value ?: error("请先选择账本")
        repo.createTag(ledgerId, name)
    }.onSuccess { invalidateStats() }
        .onFailure { _messages.emit(it.message ?: "创建标签失败") }

    suspend fun renameTag(id: String, name: String): Result<Unit> = runCatching {
        repo.renameTag(id, name)
        invalidateStats()
        _messages.emit("标签已改名")
    }.onFailure { _messages.emit(it.message ?: "改名失败") }

    suspend fun mergeTag(sourceId: String, targetId: String): Result<Int> = runCatching {
        repo.mergeTag(sourceId, targetId)
    }.onSuccess { invalidateStats(); _messages.emit("已合并 ${it} 笔流水") }
        .onFailure { _messages.emit(it.message ?: "合并失败") }

    suspend fun reorderTag(id: String, delta: Int): Result<Unit> = runCatching {
        repo.reorderTag(id, delta)
    }.onFailure { _messages.emit(it.message ?: "排序失败") }

    suspend fun deleteTag(id: String): Result<Unit> = runCatching {
        repo.deleteTag(id)
        invalidateStats()
        _messages.emit("标签已删除")
    }.onFailure { _messages.emit(it.message ?: "删除标签失败") }

    suspend fun changeTags(
        entryIds: Collection<String>,
        tagIds: Collection<String>,
        add: Boolean,
    ): Result<Unit> = runCatching {
        repo.changeTagsForEntries(entryIds, tagIds, add)
        invalidateStats()
        _messages.emit(if (add) "已给 ${entryIds.size} 笔流水加标签" else "已移除标签")
    }.onFailure { _messages.emit(it.message ?: "批量标签操作失败") }

    suspend fun entryTagIds(entryId: String): List<String> = repo.entryTagIds(entryId)

    // ---------------------------------------------------------------- 设置

    fun setThemeMode(mode: Int) {
        _themeMode.value = mode
        prefs.edit().putInt(KEY_THEME_MODE, mode).apply()
    }

    fun setShowDecimals(show: Boolean) {
        _showDecimals.value = show
        com.mochi.ledger.domain.DisplayStyle.showDecimals = show
        prefs.edit().putBoolean(KEY_AMOUNT_DECIMALS, show).apply()
    }

    fun setIsoDates(iso: Boolean) {
        _isoDates.value = iso
        com.mochi.ledger.domain.DisplayStyle.isoDates = iso
        prefs.edit().putBoolean(KEY_ISO_DATES, iso).apply()
    }

    fun setMaskAmounts(mask: Boolean) {
        _maskAmounts.value = mask
        com.mochi.ledger.domain.DisplayStyle.maskAmounts = mask
        prefs.edit().putBoolean(KEY_MASK_AMOUNTS, mask).apply()
        refreshWidget()
    }

    fun setAppLock(enabled: Boolean) {
        _appLock.value = enabled
        // 关闭时视为本会话已放行；重新开启必须立刻回到锁定态，
        // 否则“关一次再开”会留下永久解锁的旁路。设置页保存 PIN 后会显式解锁本会话。
        _sessionUnlocked.value = !enabled
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply()
        refreshWidget()
    }

    fun setMonthStartDay(day: Int) {
        val oldStart = _monthStartDay.value
        val clamped = day.coerceIn(1, 28)
        val today = LocalDate.now()
        val wasCurrent = _month.value == com.mochi.ledger.domain.BillingCycle.currentBillingMonth(today, oldStart)
        _monthStartDay.value = clamped
        prefs.edit().putInt(KEY_MONTH_START_DAY, clamped).apply()
        if (wasCurrent) {
            _month.value = com.mochi.ledger.domain.BillingCycle.currentBillingMonth(today, clamped)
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

    /** 解锁只对当前进程生效；后台超时或进程重建后由 UI 重新要求 PIN。 */
    fun unlockSession() {
        _sessionUnlocked.value = true
    }

    fun lockSession() {
        _sessionUnlocked.value = false
    }

    /** 备份恢复后立即应用主题、金额、日期与遮罩，无需重启。 */
    fun reloadPreferences() {
        _themeMode.value = prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM)
        _showDecimals.value = prefs.getBoolean(KEY_AMOUNT_DECIMALS, true)
        _isoDates.value = prefs.getBoolean(KEY_ISO_DATES, false)
        _maskAmounts.value = prefs.getBoolean(KEY_MASK_AMOUNTS, false)
        _appLock.value = prefs.getBoolean(KEY_APP_LOCK, false)
        _monthStartDay.value = prefs.getInt(KEY_MONTH_START_DAY, 1).coerceIn(1, 28)
        _weekStartMonday.value = prefs.getBoolean(KEY_WEEK_START_MONDAY, true)
        _defaultAccountId.value = prefs.getString(KEY_DEFAULT_ACCOUNT_ID, null)
        _continuousEntry.value = prefs.getBoolean(KEY_CONTINUOUS_ENTRY, false)
        com.mochi.ledger.domain.DisplayStyle.showDecimals = _showDecimals.value
        com.mochi.ledger.domain.DisplayStyle.isoDates = _isoDates.value
        com.mochi.ledger.domain.DisplayStyle.maskAmounts = _maskAmounts.value
    }

    suspend fun ledgerOverviewStats(
        ledgerId: String? = _selectedLedgerId.value,
        today: LocalDate = LocalDate.now(),
    ): LedgerOverviewStats {
        val id = ledgerId ?: return LedgerOverviewStats()
        val entries = runCatching { repo.entriesBetween(listOf(id), 0L, Long.MAX_VALUE) }.getOrDefault(emptyList())
        if (entries.isEmpty()) return LedgerOverviewStats()
        val dates = entries.mapTo(HashSet()) { dateOf(it.occurredAt) }
        var cursor = if (today in dates) today else today.minusDays(1)
        var streak = 0
        while (cursor in dates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return LedgerOverviewStats(
            entryCount = entries.size,
            activeDays = dates.size,
            streakDays = streak,
        )
    }

    fun notify(message: String) {
        viewModelScope.launch { _messages.emit(message) }
    }

    fun money(minor: Long): String = Money.formatMinor(minor)

    fun dayStart(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun elapsedDaysInMonth(month: YearMonth, today: LocalDate = LocalDate.now()): Int {
        val (start, endInclusive) = com.mochi.ledger.domain.BillingCycle.monthRange(month, _monthStartDay.value)
        val end = when {
            !today.isBefore(start) && !today.isAfter(endInclusive) -> today
            today.isAfter(endInclusive) -> endInclusive
            else -> start
        }
        return ChronoUnit.DAYS.between(start, end).toInt() + 1
    }

    /** 年度热力图：当前账本某一年全部流水。 */
    suspend fun entriesForYear(year: Int, ledgerId: String? = _selectedLedgerId.value): List<EntryEntity> {
        ledgerId ?: return emptyList()
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return repo.entriesBetween(listOf(ledgerId), start, end)
    }

    /** 首页「这周的开销」：按设置的每周起始日算到今天，只算普通支出。 */
    suspend fun weekExpense(today: LocalDate = LocalDate.now()): Long {
        val ledgerId = _selectedLedgerId.value ?: return 0L
        val firstDow = if (_weekStartMonday.value) java.time.DayOfWeek.MONDAY else java.time.DayOfWeek.SUNDAY
        val start = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(firstDow))
            .atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return repo.entriesBetween(listOf(ledgerId), start, end)
            .filter { it.type == EntryType.EXPENSE }
            .sumOf { it.amountMinor }
    }

    companion object {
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
