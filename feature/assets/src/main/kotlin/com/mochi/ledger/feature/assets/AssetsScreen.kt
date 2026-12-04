package com.mochi.ledger.feature.assets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CreditLimitStore
import com.mochi.ledger.data.InstallmentPlanEntity
import com.mochi.ledger.data.LoanStatus
import com.mochi.ledger.data.LoanWithPaid
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.InfoIconButton
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.mochiPageMotion
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private data class AssetsOverviewModel(
    val accounts: List<AccountWithBalance>,
    val netWorth: Long,
    val liabilities: Long,
    val maskAmounts: Boolean,
    val netWorthTrend: List<Pair<LocalDate, Long>>,
    val selectedTrendDate: LocalDate,
    val hideZeroBalance: Boolean,
    val installmentRemainingMinor: Long,
    val activeInstallmentCount: Int,
    val receivableMinor: Long,
    val payableMinor: Long,
    val creditCycles: Map<String, MochiRepository.CreditCardCycle>,
    val creditLimits: Map<String, Long>,
    val defaultRepayFromId: String?,
)

private data class AssetsOverviewActions(
    val onToggleMask: () -> Unit,
    val onToggleHideZero: () -> Unit,
    val onSelectTrendDate: (LocalDate) -> Unit,
    val onAddAccount: (AddAccountLaunch) -> Unit,
    val onTransfer: () -> Unit,
    val onRepay: (AccountWithBalance) -> Unit,
    val onOpenAccount: (AccountWithBalance) -> Unit,
)

private data class CreditHubModel(
    val liabilityRows: List<AccountWithBalance>,
    val creditDebtMinor: Long,
    val installmentRemainingMinor: Long,
    val activeInstallmentCount: Int,
    val receivableMinor: Long,
    val payableMinor: Long,
    val creditCycles: Map<String, MochiRepository.CreditCardCycle> = emptyMap(),
    val creditLimits: Map<String, Long> = emptyMap(),
)

private data class CreditHubActions(
    val onOpenAccount: (AccountWithBalance) -> Unit,
    val onRepay: (AccountWithBalance) -> Unit,
    val onAddCredit: () -> Unit,
    val onOpenInstallments: () -> Unit,
    val onOpenLoans: () -> Unit,
    val onOpenSavings: () -> Unit,
)

private data class LiquidAssetBuckets(
    val walletAndCash: List<AccountWithBalance>,
    val bank: List<AccountWithBalance>,
    val invest: List<AccountWithBalance>,
    val other: List<AccountWithBalance>,
    val investConfiguredEmpty: Boolean,
) {
    val allEmpty: Boolean
        get() = walletAndCash.isEmpty() && bank.isEmpty() && invest.isEmpty() && other.isEmpty()
}

@Composable
fun AssetsRoute(
    callbacks: AssetsCallbacks = AssetsCallbacks(),
    backEnabled: Boolean = true,
    viewModel: AssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AssetsScreen(
        state = state,
        viewModel = viewModel,
        callbacks = callbacks,
        backEnabled = backEnabled,
    )
}

