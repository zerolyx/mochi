package com.mochi.ledger.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.LoanStatus
import com.mochi.ledger.data.LoanWithPaid
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.FinanceSummaryCard
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Composable
fun LoanScreen(vm: MochiViewModel, onBack: () -> Unit, onOpenEntry: (String) -> Unit = {}) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val loans by vm.loans.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var payTarget by remember { mutableStateOf<LoanWithPaid?>(null) }
    var flowTarget by remember { mutableStateOf<LoanWithPaid?>(null) }
    var deleteTarget by remember { mutableStateOf<LoanWithPaid?>(null) }
    // error 只在对应对话框内显示；submitting 防止确认按钮连点导致重复还款/重复新建。
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    val assetAccounts = accounts.map { it.account }.filter {
        !it.archived && !it.hidden && it.type == AccountType.ASSET
    }
    val today = LocalDate.now()
    fun remaining(item: LoanWithPaid) = (item.loan.principalMinor - item.paidMinor).coerceAtLeast(0)
    val receivables = loans.filter { it.loan.direction == "lend" && it.loan.status != LoanStatus.CLOSED }
        .sortedWith(compareBy<LoanWithPaid> { it.loan.dueDate ?: Long.MAX_VALUE }.thenByDescending { it.loan.occurredAt })
    val payables = loans.filter { it.loan.direction == "borrow" && it.loan.status != LoanStatus.CLOSED }
        .sortedWith(compareBy<LoanWithPaid> { it.loan.dueDate ?: Long.MAX_VALUE }.thenByDescending { it.loan.occurredAt })
    val closedLoans = loans.filter { it.loan.status == LoanStatus.CLOSED }
    val receivableMinor = receivables.sumOf(::remaining)
    val payableMinor = payables.sumOf(::remaining)
    val overdueCount = (receivables + payables).count { item ->
        item.loan.dueDate?.let { due ->
            Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).toLocalDate().isBefore(today)
        } == true
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "借出与借入",
            onBack = onBack,
            actions = {
                GlyphAction("新建", "plus", { error = null; showCreate = true })
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        ) {
            item(key = "summary") {
                FinanceSummaryCard(
                    title = "借贷总览",
                    caption = "${receivables.size + payables.size} 笔未结清 · ${overdueCount} 笔已逾期",
                    stats = listOf(
                        "待收本金" to Money.formatMinor(receivableMinor),
                        "待还本金" to Money.formatMinor(payableMinor),
                    ),
                    accent = tones.pine,
                )
            }
            if (loans.isEmpty()) {
                item(key = "empty") {
                    MochiCard {
                        Text("还没有借贷记录", style = MochiType.section, color = tones.ink)
                        Text("本金只影响账户余额；利息按借入或借出方向记入支出或收入。", style = MochiType.note, color = tones.muted)
                    }
                }
            }
            if (receivables.isNotEmpty()) {
                item(key = "receivables-title") {
                    LoanSectionTitle("待收 · 借出 ${Money.formatMinor(receivableMinor)}")
                }
                items(receivables, key = { it.loan.id }) { item ->
                    LoanRow(item, today, onOpenFlow = { flowTarget = item }, onPay = {
                        error = null
                        payTarget = item
                    }, onDelete = {
                        error = null
                        deleteTarget = item
                    })
                }
            }
            if (payables.isNotEmpty()) {
                item(key = "payables-title") {
                    LoanSectionTitle("待还 · 借入 ${Money.formatMinor(payableMinor)}")
                }
                items(payables, key = { it.loan.id }) { item ->
                    LoanRow(item, today, onOpenFlow = { flowTarget = item }, onPay = {
                        error = null
                        payTarget = item
                    }, onDelete = {
                        error = null
                        deleteTarget = item
                    })
                }
            }
            if (closedLoans.isNotEmpty()) {
                item(key = "closed-title") { LoanSectionTitle("已结清 · ${closedLoans.size} 笔") }
                items(closedLoans, key = { it.loan.id }) { item ->
                    LoanRow(item, today, onOpenFlow = { flowTarget = item }, onPay = {}, onDelete = {
                        error = null
                        deleteTarget = item
                    })
                }
            }
            item(key = "note") {
                Text(
                    "本金只影响账户余额和待收/待还；收回的借出利息计收入，借款利息与手续费计支出。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }

    if (showCreate) {
        CreateLoanDialog(
            accounts = assetAccounts,
            submitting = submitting,
            submitError = error,
            onDismiss = { showCreate = false },
            onCreate = { counterparty, direction, principal, accountId, due, note ->
                if (submitting) return@CreateLoanDialog
                submitting = true
                error = null
                scope.launch {
                    try {
                        val result = vm.createLoan(counterparty, direction, principal, accountId, due, note)
                        if (result.isSuccess) {
                            showCreate = false
                        } else {
                            error = result.exceptionOrNull()?.message ?: "保存失败，请重试"
                        }
                    } finally {
                        submitting = false
                    }
                }
            },
        )
    }
    payTarget?.let { item ->
        PayLoanDialog(
            item = item,
            accounts = assetAccounts,
            submitting = submitting,
            submitError = error,
            onDismiss = { payTarget = null },
            onConfirm = { principal, interest, accountId ->
                if (submitting) return@PayLoanDialog
                submitting = true
                error = null
                scope.launch {
                    try {
                        val result = vm.payLoan(item.loan.id, principal, interest, accountId)
                        if (result.isSuccess) {
                            payTarget = null
                        } else {
                            error = result.exceptionOrNull()?.message ?: "登记失败，请重试"
                        }
                    } finally {
                        submitting = false
                    }
                }
            },
        )
    }
    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { if (!submitting) deleteTarget = null },
            containerColor = tones.card,
            title = { Text("删除借贷记录？", style = MochiType.section, color = tones.ink) },
            text = {
                Column {
                    Text(
                        "「${item.loan.counterparty}」本金 ${Money.formatMinor(item.loan.principalMinor)}" +
                            (if (item.paidMinor > 0) "，已登记还款 ${Money.formatMinor(item.paidMinor)}" else "") + "。",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "本金和还款流水会一起删除，账户余额回到记账前。删除后不能恢复。",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                    error?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MochiType.note, color = tones.coral)
                    }
                }
            },
            confirmButton = {
                MochiButton(
                    text = if (submitting) "删除中…" else "确认删除",
                    onClick = {
                        if (!submitting) {
                            submitting = true
                            error = null
                            scope.launch {
                                try {
                                    val result = vm.deleteLoan(item.loan.id)
                                    if (result.isSuccess) deleteTarget = null
                                    else error = result.exceptionOrNull()?.message ?: "删除失败，请重试"
                                } finally {
                                    submitting = false
                                }
                            }
                        }
                    },
                    enabled = !submitting,
                )
            },
            dismissButton = {
                Text(
                    "取消",
                    style = MochiType.small,
                    color = tones.muted,
                    modifier = Modifier
                        .clickable { if (!submitting) deleteTarget = null }
                        .padding(8.dp),
                )
            },
        )
    }
    flowTarget?.let { item ->
        LoanFlowDialog(
            vm = vm,
            item = item,
            onDismiss = { flowTarget = null },
            onOpenEntry = { entryId ->
                flowTarget = null
                onOpenEntry(entryId)
            },
        )
    }
}

