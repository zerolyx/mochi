package com.mochi.ledger.feature.assets

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.AccountMovementEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CreditLimitStore
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.AccountingRules
import com.mochi.ledger.domain.DisplayStyle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.components.dateLabel
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private data class AccountDaySnapshot(
    val reconciliation: MochiRepository.AccountReconciliation?,
    val entries: List<EntryEntity>,
)

@Composable
internal fun AccountDetail(
    viewModel: AssetsViewModel,
    ledgerId: String?,
    row: AccountWithBalance,
    onBack: () -> Unit,
    onTransfer: () -> Unit,
    onRepay: () -> Unit,
    onOpenDetail: (String) -> Unit = {},
) {
    val tones = LocalTones.current
    val isLiability = row.account.type == AccountType.LIABILITY
    var recentEntries by remember(row.account.id) { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var flows by remember(row.account.id) { mutableStateOf<List<AccountMovementEntity>>(emptyList()) }
    var adjustments by remember(row.account.id) { mutableStateOf<List<AccountMovementEntity>>(emptyList()) }
    var cycle by remember(row.account.id) { mutableStateOf<MochiRepository.CreditCardCycle?>(null) }
    var balances by remember(row.account.id) { mutableStateOf<List<Pair<LocalDate, Long>>>(emptyList()) }
    var selectedDateText by rememberSaveable(row.account.id) { mutableStateOf(LocalDate.now().toString()) }
    val selectedDate = LocalDate.parse(selectedDateText)
    var daySnapshot by remember(row.account.id, ledgerId, selectedDate) { mutableStateOf<AccountDaySnapshot?>(null) }
    var dayError by remember(row.account.id, ledgerId, selectedDate) { mutableStateOf(false) }
    var includeNonAssetEntries by remember(row.account.id) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showRecalibrate by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showArchive by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(row.account.id, row.balanceMinor, row.account.statementDay, row.account.dueDay, ledgerId) {
        val today = LocalDate.now()
        recentEntries = runCatching {
            viewModel.entriesForRange(today.minusDays(90), today, ledgerId)
                .filter { AccountingRules.accountShareForEntry(it, row.account.id, row.account.type) != null }
                .sortedByDescending { it.occurredAt }
        }.getOrDefault(emptyList())
        flows = viewModel.accountMovements(row.account.id, limit = 100)
        adjustments = viewModel.accountAdjustments(row.account.id)
        cycle = runCatching { viewModel.creditCardCycle(row.account.id) }.getOrNull()
        balances = runCatching { viewModel.dailyBalances(row.account.id, 30) }.getOrDefault(emptyList())
    }
    LaunchedEffect(row.account.id, row.balanceMinor, ledgerId, selectedDate) {
        dayError = false
        runCatching {
            AccountDaySnapshot(
                reconciliation = viewModel.reconcileAccount(row.account.id, selectedDate),
                entries = viewModel.entriesForRange(selectedDate, selectedDate, ledgerId).filter {
                    AccountingRules.accountShareForEntry(it, row.account.id, row.account.type) != null
                },
            )
        }.onSuccess { daySnapshot = it }
            .onFailure { failure ->
                if (failure is CancellationException) throw failure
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
        AccountDetailHeader(
            name = row.account.name,
            onBack = onBack,
            onOpenSettings = { showSettings = true },
            onOpenRename = { showRename = true },
            onOpenArchive = { showArchive = true },
        )
        AccountDetailHeroCard(row = row, isLiability = isLiability, adjustments = adjustments)
        Spacer(Modifier.height(10.dp))
        AccountDetailActionButtons(
            isLiability = isLiability,
            onRepay = onRepay,
            onTransfer = onTransfer,
            onRecalibrate = { showRecalibrate = true },
        )
        if (isLiability) {
            Spacer(Modifier.height(10.dp))
            AccountCreditCycleCard(cycle = cycle, onOpenSettings = { showSettings = true })
        }
        Spacer(Modifier.height(10.dp))
        AccountBalanceReconciliationCard(
            row = row,
            isLiability = isLiability,
            balances = balances,
            selectedDate = selectedDate,
            daySnapshot = daySnapshot,
            dayError = dayError,
            includeNonAssetEntries = includeNonAssetEntries,
            onSelectDate = { selectedDateText = it.toString() },
            onOpenDetail = onOpenDetail,
        )
        if (error != null) {
            Text(error!!, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 6.dp))
        }
        AccountRecentEntriesSection(
            row = row,
            recentEntries = recentEntries,
            includeNonAssetEntries = includeNonAssetEntries,
            onToggleNonAsset = { includeNonAssetEntries = !includeNonAssetEntries },
            onOpenDetail = onOpenDetail,
        )
        AccountMovementsSection(flows = flows)
        AccountAdjustmentsSection(adjustments = adjustments)
        Text(
            "当前余额 = 期初余额 ${Money.formatMinor(row.account.openingBalanceMinor)} + " +
                "已确认资金流水合计 ${Money.formatMinor(row.balanceMinor - row.account.openingBalanceMinor)}。",
            style = MochiType.note,
            color = tones.muted,
            modifier = Modifier.padding(vertical = 12.dp),
        )
        Spacer(Modifier.height(20.dp))
    }

    AccountDetailDialogsHost(
        viewModel = viewModel,
        row = row,
        flags = AccountDetailDialogFlags(showRecalibrate, showRename, showSettings, showArchive),
        actions = AccountDetailDialogActions(
            onDismissRecalibrate = { showRecalibrate = false },
            onDismissRename = { showRename = false },
            onDismissSettings = { showSettings = false },
            onDismissArchive = { showArchive = false },
            onError = { error = it },
            onBackAfterArchive = onBack,
        ),
    )
}

@Composable
private fun AccountDetailHeader(
    name: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenArchive: () -> Unit,
) {
    val tones = LocalTones.current
    var showAccountMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                key = "chevron-left",
                tint = tones.inkSoft,
                modifier = Modifier.size(20.dp).semantics { contentDescription = "返回" },
                strokeWidthDp = 1.8f,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(name, style = MochiType.title, color = tones.ink, modifier = Modifier.weight(1f))
        Box {
            TextButton(onClick = { showAccountMenu = true }) {
                MochiGlyph(
                    key = "more",
                    tint = tones.inkSoft,
                    modifier = Modifier.size(20.dp).semantics { contentDescription = "更多账户操作" },
                )
            }
            DropdownMenu(
                expanded = showAccountMenu,
                onDismissRequest = { showAccountMenu = false },
                containerColor = tones.card,
            ) {
                DropdownMenuItem(text = { Text("账户设置", color = tones.ink) }, onClick = {
                    showAccountMenu = false
                    onOpenSettings()
                })
                DropdownMenuItem(text = { Text("改名", color = tones.ink) }, onClick = {
                    showAccountMenu = false
                    onOpenRename()
                })
                DropdownMenuItem(text = { Text("归档", color = tones.coral) }, onClick = {
                    showAccountMenu = false
                    onOpenArchive()
                })
            }
        }
    }
}

