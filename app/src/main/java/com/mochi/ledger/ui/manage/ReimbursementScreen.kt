package com.mochi.ledger.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.ClaimStatus
import com.mochi.ledger.data.ReimbursementEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.launch

@Composable
fun ReimbursementScreen(vm: MochiViewModel, onBack: () -> Unit, onOpenBills: () -> Unit = {}) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val claims by vm.reimbursements.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("all") }
    var actionTarget by remember { mutableStateOf<ReimbursementEntity?>(null) }
    var receiveTarget by remember { mutableStateOf<ReimbursementEntity?>(null) }
    var cancelTarget by remember { mutableStateOf<ReimbursementEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var receiveError by remember { mutableStateOf<String?>(null) }
    var receiveSubmitting by remember { mutableStateOf(false) }

    val totalClaim = claims.sumOf { it.amountMinor }
    val totalReceived = claims.sumOf { it.receivedMinor }
    val pendingClaims = claims.count { it.status != ClaimStatus.SETTLED && it.status != ClaimStatus.CANCELLED }
    val pendingAmount = claims.sumOf { (it.amountMinor - it.receivedMinor).coerceAtLeast(0) }

    val visibleClaims = when (filter) {
        "pending" -> claims.filter { it.status != ClaimStatus.SETTLED && it.status != ClaimStatus.CANCELLED }
        "settled" -> claims.filter { it.status == ClaimStatus.SETTLED }
        else -> claims
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "报销管理",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { message ->
                item(key = "error") {
                    Text(message, style = MochiType.note, color = tones.coral)
                }
            }
            item(key = "hero") {
                MochiCard {
                    Text("待收报销", style = MochiType.small, color = tones.muted)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        Money.formatMinor(pendingAmount),
                        style = MochiType.heroMoney,
                        color = tones.ink,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "$pendingClaims 笔待结清 · 到账计入账户余额但不计普通收入",
                        style = MochiType.note,
                        color = tones.muted,
                    )
                    if (totalClaim > 0L) {
                        Spacer(Modifier.height(12.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(tones.soft),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth((totalReceived.toFloat() / totalClaim).coerceIn(0f, 1f))
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(tones.pine),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Hairline()
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ReimburseStatCell("申请总额", Money.formatMinor(totalClaim), Modifier.weight(1f))
                        Box(Modifier.width(0.8.dp).height(28.dp).background(tones.line))
                        ReimburseStatCell("已到账", Money.formatMinor(totalReceived), Modifier.weight(1f), highlight = totalReceived > 0L)
                        Box(Modifier.width(0.8.dp).height(28.dp).background(tones.line))
                        ReimburseStatCell("待收笔数", "$pendingClaims 笔", Modifier.weight(1f))
                    }
                }
            }
            if (claims.isNotEmpty()) {
                item(key = "filter") {
                    MochiSegmentedControl(
                        options = listOf("all" to "全部", "pending" to "待收", "settled" to "已结清"),
                        selected = filter,
                        onSelect = { filter = it },
                    )
                }
            }
            item(key = "list") {
                if (visibleClaims.isEmpty()) {
                    ManageEmptyCard(
                        glyph = "receipt",
                        title = if (claims.isEmpty()) "暂无报销申请" else "当前筛选无报销记录",
                        subtitle = if (claims.isEmpty()) "在支出详情中点「报销」即可发起并跟踪到账" else "切换状态查看更多报销单",
                        actionLabel = if (claims.isEmpty()) "去账单选择支出" else null,
                        onAction = if (claims.isEmpty()) onOpenBills else null,
                    )
                } else {
                    SectionHead("报销明细", "${visibleClaims.size} 笔")
                    MochiCard {
                        val badgeTone = categoryTone("cat-shop", null, "receipt", tones)
                        visibleClaims.forEachIndexed { index, claim ->
                            if (index > 0) Hairline()
                            val remaining = (claim.amountMinor - claim.receivedMinor).coerceAtLeast(0L)
                            val isOpen = claim.status != ClaimStatus.SETTLED && claim.status != ClaimStatus.CANCELLED
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { actionTarget = claim }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(badgeTone.bg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MochiGlyph("receipt", badgeTone.fg, Modifier.size(17.dp), strokeWidthDp = 1.8f)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        claim.title,
                                        style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                                        color = tones.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${statusLabel(claim.status)} · 申请 ${Money.formatMinor(claim.amountMinor)} · 已到账 ${Money.formatMinor(claim.receivedMinor)}",
                                        style = MochiType.note,
                                        color = tones.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (isOpen) {
                                    Text(
                                        "到账",
                                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                        color = tones.card,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(tones.pine)
                                            .clickable { receiveError = null; receiveTarget = claim }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                } else {
                                    Text(
                                        if (claim.status == ClaimStatus.SETTLED) "已结清" else "已取消",
                                        style = MochiType.note,
                                        color = if (claim.status == ClaimStatus.SETTLED) tones.pine else tones.muted,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (claim.status == ClaimStatus.SETTLED) tones.pineSoft else tones.soft)
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                if (isOpen) {
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .semantics { contentDescription = "报销操作" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        MochiGlyph("more", tones.muted, Modifier.size(15.dp), strokeWidthDp = 1.8f)
                                    }
                                }
                            }
                            if (isOpen && remaining > 0L) {
                                Text(
                                    "待收 ${Money.formatMinor(remaining)}",
                                    style = MochiType.note.copy(fontFeatureSettings = "tnum"),
                                    color = tones.coral,
                                    modifier = Modifier.padding(start = 50.dp, bottom = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
            item(key = "footnote") {
                Text(
                    "到账会增加对应收款账户余额，原支出记录保留在账单及分类统计中。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }

    actionTarget?.let { claim ->
        val isOpen = claim.status != ClaimStatus.SETTLED && claim.status != ClaimStatus.CANCELLED
        val actions = buildList {
            if (isOpen) {
                add(ManageSheetAction("登记到账", "check") { receiveError = null; receiveTarget = claim })
                if (claim.receivedMinor == 0L) {
                    add(ManageSheetAction("取消申请", "trash", danger = true) { cancelTarget = claim })
                }
            }
        }
        if (actions.isNotEmpty()) {
            ManageActionSheetDialog(
                title = claim.title,
                subtitle = "${statusLabel(claim.status)} · ${Money.formatMinor(claim.amountMinor)}",
                actions = actions,
                onDismiss = { actionTarget = null },
            )
        } else {
            actionTarget = null
        }
    }

    receiveTarget?.let { claim ->
        ReceiveDialog(
            claim = claim,
            accounts = accounts.map { it.account }.filter { !it.archived },
            submitting = receiveSubmitting,
            submitError = receiveError,
            onDismiss = { receiveTarget = null },
            onConfirm = { amount, accountId ->
                if (receiveSubmitting) return@ReceiveDialog
                receiveSubmitting = true
                receiveError = null
                scope.launch {
                    try {
                        val result = vm.receiveReimbursement(claim.id, amount, accountId)
                        if (result.isSuccess) {
                            receiveTarget = null
                        } else {
                            receiveError = result.exceptionOrNull()?.message ?: "登记失败，请重试"
                        }
                    } finally {
                        receiveSubmitting = false
                    }
                }
            },
        )
    }

    cancelTarget?.let { claim ->
        MochiAlertDialog(
            title = "取消「${claim.title}」？",
            text = "已有到账的报销不能取消；取消只撤销应收关系，不删除原支出。",
            confirmLabel = "取消申请",
            danger = true,
            onConfirm = {
                cancelTarget = null
                error = null
                scope.launch {
                    val result = vm.cancelReimbursement(claim.id)
                    if (result.isFailure) error = result.exceptionOrNull()?.message ?: "取消失败，请重试"
                }
            },
            onDismiss = { cancelTarget = null },
        )
    }
}

@Composable
private fun ReimburseStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    val tones = LocalTones.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MochiType.section.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = if (highlight) tones.pine else tones.ink,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(label, style = MochiType.note, color = tones.muted, maxLines = 1)
    }
}

private fun statusLabel(status: String): String = when (status) {
    ClaimStatus.SETTLED -> "已结清"
    ClaimStatus.PARTIAL -> "部分到账"
    ClaimStatus.CANCELLED -> "已取消"
    else -> "待报销"
}

@Composable
private fun ReceiveDialog(
    claim: ReimbursementEntity,
    accounts: List<AccountEntity>,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit,
) {
    val tones = LocalTones.current
    val remaining = (claim.amountMinor - claim.receivedMinor).coerceAtLeast(0L)
    var amount by remember { mutableStateOf(Money.inputText(remaining)) }
    var accountId by remember {
        mutableStateOf(claim.targetAccountId ?: accounts.firstOrNull()?.id)
    }
    var error by remember { mutableStateOf<String?>(null) }

    ManageEditorDialog(
        title = "登记报销到账",
        subtitle = "剩余待收 ${Money.formatMinor(remaining)}",
        error = error ?: submitError,
        confirmLabel = if (submitting) "入账中…" else "确认到账",
        confirmEnabled = !submitting,
        onDismiss = onDismiss,
        onConfirm = {
            val minor = Money.parsePositiveMinor(amount)
            when {
                minor == null -> error = "金额要大于 0"
                minor > remaining -> error = "不能超过剩余应收"
                accountId == null -> error = "请先选择到账账户"
                else -> {
                    error = null
                    onConfirm(minor, accountId!!)
                }
            }
        },
    ) {
        MochiTextField(
            value = amount,
            onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' } },
            label = "本次到账金额",
            placeholder = "0.00",
            keyboardType = KeyboardType.Decimal,
        )
        Text("到账账户", style = MochiType.label, color = tones.muted)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            accounts.forEach { account ->
                val selected = accountId == account.id
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tones.pine else tones.paper)
                        .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                        .clickable { accountId = account.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountBrandIcon(account.name, account.type, account.subtype, tones.ink, Modifier.size(18.dp))
                    Text(account.name, style = MochiType.small.copy(fontSize = 12.sp), color = if (selected) tones.card else tones.ink)
                }
            }
        }
    }
}