@Composable
fun AssetsScreen(
    state: AssetsUiState,
    viewModel: AssetsViewModel,
    callbacks: AssetsCallbacks = AssetsCallbacks(),
    backEnabled: Boolean = true,
) {
    val tones = LocalTones.current
    val accounts = state.accounts
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var addLaunch by remember { mutableStateOf<AddAccountLaunch?>(null) }
    var transferLaunch by remember { mutableStateOf<TransferLaunch?>(null) }
    var hideZeroBalance by rememberSaveable { mutableStateOf(false) }
    var installmentPlans by remember { mutableStateOf<List<InstallmentPlanEntity>>(emptyList()) }
    var installmentRemainingMinor by remember { mutableStateOf(0L) }
    var netWorthTrend by remember { mutableStateOf<List<Pair<LocalDate, Long>>>(emptyList()) }
    var selectedTrendDate by remember { mutableStateOf(LocalDate.now()) }
    var creditCycles by remember { mutableStateOf<Map<String, MochiRepository.CreditCardCycle>>(emptyMap()) }
    var creditLimits by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }

    AssetsDataSyncEffects(
        accounts = accounts,
        netWorth = state.netWorthMinor,
        statsRevision = state.statsRevision,
        detailId = detailId,
        viewModel = viewModel,
        onTrend = { netWorthTrend = it },
        onLimitsAndCycles = { limits, cycles ->
            creditLimits = limits
            creditCycles = cycles
        },
        onInstallments = { plans, remaining ->
            installmentPlans = plans
            installmentRemainingMinor = remaining
        },
    )

    val (receivableMinor, payableMinor) = remember(state.loans) { computeLoanSummary(state.loans) }
    val assetRows = remember(accounts) { accounts.filter { it.account.type == AccountType.ASSET } }
    val defaultRepayFromId = assetRows.firstOrNull { it.balanceMinor > 0L }?.account?.id
        ?: assetRows.firstOrNull()?.account?.id

    fun openRepay(target: AccountWithBalance) {
        transferLaunch = TransferLaunch(
            title = "还${target.account.name}",
            fromId = defaultRepayFromId,
            toId = target.account.id,
            amountMinor = target.balanceMinor.takeIf { it > 0L },
        )
    }

    BackHandler(enabled = backEnabled && detailId != null) { detailId = null }
    val detail = detailId?.let { id -> accounts.firstOrNull { it.account.id == id } }
    Box(
        Modifier.fillMaxSize()
            .mochiPageMotion(
                destination = detail?.account?.id,
                horizontal = if (detail != null) 12.dp else (-8).dp,
                vertical = 0.dp,
            )
            .background(tones.paper),
    ) {
        if (detail != null) {
            AccountDetail(
                viewModel = viewModel,
                ledgerId = state.selectedLedgerId,
                row = detail,
                onBack = { detailId = null },
                onTransfer = { transferLaunch = TransferLaunch() },
                onRepay = { openRepay(detail) },
                onOpenDetail = callbacks.onOpenDetail,
            )
        } else {
            AssetsOverviewList(
                model = AssetsOverviewModel(
                    accounts = accounts,
                    netWorth = state.netWorthMinor,
                    liabilities = state.liabilityTotalMinor,
                    maskAmounts = state.maskAmounts,
                    netWorthTrend = netWorthTrend,
                    selectedTrendDate = selectedTrendDate,
                    hideZeroBalance = hideZeroBalance,
                    installmentRemainingMinor = installmentRemainingMinor,
                    activeInstallmentCount = installmentPlans.count { it.status == "active" },
                    receivableMinor = receivableMinor,
                    payableMinor = payableMinor,
                    creditCycles = creditCycles,
                    creditLimits = creditLimits,
                    defaultRepayFromId = defaultRepayFromId,
                ),
                actions = AssetsOverviewActions(
                    onToggleMask = { viewModel.setMaskAmounts(!state.maskAmounts) },
                    onToggleHideZero = { hideZeroBalance = !hideZeroBalance },
                    onSelectTrendDate = { selectedTrendDate = it },
                    onAddAccount = { addLaunch = it },
                    onTransfer = { transferLaunch = TransferLaunch() },
                    onRepay = ::openRepay,
                    onOpenAccount = { detailId = it.account.id },
                ),
                callbacks = callbacks,
            )
        }
    }
    AssetsScreenDialogs(
        viewModel = viewModel,
        accounts = accounts,
        addLaunch = addLaunch,
        transferLaunch = transferLaunch,
        onDismissAdd = { addLaunch = null },
        onDismissTransfer = { transferLaunch = null },
    )
}

private fun computeLoanSummary(loans: List<LoanWithPaid>): Pair<Long, Long> {
    val receivable = loans.asSequence()
        .filter { it.loan.direction == "lend" && it.loan.status != LoanStatus.CLOSED }
        .sumOf { (it.loan.principalMinor - it.paidMinor).coerceAtLeast(0) }
    val payable = loans.asSequence()
        .filter { it.loan.direction == "borrow" && it.loan.status != LoanStatus.CLOSED }
        .sumOf { (it.loan.principalMinor - it.paidMinor).coerceAtLeast(0) }
    return receivable to payable
}

