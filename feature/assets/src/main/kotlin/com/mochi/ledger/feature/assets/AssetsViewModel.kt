package com.mochi.ledger.feature.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountMovementEntity
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.InstallmentItemEntity
import com.mochi.ledger.data.InstallmentPlanEntity
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.domain.AccountMath
import com.mochi.ledger.domain.suspendRunCatching
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

private data class AssetsTotals(
    val accounts: List<AccountWithBalance>,
    val assetTotalMinor: Long,
    val liabilityTotalMinor: Long,
    val netWorthMinor: Long,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AssetsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val entryRepository: EntryRepository,
    private val planningRepository: PlanningRepository,
    private val sessionState: MochiSessionState,
) : ViewModel() {
    private val zone = ZoneId.systemDefault()

    private val loansFlow = sessionState.selectedLedgerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else planningRepository.observeLoans(id)
    }

    private val accountsWithTotalsFlow = combine(
        accountRepository.observeAccounts(),
        sessionState.statsRevision,
    ) { accounts, _ ->
        val assets = suspendRunCatching { accountRepository.assetTotalNow() }.getOrDefault(0L)
        val liabilities = suspendRunCatching { accountRepository.liabilityTotalNow() }.getOrDefault(0L)
        AssetsTotals(
            accounts = accounts,
            assetTotalMinor = assets,
            liabilityTotalMinor = liabilities,
            netWorthMinor = AccountMath.netWorth(assets, liabilities),
        )
    }

    val uiState: StateFlow<AssetsUiState> = combine(
        sessionState.selectedLedgerId,
        accountsWithTotalsFlow,
        loansFlow,
        sessionState.statsRevision,
        sessionState.maskAmounts,
    ) { ledgerId, totals, loans, statsRevision, maskAmounts ->
        AssetsUiState(
            selectedLedgerId = ledgerId,
            accounts = totals.accounts,
            loans = loans,
            assetTotalMinor = totals.assetTotalMinor,
            liabilityTotalMinor = totals.liabilityTotalMinor,
            netWorthMinor = totals.netWorthMinor,
            statsRevision = statsRevision,
            maskAmounts = maskAmounts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AssetsUiState(
            selectedLedgerId = sessionState.selectedLedgerId.value,
            statsRevision = sessionState.statsRevision.value,
            maskAmounts = sessionState.maskAmounts.value,
        ),
    )

    fun setMaskAmounts(mask: Boolean) = sessionState.setMaskAmounts(mask)

    suspend fun netWorthHistory(days: Int = 30): List<Pair<LocalDate, Long>> =
        accountRepository.netWorthHistory(days)

    suspend fun creditCardCycle(accountId: String): MochiRepository.CreditCardCycle? =
        accountRepository.creditCardCycle(accountId)

    suspend fun installmentPlans(): List<InstallmentPlanEntity> =
        sessionState.selectedLedgerId.value?.let { accountRepository.installmentPlans(it) }.orEmpty()

    suspend fun installmentItems(planId: String): List<InstallmentItemEntity> =
        accountRepository.installmentItems(planId)

    suspend fun entriesForRange(
        start: LocalDate,
        endInclusive: LocalDate,
        ledgerId: String? = sessionState.selectedLedgerId.value,
    ): List<EntryEntity> {
        val id = ledgerId ?: return emptyList()
        return entryRepository.entriesBetween(
            listOf(id),
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    suspend fun accountMovements(id: String, limit: Int = 100, offset: Int = 0): List<AccountMovementEntity> =
        accountRepository.accountMovements(id, limit, offset)

    suspend fun accountAdjustments(id: String): List<AccountMovementEntity> =
        accountRepository.accountAdjustments(id)

    suspend fun dailyBalances(accountId: String, days: Int = 30): List<Pair<LocalDate, Long>> =
        accountRepository.dailyBalances(accountId, days)

    suspend fun reconcileAccount(accountId: String, date: LocalDate): MochiRepository.AccountReconciliation? =
        accountRepository.reconcileAccount(accountId, date)

    suspend fun recalibrate(accountId: String, actualMinor: Long, note: String): Result<Long> =
        suspendRunCatching {
            accountRepository.recalibrate(accountId, actualMinor, note).also {
                sessionState.notifyDataMutated()
                sessionState.emitMessage("已生成调整记录")
            }
        }.onFailure { sessionState.emitMessage(it.message ?: "盘点失败") }

    suspend fun createAccount(
        name: String,
        type: String,
        subtype: String,
        openingMinor: Long,
    ): Result<AccountEntity> = suspendRunCatching {
        accountRepository.createAccount(name, type, subtype, openingMinor).also {
            sessionState.notifyDataMutated()
            sessionState.emitMessage("账户已创建")
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "创建账户失败") }

    suspend fun archiveAccount(id: String): Result<Unit> = suspendRunCatching {
        accountRepository.archiveAccount(id).also {
            sessionState.notifyDataMutated()
            sessionState.emitMessage("账户已归档")
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "归档失败") }

    suspend fun renameAccount(id: String, name: String): Result<Unit> = suspendRunCatching {
        accountRepository.renameAccount(id, name)
        sessionState.emitMessage("账户已改名")
    }.onFailure { sessionState.emitMessage(it.message ?: "改名失败") }

    suspend fun updateAccountPreferences(
        id: String,
        hidden: Boolean,
        includeInNetWorth: Boolean,
        statementDay: Int,
        dueDay: Int,
    ): Result<Unit> = suspendRunCatching {
        accountRepository.updateAccountPreferences(id, hidden, includeInNetWorth, statementDay, dueDay)
        sessionState.notifyDataMutated()
        sessionState.emitMessage("账户设置已保存")
    }.onFailure { sessionState.emitMessage(it.message ?: "保存账户设置失败") }

    suspend fun moveAccount(id: String, delta: Int): Result<Unit> = suspendRunCatching {
        accountRepository.moveAccount(id, delta)
    }.onFailure { sessionState.emitMessage(it.message ?: "排序失败") }

    suspend fun addTransfer(
        fromAccountId: String,
        toAccountId: String,
        amountMinor: Long,
        occurredAt: Long,
        note: String,
        feeMinor: Long,
    ): Result<String> = suspendRunCatching {
        val ledgerId = sessionState.selectedLedgerId.value ?: error("请先选择账本")
        entryRepository.addTransfer(ledgerId, fromAccountId, toAccountId, amountMinor, occurredAt, note, feeMinor).also {
            sessionState.notifyDataMutated()
            sessionState.emitMessage("已转账")
        }
    }.onFailure { sessionState.emitMessage(it.message ?: "转账失败") }
}