@Composable
private fun LoanSectionTitle(title: String) {
    SectionHead(title)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LoanRow(
    item: LoanWithPaid,
    today: LocalDate,
    onOpenFlow: () -> Unit,
    onPay: () -> Unit,
    onDelete: () -> Unit,
) {
    val tones = LocalTones.current
    val loan = item.loan
    val remaining = (loan.principalMinor - item.paidMinor).coerceAtLeast(0)
    val percent = if (loan.principalMinor <= 0) 0 else (item.paidMinor * 100 / loan.principalMinor).toInt()
    val dueDate = loan.dueDate?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
    }
    val dueLabel = when {
        loan.status == LoanStatus.CLOSED -> "已结清"
        dueDate == null -> "未设到期日"
        dueDate.isBefore(today) -> "已逾期 ${ChronoUnit.DAYS.between(dueDate, today)} 天"
        dueDate == today -> "今天到期"
        else -> "${ChronoUnit.DAYS.between(today, dueDate)} 天后到期"
    }
    val dueColor = if (dueDate?.isBefore(today) == true && loan.status != LoanStatus.CLOSED) tones.coral else tones.muted
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 9.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(tones.card)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(loan.counterparty, style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                Text(
                    "${if (loan.direction == "lend") "借出 · 待收" else "借入 · 待还"}  ·  $dueLabel",
                    style = MochiType.note,
                    color = dueColor,
                )
            }
            Text(
                Money.formatMinor(remaining),
                style = MochiType.subMoney.copy(fontSize = 15.sp),
                color = if (loan.direction == "lend") tones.sage else tones.coral,
            )
        }
        Spacer(Modifier.height(7.dp))
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)).background(tones.soft),
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .fillMaxWidth((item.paidMinor.toFloat() / loan.principalMinor.coerceAtLeast(1)).coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(tones.pine),
            )
        }
        Text(
            "已还本金 ${Money.formatMinor(item.paidMinor)} / 原始本金 ${Money.formatMinor(loan.principalMinor)} · $percent%",
            style = MochiType.note,
            color = tones.muted,
            modifier = Modifier.padding(top = 4.dp),
        )
        dueDate?.let {
            Text("到期日 ${it.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))}", style = MochiType.note, color = tones.muted)
        }
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 7.dp),
        ) {
            if (loan.status != LoanStatus.CLOSED) {
                MochiButton(if (loan.direction == "lend") "登记收回" else "登记还款", onPay)
            }
            Text(
                "查看流水",
                style = MochiType.note,
                color = tones.pine,
                modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable(onClick = onOpenFlow).padding(7.dp),
            )
            Text(
                "删除",
                style = MochiType.note,
                color = tones.coral,
                modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable(onClick = onDelete).padding(7.dp),
            )
        }
    }
}