@Composable
private fun AssetsDataSyncEffects(
    accounts: List<AccountWithBalance>,
    netWorth: Long,
    statsRevision: Int,
    detailId: String?,
    viewModel: AssetsViewModel,
    onTrend: (List<Pair<LocalDate, Long>>) -> Unit,
    onLimitsAndCycles: (Map<String, Long>, Map<String, MochiRepository.CreditCardCycle>) -> Unit,
    onInstallments: (List<InstallmentPlanEntity>, Long) -> Unit,
) {
    val ctx = LocalContext.current
    LaunchedEffect(accounts, netWorth, statsRevision, detailId) {
        onTrend(runCatching { viewModel.netWorthHistory(30) }.getOrDefault(emptyList()))
        val limits = CreditLimitStore.all(ctx)
        val cycles = mutableMapOf<String, MochiRepository.CreditCardCycle>()
        accounts.filter {
            it.account.type == AccountType.LIABILITY &&
                it.account.subtype == AccountType.CREDIT &&
                it.account.statementDay > 0
        }.forEach { acc ->
            runCatching { viewModel.creditCardCycle(acc.account.id) }.getOrNull()?.let { cycles[acc.account.id] = it }
        }
        onLimitsAndCycles(limits, cycles)
    }

    LaunchedEffect(statsRevision, detailId) {
        val plans = runCatching { viewModel.installmentPlans() }.getOrDefault(emptyList())
        val nowMillis = System.currentTimeMillis()
        var rem = 0L
        plans.filter { it.status == "active" }.forEach { plan ->
            val items = runCatching { viewModel.installmentItems(plan.id) }.getOrDefault(emptyList())
            val unpaid = items.filter { it.occurredAt > nowMillis || it.entryId == null }
            rem += unpaid.sumOf { it.amountMinor }
        }
        onInstallments(plans, rem)
    }
}

@Composable
private fun AssetsScreenDialogs(
    viewModel: AssetsViewModel,
    accounts: List<AccountWithBalance>,
    addLaunch: AddAccountLaunch?,
    transferLaunch: TransferLaunch?,
    onDismissAdd: () -> Unit,
    onDismissTransfer: () -> Unit,
) {
    addLaunch?.let { preset ->
        AddAccountDialog(
            launch = preset,
            onCreateAccount = { name, type, subtype, openingMinor, sDay, dDay ->
                viewModel.createAccount(name, type, subtype, openingMinor).onSuccess { created ->
                    if (type == AccountType.LIABILITY && (sDay > 0 || dDay > 0)) {
                        viewModel.updateAccountPreferences(created.id, false, true, sDay, dDay)
                    }
                }
            },
            onDismiss = onDismissAdd,
        )
    }
    transferLaunch?.let { launch ->
        TransferDialog(
            accounts = accounts,
            launch = launch,
            onAddTransfer = { fromId, toId, amountMinor, occurredAt, note, feeMinor ->
                viewModel.addTransfer(fromId, toId, amountMinor, occurredAt, note, feeMinor)
            },
            onDismiss = onDismissTransfer,
        )
    }
}

