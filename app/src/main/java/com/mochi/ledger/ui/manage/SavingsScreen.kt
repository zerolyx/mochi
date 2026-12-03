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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.mochi.ledger.data.GoalStatus
import com.mochi.ledger.data.SavingsGoalWithSaved
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiViewModel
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

@Composable
fun SavingsScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val goals by vm.savings.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var allocateTarget by remember { mutableStateOf<SavingsGoalWithSaved?>(null) }
    var allocateDeposit by remember { mutableStateOf(true) }
    // error 只在对应对话框内显示；submitting 防止确认按钮连点导致重复创建/重复划拨。
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    val assetAccounts = accounts.filter { it.account.type == AccountType.ASSET }
    val totalTarget = goals.sumOf { it.goal.targetMinor }
    val totalSaved = goals.sumOf { it.savedMinor }
    val activeCount = goals.count { it.goal.status == GoalStatus.ACTIVE }
    val savedPercent = if (totalTarget <= 0) 0 else (totalSaved * 100 / totalTarget).toInt()

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "储蓄目标",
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
                    title = "储蓄总览",
                    caption = "$activeCount 个进行中 · 目标是用途，不是新资产",
                    stats = listOf(
                        "目标" to Money.formatMinor(totalTarget),
                        "已存" to Money.formatMinor(totalSaved),
                        "进度" to "$savedPercent%",
                    ),
                    progress = if (totalTarget > 0) (totalSaved.toFloat() / totalTarget) else null,
                    accent = tones.sage,
                )
            }
            if (goals.isEmpty()) {
                item(key = "empty") {
                    MochiCard {
                        Text("还没有储蓄目标", style = MochiType.section, color = tones.ink)
                        Text("先设一个目标账户（例如银行卡），再从别的账户往里划拨。", style = MochiType.note, color = tones.muted)
                        Spacer(Modifier.height(8.dp))
                        MochiButton("新建目标", { error = null; showCreate = true })
                    }
                }
            }
            items(goals, key = { it.goal.id }) { item ->
                val goal = item.goal
                val percent = if (goal.targetMinor <= 0) 0 else (item.savedMinor * 100 / goal.targetMinor).toInt()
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
                            Text(goal.name, style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                            Text(
                                buildString {
                                    append(statusLabel(goal.status))
                                    goal.accountId?.let { id ->
                                        accounts.firstOrNull { it.account.id == id }?.account?.name?.let { append(" · ").append(it) }
                                    }
                                    append(" · 目标 ").append(Money.formatMinor(goal.targetMinor))
                                },
                                style = MochiType.note,
                                color = tones.muted,
                            )
                        }
                        Text("$percent%", style = MochiType.subMoney.copy(fontSize = 16.sp), color = tones.pine)
                    }
                    Spacer(Modifier.height(7.dp))
                    androidx.compose.foundation.layout.Box(
                        Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(9.dp)).background(tones.soft),
                    ) {
                        androidx.compose.foundation.layout.Box(
                            Modifier
                                .fillMaxWidth((item.savedMinor.toFloat() / goal.targetMinor.coerceAtLeast(1)).coerceIn(0f, 1f))
                                .height(9.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (goal.status == GoalStatus.ACTIVE) tones.pine else tones.muted),
                        )
                    }
                    Text(
                        "已预留 ${Money.formatMinor(item.savedMinor)} / ${Money.formatMinor(goal.targetMinor)}",
                        style = MochiType.note,
                        color = tones.muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (goal.status == GoalStatus.ACTIVE) {
                        Spacer(Modifier.height(7.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            MochiButton("存入", { error = null; allocateTarget = item; allocateDeposit = true })
                            MochiButton("取出", { error = null; allocateTarget = item; allocateDeposit = false }, primary = false)
                            Text(
                                "暂停",
                                style = MochiType.note,
                                color = tones.muted,
                                modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable {
                                    scope.launch { vm.updateSavingsGoal(goal.copy(status = GoalStatus.PAUSED)) }
                                }.padding(7.dp),
                            )
                            Text(
                                "完成",
                                style = MochiType.note,
                                color = tones.pine,
                                modifier = Modifier.clip(RoundedCornerShape(7.dp)).clickable {
                                    scope.launch { vm.updateSavingsGoal(goal.copy(status = GoalStatus.COMPLETED)) }
                                }.padding(7.dp),
                            )
                        }
                    } else {
                        Spacer(Modifier.height(7.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            MochiButton("恢复进行中", {
                                scope.launch { vm.updateSavingsGoal(goal.copy(status = GoalStatus.ACTIVE)) }
                            }, primary = false)
                            MochiButton("归档", {
                                scope.launch { vm.updateSavingsGoal(goal.copy(status = GoalStatus.ARCHIVED)) }
                            }, primary = false)
                        }
                    }
                }
            }
            item(key = "note") {
                Text(
                    "目标归档不会删除已经发生的转账；资金仍在对应账户里。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }

    if (showCreate) {
        CreateSavingsDialog(
            accounts = assetAccounts.map { it.account },
            submitting = submitting,
            submitError = error,
            onDismiss = { showCreate = false },
            onCreate = { name, target, accountId, date ->
                if (submitting) return@CreateSavingsDialog
                submitting = true
                error = null
                scope.launch {
                    try {
                        val result = vm.createSavingsGoal(name, target, accountId, date)
                        if (result.isSuccess) {
                            showCreate = false
                        } else {
                            error = result.exceptionOrNull()?.message ?: "创建失败，请重试"
                        }
                    } finally {
                        submitting = false
                    }
                }
            },
        )
    }
    allocateTarget?.let { item ->
        AllocateDialog(
            goal = item,
            accounts = assetAccounts.map { it.account },
            deposit = allocateDeposit,
            submitting = submitting,
            submitError = error,
            onDismiss = { allocateTarget = null },
            onConfirm = { sourceId, amount ->
                if (submitting) return@AllocateDialog
                submitting = true
                error = null
                scope.launch {
                    try {
                        val result = vm.allocateSavings(item.goal.id, sourceId, amount, allocateDeposit)
                        if (result.isSuccess) {
                            allocateTarget = null
                        } else {
                            error = result.exceptionOrNull()?.message ?: "划拨失败，请重试"
                        }
                    } finally {
                        submitting = false
                    }
                }
            },
        )
    }
}

private fun statusLabel(status: String): String = when (status) {
    GoalStatus.PAUSED -> "已暂停"
    GoalStatus.COMPLETED -> "已完成"
    GoalStatus.ARCHIVED -> "已归档"
    else -> "进行中"
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CreateSavingsDialog(
    accounts: List<com.mochi.ledger.data.AccountEntity>,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onCreate: (String, Long, String, LocalDate?) -> Unit,
) {
    val tones = LocalTones.current
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var dateText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = {
            Column {
                Text("新建储蓄目标", style = MochiType.section, color = tones.ink)
                (error ?: submitError)?.let { Text(it, style = MochiType.note, color = tones.coral) }
            }
        },
        text = {
            Column(Modifier.height(420.dp).verticalScroll(rememberScrollState())) {
                MochiTextField(name, { name = it }, label = "目标名称", placeholder = "例如：新电脑")
                Spacer(Modifier.height(7.dp))
                MochiTextField(target, { target = it.filter { c -> c.isDigit() || c == '.' } }, label = "目标金额", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(7.dp))
                Text("存放账户", style = MochiType.label, color = tones.muted)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    accounts.forEach { account ->
                        Pill(account.name, accountId == account.id, { accountId = account.id }, small = true)
                    }
                }
                Spacer(Modifier.height(7.dp))
                MochiTextField(dateText, { dateText = it }, label = "目标日期（可选，yyyy-MM-dd）")
                Text("目标账户是真实账户；存入/取出会写真实转账。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 5.dp))
            }
        },
        confirmButton = {
            Text(
                "创建",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (submitting) tones.muted else tones.pine,
                modifier = Modifier.clickable(enabled = !submitting) {
                    val targetMinor = Money.parsePositiveMinor(target)
                    val account = accountId
                    val date = dateText.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    when {
                        name.isBlank() -> error = "目标名称不能为空"
                        targetMinor == null -> error = "目标金额要大于 0"
                        account == null -> error = "先选一个存放账户"
                        dateText.isNotBlank() && date == null -> error = "日期格式不对"
                        else -> {
                            error = null
                            onCreate(name.trim(), targetMinor, account, date)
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
private fun AllocateDialog(
    goal: SavingsGoalWithSaved,
    accounts: List<com.mochi.ledger.data.AccountEntity>,
    deposit: Boolean,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onConfirm: (String, Long) -> Unit,
) {
    val tones = LocalTones.current
    var amount by remember { mutableStateOf("") }
    var sourceId by remember { mutableStateOf(accounts.firstOrNull { it.id != goal.goal.accountId }?.id) }
    var error by remember { mutableStateOf<String?>(null) }
    val sourceAccounts = accounts.filter { it.id != goal.goal.accountId }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = {
            Column {
                Text(if (deposit) "存入目标" else "从目标取出", style = MochiType.section, color = tones.ink)
                (error ?: submitError)?.let { Text(it, style = MochiType.note, color = tones.coral) }
            }
        },
        text = {
            Column {
                Text(
                    "目标账户：${accounts.firstOrNull { it.id == goal.goal.accountId }?.name ?: "未设置"}",
                    style = MochiType.note,
                    color = tones.muted,
                )
                Spacer(Modifier.height(7.dp))
                MochiTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = "金额", keyboardType = KeyboardType.Decimal)
                Spacer(Modifier.height(7.dp))
                Text(if (deposit) "从哪个账户转入" else "取出到哪个账户", style = MochiType.label, color = tones.muted)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    sourceAccounts.forEach { account ->
                        Pill(account.name, sourceId == account.id, { sourceId = account.id }, small = true)
                    }
                }
                if (sourceAccounts.isEmpty()) {
                    Text(
                        "没有可与目标账户互转的其他账户。先到「财务」新增账户，或编辑目标账户后再划拨。",
                        style = MochiType.note,
                        color = tones.coral,
                        modifier = Modifier.padding(top = 5.dp),
                    )
                }
                Text("划拨会写一笔真实转账，不计普通收入/支出。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 5.dp))
            }
        },
        confirmButton = {
            Text(
                "确认",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (submitting) tones.muted else tones.pine,
                modifier = Modifier.clickable(enabled = !submitting && sourceAccounts.isNotEmpty()) {
                    val minor = Money.parsePositiveMinor(amount)
                    when {
                        minor == null -> error = "请输入大于 0 的金额"
                        sourceId == null -> error = "先选一个来源账户"
                        !deposit && minor > goal.savedMinor -> error = "取出金额不能超过已预留的 " + Money.formatMinor(goal.savedMinor)
                        else -> {
                            error = null
                            onConfirm(sourceId!!, minor)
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