@Composable
private fun LoanFlowDialog(
    vm: MochiViewModel,
    item: LoanWithPaid,
    onDismiss: () -> Unit,
    onOpenEntry: (String) -> Unit,
) {
    val tones = LocalTones.current
    var payments by remember(item.loan.id) { mutableStateOf<List<com.mochi.ledger.data.LoanPaymentEntity>>(emptyList()) }
    var interestEntryTypes by remember(item.loan.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loaded by remember(item.loan.id) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(item.loan.id) {
        payments = runCatching { vm.loanPayments(item.loan.id) }.getOrDefault(emptyList())
        interestEntryTypes = payments.mapNotNull { it.interestEntryId }.associateWith { entryId ->
            runCatching { vm.entry(entryId)?.type.orEmpty() }.getOrDefault("")
        }
        loaded = true
    }
    val remaining = (item.loan.principalMinor - item.paidMinor).coerceAtLeast(0)
    val dateFormat = java.time.format.DateTimeFormatter.ofPattern("yyyy.MM.dd")
    fun dateOf(millis: Long): String =
        java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(dateFormat)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("${item.loan.counterparty} · 关联流水", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "本金 ${Money.formatMinor(item.loan.principalMinor)} · 已还 ${Money.formatMinor(item.paidMinor)} · 剩余 ${Money.formatMinor(remaining)}",
                    style = MochiType.note,
                    color = tones.muted,
                )
                Spacer(Modifier.height(9.dp))
                Text("本金记录", style = MochiType.label, color = tones.muted)
                val principalEntryId = item.loan.entryId
                if (principalEntryId == null) {
                    Text("这笔旧数据没有关联本金流水，可在账单里按对方名称查找。", style = MochiType.note, color = tones.muted)
                } else {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).clickable { onOpenEntry(principalEntryId) }
                            .padding(vertical = 7.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(if (item.loan.direction == "lend") "借出本金" else "借入本金", style = MochiType.small, color = tones.ink)
                            Text(dateOf(item.loan.occurredAt), style = MochiType.note, color = tones.muted)
                        }
                        Text(Money.formatMinor(item.loan.principalMinor), style = MochiType.small, color = tones.ink)
                        Text("  ›", style = MochiType.small, color = tones.muted)
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    if (item.loan.direction == "lend") "收回本金 / 利息收入" else "归还本金 / 利息支出",
                    style = MochiType.label,
                    color = tones.muted,
                )
                if (loaded && payments.isEmpty()) {
                    Text("还没有登记过还款。", style = MochiType.note, color = tones.muted)
                }
                payments.forEach { payment ->
                    if (payment.principalMinor > 0) {
                        LoanFlowRow(
                            title = if (item.loan.direction == "lend") "收回本金" else "归还本金",
                            amount = payment.principalMinor,
                            date = dateOf(payment.occurredAt),
                            entryId = payment.entryId,
                            onOpenEntry = onOpenEntry,
                        )
                    }
                    if (payment.interestMinor > 0) {
                        val savedInterestType = payment.interestEntryId?.let(interestEntryTypes::get)
                        val interestTitle = when (savedInterestType) {
                            com.mochi.ledger.data.EntryType.INCOME -> "利息收入"
                            com.mochi.ledger.data.EntryType.EXPENSE -> "利息 / 手续费支出"
                            else -> if (item.loan.direction == "lend") "利息收入" else "利息支出"
                        }
                        LoanFlowRow(
                            title = interestTitle,
                            amount = payment.interestMinor,
                            date = dateOf(payment.occurredAt),
                            entryId = payment.interestEntryId,
                            onOpenEntry = onOpenEntry,
                        )
                    }
                }
                if (item.loan.status == LoanStatus.CLOSED) {
                    Spacer(Modifier.height(8.dp))
                    Text("已结清；历史记录仍可逐笔核对。", style = MochiType.note, color = tones.pine)
                }
            }
        },
        confirmButton = {
            Text("关闭", style = MochiType.small, color = tones.pine, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
    )
}