@Composable
private fun AssetsOverviewList(
    model: AssetsOverviewModel,
    actions: AssetsOverviewActions,
    callbacks: AssetsCallbacks,
) {
    val tones = LocalTones.current
    val accountListState = rememberLazyListState()
    val countedAssets = model.accounts.filter {
        !it.account.archived && it.account.includeInNetWorth && it.account.type == AccountType.ASSET
    }
    val positiveAssetMinor = countedAssets.filter { it.balanceMinor > 0L }.sumOf { it.balanceMinor }
    val negativeAssetAbsMinor = countedAssets.filter { it.balanceMinor < 0L }.sumOf { -it.balanceMinor }
    val totalDebtAndOverdraft = model.liabilities + negativeAssetAbsMinor
    val assetRows = model.accounts.filter { it.account.type == AccountType.ASSET }
    val liabilityRows = model.accounts.filter { it.account.type == AccountType.LIABILITY }
    val negativeAssetCount = assetRows.count { it.balanceMinor < 0L }

    LazyColumn(
        state = accountListState,
        modifier = Modifier.fillMaxSize().background(tones.paper),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 92.dp),
    ) {
        item(key = "head") {
            AssetsHeaderRow(
                maskAmounts = model.maskAmounts,
                onToggleMask = actions.onToggleMask,
                onAddAccount = { actions.onAddAccount(AddAccountLaunch()) },
            )
        }
        item(key = "hero") {
            AssetsHeroCard(
                netWorth = model.netWorth,
                positiveAssetMinor = positiveAssetMinor,
                totalDebtAndOverdraft = totalDebtAndOverdraft,
                negativeAssetCount = negativeAssetCount,
                hasAccounts = model.accounts.isNotEmpty(),
                canTransfer = model.accounts.size >= 2,
                primaryDebtor = liabilityRows.firstOrNull { it.balanceMinor > 0L }?.takeIf { model.defaultRepayFromId != null },
                onTransfer = actions.onTransfer,
                onRepay = actions.onRepay,
            )
        }
        if (model.accounts.isEmpty()) {
            item(key = "empty") {
                Spacer(Modifier.height(14.dp))
                EmptyState(
                    symbol = "≈",
                    title = "还没有资产账户",
                    body = "先建一个微信、银行卡或现金账户",
                    actionLabel = "新增账户",
                    onAction = { actions.onAddAccount(AddAccountLaunch()) },
                )
            }
        } else {
            if (model.netWorthTrend.isNotEmpty()) {
                item(key = "netWorthTrend") {
                    NetWorthTrendCard(model.netWorthTrend, model.selectedTrendDate, model.maskAmounts, actions.onSelectTrendDate)
                }
            }
            item(key = "liquidAssets") {
                LiquidAssetsSection(
                    assetRows = assetRows,
                    hideZeroBalance = model.hideZeroBalance,
                    onToggleHideZero = actions.onToggleHideZero,
                    onAddAccount = actions.onAddAccount,
                    onSelectAccount = actions.onOpenAccount,
                )
            }
            item(key = "creditDebtHub") {
                SectionHead(
                    title = "负债与信用",
                    actionLabel = "＋ 信用账户",
                    onAction = { actions.onAddAccount(AddAccountLaunch(AccountType.LIABILITY, AccountType.CREDIT, "信用卡")) },
                )
                CreditAndDebtHubCard(
                    model = CreditHubModel(
                        liabilityRows = liabilityRows,
                        creditDebtMinor = model.liabilities,
                        installmentRemainingMinor = model.installmentRemainingMinor,
                        activeInstallmentCount = model.activeInstallmentCount,
                        receivableMinor = model.receivableMinor,
                        payableMinor = model.payableMinor,
                        creditCycles = model.creditCycles,
                        creditLimits = model.creditLimits,
                    ),
                    actions = CreditHubActions(
                        onOpenAccount = actions.onOpenAccount,
                        onRepay = actions.onRepay,
                        onAddCredit = {
                            actions.onAddAccount(AddAccountLaunch(AccountType.LIABILITY, AccountType.CREDIT, "信用卡"))
                        },
                        onOpenInstallments = callbacks.onOpenInstallments,
                        onOpenLoans = callbacks.onOpenLoans,
                        onOpenSavings = callbacks.onOpenSavings,
                    ),
                )
            }
            item(key = "structure") {
                Spacer(Modifier.height(14.dp))
                AssetStructureCard(model.accounts)
            }
            item(key = "note") {
                Text(
                    "账户余额由期初余额与资金流水汇总计算。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun AssetsHeaderRow(
    maskAmounts: Boolean,
    onToggleMask: () -> Unit,
    onAddAccount: () -> Unit,
) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("资产", style = MochiType.title, color = tones.ink, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleMask)
                .semantics { contentDescription = if (maskAmounts) "显示金额" else "隐藏金额" },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                key = if (maskAmounts) "eye-off" else "eye",
                tint = if (maskAmounts) tones.pine else tones.inkSoft,
                modifier = Modifier.size(18.dp),
                strokeWidthDp = 1.75f,
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            "＋ 新建",
            style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
            color = tones.pine,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onAddAccount)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetsHeroCard(
    netWorth: Long,
    positiveAssetMinor: Long,
    totalDebtAndOverdraft: Long,
    negativeAssetCount: Int,
    hasAccounts: Boolean,
    canTransfer: Boolean,
    primaryDebtor: AccountWithBalance?,
    onTransfer: () -> Unit,
    onRepay: (AccountWithBalance) -> Unit,
) {
    val tones = LocalTones.current
    Spacer(Modifier.height(10.dp))
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("账户净额", style = MochiType.small.copy(fontSize = 12.5.sp), color = tones.muted)
            Spacer(Modifier.width(4.dp))
            InfoIconButton(
                title = "口径说明",
                message = "账户净额 = 正余额资产 −（信用负债 + 负余额透支）。借出待收与借入待还单列，不重复计入账户净额。",
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            Money.formatMinor(netWorth),
            style = MochiType.heroMoney.copy(fontSize = 38.sp),
            color = if (netWorth < 0L) tones.coral else tones.ink,
            maxLines = 1,
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = tones.line.copy(alpha = 0.7f))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AssetHeroCell("总资产", Money.formatMinor(positiveAssetMinor), tones.pine, Modifier.weight(1f))
            Box(Modifier.width(1.dp).height(26.dp).background(tones.line))
            AssetHeroCell(
                "总负债",
                Money.formatMinor(totalDebtAndOverdraft),
                if (totalDebtAndOverdraft > 0L) tones.coral else tones.ink,
                Modifier.weight(1f).padding(start = 12.dp),
            )
        }
        if (negativeAssetCount > 0) {
            Text(
                "含 $negativeAssetCount 个负余额账户",
                style = MochiType.small.copy(fontSize = 11.sp),
                color = tones.coral,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (hasAccounts && (canTransfer || primaryDebtor != null)) {
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (canTransfer) MochiButton("账户转账", onTransfer, Modifier.heightIn(min = 42.dp))
                if (primaryDebtor != null) {
                    MochiButton("还信用卡", { onRepay(primaryDebtor) }, Modifier.heightIn(min = 42.dp), primary = false)
                }
            }
        }
    }
}

@Composable
private fun NetWorthTrendCard(
    netWorthTrend: List<Pair<LocalDate, Long>>,
    selectedTrendDate: LocalDate,
    maskAmounts: Boolean,
    onSelectTrendDate: (LocalDate) -> Unit,
) {
    val tones = LocalTones.current
    Spacer(Modifier.height(10.dp))
    MochiCard {
        val delta30 = netWorthTrend.last().second - netWorthTrend.first().second
        val activePoint = netWorthTrend.firstOrNull { it.first == selectedTrendDate } ?: netWorthTrend.last()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("净资产近 30 天趋势", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            if (!maskAmounts) {
                Text(
                    (if (delta30 >= 0L) "+" else "-") + Money.formatMinor(abs(delta30)),
                    style = MochiType.small.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                    color = if (delta30 >= 0L) tones.sage else tones.coral,
                )
            }
        }
        Text(
            "${activePoint.first.monthValue}月${activePoint.first.dayOfMonth}日 · ${Money.formatMinor(activePoint.second)}",
            style = MochiType.note,
            color = tones.muted,
            modifier = Modifier.padding(top = 3.dp),
        )
        if (!maskAmounts) {
            BalanceTrend(netWorthTrend, isLiability = false, selectedDate = activePoint.first, onSelectDay = onSelectTrendDate)
        } else {
            Text("隐私遮罩已开启，点右上角小眼睛查看走势。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private fun bucketLiquidAssets(assetRows: List<AccountWithBalance>, hideZeroBalance: Boolean): LiquidAssetBuckets {
    fun filterRows(rows: List<AccountWithBalance>) = rows.filter { !hideZeroBalance || it.balanceMinor != 0L }
    val wallet = assetRows.filter { it.account.subtype == AccountType.WALLET || it.account.subtype == AccountType.CASH }
    val bank = assetRows.filter { it.account.subtype == AccountType.BANK }
    val invest = assetRows.filter { it.account.subtype == AccountType.INVESTMENT }
    val other = assetRows.filter {
        it.account.subtype !in setOf(AccountType.WALLET, AccountType.CASH, AccountType.BANK, AccountType.INVESTMENT)
    }
    return LiquidAssetBuckets(
        walletAndCash = filterRows(wallet),
        bank = filterRows(bank),
        invest = filterRows(invest),
        other = filterRows(other),
        investConfiguredEmpty = invest.isEmpty(),
    )
}

@Composable
private fun LiquidAssetsSection(
    assetRows: List<AccountWithBalance>,
    hideZeroBalance: Boolean,
    onToggleHideZero: () -> Unit,
    onAddAccount: (AddAccountLaunch) -> Unit,
    onSelectAccount: (AccountWithBalance) -> Unit,
) {
    val tones = LocalTones.current
    val buckets = remember(assetRows, hideZeroBalance) { bucketLiquidAssets(assetRows, hideZeroBalance) }
    val zeroLiquidCount = assetRows.count { it.balanceMinor == 0L }

    SectionHead(
        title = "流动资产",
        actionLabel = "＋ 账户",
        onAction = { onAddAccount(AddAccountLaunch(AccountType.ASSET, AccountType.WALLET)) },
    )
    if (zeroLiquidCount > 0) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Pill("隐藏零余额 ($zeroLiquidCount)", hideZeroBalance, onToggleHideZero, small = true)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (buckets.walletAndCash.isNotEmpty()) LiquidAssetGroupCard("现金与电子钱包", buckets.walletAndCash, onSelectAccount)
        if (buckets.bank.isNotEmpty()) LiquidAssetGroupCard("银行储蓄", buckets.bank, onSelectAccount)
        if (buckets.invest.isNotEmpty()) {
            LiquidAssetGroupCard("投资理财", buckets.invest, onSelectAccount)
        } else if (buckets.investConfiguredEmpty) {
            AddInvestmentPlaceholder { onAddAccount(AddAccountLaunch(AccountType.ASSET, AccountType.INVESTMENT, "理财基金")) }
        }
        if (buckets.other.isNotEmpty()) LiquidAssetGroupCard("其他资产", buckets.other, onSelectAccount)
        if (hideZeroBalance && buckets.allEmpty) {
            MochiCard { Text("当前流动资产余额均为 0，已隐藏 $zeroLiquidCount 个账户。", style = MochiType.small, color = tones.muted) }
        }
    }
}

@Composable
private fun AddInvestmentPlaceholder(onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tones.card)
            .border(0.8.dp, tones.line.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("投资理财", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.ink, modifier = Modifier.weight(1f))
        Text("＋ 添加基金 / 理财账户", style = MochiType.small, color = tones.pine)
    }
}

@Composable
private fun AssetHeroCell(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    Column(modifier = modifier) {
        Text(label, style = MochiType.small.copy(fontSize = 11.5.sp), color = tones.muted)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MochiType.subMoney.copy(fontSize = 14.5.sp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LiquidAssetGroupCard(
    title: String,
    rows: List<AccountWithBalance>,
    onSelect: (AccountWithBalance) -> Unit,
) {
    val tones = LocalTones.current
    val groupTotal = rows.sumOf { it.balanceMinor }
    MochiCard {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MochiType.label.copy(fontSize = 12.sp), color = tones.muted, modifier = Modifier.weight(1f))
            Text(
                Money.formatMinor(groupTotal),
                style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                color = if (groupTotal < 0L) tones.coral else tones.inkSoft,
            )
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = tones.line.copy(alpha = 0.7f))
        rows.forEachIndexed { index, row ->
            AccountCard(row) { onSelect(row) }
            if (index != rows.lastIndex) HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
        }
    }
}

@Composable
private fun AccountCard(row: AccountWithBalance, onClick: () -> Unit) {
    val tones = LocalTones.current
    val subtype = AccountType.subtypeLabel(row.account.subtype)
    val subtypeCaption = subtype.takeIf { it != row.account.name }
    val caption = listOfNotNull(subtypeCaption, "余额为负".takeIf { row.balanceMinor < 0 }).joinToString(" · ").ifBlank { null }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = buildString {
                    append(row.account.name)
                    append("，${Money.formatMinor(row.balanceMinor)}")
                    if (row.balanceMinor < 0) append("，余额为负")
                    append("，点击查看账户详情")
                }
            }
            .heightIn(min = 58.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountBrandIcon(row.account.name, row.account.type, row.account.subtype, tones.pine, Modifier.size(38.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.account.name, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
            if (caption != null) {
                Text(
                    caption,
                    style = MochiType.small.copy(fontSize = 11.5.sp),
                    color = if (row.balanceMinor < 0L) tones.coral else tones.muted,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            Money.formatMinor(row.balanceMinor),
            style = MochiType.subMoney.copy(fontSize = 15.5.sp),
            color = if (row.balanceMinor < 0) tones.coral else tones.ink,
        )
        Spacer(Modifier.width(6.dp))
        MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
    }
}

@Composable
private fun AssetStructureCard(accounts: List<AccountWithBalance>) {
    val tones = LocalTones.current
    val assetAccounts = accounts.filter { it.account.type == AccountType.ASSET }
    val groups = assetAccounts.filter { it.balanceMinor > 0 }
        .groupBy { it.account.subtype }
        .map { (subtype, list) -> Triple(subtype, list.sumOf { it.balanceMinor }, list.size) }
        .sortedByDescending { it.second }
    if (groups.isEmpty()) return
    val positiveTotal = groups.sumOf { it.second }.coerceAtLeast(1)
    val palette = listOf(tones.pine, tones.sage, tones.gold, tones.blue)
    MochiCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("资产配置", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            Text(Money.formatMinor(positiveTotal), style = MochiType.subMoney.copy(fontSize = 13.5.sp), color = tones.inkSoft)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)).background(tones.soft)) {
            groups.forEachIndexed { index, (_, amount, _) ->
                Box(
                    Modifier
                        .weight((amount.toFloat() / positiveTotal).coerceAtLeast(0.001f))
                        .height(8.dp)
                        .background(palette[index % 4]),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        groups.forEachIndexed { index, (subtype, amount, count) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(palette[index % 4]))
                Spacer(Modifier.width(8.dp))
                Text(
                    AccountType.subtypeLabel(subtype),
                    style = MochiType.small.copy(fontSize = 12.5.sp),
                    color = tones.ink,
                    modifier = Modifier.weight(1f),
                )
                Text("$count 户", style = MochiType.note.copy(fontSize = 11.sp), color = tones.muted)
                Spacer(Modifier.width(10.dp))
                Text(Money.formatMinor(amount), style = MochiType.subMoney.copy(fontSize = 12.5.sp), color = tones.ink)
                Text(
                    " ${(amount * 100) / positiveTotal}%",
                    style = MochiType.note.copy(fontSize = 11.sp),
                    color = tones.muted,
                    modifier = Modifier.padding(start = 6.dp),
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

private fun nextDueCountdownLabel(statementDay: Int, dueDay: Int, today: LocalDate = LocalDate.now()): String {
    if (dueDay !in 1..28) return "未设账期"
    val thisMonthDue = today.withDayOfMonth(dueDay)
    val nextDue = if (!thisMonthDue.isBefore(today)) thisMonthDue else today.plusMonths(1).withDayOfMonth(dueDay)
    val days = ChronoUnit.DAYS.between(today, nextDue).toInt()
    val dueTag = if (days == 0) "今日到期" else "剩 $days 天"
    return if (statementDay in 1..28) "${statementDay}日出账 · ${dueDay}日还（$dueTag）" else "${dueDay}日还（$dueTag）"
}

@Composable
private fun CreditAndDebtHubCard(
    model: CreditHubModel,
    actions: CreditHubActions,
) {
    val tones = LocalTones.current
    MochiCard {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AssetHeroCell(
                "信用待还",
                Money.formatMinor(model.creditDebtMinor),
                if (model.creditDebtMinor > 0L) tones.coral else tones.ink,
                Modifier.weight(1f),
            )
            Box(Modifier.width(1.dp).height(26.dp).background(tones.line))
            AssetHeroCell(
                "分期待还",
                Money.formatMinor(model.installmentRemainingMinor),
                if (model.installmentRemainingMinor > 0L) tones.coral else tones.inkSoft,
                Modifier.weight(1f).padding(start = 12.dp),
            )
            Box(Modifier.width(1.dp).height(26.dp).background(tones.line))
            AssetHeroCell(
                "借入待还",
                Money.formatMinor(model.payableMinor),
                if (model.payableMinor > 0L) tones.coral else tones.muted,
                Modifier.weight(1f).padding(start = 12.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = tones.line.copy(alpha = 0.7f))

        if (model.liabilityRows.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = actions.onAddCredit).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("暂无信用账户", style = MochiType.body, color = tones.muted, modifier = Modifier.weight(1f))
                Text("＋ 添加信用卡 / 花呗", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.pine)
            }
        } else {
            model.liabilityRows.forEachIndexed { index, row ->
                LiabilityAccountRow(
                    row = row,
                    cycle = model.creditCycles[row.account.id],
                    limitMinor = model.creditLimits[row.account.id] ?: 0L,
                    onClick = { actions.onOpenAccount(row) },
                    onRepay = { actions.onRepay(row) },
                )
                if (index != model.liabilityRows.lastIndex) HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
            }
        }

        HorizontalDivider(color = tones.line.copy(alpha = 0.7f))
        HubNavRow(
            "分期计划",
            if (model.activeInstallmentCount > 0) "${model.activeInstallmentCount} 项进行中" else "暂无",
            "calendar",
            actions.onOpenInstallments,
        )
        HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
        val loanMeta = if (model.receivableMinor > 0L || model.payableMinor > 0L) {
            buildList {
                if (model.receivableMinor > 0L) add("待收 ${Money.formatMinor(model.receivableMinor)}")
                if (model.payableMinor > 0L) add("待还 ${Money.formatMinor(model.payableMinor)}")
            }.joinToString(" · ")
        } else {
            "暂无"
        }
        HubNavRow("借出与借入", loanMeta, "swap", actions.onOpenLoans)
        HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
        HubNavRow("储蓄目标", "专款管理", "coin-sprout", actions.onOpenSavings)
    }
}

@Composable
private fun LiabilityAccountRow(
    row: AccountWithBalance,
    cycle: MochiRepository.CreditCardCycle?,
    limitMinor: Long,
    onClick: () -> Unit,
    onRepay: () -> Unit,
) {
    val tones = LocalTones.current
    val hasDebt = row.balanceMinor > 0L
    val cycleText = nextDueCountdownLabel(row.account.statementDay, row.account.dueDay)
    val statusLabel = when {
        row.balanceMinor > 0L -> cycleText
        row.balanceMinor < 0L -> "溢缴款 · $cycleText"
        else -> "已结清 · $cycleText"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 58.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountBrandIcon(
            row.account.name,
            row.account.type,
            row.account.subtype,
            if (hasDebt) tones.coral else tones.pine,
            Modifier.size(38.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.account.name, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
            val billLine = if (cycle != null) {
                "已出 ${Money.formatMinor(cycle.previousStatementMinor)} · 未出 ${Money.formatMinor(cycle.spentMinor)}"
            } else {
                statusLabel
            }
            Text(
                billLine,
                style = MochiType.small.copy(fontSize = 11.5.sp),
                color = tones.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (limitMinor > 0L) CreditLimitUsageBar(row.balanceMinor, limitMinor)
        }
        if (hasDebt) {
            Text(
                "还款",
                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                color = tones.pine,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(tones.pineSoft)
                    .clickable(onClick = onRepay)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            Money.formatMinor(row.balanceMinor),
            style = MochiType.subMoney.copy(fontSize = 15.5.sp),
            color = if (hasDebt) tones.coral else tones.ink,
        )
        Spacer(Modifier.width(6.dp))
        MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
    }
}

@Composable
private fun CreditLimitUsageBar(balanceMinor: Long, limitMinor: Long) {
    val tones = LocalTones.current
    val usedMinor = balanceMinor.coerceAtLeast(0L)
    val availableMinor = (limitMinor - usedMinor).coerceAtLeast(0L)
    val usedPct = ((usedMinor * 100L) / limitMinor).toInt().coerceAtLeast(0)
    val ratio = (usedMinor.toFloat() / limitMinor.toFloat()).coerceIn(0f, 1f)
    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(tones.soft)) {
        if (ratio > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(ratio)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (usedPct >= 80) tones.coral else tones.pine),
            )
        }
    }
    Text(
        "额度 ${Money.formatMinor(limitMinor)} · 可用 ${Money.formatMinor(availableMinor)} ($usedPct%)",
        style = MochiType.note.copy(fontSize = 10.sp),
        color = if (usedPct >= 80) tones.coral else tones.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun HubNavRow(title: String, meta: String, glyph: String, onClick: () -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiGlyph(glyph, tones.pine, Modifier.size(16.dp), 1.75f)
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            style = MochiType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            color = tones.ink,
            modifier = Modifier.weight(1f),
        )
        Text(meta, style = MochiType.small.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"), color = tones.muted)
        Spacer(Modifier.width(6.dp))
        MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
    }
}
