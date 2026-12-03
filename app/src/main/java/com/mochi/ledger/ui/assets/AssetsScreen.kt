package com.mochi.ledger.ui.assets

import com.mochi.ledger.ui.mochiPageMotion

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountMovementEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.InstallmentPlanEntity
import com.mochi.ledger.data.LoanStatus
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CreditLimitStore
import com.mochi.ledger.domain.AccountingRules
import com.mochi.ledger.domain.DisplayStyle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.EmptyState
import com.mochi.ledger.ui.components.InfoIconButton
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.components.dateLabel
import com.mochi.ledger.ui.manage.InstallmentsScreen
import com.mochi.ledger.ui.manage.LoanScreen
import com.mochi.ledger.ui.manage.SavingsScreen
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private data class TransferLaunch(
    val title: String = "账户转账",
    val fromId: String? = null,
    val toId: String? = null,
    val amountMinor: Long? = null,
)

private data class AddAccountLaunch(
    val type: String = AccountType.ASSET,
    val subtype: String = AccountType.WALLET,
    val presetName: String = "",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssetsScreen(
    vm: MochiViewModel,
    onOpenDetail: (String) -> Unit = {},
    backEnabled: Boolean = true,
) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val loans by vm.loans.collectAsStateWithLifecycle()
    val netWorth by vm.netWorthMinor.collectAsStateWithLifecycle()
    val liabilities by vm.liabilityTotalMinor.collectAsStateWithLifecycle()
    val statsRevision by vm.statsRevision.collectAsStateWithLifecycle()
    val maskAmounts by vm.maskAmounts.collectAsStateWithLifecycle()
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var subpage by rememberSaveable { mutableStateOf<String?>(null) }
    var addLaunch by remember { mutableStateOf<AddAccountLaunch?>(null) }
    var transferLaunch by remember { mutableStateOf<TransferLaunch?>(null) }
    var hideZeroBalance by rememberSaveable { mutableStateOf(false) }
    var installmentPlans by remember { mutableStateOf<List<InstallmentPlanEntity>>(emptyList()) }
    var installmentRemainingMinor by remember { mutableStateOf(0L) }
    var netWorthTrend by remember { mutableStateOf<List<Pair<LocalDate, Long>>>(emptyList()) }
    var selectedTrendDate by remember { mutableStateOf(LocalDate.now()) }
    var creditCycles by remember { mutableStateOf<Map<String, MochiRepository.CreditCardCycle>>(emptyMap()) }
    var creditLimits by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    val accountListState = rememberLazyListState()

    LaunchedEffect(accounts, netWorth, statsRevision, subpage, detailId) {
        netWorthTrend = runCatching { vm.netWorthHistory(30) }.getOrDefault(emptyList())
        creditLimits = CreditLimitStore.all(ctx)
        val cycles = mutableMapOf<String, MochiRepository.CreditCardCycle>()
        accounts.filter { it.account.type == AccountType.LIABILITY && it.account.subtype == AccountType.CREDIT && it.account.statementDay > 0 }
            .forEach { acc ->
                runCatching { vm.creditCardCycle(acc.account.id) }.getOrNull()?.let { cycles[acc.account.id] = it }
            }
        creditCycles = cycles
    }

    LaunchedEffect(statsRevision, subpage, detailId) {
        val plans = runCatching { vm.installmentPlans() }.getOrDefault(emptyList())
        installmentPlans = plans
        val zone = ZoneId.systemDefault()
        val nowMillis = System.currentTimeMillis()
        var rem = 0L
        plans.filter { it.status == "active" }.forEach { plan ->
            val items = runCatching { vm.installmentItems(plan.id) }.getOrDefault(emptyList())
            val unpaid = items.filter { it.occurredAt > nowMillis || it.entryId == null }
            rem += if (unpaid.isNotEmpty()) {
                unpaid.sumOf { it.amountMinor }
            } else {
                0L
            }
        }
        installmentRemainingMinor = rem
    }

    val receivableMinor = loans.asSequence()
        .filter { it.loan.direction == "lend" && it.loan.status != LoanStatus.CLOSED }
        .sumOf { (it.loan.principalMinor - it.paidMinor).coerceAtLeast(0) }
    val payableMinor = loans.asSequence()
        .filter { it.loan.direction == "borrow" && it.loan.status != LoanStatus.CLOSED }
        .sumOf { (it.loan.principalMinor - it.paidMinor).coerceAtLeast(0) }

    val countedAssets = accounts.filter { !it.account.archived && it.account.includeInNetWorth && it.account.type == AccountType.ASSET }
    val positiveAssetMinor = countedAssets.filter { it.balanceMinor > 0L }.sumOf { it.balanceMinor }
    val negativeAssetAbsMinor = countedAssets.filter { it.balanceMinor < 0L }.sumOf { -it.balanceMinor }
    val totalDebtAndOverdraft = liabilities + negativeAssetAbsMinor

    val assetRows = accounts.filter { it.account.type == AccountType.ASSET }
    val walletAndCashRows = assetRows.filter { it.account.subtype == AccountType.WALLET || it.account.subtype == AccountType.CASH }
    val bankRows = assetRows.filter { it.account.subtype == AccountType.BANK }
    val investRows = assetRows.filter { it.account.subtype == AccountType.INVESTMENT }
    val otherAssetRows = assetRows.filter {
        it.account.subtype !in setOf(AccountType.WALLET, AccountType.CASH, AccountType.BANK, AccountType.INVESTMENT)
    }

    val liabilityRows = accounts.filter { it.account.type == AccountType.LIABILITY }
    val negativeAssetCount = assetRows.count { it.balanceMinor < 0L }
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

    BackHandler(enabled = backEnabled && (detailId != null || subpage != null)) {
        if (detailId != null) detailId = null else subpage = null
    }
    val detail = detailId?.let { id -> accounts.firstOrNull { it.account.id == id } }
    val inAccountSubpage = subpage != null || detail != null
    Box(
        Modifier.fillMaxSize()
            .mochiPageMotion(
                destination = subpage ?: detail?.account?.id,
                horizontal = if (inAccountSubpage) 12.dp else (-8).dp,
                vertical = 0.dp,
            )
            .background(tones.paper),
    ) {
    if (subpage == "LOANS") {
        LoanScreen(vm = vm, onBack = { subpage = null }, onOpenEntry = onOpenDetail)
    } else if (subpage == "SAVINGS") {
        SavingsScreen(vm = vm, onBack = { subpage = null })
    } else if (subpage == "INSTALLMENTS") {
        InstallmentsScreen(vm = vm, onBack = { subpage = null })
    } else if (detail != null) {
        AccountDetail(
            vm = vm,
            row = detail,
            onBack = { detailId = null },
            onTransfer = { transferLaunch = TransferLaunch() },
            onRepay = { openRepay(detail) },
            onOpenDetail = onOpenDetail,
        )
    } else {
        LazyColumn(
            state = accountListState,
            modifier = Modifier.fillMaxSize().background(tones.paper),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 92.dp),
        ) {
            item(key = "head") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("资产", style = MochiType.title, color = tones.ink, modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { vm.setMaskAmounts(!maskAmounts) }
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
                            .clickable { addLaunch = AddAccountLaunch() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            item(key = "hero") {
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
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = tones.line.copy(alpha = 0.7f),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssetHeroCell(
                            label = "总资产",
                            value = Money.formatMinor(positiveAssetMinor),
                            color = tones.pine,
                            modifier = Modifier.weight(1f),
                        )
                        Box(Modifier.width(1.dp).height(26.dp).background(tones.line))
                        AssetHeroCell(
                            label = "总负债",
                            value = Money.formatMinor(totalDebtAndOverdraft),
                            color = if (totalDebtAndOverdraft > 0L) tones.coral else tones.ink,
                            modifier = Modifier.weight(1f).padding(start = 12.dp),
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
                    if (accounts.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        val primaryDebtor = liabilityRows.firstOrNull { it.balanceMinor > 0L }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (accounts.size >= 2) {
                                MochiButton("账户转账", { transferLaunch = TransferLaunch() }, Modifier.heightIn(min = 42.dp))
                            }
                            if (primaryDebtor != null && defaultRepayFromId != null) {
                                MochiButton("还信用卡", { openRepay(primaryDebtor) }, Modifier.heightIn(min = 42.dp), primary = false)
                            }
                        }
                    }
                }
            }
            if (accounts.isEmpty()) {
                item(key = "empty") {
                    Spacer(Modifier.height(14.dp))
                    EmptyState(
                        symbol = "≈",
                        title = "还没有资产账户",
                        body = "先建一个微信、银行卡或现金账户",
                        actionLabel = "新增账户",
                        onAction = { addLaunch = AddAccountLaunch() },
                    )
                }
            } else {
                if (netWorthTrend.isNotEmpty()) {
                    item(key = "netWorthTrend") {
                        Spacer(Modifier.height(10.dp))
                        MochiCard {
                            val firstVal = netWorthTrend.first().second
                            val lastVal = netWorthTrend.last().second
                            val delta30 = lastVal - firstVal
                            val activePoint = netWorthTrend.firstOrNull { it.first == selectedTrendDate } ?: netWorthTrend.last()
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "净资产近 30 天趋势",
                                    style = MochiType.section,
                                    color = tones.ink,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!maskAmounts) {
                                    Text(
                                        (if (delta30 >= 0L) "+" else "-") + Money.formatMinor(kotlin.math.abs(delta30)),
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
                                BalanceTrend(
                                    balances = netWorthTrend,
                                    isLiability = false,
                                    selectedDate = activePoint.first,
                                    onSelectDay = { selectedTrendDate = it },
                                )
                            } else {
                                Text(
                                    "隐私遮罩已开启，点右上角小眼睛查看走势。",
                                    style = MochiType.note,
                                    color = tones.muted,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                }
                item(key = "liquidAssets") {
                    val zeroLiquidCount = assetRows.count { it.balanceMinor == 0L }
                    val visibleWalletAndCash = walletAndCashRows.filter { !hideZeroBalance || it.balanceMinor != 0L }
                    val visibleBank = bankRows.filter { !hideZeroBalance || it.balanceMinor != 0L }
                    val visibleInvest = investRows.filter { !hideZeroBalance || it.balanceMinor != 0L }
                    val visibleOther = otherAssetRows.filter { !hideZeroBalance || it.balanceMinor != 0L }
                    SectionHead(
                        title = "流动资产",
                        actionLabel = "＋ 账户",
                        onAction = { addLaunch = AddAccountLaunch(AccountType.ASSET, AccountType.WALLET) },
                    )
                    if (zeroLiquidCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Pill(
                                text = "隐藏零余额 ($zeroLiquidCount)",
                                selected = hideZeroBalance,
                                onClick = { hideZeroBalance = !hideZeroBalance },
                                small = true,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (visibleWalletAndCash.isNotEmpty()) {
                            LiquidAssetGroupCard(
                                title = "现金与电子钱包",
                                rows = visibleWalletAndCash,
                                onSelect = { detailId = it.account.id },
                            )
                        }
                        if (visibleBank.isNotEmpty()) {
                            LiquidAssetGroupCard(
                                title = "银行储蓄",
                                rows = visibleBank,
                                onSelect = { detailId = it.account.id },
                            )
                        }
                        if (visibleInvest.isNotEmpty()) {
                            LiquidAssetGroupCard(
                                title = "投资理财",
                                rows = visibleInvest,
                                onSelect = { detailId = it.account.id },
                            )
                        } else if (investRows.isEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(tones.card)
                                    .border(0.8.dp, tones.line.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                                    .clickable {
                                        addLaunch = AddAccountLaunch(AccountType.ASSET, AccountType.INVESTMENT, "理财基金")
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "投资理财",
                                    style = MochiType.small.copy(fontWeight = FontWeight.Medium),
                                    color = tones.ink,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "＋ 添加基金 / 理财账户",
                                    style = MochiType.small,
                                    color = tones.pine,
                                )
                            }
                        }
                        if (visibleOther.isNotEmpty()) {
                            LiquidAssetGroupCard(
                                title = "其他资产",
                                rows = visibleOther,
                                onSelect = { detailId = it.account.id },
                            )
                        }
                        if (hideZeroBalance && visibleWalletAndCash.isEmpty() && visibleBank.isEmpty() && visibleInvest.isEmpty() && visibleOther.isEmpty()) {
                            MochiCard {
                                Text("当前流动资产余额均为 0，已隐藏 $zeroLiquidCount 个账户。", style = MochiType.small, color = tones.muted)
                            }
                        }
                    }
                }
                item(key = "creditDebtHub") {
                    SectionHead(
                        title = "负债与信用",
                        actionLabel = "＋ 信用账户",
                        onAction = { addLaunch = AddAccountLaunch(AccountType.LIABILITY, AccountType.CREDIT, "信用卡") },
                    )
                    CreditAndDebtHubCard(
                        liabilityRows = liabilityRows,
                        creditDebtMinor = liabilities,
                        installmentRemainingMinor = installmentRemainingMinor,
                        activeInstallmentCount = installmentPlans.count { it.status == "active" },
                        receivableMinor = receivableMinor,
                        payableMinor = payableMinor,
                        creditCycles = creditCycles,
                        creditLimits = creditLimits,
                        onOpenAccount = { detailId = it.account.id },
                        onRepay = { openRepay(it) },
                        onAddCredit = { addLaunch = AddAccountLaunch(AccountType.LIABILITY, AccountType.CREDIT, "信用卡") },
                        onOpenInstallments = { subpage = "INSTALLMENTS" },
                        onOpenLoans = { subpage = "LOANS" },
                        onOpenSavings = { subpage = "SAVINGS" },
                    )
                }
                item(key = "structure") {
                    Spacer(Modifier.height(14.dp))
                    AssetStructureCard(accounts)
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

    }
    addLaunch?.let { preset ->
        AddAccountDialog(vm, launch = preset, onDismiss = { addLaunch = null })
    }
    transferLaunch?.let { launch ->
        TransferDialog(vm, accounts, launch = launch, onDismiss = { transferLaunch = null })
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
        Text(
            value,
            style = MochiType.subMoney.copy(fontSize = 14.5.sp),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MochiType.label.copy(fontSize = 12.sp),
                color = tones.muted,
                modifier = Modifier.weight(1f),
            )
            Text(
                Money.formatMinor(groupTotal),
                style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                color = if (groupTotal < 0L) tones.coral else tones.inkSoft,
            )
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = tones.line.copy(alpha = 0.7f))
        rows.forEachIndexed { index, row ->
            AccountCard(row, false) { onSelect(row) }
            if (index != rows.lastIndex) {
                HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
private fun AccountCard(row: AccountWithBalance, liability: Boolean, onClick: () -> Unit) {
    val tones = LocalTones.current
    val subtype = AccountType.subtypeLabel(row.account.subtype)
    val subtypeCaption = when {
        liability && subtype == row.account.name -> "欠款"
        liability -> "$subtype · 欠款"
        subtype != row.account.name -> subtype
        else -> null
    }
    val caption = listOfNotNull(subtypeCaption, "余额为负".takeIf { row.balanceMinor < 0 }).joinToString(" · ").ifBlank { null }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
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
        AccountBrandIcon(
            name = row.account.name,
            type = row.account.type,
            subtype = row.account.subtype,
            tint = tones.pine,
            modifier = Modifier.size(38.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.account.name, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
            if (caption != null) {
                Text(caption, style = MochiType.small.copy(fontSize = 11.5.sp), color = if (row.balanceMinor < 0L) tones.coral else tones.muted)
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
        .map { (subtype, list) ->
            Triple(subtype, list.sumOf { it.balanceMinor }, list.size)
        }
        .sortedByDescending { it.second }
    if (groups.isEmpty()) return
    val positiveTotal = groups.sumOf { it.second }.coerceAtLeast(1)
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
                        .background(listOf(tones.pine, tones.sage, tones.gold, tones.blue)[index % 4]),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        groups.forEachIndexed { index, (subtype, amount, count) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(listOf(tones.pine, tones.sage, tones.gold, tones.blue)[index % 4]))
                Spacer(Modifier.width(8.dp))
                Text(AccountType.subtypeLabel(subtype), style = MochiType.small.copy(fontSize = 12.5.sp), color = tones.ink, modifier = Modifier.weight(1f))
                Text("$count 户", style = MochiType.note.copy(fontSize = 11.sp), color = tones.muted)
                Spacer(Modifier.width(10.dp))
                Text(
                    Money.formatMinor(amount),
                    style = MochiType.subMoney.copy(fontSize = 12.5.sp),
                    color = tones.ink,
                )
                Text(
                    " ${((amount * 100) / positiveTotal)}%",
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
    val dueTag = when (days) {
        0 -> "今日到期"
        else -> "剩 ${days} 天"
    }
    return if (statementDay in 1..28) "${statementDay}日出账 · ${dueDay}日还（$dueTag）" else "${dueDay}日还（$dueTag）"
}

@Composable
private fun CreditAndDebtHubCard(
    liabilityRows: List<AccountWithBalance>,
    creditDebtMinor: Long,
    installmentRemainingMinor: Long,
    activeInstallmentCount: Int,
    receivableMinor: Long,
    payableMinor: Long,
    creditCycles: Map<String, MochiRepository.CreditCardCycle> = emptyMap(),
    creditLimits: Map<String, Long> = emptyMap(),
    onOpenAccount: (AccountWithBalance) -> Unit,
    onRepay: (AccountWithBalance) -> Unit,
    onAddCredit: () -> Unit,
    onOpenInstallments: () -> Unit,
    onOpenLoans: () -> Unit,
    onOpenSavings: () -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssetHeroCell(
                label = "信用待还",
                value = Money.formatMinor(creditDebtMinor),
                color = if (creditDebtMinor > 0L) tones.coral else tones.ink,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.width(1.dp).height(26.dp).background(tones.line))
            AssetHeroCell(
                label = "分期待还",
                value = Money.formatMinor(installmentRemainingMinor),
                color = if (installmentRemainingMinor > 0L) tones.coral else tones.inkSoft,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
            Box(Modifier.width(1.dp).height(26.dp).background(tones.line))
            AssetHeroCell(
                label = "借入待还",
                value = Money.formatMinor(payableMinor),
                color = if (payableMinor > 0L) tones.coral else tones.muted,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = tones.line.copy(alpha = 0.7f))

        if (liabilityRows.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onAddCredit)
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("暂无信用账户", style = MochiType.body, color = tones.muted, modifier = Modifier.weight(1f))
                Text("＋ 添加信用卡 / 花呗", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.pine)
            }
        } else {
            liabilityRows.forEachIndexed { index, row ->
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
                        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = { onOpenAccount(row) })
                        .heightIn(min = 58.dp)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccountBrandIcon(
                        name = row.account.name,
                        type = row.account.type,
                        subtype = row.account.subtype,
                        tint = if (hasDebt) tones.coral else tones.pine,
                        modifier = Modifier.size(38.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.account.name, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
                        val cycle = creditCycles[row.account.id]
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
                        val limitMinor = creditLimits[row.account.id] ?: 0L
                        if (limitMinor > 0L) {
                            val usedMinor = row.balanceMinor.coerceAtLeast(0L)
                            val availableMinor = (limitMinor - usedMinor).coerceAtLeast(0L)
                            val usedPct = ((usedMinor * 100L) / limitMinor).toInt().coerceAtLeast(0)
                            val ratio = (usedMinor.toFloat() / limitMinor.toFloat()).coerceIn(0f, 1f)
                            Spacer(Modifier.height(4.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(tones.soft),
                            ) {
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
                    }
                    if (hasDebt) {
                        Text(
                            "还款",
                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                            color = tones.pine,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(tones.pineSoft)
                                .clickable(onClick = { onRepay(row) })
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
                if (index != liabilityRows.lastIndex) {
                    HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
                }
            }
        }

        HorizontalDivider(color = tones.line.copy(alpha = 0.7f))
        HubNavRow(
            title = "分期计划",
            meta = if (activeInstallmentCount > 0) "$activeInstallmentCount 项进行中" else "暂无",
            glyph = "calendar",
            onClick = onOpenInstallments,
        )
        HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
        HubNavRow(
            title = "借出与借入",
            meta = if (receivableMinor > 0L || payableMinor > 0L) {
                buildList {
                    if (receivableMinor > 0L) add("待收 ${Money.formatMinor(receivableMinor)}")
                    if (payableMinor > 0L) add("待还 ${Money.formatMinor(payableMinor)}")
                }.joinToString(" · ")
            } else {
                "暂无"
            },
            glyph = "swap",
            onClick = onOpenLoans,
        )
        HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
        HubNavRow(
            title = "储蓄目标",
            meta = "专款管理",
            glyph = "coin-sprout",
            onClick = onOpenSavings,
        )
    }
}

@Composable
private fun HubNavRow(
    title: String,
    meta: String,
    glyph: String,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiGlyph(glyph, tones.pine, Modifier.size(16.dp), 1.75f)
        Spacer(Modifier.width(10.dp))
        Text(title, style = MochiType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = tones.ink, modifier = Modifier.weight(1f))
        Text(meta, style = MochiType.small.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"), color = tones.muted)
        Spacer(Modifier.width(6.dp))
        MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AccountDetail(
    vm: MochiViewModel,
    row: AccountWithBalance,
    onBack: () -> Unit,
    onTransfer: () -> Unit,
    onRepay: () -> Unit,
    onOpenDetail: (String) -> Unit = {},
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val isLiability = row.account.type == AccountType.LIABILITY
    var recentEntries by remember(row.account.id) { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var flows by remember(row.account.id) { mutableStateOf<List<AccountMovementEntity>>(emptyList()) }
    var adjustments by remember(row.account.id) { mutableStateOf<List<AccountMovementEntity>>(emptyList()) }
    var showRecalibrate by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showArchive by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var cycle by remember(row.account.id) { mutableStateOf<MochiRepository.CreditCardCycle?>(null) }
    var balances by remember(row.account.id) { mutableStateOf<List<Pair<java.time.LocalDate, Long>>>(emptyList()) }
    val ledgerId by vm.selectedLedgerId.collectAsStateWithLifecycle()
    var selectedDateText by rememberSaveable(row.account.id) { mutableStateOf(LocalDate.now().toString()) }
    val selectedDate = LocalDate.parse(selectedDateText)
    var daySnapshot by remember(row.account.id, ledgerId, selectedDate) { mutableStateOf<AccountDaySnapshot?>(null) }
    var dayError by remember(row.account.id, ledgerId, selectedDate) { mutableStateOf(false) }
    var includeNonAssetEntries by remember(row.account.id) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(row.account.id, row.balanceMinor, row.account.statementDay, row.account.dueDay, ledgerId) {
        val today = LocalDate.now()
        recentEntries = runCatching {
            vm.entriesForRange(today.minusDays(90), today, ledgerId)
                .filter { AccountingRules.accountShareForEntry(it, row.account.id, row.account.type) != null }
                .sortedByDescending { it.occurredAt }
        }.getOrDefault(emptyList())
        flows = vm.accountMovements(row.account.id, limit = 100)
        adjustments = vm.accountAdjustments(row.account.id)
        cycle = runCatching { vm.creditCardCycle(row.account.id) }.getOrNull()
        balances = runCatching { vm.dailyBalances(row.account.id, 30) }.getOrDefault(emptyList())
    }
    LaunchedEffect(row.account.id, row.balanceMinor, ledgerId, selectedDate) {
        dayError = false
        try {
            daySnapshot = AccountDaySnapshot(
                reconciliation = vm.reconcileAccount(row.account.id, selectedDate),
                entries = vm.entriesForRange(selectedDate, selectedDate, ledgerId).filter {
                    AccountingRules.accountShareForEntry(it, row.account.id, row.account.type) != null
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            daySnapshot = null
            dayError = true
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(
                    key = "chevron-left",
                    tint = tones.inkSoft,
                    modifier = Modifier
                        .size(20.dp)
                        .semantics { contentDescription = "返回" },
                    strokeWidthDp = 1.8f,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                row.account.name,
                style = MochiType.title,
                color = tones.ink,
                modifier = Modifier.weight(1f),
            )
            Box {
                TextButton(onClick = { showAccountMenu = true }) {
                    MochiGlyph(
                        key = "more",
                        tint = tones.inkSoft,
                        modifier = Modifier.size(20.dp)
                            .semantics { contentDescription = "更多账户操作" },
                    )
                }
                DropdownMenu(
                    expanded = showAccountMenu,
                    onDismissRequest = { showAccountMenu = false },
                    containerColor = tones.card,
                ) {
                    DropdownMenuItem(text = { Text("账户设置", color = tones.ink) }, onClick = {
                        showAccountMenu = false
                        showSettings = true
                    })
                    DropdownMenuItem(text = { Text("改名", color = tones.ink) }, onClick = {
                        showAccountMenu = false
                        showRename = true
                    })
                    DropdownMenuItem(text = { Text("归档", color = tones.coral) }, onClick = {
                        showAccountMenu = false
                        showArchive = true
                    })
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(tones.card)
                .padding(18.dp),
        ) {
            Text(
                if (isLiability) "账面待还" else "账面余额",
                style = MochiType.note,
                color = tones.muted,
            )
            Text(
                Money.formatMinor(row.balanceMinor),
                style = MochiType.display,
                color = when {
                    isLiability && row.balanceMinor > 0L -> tones.coral
                    !isLiability && row.balanceMinor < 0L -> tones.coral
                    else -> tones.ink
                },
            )
            Text(
                "期初 ${Money.formatMinor(row.account.openingBalanceMinor)} · 开账日 ${openingDate(row.account.openingDate)}",
                style = MochiType.note,
                color = tones.muted,
            )
            Text(
                adjustments.firstOrNull()?.let { "最近盘点 ${dateLabel(it.occurredAt)}" }
                    ?: "按已确认的资金流水计算",
                style = MochiType.note,
                color = tones.muted,
            )
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (isLiability) {
                MochiButton("立即还款", onRepay)
                MochiButton("校准欠款", { showRecalibrate = true }, primary = false)
            } else {
                MochiButton("余额盘点", { showRecalibrate = true })
                MochiButton("转账", onTransfer, primary = false)
            }
        }
        if (isLiability) {
            Spacer(Modifier.height(10.dp))
            MochiCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("账单周期", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
                    Text(
                        "设置周期",
                        style = MochiType.small.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(tones.pineSoft)
                            .clickable { showSettings = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                val c = cycle
                if (c != null) {
                    Text(
                        "账期 ${c.startDate} — ${c.endDate} · 还款日 ${c.dueDate}",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                    Text(
                        "本期消费 ${Money.formatMinor(c.spentMinor)} · 上期账单 ${Money.formatMinor(c.previousStatementMinor)} · 待还 ${Money.formatMinor(c.balanceMinor)}",
                        style = MochiType.small.copy(fontSize = 10.5.sp),
                        color = tones.inkSoft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else {
                    Text(
                        "尚未设置账单日与还款日；设置后自动统计当期未出账与已出账消费。",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        MochiCard {
            val mask = DisplayStyle.maskAmounts
            Text("余额变化与核对", style = MochiType.section, color = tones.ink)
            if (balances.isNotEmpty() && !mask) {
                Text(
                    if (isLiability) "近 30 天待还 · 点曲线选择一天" else "近 30 天余额 · 点曲线选择一天",
                    style = MochiType.note,
                    color = tones.muted,
                )
                BalanceTrend(balances, isLiability, selectedDate) { selectedDateText = it.toString() }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(selectedDate.toString(), style = MochiType.small, color = tones.muted, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val zone = ZoneId.systemDefault()
                    android.app.DatePickerDialog(
                        ctx,
                        { _, year, month, day ->
                            selectedDateText = LocalDate.of(year, month + 1, day).toString()
                        },
                        selectedDate.year,
                        selectedDate.monthValue - 1,
                        selectedDate.dayOfMonth,
                    ).apply {
                        datePicker.maxDate = LocalDate.now(zone).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
                    }.show()
                }) {
                    Text("选择日期", color = tones.pine)
                }
            }
            val snapshot = daySnapshot
            if (snapshot == null) {
                Text(
                    if (dayError) "暂时无法读取当天数据" else "正在读取当天数据…",
                    style = MochiType.note,
                    color = tones.muted,
                )
            } else {
                snapshot.reconciliation?.let { reconciliation ->
                    Text(
                        "${if (isLiability) "当日待还" else "当日余额"} ${Money.formatMinor(reconciliation.closingMinor)}",
                        style = MochiType.subMoney,
                        color = tones.ink,
                    )
                    if (selectedDate >= Instant.ofEpochMilli(row.account.openingDate).atZone(ZoneId.systemDefault()).toLocalDate()) {
                        FlowRow(
                            Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(
                                "期初" to reconciliation.openingMinor,
                                "累计变动" to reconciliation.movementMinor,
                                "累计调整" to reconciliation.adjustmentMinor,
                            ).forEach { (label, amount) ->
                                Text("$label ${Money.formatMinor(amount)}", style = MochiType.note, color = tones.muted)
                            }
                        }
                    } else {
                        Text("在账户开账日之前", style = MochiType.note, color = tones.muted)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = tones.line.copy(alpha = 0.6f))
                val dayVisibleEntries = snapshot.entries.filter { includeNonAssetEntries || it.affectsAssets }
                val dayNonAssetCount = snapshot.entries.count { !it.affectsAssets }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("当日本账本流水", style = MochiType.small.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                    if (dayNonAssetCount > 0 && !includeNonAssetEntries) {
                        Text(
                            "另有 $dayNonAssetCount 笔未影响余额",
                            style = MochiType.note,
                            color = tones.muted,
                        )
                    }
                }
                if (dayVisibleEntries.isEmpty()) {
                    Text(
                        if (dayNonAssetCount > 0) "当天没有影响该账户余额的流水" else "当天没有关联账单",
                        style = MochiType.note,
                        color = tones.muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                dayVisibleEntries.forEach { entry ->
                    val share = AccountingRules.accountShareForEntry(entry, row.account.id, row.account.type)
                    val displayMinor = share?.shareMinor ?: entry.amountMinor
                    val amountText = if (entry.type in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)) {
                        if (entry.counterAccountId == row.account.id) "+${Money.formatMinor(displayMinor)}"
                        else "-${Money.formatMinor(displayMinor)}"
                    } else {
                        Money.formatForType(entry.type, displayMinor)
                    }
                    val subtitle = buildList {
                        if (share?.isSplit == true) add("整单 ${Money.formatMinor(share.totalMinor)} · 多账户分摊")
                        if (!entry.affectsAssets) add("未影响余额")
                    }.joinToString(" · ")
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenDetail(entry.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.merchant.ifBlank { entry.note.ifBlank { EntryType.label(entry.type) } },
                                style = MochiType.body,
                                color = tones.ink,
                            )
                            if (subtitle.isNotEmpty()) {
                                Text(subtitle, style = MochiType.note, color = tones.muted)
                            }
                        }
                        Text(amountText, style = MochiType.subMoney, color = tones.ink)
                        MochiGlyph("chevron-right", tones.muted, Modifier.size(12.dp), 1.7f)
                    }
                }
            }
        }
        if (error != null) {
            Text(error!!, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 6.dp))
        }
        val nonAssetCount = recentEntries.count { !it.affectsAssets }
        val visibleRecentEntries = remember(recentEntries, includeNonAssetEntries) {
            recentEntries.filter { includeNonAssetEntries || it.affectsAssets }.take(50)
        }
        SectionHead("近期流水", "本账本近 90 天关联交易")
        if (nonAssetCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pill(
                    text = "含未入账导入 ($nonAssetCount)",
                    selected = includeNonAssetEntries,
                    onClick = { includeNonAssetEntries = !includeNonAssetEntries },
                    small = true,
                )
            }
        }
        if (visibleRecentEntries.isEmpty()) {
            MochiCard {
                Text(
                    if (nonAssetCount > 0) "近 90 天暂无影响余额的流水" else "近 90 天暂无关联流水",
                    style = MochiType.section,
                    color = tones.ink,
                )
                Text(
                    if (nonAssetCount > 0) "可点上方「含未入账导入 ($nonAssetCount)」查看仅作账本记录的导入交易。"
                    else "用该账户记账、转账或还款后，交易会同步呈现在这里。",
                    style = MochiType.note,
                    color = tones.muted,
                )
            }
        } else {
            MochiCard {
                visibleRecentEntries.forEachIndexed { index, entry ->
                    val share = AccountingRules.accountShareForEntry(entry, row.account.id, row.account.type)
                    val displayMinor = share?.shareMinor ?: entry.amountMinor
                    val amountText = if (entry.type in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)) {
                        if (entry.counterAccountId == row.account.id) "+${Money.formatMinor(displayMinor)}"
                        else "-${Money.formatMinor(displayMinor)}"
                    } else {
                        Money.formatForType(entry.type, displayMinor)
                    }
                    val subtitle = buildList {
                        add(dateLabel(entry.occurredAt))
                        add(EntryType.label(entry.type))
                        if (share?.isSplit == true) add("整单 ${Money.formatMinor(share.totalMinor)} · 多账户分摊")
                        if (!entry.affectsAssets) add("未影响余额")
                    }.joinToString(" · ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenDetail(entry.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                entry.merchant.ifBlank { entry.note.ifBlank { EntryType.label(entry.type) } },
                                style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                                color = tones.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                subtitle,
                                style = MochiType.note,
                                color = tones.muted,
                            )
                        }
                        val amountColor = when {
                            entry.type == EntryType.INCOME -> tones.sage
                            entry.type in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY) && entry.counterAccountId == row.account.id -> tones.pine
                            else -> tones.ink
                        }
                        Text(
                            amountText,
                            style = MochiType.subMoney.copy(fontSize = 13.sp),
                            color = amountColor,
                        )
                        Spacer(Modifier.width(4.dp))
                        MochiGlyph("chevron-right", tones.muted, Modifier.size(12.dp), 1.7f)
                    }
                    if (index != visibleRecentEntries.lastIndex) {
                        HorizontalDivider(color = tones.line.copy(alpha = 0.5f))
                    }
                }
            }
        }
        if (flows.isNotEmpty()) {
            SectionHead("账户资金变动记录", "转账与余额调整底稿")
            MochiCard {
                flows.forEachIndexed { index, flow ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(flow.reason, style = MochiType.small.copy(fontSize = 11.5.sp), color = tones.ink)
                            Text("${dateLabel(flow.occurredAt)} · ${flow.kind}", style = MochiType.note, color = tones.muted)
                        }
                        Text(
                            Money.formatMinor(flow.deltaMinor),
                            style = MochiType.note.copy(fontSize = 11.sp),
                            color = if (flow.deltaMinor >= 0) tones.sage else tones.coral,
                        )
                    }
                    if (index != flows.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line.copy(alpha = .5f)))
                }
            }
        }
        if (adjustments.isNotEmpty()) {
            SectionHead("盘点记录", "调整不覆盖期初")
            MochiCard {
                adjustments.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.reason, style = MochiType.small, color = tones.ink)
                            Text(dateLabel(item.occurredAt), style = MochiType.note, color = tones.muted)
                        }
                        Text(Money.formatMinor(item.deltaMinor), style = MochiType.note, color = tones.coral)
                    }
                }
            }
        }
        Text(
            "当前余额 = 期初余额 ${Money.formatMinor(row.account.openingBalanceMinor)} + 已确认资金流水合计 ${Money.formatMinor(row.balanceMinor - row.account.openingBalanceMinor)}。",
            style = MochiType.note,
            color = tones.muted,
            modifier = Modifier.padding(vertical = 12.dp),
        )
        Spacer(Modifier.height(20.dp))
    }

    if (showRecalibrate) {
        RecalibrateDialog(
            current = row.balanceMinor,
            liability = row.account.type == AccountType.LIABILITY,
            onConfirm = { actual, reason ->
                vm.recalibrate(row.account.id, actual, reason)
            },
            onDismiss = { showRecalibrate = false },
        )
    }
    if (showRename) {
        RenameDialog(
            initial = row.account.name,
            onConfirm = { name ->
                scope.launch {
                    val result = vm.renameAccount(row.account.id, name)
                    if (result.isSuccess) showRename = false else error = result.exceptionOrNull()?.message
                }
            },
            onDismiss = { showRename = false },
        )
    }
    if (showSettings) {
        AccountSettingsDialog(
            account = row.account,
            initialCreditLimitMinor = CreditLimitStore.get(ctx, row.account.id),
            onDismiss = { showSettings = false },
            onSave = { hidden, include, statementDay, dueDay, limitMinor ->
                CreditLimitStore.set(ctx, row.account.id, limitMinor)
                vm.updateAccountPreferences(row.account.id, hidden, include, statementDay, dueDay)
            },
            onMove = { delta ->
                scope.launch { vm.moveAccount(row.account.id, delta) }
            },
        )
    }
    if (showArchive) {
        com.mochi.ledger.ui.components.MochiAlertDialog(
            title = "归档这个账户？",
            text = "余额不为 0 时不能归档；归档后历史流水仍保留，但不再计入净资产。",
            confirmLabel = "归档",
            onConfirm = {
                scope.launch {
                    val result = vm.archiveAccount(row.account.id)
                    if (result.isSuccess) {
                        showArchive = false
                        onBack()
                    } else {
                        error = result.exceptionOrNull()?.message
                        showArchive = false
                    }
                }
            },
            onDismiss = { showArchive = false },
        )
    }
}

private data class AccountDaySnapshot(
    val reconciliation: MochiRepository.AccountReconciliation?,
    val entries: List<EntryEntity>,
)

@Composable
private fun BalanceTrend(
    balances: List<Pair<LocalDate, Long>>,
    isLiability: Boolean,
    selectedDate: LocalDate,
    onSelectDay: (LocalDate) -> Unit,
) {
    val tones = LocalTones.current
    val minimum = minOf(0L, balances.minOf { it.second })
    val maximum = maxOf(0L, balances.maxOf { it.second })
    val span = maximum.toDouble() - minimum.toDouble()
    Column(Modifier.padding(top = 10.dp)) {
        if (maximum > 0) {
            Text(Money.formatMinor(maximum), style = MochiType.note, color = tones.muted)
        }
        Box(Modifier.fillMaxWidth().height(78.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val inset = 4.dp.toPx()
                val plotHeight = size.height - inset * 2
                val step = size.width / balances.size
                fun position(balance: Long): Float {
                    val fraction = if (span == 0.0) 0.5f else ((maximum.toDouble() - balance) / span).toFloat()
                    return inset + plotHeight * fraction
                }
                val baseline = position(0L)
                drawLine(
                    color = tones.muted.copy(alpha = 0.42f),
                    start = Offset(0f, baseline),
                    end = Offset(size.width, baseline),
                    strokeWidth = 1.dp.toPx(),
                )
                val line = Path()
                balances.forEachIndexed { index, (_, balance) ->
                    val x = step * (index + 0.5f)
                    val y = position(balance)
                    if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
                }
                drawPath(line, tones.pine, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                val selectedIndex = balances.indexOfFirst { it.first == selectedDate }
                if (selectedIndex >= 0) {
                    val balance = balances[selectedIndex].second
                    val warning = if (isLiability) balance > 0L else balance < 0L
                    drawCircle(
                        color = if (warning) tones.coral else tones.pine,
                        radius = 4.dp.toPx(),
                        center = Offset(step * (selectedIndex + 0.5f), position(balance)),
                    )
                }
            }
            Row(Modifier.matchParentSize()) {
                balances.forEach { (date, balance) ->
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(onClickLabel = "选择这一天") { onSelectDay(date) }
                            .semantics {
                                contentDescription = "$date · ${Money.formatMinor(balance)}"
                                selected = date == selectedDate
                            },
                    )
                }
            }
        }
        Text(
            if (minimum < 0) "${Money.formatMinor(minimum)} · 细线为零线" else "零线 ${Money.formatMinor(0L)}",
            style = MochiType.note,
            color = tones.muted,
        )
    }
}

@Composable
private fun RecalibrateDialog(
    current: Long,
    liability: Boolean,
    onConfirm: suspend (Long, String) -> Result<*>,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(Money.inputText(current)) }
    var reason by remember { mutableStateOf("期末盘点") }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    val actual = Money.parseToMinor(text)
    val delta = actual?.minus(current)
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).padding(20.dp)) {
            Text("余额盘点", style = MochiType.section, color = tones.ink)
            Text("账面 ${Money.formatMinor(current)}；保存后会新增一条调整记录，不覆盖期初。", style = MochiType.note, color = tones.muted)
            Text(
                if (liability) "信用卡多还款时可填负数（溢缴款）；欠款填正数。"
                else "银行卡/现金透支时可填负数；负数会如实计入净资产。",
                style = MochiType.note,
                color = tones.muted,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(10.dp))
            MochiTextField(
                value = text,
                onValueChange = { input ->
                    text = input.filter { c -> c.isDigit() || c == '.' || c == '-' || c == '−' }
                        .replace('−', '-')
                        .take(14)
                },
                label = "实际余额",
                keyboardType = KeyboardType.Decimal,
            )
            Spacer(Modifier.height(8.dp))
            MochiTextField(reason, { reason = it }, label = "调整原因")
            if (delta != null) {
                Text(
                    if (delta == 0L) "与账面一致，无需调整" else "差额 ${Money.formatMinor(delta)}",
                    style = MochiType.note,
                    color = if (delta == 0L) tones.muted else tones.coral,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (error != null) Text(error!!, style = MochiType.note, color = tones.coral)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiButton(if (submitting) "保存中…" else "生成调整记录", {
                    if (submitting) return@MochiButton
                    when {
                        actual == null -> error = "请输入有效金额"
                        actual == current -> error = "与账面一致，无需调整"
                        else -> scope.launch {
                            submitting = true
                            error = null
                            val result = onConfirm(actual, reason.trim())
                            submitting = false
                            if (result.isSuccess) onDismiss() else error = result.exceptionOrNull()?.message
                        }
                    }
                }, enabled = !submitting)
                MochiButton("取消", onDismiss, primary = false, enabled = !submitting)
            }
        }
    }
}

@Composable
private fun AccountSettingsDialog(
    account: com.mochi.ledger.data.AccountEntity,
    initialCreditLimitMinor: Long? = null,
    onDismiss: () -> Unit,
    onSave: suspend (Boolean, Boolean, Int, Int, Long?) -> Result<*>,
    onMove: (Int) -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var hidden by remember { mutableStateOf(account.hidden) }
    var include by remember { mutableStateOf(account.includeInNetWorth) }
    var statement by remember { mutableStateOf(account.statementDay.toString()) }
    var due by remember { mutableStateOf(account.dueDay.toString()) }
    var limitText by remember { mutableStateOf(initialCreditLimitMinor?.let { Money.inputText(it) }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("账户设置", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                Text("显示与排序", style = MochiType.label, color = tones.muted)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("显示", !hidden, { hidden = false }, small = true)
                    Pill("隐藏", hidden, { hidden = true }, small = true)
                    Text("↑", style = MochiType.body, color = tones.muted, modifier = Modifier.clickable { onMove(-1) }.padding(6.dp))
                    Text("↓", style = MochiType.body, color = tones.muted, modifier = Modifier.clickable { onMove(1) }.padding(6.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text("净资产", style = MochiType.label, color = tones.muted)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("计入净资产", include, { include = true }, small = true)
                    Pill("不计入", !include, { include = false }, small = true)
                }
                Spacer(Modifier.height(8.dp))
                Text("信用卡账期（账单日/还款日，1-28；0 关闭）", style = MochiType.label, color = tones.muted)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochiTextField(
                        statement,
                        { statement = it.filter { c -> c.isDigit() }.take(2) },
                        label = "账单日",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                    MochiTextField(
                        due,
                        { due = it.filter { c -> c.isDigit() }.take(2) },
                        label = "还款日",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (account.type == AccountType.LIABILITY || account.subtype == AccountType.CREDIT) {
                    Spacer(Modifier.height(8.dp))
                    MochiTextField(
                        limitText,
                        { limitText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = "信用额度（元，可选）",
                        placeholder = "留空则不显示使用率",
                        keyboardType = KeyboardType.Decimal,
                    )
                }
                if (error != null) Text(error!!, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 4.dp))
            }
        },
        confirmButton = {
            Text(
                if (submitting) "保存中…" else "保存",
                style = MochiType.small,
                color = if (submitting) tones.muted else tones.pine,
                modifier = Modifier.clickable {
                    if (submitting) return@clickable
                    val statementDay = statement.toIntOrNull() ?: 0
                    val dueDay = due.toIntOrNull() ?: 0
                    val parsedLimit = if (limitText.isBlank()) null else Money.parsePositiveMinor(limitText)
                    when {
                        statementDay !in 0..28 -> error = "账单日需在 1-28 或 0"
                        dueDay !in 0..28 -> error = "还款日需在 1-28 或 0"
                        limitText.isNotBlank() && parsedLimit == null -> error = "信用额度格式不正确"
                        else -> scope.launch {
                            submitting = true
                            error = null
                            val result = onSave(hidden, include, statementDay, dueDay, parsedLimit)
                            submitting = false
                            if (result.isSuccess) onDismiss() else error = result.exceptionOrNull()?.message
                        }
                    }
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@Composable
private fun RenameDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val tones = LocalTones.current
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("账户名称", style = MochiType.section, color = tones.ink) },
        text = { MochiTextField(name, { name = it }, label = "名称") },
        confirmButton = {
            Text("保存", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable { if (name.isNotBlank()) onConfirm(name.trim()) }.padding(8.dp))
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AddAccountDialog(
    vm: MochiViewModel,
    launch: AddAccountLaunch = AddAccountLaunch(),
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(launch.presetName) }
    var type by remember { mutableStateOf(launch.type) }
    var subtype by remember { mutableStateOf(launch.subtype) }
    var opening by remember { mutableStateOf("0.00") }
    var statementDayText by remember { mutableStateOf("") }
    var dueDayText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("新增账户", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text("快捷预设", style = MochiType.label, color = tones.muted)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    val presets = if (type == AccountType.ASSET) {
                        listOf(
                            "微信零钱" to AccountType.WALLET,
                            "支付宝" to AccountType.WALLET,
                            "储蓄卡" to AccountType.BANK,
                            "现金" to AccountType.CASH,
                            "理财基金" to AccountType.INVESTMENT,
                        )
                    } else {
                        listOf(
                            "信用卡" to AccountType.CREDIT,
                            "花呗" to AccountType.CREDIT,
                            "白条" to AccountType.CREDIT,
                            "分期欠款" to AccountType.PAYABLE,
                        )
                    }
                    presets.forEach { (label, pSub) ->
                        Pill(label, name == label && subtype == pSub, {
                            name = label
                            subtype = pSub
                        }, small = true)
                    }
                }
                Spacer(Modifier.height(10.dp))
                MochiTextField(name, { name = it }, label = "账户名称", placeholder = "例如：招商银行卡")
                Spacer(Modifier.height(8.dp))
                Text("类型", style = MochiType.label, color = tones.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Pill("资产", type == AccountType.ASSET, { type = AccountType.ASSET; subtype = AccountType.WALLET })
                    Pill("负债", type == AccountType.LIABILITY, { type = AccountType.LIABILITY; subtype = AccountType.CREDIT })
                }
                Spacer(Modifier.height(8.dp))
                Text("账户种类", style = MochiType.label, color = tones.muted)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    if (type == AccountType.ASSET) {
                        listOf(
                            AccountType.WALLET to "电子钱包",
                            AccountType.BANK to "银行卡",
                            AccountType.CASH to "现金",
                            AccountType.INVESTMENT to "投资",
                        ).forEach { (value, label) -> Pill(label, subtype == value, { subtype = value }, small = true) }
                    } else {
                        listOf(
                            AccountType.CREDIT to "信用卡",
                            AccountType.PAYABLE to "应付",
                        ).forEach { (value, label) -> Pill(label, subtype == value, { subtype = value }, small = true) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                MochiTextField(
                    opening,
                    { opening = it.filter { c -> c.isDigit() || c == '.' } },
                    label = if (type == AccountType.LIABILITY) "初始欠款（0 表示已结清）" else "期初余额",
                    keyboardType = KeyboardType.Decimal,
                )
                if (type == AccountType.LIABILITY) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochiTextField(
                            statementDayText,
                            { statementDayText = it.filter { c -> c.isDigit() }.take(2) },
                            label = "账单日 (1-28)",
                            placeholder = "可选",
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f),
                        )
                        MochiTextField(
                            dueDayText,
                            { dueDayText = it.filter { c -> c.isDigit() }.take(2) },
                            label = "还款日 (1-28)",
                            placeholder = "可选",
                            keyboardType = KeyboardType.Number,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (error != null) Text(error!!, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            Text(
                if (submitting) "创建中…" else "创建",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (submitting) tones.muted else tones.pine,
                modifier = Modifier.clickable {
                    if (submitting) return@clickable
                    val openingMinor = Money.parseToMinor(opening)
                    val sDay = statementDayText.toIntOrNull() ?: 0
                    val dDay = dueDayText.toIntOrNull() ?: 0
                    when {
                        name.isBlank() -> error = "账户名称不能为空"
                        openingMinor == null || openingMinor < 0 -> error = "金额不合法"
                        type == AccountType.LIABILITY && (sDay !in 0..28 || dDay !in 0..28) -> error = "账单日与还款日需在 1-28 或留空"
                        else -> scope.launch {
                            submitting = true
                            val result = vm.createAccount(name.trim(), type, subtype, openingMinor)
                            result.onSuccess { created ->
                                if (type == AccountType.LIABILITY && (sDay > 0 || dDay > 0)) {
                                    vm.updateAccountPreferences(created.id, false, true, sDay, dDay)
                                }
                            }
                            submitting = false
                            if (result.isSuccess) onDismiss() else error = result.exceptionOrNull()?.message
                        }
                    }
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TransferDialog(
    vm: MochiViewModel,
    accounts: List<AccountWithBalance>,
    launch: TransferLaunch = TransferLaunch(),
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var from by remember { mutableStateOf(launch.fromId ?: accounts.firstOrNull()?.account?.id) }
    var to by remember {
        mutableStateOf(
            launch.toId?.takeIf { it != from } ?: accounts.firstOrNull { it.account.id != from }?.account?.id,
        )
    }
    var amount by remember { mutableStateOf(launch.amountMinor?.let { Money.inputText(it) }.orEmpty()) }
    var fee by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text(launch.title, style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.height(430.dp).verticalScroll(rememberScrollState())) {
                Text("转出", style = MochiType.label, color = tones.muted)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    accounts.forEach { row ->
                        Pill(row.account.name, from == row.account.id, { from = row.account.id }, small = true)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("转入", style = MochiType.label, color = tones.muted)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    accounts.filter { it.account.id != from }.forEach { row ->
                        Pill(row.account.name, to == row.account.id, { to = row.account.id }, small = true)
                    }
                }
                Spacer(Modifier.height(8.dp))
                MochiTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = "金额", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                MochiTextField(fee, { fee = it.filter { c -> c.isDigit() || c == '.' } }, label = "手续费（可选）", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(8.dp))
                MochiTextField(note, { note = it }, label = "备注（可选）")
                Text("资产账户之间转账不计收入/支出；信用卡还款会同时减少资产和负债。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 5.dp))
                if (error != null) Text(error!!, style = MochiType.note, color = tones.coral)
            }
        },
        confirmButton = {
            Text(
                if (submitting) "转账中…" else "确认转账",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (submitting) tones.muted else tones.pine,
                modifier = Modifier.clickable {
                    if (submitting) return@clickable
                    val minor = Money.parsePositiveMinor(amount)
                    val feeMinor = Money.parsePositiveMinor(fee) ?: 0
                    when {
                        from == null || to == null || from == to -> error = "转出和转入要是两个不同账户"
                        minor == null -> error = "请输入大于 0 的金额"
                        else -> scope.launch {
                            submitting = true
                            val result = vm.addTransfer(from!!, to!!, minor, System.currentTimeMillis(), note.trim(), feeMinor)
                            submitting = false
                            if (result.isSuccess) onDismiss() else error = result.exceptionOrNull()?.message
                        }
                    }
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

private fun openingDate(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