@Composable
private fun LoanFlowRow(
    title: String,
    amount: Long,
    date: String,
    entryId: String?,
    onOpenEntry: (String) -> Unit,
) {
    val tones = LocalTones.current
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .then(if (entryId != null) Modifier.clickable { onOpenEntry(entryId) } else Modifier)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("$title · ${Money.formatMinor(amount)}", style = MochiType.small, color = tones.inkSoft)
            Text(date, style = MochiType.note, color = tones.muted)
        }
        if (entryId != null) Text("›", style = MochiType.small, color = tones.muted)
        else Text("无关联", style = MochiType.note, color = tones.muted)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CreateLoanDialog(
    accounts: List<com.mochi.ledger.data.AccountEntity>,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onCreate: (String, String, Long, String, LocalDate?, String) -> Unit,
) {
    val tones = LocalTones.current
    var counterparty by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf("lend") }
    var principal by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(accounts.firstOrNull { it.type == AccountType.ASSET }?.id) }
    var dueText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = {
            Column {
                Text("新建借贷", style = MochiType.section, color = tones.ink)
                (error ?: submitError)?.let { Text(it, style = MochiType.note, color = tones.coral) }
            }
        },
        text = {
            Column(Modifier.height(440.dp).verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("借出", direction == "lend", { direction = "lend" }, small = true)
                    Pill("借入", direction == "borrow", { direction = "borrow" }, small = true)
                }
                Spacer(Modifier.height(7.dp))
                MochiTextField(counterparty, { counterparty = it }, label = "对方 / 用途", placeholder = "例如：朋友借款")
                Spacer(Modifier.height(7.dp))
                MochiTextField(principal, { principal = it.filter { c -> c.isDigit() || c == '.' } }, label = "本金", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(7.dp))
                Text("资金账户", style = MochiType.label, color = tones.muted)
                if (accounts.isEmpty()) {
                    Text("还没有可用资金账户。请先添加现金、钱包或银行卡账户。", style = MochiType.note, color = tones.coral)
                } else {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        accounts.forEach { account ->
                            Pill(account.name, accountId == account.id, { accountId = account.id }, small = true)
                        }
                    }
                }
                Spacer(Modifier.height(7.dp))
                MochiTextField(dueText, { dueText = it }, label = "到期日（可选，yyyy-MM-dd）")
                Spacer(Modifier.height(7.dp))
                MochiTextField(note, { note = it }, label = "备注（可选）")
                Text("借出：账户减少，形成应收；借入：账户增加，形成应付。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 5.dp))
            }
        },
        confirmButton = {
            Text(
                "保存",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (submitting) tones.muted else tones.pine,
                modifier = Modifier.clickable(enabled = !submitting) {
                    val minor = Money.parsePositiveMinor(principal)
                    val due = dueText.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    when {
                        counterparty.isBlank() -> error = "对方/用途不能为空"
                        minor == null -> error = "本金要大于 0"
                        accountId == null -> error = "先选资金账户"
                        dueText.isNotBlank() && due == null -> error = "日期格式不对"
                        else -> {
                            error = null
                            onCreate(counterparty.trim(), direction, minor, accountId!!, due, note.trim())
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
private fun PayLoanDialog(
    item: LoanWithPaid,
    accounts: List<com.mochi.ledger.data.AccountEntity>,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long, String) -> Unit,
) {
    val tones = LocalTones.current
    val remaining = (item.loan.principalMinor - item.paidMinor).coerceAtLeast(0)
    var principal by remember { mutableStateOf(Money.inputText(remaining)) }
    var interest by remember { mutableStateOf("0.00") }
    var accountId by remember {
        mutableStateOf(accounts.firstOrNull { it.id == item.loan.accountId }?.id ?: accounts.firstOrNull()?.id)
    }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = {
            Column {
                Text(if (item.loan.direction == "lend") "登记收回" else "登记还款", style = MochiType.section, color = tones.ink)
                (error ?: submitError)?.let { Text(it, style = MochiType.note, color = tones.coral) }
            }
        },
        text = {
            Column {
                Text("剩余本金 ${Money.formatMinor(remaining)}", style = MochiType.note, color = tones.muted)
                Spacer(Modifier.height(7.dp))
                MochiTextField(principal, { principal = it.filter { c -> c.isDigit() || c == '.' } }, label = "本次本金", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(7.dp))
                MochiTextField(
                    interest,
                    { interest = it.filter { c -> c.isDigit() || c == '.' } },
                    label = if (item.loan.direction == "lend") "本次利息收入" else "本次利息 / 手续费",
                    keyboardType = KeyboardType.Decimal,
                )
                Spacer(Modifier.height(7.dp))
                Text("资金账户", style = MochiType.label, color = tones.muted)
                if (accounts.isEmpty()) {
                    Text("还没有可用资金账户。请先添加现金、钱包或银行卡账户。", style = MochiType.note, color = tones.coral)
                } else {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        accounts.forEach { account ->
                            Pill(account.name, accountId == account.id, { accountId = account.id }, small = true)
                        }
                    }
                }
                val principalMinor = Money.parseToMinor(principal) ?: 0L
                val interestMinor = Money.parseToMinor(interest) ?: 0L
                val cashChange = principalMinor + interestMinor
                Text(
                    "本次账户${if (item.loan.direction == "lend") "增加" else "减少"} ${Money.formatMinor(cashChange)}；其中本金 ${Money.formatMinor(principalMinor)}，" +
                        if (item.loan.direction == "lend") "利息记收入。" else "利息与手续费记支出。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(top = 7.dp),
                )
            }
        },
        confirmButton = {
            Text(
                "确认",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (submitting) tones.muted else tones.pine,
                modifier = Modifier.clickable(enabled = !submitting) {
                    val p = Money.parseToMinor(principal) ?: 0
                    val i = Money.parseToMinor(interest) ?: 0
                    when {
                        p < 0 || i < 0 -> error = "金额不能为负"
                        p == 0L && i == 0L -> error = "本金和利息不能都为 0"
                        p > remaining -> error = "本金不能超过剩余"
                        accountId == null -> error = "先选账户"
                        else -> {
                            error = null
                            onConfirm(p, i, accountId!!)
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