@Composable
private fun AccountDetailHeroCard(
    row: AccountWithBalance,
    isLiability: Boolean,
    adjustments: List<AccountMovementEntity>,
) {
    val tones = LocalTones.current
    val balanceColor = when {
        isLiability && row.balanceMinor > 0L -> tones.coral
        !isLiability && row.balanceMinor < 0L -> tones.coral
        else -> tones.ink
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(tones.card)
            .padding(18.dp),
    ) {
        Text(if (isLiability) "账面待还" else "账面余额", style = MochiType.note, color = tones.muted)
        Text(Money.formatMinor(row.balanceMinor), style = MochiType.display, color = balanceColor)
        Text(
            "期初 ${Money.formatMinor(row.account.openingBalanceMinor)} · 开账日 ${openingDate(row.account.openingDate)}",
            style = MochiType.note,
            color = tones.muted,
        )
        Text(
            adjustments.firstOrNull()?.let { "最近盘点 ${dateLabel(it.occurredAt)}" } ?: "按已确认的资金流水计算",
            style = MochiType.note,
            color = tones.muted,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountDetailActionButtons(
    isLiability: Boolean,
    onRepay: () -> Unit,
    onTransfer: () -> Unit,
    onRecalibrate: () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (isLiability) {
            MochiButton("立即还款", onRepay)
            MochiButton("校准欠款", onRecalibrate, primary = false)
        } else {
            MochiButton("余额盘点", onRecalibrate)
            MochiButton("转账", onTransfer, primary = false)
        }
    }
}

@Composable
private fun AccountCreditCycleCard(
    cycle: MochiRepository.CreditCardCycle?,
    onOpenSettings: () -> Unit,
) {
    val tones = LocalTones.current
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
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        if (cycle != null) {
            Text("账期 ${cycle.startDate} — ${cycle.endDate} · 还款日 ${cycle.dueDate}", style = MochiType.note, color = tones.muted)
            val summary = "本期消费 ${Money.formatMinor(cycle.spentMinor)} · " +
                "上期账单 ${Money.formatMinor(cycle.previousStatementMinor)} · 待还 ${Money.formatMinor(cycle.balanceMinor)}"
            Text(summary, style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.inkSoft, modifier = Modifier.padding(top = 4.dp))
        } else {
            Text(
                "尚未设置账单日与还款日；设置后自动统计当期未出账与已出账消费。",
                style = MochiType.note,
                color = tones.muted,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountBalanceReconciliationCard(
    row: AccountWithBalance,
    isLiability: Boolean,
    balances: List<Pair<LocalDate, Long>>,
    selectedDate: LocalDate,
    daySnapshot: AccountDaySnapshot?,
    dayError: Boolean,
    includeNonAssetEntries: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val tones = LocalTones.current
    val ctx = LocalContext.current
    val mask = DisplayStyle.maskAmounts
    MochiCard {
        Text("余额变化与核对", style = MochiType.section, color = tones.ink)
        if (balances.isNotEmpty() && !mask) {
            Text(
                if (isLiability) "近 30 天待还 · 点曲线选择一天" else "近 30 天余额 · 点曲线选择一天",
                style = MochiType.note,
                color = tones.muted,
            )
            BalanceTrend(balances, isLiability, selectedDate, onSelectDate)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(selectedDate.toString(), style = MochiType.small, color = tones.muted, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                val zone = ZoneId.systemDefault()
                DatePickerDialog(
                    ctx,
                    { _, year, month, day -> onSelectDate(LocalDate.of(year, month + 1, day)) },
                    selectedDate.year,
                    selectedDate.monthValue - 1,
                    selectedDate.dayOfMonth,
                ).apply {
                    datePicker.maxDate = LocalDate.now(zone).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
                }.show()
            }) { Text("选择日期", color = tones.pine) }
        }
        if (daySnapshot == null) {
            Text(if (dayError) "暂时无法读取当天数据" else "正在读取当天数据…", style = MochiType.note, color = tones.muted)
        } else {
            AccountDaySnapshotBody(
                row = row,
                isLiability = isLiability,
                selectedDate = selectedDate,
                snapshot = daySnapshot,
                includeNonAssetEntries = includeNonAssetEntries,
                onOpenDetail = onOpenDetail,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountDaySnapshotBody(
    row: AccountWithBalance,
    isLiability: Boolean,
    selectedDate: LocalDate,
    snapshot: AccountDaySnapshot,
    includeNonAssetEntries: Boolean,
    onOpenDetail: (String) -> Unit,
) {
    val tones = LocalTones.current
    snapshot.reconciliation?.let { reconciliation ->
        Text(
            "${if (isLiability) "当日待还" else "当日余额"} ${Money.formatMinor(reconciliation.closingMinor)}",
            style = MochiType.subMoney,
            color = tones.ink,
        )
        val openingDay = Instant.ofEpochMilli(row.account.openingDate).atZone(ZoneId.systemDefault()).toLocalDate()
        if (!selectedDate.isBefore(openingDay)) {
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("当日本账本流水", style = MochiType.small.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
        if (dayNonAssetCount > 0 && !includeNonAssetEntries) {
            Text("另有 $dayNonAssetCount 笔未影响余额", style = MochiType.note, color = tones.muted)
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
        AccountDayEntryRow(entry = entry, account = row.account, onClick = { onOpenDetail(entry.id) })
    }
}

@Composable
private fun AccountDayEntryRow(
    entry: EntryEntity,
    account: com.mochi.ledger.data.AccountEntity,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val share = AccountingRules.accountShareForEntry(entry, account.id, account.type)
    val displayMinor = share?.shareMinor ?: entry.amountMinor
    val amountText = formatAccountEntryAmount(entry, account.id, displayMinor)
    val subtitle = buildList {
        if (share?.isSplit == true) add("整单 ${Money.formatMinor(share.totalMinor)} · 多账户分摊")
        if (!entry.affectsAssets) add("未影响余额")
    }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.merchant.ifBlank { entry.note.ifBlank { EntryType.label(entry.type) } }, style = MochiType.body, color = tones.ink)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MochiType.note, color = tones.muted)
        }
        Text(amountText, style = MochiType.subMoney, color = tones.ink)
        MochiGlyph("chevron-right", tones.muted, Modifier.size(12.dp), 1.7f)
    }
}

@Composable
private fun AccountRecentEntriesSection(
    row: AccountWithBalance,
    recentEntries: List<EntryEntity>,
    includeNonAssetEntries: Boolean,
    onToggleNonAsset: () -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val tones = LocalTones.current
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
            Pill(text = "含未入账导入 ($nonAssetCount)", selected = includeNonAssetEntries, onClick = onToggleNonAsset, small = true)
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
                AccountRecentEntryRow(entry = entry, row = row, onClick = { onOpenDetail(entry.id) })
                if (index != visibleRecentEntries.lastIndex) HorizontalDivider(color = tones.line.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun AccountRecentEntryRow(
    entry: EntryEntity,
    row: AccountWithBalance,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val share = AccountingRules.accountShareForEntry(entry, row.account.id, row.account.type)
    val displayMinor = share?.shareMinor ?: entry.amountMinor
    val amountText = formatAccountEntryAmount(entry, row.account.id, displayMinor)
    val subtitle = buildList {
        add(dateLabel(entry.occurredAt))
        add(EntryType.label(entry.type))
        if (share?.isSplit == true) add("整单 ${Money.formatMinor(share.totalMinor)} · 多账户分摊")
        if (!entry.affectsAssets) add("未影响余额")
    }.joinToString(" · ")
    val isTransferIn = entry.type in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY) && entry.counterAccountId == row.account.id
    val amountColor = when {
        entry.type == EntryType.INCOME -> tones.sage
        isTransferIn -> tones.pine
        else -> tones.ink
    }
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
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
            Text(subtitle, style = MochiType.note, color = tones.muted)
        }
        Text(amountText, style = MochiType.subMoney.copy(fontSize = 13.sp), color = amountColor)
        Spacer(Modifier.width(4.dp))
        MochiGlyph("chevron-right", tones.muted, Modifier.size(12.dp), 1.7f)
    }
}

@Composable
private fun AccountMovementsSection(flows: List<AccountMovementEntity>) {
    if (flows.isEmpty()) return
    val tones = LocalTones.current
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

@Composable
private fun AccountAdjustmentsSection(adjustments: List<AccountMovementEntity>) {
    if (adjustments.isEmpty()) return
    val tones = LocalTones.current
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

private data class AccountDetailDialogFlags(
    val showRecalibrate: Boolean,
    val showRename: Boolean,
    val showSettings: Boolean,
    val showArchive: Boolean,
)

private data class AccountDetailDialogActions(
    val onDismissRecalibrate: () -> Unit,
    val onDismissRename: () -> Unit,
    val onDismissSettings: () -> Unit,
    val onDismissArchive: () -> Unit,
    val onError: (String?) -> Unit,
    val onBackAfterArchive: () -> Unit,
)

@Composable
private fun AccountDetailDialogsHost(
    viewModel: AssetsViewModel,
    row: AccountWithBalance,
    flags: AccountDetailDialogFlags,
    actions: AccountDetailDialogActions,
) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    if (flags.showRecalibrate) {
        RecalibrateDialog(
            current = row.balanceMinor,
            liability = row.account.type == AccountType.LIABILITY,
            onConfirm = { actual, reason -> viewModel.recalibrate(row.account.id, actual, reason) },
            onDismiss = actions.onDismissRecalibrate,
        )
    }
    if (flags.showRename) {
        RenameDialog(
            initial = row.account.name,
            onConfirm = { name ->
                scope.launch {
                    val result = viewModel.renameAccount(row.account.id, name)
                    if (result.isSuccess) actions.onDismissRename() else actions.onError(result.exceptionOrNull()?.message)
                }
            },
            onDismiss = actions.onDismissRename,
        )
    }
    if (flags.showSettings) {
        AccountSettingsDialog(
            account = row.account,
            initialCreditLimitMinor = CreditLimitStore.get(ctx, row.account.id),
            onDismiss = actions.onDismissSettings,
            onSave = { hidden, include, statementDay, dueDay, limitMinor ->
                CreditLimitStore.set(ctx, row.account.id, limitMinor)
                viewModel.updateAccountPreferences(row.account.id, hidden, include, statementDay, dueDay)
            },
            onMove = { delta -> scope.launch { viewModel.moveAccount(row.account.id, delta) } },
        )
    }
    if (flags.showArchive) {
        MochiAlertDialog(
            title = "归档这个账户？",
            text = "余额不为 0 时不能归档；归档后历史流水仍保留，但不再计入净资产。",
            confirmLabel = "归档",
            onConfirm = {
                scope.launch {
                    val result = viewModel.archiveAccount(row.account.id)
                    actions.onDismissArchive()
                    if (result.isSuccess) actions.onBackAfterArchive() else actions.onError(result.exceptionOrNull()?.message)
                }
            },
            onDismiss = actions.onDismissArchive,
        )
    }
}

private fun formatAccountEntryAmount(entry: EntryEntity, accountId: String, displayMinor: Long): String =
    if (entry.type in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)) {
        if (entry.counterAccountId == accountId) "+${Money.formatMinor(displayMinor)}"
        else "-${Money.formatMinor(displayMinor)}"
    } else {
        Money.formatForType(entry.type, displayMinor)
    }

@Composable
internal fun BalanceTrend(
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
        if (maximum > 0) Text(Money.formatMinor(maximum), style = MochiType.note, color = tones.muted)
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
                drawLine(tones.muted.copy(alpha = 0.42f), Offset(0f, baseline), Offset(size.width, baseline), strokeWidth = 1.dp.toPx())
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
                        Modifier.weight(1f).fillMaxHeight()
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
