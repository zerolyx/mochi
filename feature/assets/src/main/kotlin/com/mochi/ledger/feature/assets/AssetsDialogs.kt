package com.mochi.ledger.feature.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class TransferLaunch(
    val title: String = "账户转账",
    val fromId: String? = null,
    val toId: String? = null,
    val amountMinor: Long? = null,
)

internal data class AddAccountLaunch(
    val type: String = AccountType.ASSET,
    val subtype: String = AccountType.WALLET,
    val presetName: String = "",
)

internal fun openingDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))

@Composable
internal fun RecalibrateDialog(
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
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).padding(20.dp)) {
            RecalibrateDialogFields(current, liability, text, reason, delta, error, { text = it }, { reason = it })
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiButton(
                    text = if (submitting) "保存中…" else "生成调整记录",
                    onClick = {
                        submitRecalibrate(
                            submitting = submitting,
                            actual = actual,
                            current = current,
                            reason = reason,
                            scope = scope,
                            onConfirm = onConfirm,
                            onSubmitting = { submitting = it },
                            onError = { error = it },
                            onDismiss = onDismiss,
                        )
                    },
                    enabled = !submitting,
                )
                MochiButton("取消", onDismiss, primary = false, enabled = !submitting)
            }
        }
    }
}

@Composable
private fun RecalibrateDialogFields(
    current: Long,
    liability: Boolean,
    text: String,
    reason: String,
    delta: Long?,
    error: String?,
    onTextChange: (String) -> Unit,
    onReasonChange: (String) -> Unit,
) {
    val tones = LocalTones.current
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
            onTextChange(input.filter { c -> c.isDigit() || c == '.' || c == '-' || c == '−' }.replace('−', '-').take(14))
        },
        label = "实际余额",
        keyboardType = KeyboardType.Decimal,
    )
    Spacer(Modifier.height(8.dp))
    MochiTextField(reason, onReasonChange, label = "调整原因")
    if (delta != null) {
        Text(
            if (delta == 0L) "与账面一致，无需调整" else "差额 ${Money.formatMinor(delta)}",
            style = MochiType.note,
            color = if (delta == 0L) tones.muted else tones.coral,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    if (error != null) Text(error, style = MochiType.note, color = tones.coral)
}

private fun submitRecalibrate(
    submitting: Boolean,
    actual: Long?,
    current: Long,
    reason: String,
    scope: CoroutineScope,
    onConfirm: suspend (Long, String) -> Result<*>,
    onSubmitting: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    if (submitting) return
    val validation = when {
        actual == null -> "请输入有效金额"
        actual == current -> "与账面一致，无需调整"
        else -> null
    }
    if (validation != null) {
        onError(validation)
        return
    }
    if (actual == null) return
    scope.launch {
        onSubmitting(true)
        onError(null)
        val result = onConfirm(actual, reason.trim())
        onSubmitting(false)
        if (result.isSuccess) onDismiss() else onError(result.exceptionOrNull()?.message)
    }
}

private class AccountSettingsFormState(
    val hidden: MutableState<Boolean>,
    val include: MutableState<Boolean>,
    val statement: MutableState<String>,
    val due: MutableState<String>,
    val limitText: MutableState<String>,
    val error: MutableState<String?>,
    val submitting: MutableState<Boolean>,
)

@Composable
internal fun AccountSettingsDialog(
    account: AccountEntity,
    initialCreditLimitMinor: Long? = null,
    onDismiss: () -> Unit,
    onSave: suspend (Boolean, Boolean, Int, Int, Long?) -> Result<*>,
    onMove: (Int) -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val hidden = remember { mutableStateOf(account.hidden) }
    val include = remember { mutableStateOf(account.includeInNetWorth) }
    val statement = remember { mutableStateOf(account.statementDay.toString()) }
    val due = remember { mutableStateOf(account.dueDay.toString()) }
    val limitText = remember { mutableStateOf(initialCreditLimitMinor?.let { Money.inputText(it) }.orEmpty()) }
    val error = remember { mutableStateOf<String?>(null) }
    val submitting = remember { mutableStateOf(false) }
    val form = remember { AccountSettingsFormState(hidden, include, statement, due, limitText, error, submitting) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("账户设置", style = MochiType.section, color = tones.ink) },
        text = { AccountSettingsDialogContent(account = account, form = form, onMove = onMove) },
        confirmButton = {
            Text(
                if (form.submitting.value) "保存中…" else "保存",
                style = MochiType.small,
                color = if (form.submitting.value) tones.muted else tones.pine,
                modifier = Modifier.clickable {
                    submitAccountSettings(form, scope, onSave, onDismiss)
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

private fun submitAccountSettings(
    form: AccountSettingsFormState,
    scope: CoroutineScope,
    onSave: suspend (Boolean, Boolean, Int, Int, Long?) -> Result<*>,
    onDismiss: () -> Unit,
) {
    if (form.submitting.value) return
    val statementDay = form.statement.value.toIntOrNull() ?: 0
    val dueDay = form.due.value.toIntOrNull() ?: 0
    val parsedLimit = if (form.limitText.value.isBlank()) null else Money.parsePositiveMinor(form.limitText.value)
    val validation = when {
        statementDay !in 0..28 -> "账单日需在 1-28 或 0"
        dueDay !in 0..28 -> "还款日需在 1-28 或 0"
        form.limitText.value.isNotBlank() && parsedLimit == null -> "信用额度格式不正确"
        else -> null
    }
    if (validation != null) {
        form.error.value = validation
        return
    }
    scope.launch {
        form.submitting.value = true
        form.error.value = null
        val result = onSave(form.hidden.value, form.include.value, statementDay, dueDay, parsedLimit)
        form.submitting.value = false
        if (result.isSuccess) onDismiss() else form.error.value = result.exceptionOrNull()?.message
    }
}

@Composable
private fun AccountSettingsDialogContent(
    account: AccountEntity,
    form: AccountSettingsFormState,
    onMove: (Int) -> Unit,
) {
    val tones = LocalTones.current
    Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
        Text("显示与排序", style = MochiType.label, color = tones.muted)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("显示", !form.hidden.value, { form.hidden.value = false }, small = true)
            Pill("隐藏", form.hidden.value, { form.hidden.value = true }, small = true)
            Text("↑", style = MochiType.body, color = tones.muted, modifier = Modifier.clickable { onMove(-1) }.padding(6.dp))
            Text("↓", style = MochiType.body, color = tones.muted, modifier = Modifier.clickable { onMove(1) }.padding(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text("净资产", style = MochiType.label, color = tones.muted)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("计入净资产", form.include.value, { form.include.value = true }, small = true)
            Pill("不计入", !form.include.value, { form.include.value = false }, small = true)
        }
        Spacer(Modifier.height(8.dp))
        Text("信用卡账期（账单日/还款日，1-28；0 关闭）", style = MochiType.label, color = tones.muted)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MochiTextField(
                form.statement.value,
                { form.statement.value = it.filter { c -> c.isDigit() }.take(2) },
                label = "账单日",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
            MochiTextField(
                form.due.value,
                { form.due.value = it.filter { c -> c.isDigit() }.take(2) },
                label = "还款日",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
        }
        if (account.type == AccountType.LIABILITY || account.subtype == AccountType.CREDIT) {
            Spacer(Modifier.height(8.dp))
            MochiTextField(
                form.limitText.value,
                { form.limitText.value = it.filter { c -> c.isDigit() || c == '.' } },
                label = "信用额度（元，可选）",
                placeholder = "留空则不显示使用率",
                keyboardType = KeyboardType.Decimal,
            )
        }
        form.error.value?.let { Text(it, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 4.dp)) }
    }
}

@Composable
internal fun RenameDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val tones = LocalTones.current
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("账户名称", style = MochiType.section, color = tones.ink) },
        text = { MochiTextField(name, { name = it }, label = "名称") },
        confirmButton = {
            Text(
                "保存",
                style = MochiType.small,
                color = tones.pine,
                modifier = Modifier.clickable { if (name.isNotBlank()) onConfirm(name.trim()) }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

private class AddAccountFormState(
    val name: MutableState<String>,
    val type: MutableState<String>,
    val subtype: MutableState<String>,
    val opening: MutableState<String>,
    val statementDayText: MutableState<String>,
    val dueDayText: MutableState<String>,
    val error: MutableState<String?>,
    val submitting: MutableState<Boolean>,
)

@Composable
internal fun AddAccountDialog(
    onCreateAccount: suspend (String, String, String, Long, Int, Int) -> Result<*>,
    launch: AddAccountLaunch = AddAccountLaunch(),
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val name = remember { mutableStateOf(launch.presetName) }
    val type = remember { mutableStateOf(launch.type) }
    val subtype = remember { mutableStateOf(launch.subtype) }
    val opening = remember { mutableStateOf("0.00") }
    val statementDayText = remember { mutableStateOf("") }
    val dueDayText = remember { mutableStateOf("") }
    val error = remember { mutableStateOf<String?>(null) }
    val submitting = remember { mutableStateOf(false) }
    val form = remember { AddAccountFormState(name, type, subtype, opening, statementDayText, dueDayText, error, submitting) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("新增账户", style = MochiType.section, color = tones.ink) },
        text = { AddAccountDialogContent(form = form) },
        confirmButton = {
            Text(
                if (form.submitting.value) "创建中…" else "创建",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (form.submitting.value) tones.muted else tones.pine,
                modifier = Modifier.clickable {
                    submitAddAccount(form, scope, onCreateAccount, onDismiss)
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

private fun submitAddAccount(
    form: AddAccountFormState,
    scope: CoroutineScope,
    onCreateAccount: suspend (String, String, String, Long, Int, Int) -> Result<*>,
    onDismiss: () -> Unit,
) {
    if (form.submitting.value) return
    val openingMinor = Money.parseToMinor(form.opening.value)
    val sDay = form.statementDayText.value.toIntOrNull() ?: 0
    val dDay = form.dueDayText.value.toIntOrNull() ?: 0
    val validation = when {
        form.name.value.isBlank() -> "账户名称不能为空"
        openingMinor == null || openingMinor < 0 -> "金额不合法"
        form.type.value == AccountType.LIABILITY && (sDay !in 0..28 || dDay !in 0..28) -> "账单日与还款日需在 1-28 或留空"
        else -> null
    }
    if (validation != null) {
        form.error.value = validation
        return
    }
    if (openingMinor == null) return
    scope.launch {
        form.submitting.value = true
        val result = onCreateAccount(form.name.value.trim(), form.type.value, form.subtype.value, openingMinor, sDay, dDay)
        form.submitting.value = false
        if (result.isSuccess) onDismiss() else form.error.value = result.exceptionOrNull()?.message
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddAccountDialogContent(form: AddAccountFormState) {
    val tones = LocalTones.current
    val presets = if (form.type.value == AccountType.ASSET) {
        listOf(
            "微信零钱" to AccountType.WALLET, "支付宝" to AccountType.WALLET,
            "储蓄卡" to AccountType.BANK, "现金" to AccountType.CASH, "理财基金" to AccountType.INVESTMENT,
        )
    } else {
        listOf(
            "信用卡" to AccountType.CREDIT, "花呗" to AccountType.CREDIT,
            "白条" to AccountType.CREDIT, "分期欠款" to AccountType.PAYABLE,
        )
    }
    Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
        Text("快捷预设", style = MochiType.label, color = tones.muted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            presets.forEach { (label, pSub) ->
                Pill(label, form.name.value == label && form.subtype.value == pSub, {
                    form.name.value = label
                    form.subtype.value = pSub
                }, small = true)
            }
        }
        Spacer(Modifier.height(10.dp))
        MochiTextField(form.name.value, { form.name.value = it }, label = "账户名称", placeholder = "例如：招商银行卡")
        Spacer(Modifier.height(8.dp))
        Text("类型", style = MochiType.label, color = tones.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            Pill("资产", form.type.value == AccountType.ASSET, {
                form.type.value = AccountType.ASSET
                form.subtype.value = AccountType.WALLET
            })
            Pill("负债", form.type.value == AccountType.LIABILITY, {
                form.type.value = AccountType.LIABILITY
                form.subtype.value = AccountType.CREDIT
            })
        }
        Spacer(Modifier.height(8.dp))
        Text("账户种类", style = MochiType.label, color = tones.muted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            val subtypeOptions = if (form.type.value == AccountType.ASSET) {
                listOf(
                    AccountType.WALLET to "电子钱包", AccountType.BANK to "银行卡",
                    AccountType.CASH to "现金", AccountType.INVESTMENT to "投资",
                )
            } else {
                listOf(AccountType.CREDIT to "信用卡", AccountType.PAYABLE to "应付")
            }
            subtypeOptions.forEach { (value, label) ->
                Pill(label, form.subtype.value == value, { form.subtype.value = value }, small = true)
            }
        }
        Spacer(Modifier.height(8.dp))
        MochiTextField(
            form.opening.value,
            { form.opening.value = it.filter { c -> c.isDigit() || c == '.' } },
            label = if (form.type.value == AccountType.LIABILITY) "初始欠款（0 表示已结清）" else "期初余额",
            keyboardType = KeyboardType.Decimal,
        )
        if (form.type.value == AccountType.LIABILITY) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiTextField(
                    form.statementDayText.value,
                    { form.statementDayText.value = it.filter { c -> c.isDigit() }.take(2) },
                    label = "账单日 (1-28)",
                    placeholder = "可选",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f),
                )
                MochiTextField(
                    form.dueDayText.value,
                    { form.dueDayText.value = it.filter { c -> c.isDigit() }.take(2) },
                    label = "还款日 (1-28)",
                    placeholder = "可选",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        form.error.value?.let { Text(it, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 6.dp)) }
    }
}

private class TransferFormState(
    val from: MutableState<String?>,
    val to: MutableState<String?>,
    val amount: MutableState<String>,
    val fee: MutableState<String>,
    val note: MutableState<String>,
    val error: MutableState<String?>,
    val submitting: MutableState<Boolean>,
)

@Composable
internal fun TransferDialog(
    accounts: List<AccountWithBalance>,
    onAddTransfer: suspend (String, String, Long, Long, String, Long) -> Result<*>,
    launch: TransferLaunch = TransferLaunch(),
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val initialFrom = launch.fromId ?: accounts.firstOrNull()?.account?.id
    val initialTo = launch.toId?.takeIf { it != initialFrom } ?: accounts.firstOrNull { it.account.id != initialFrom }?.account?.id
    val from = remember { mutableStateOf(initialFrom) }
    val to = remember { mutableStateOf(initialTo) }
    val amount = remember { mutableStateOf(launch.amountMinor?.let { Money.inputText(it) }.orEmpty()) }
    val fee = remember { mutableStateOf("") }
    val note = remember { mutableStateOf("") }
    val error = remember { mutableStateOf<String?>(null) }
    val submitting = remember { mutableStateOf(false) }
    val form = remember { TransferFormState(from, to, amount, fee, note, error, submitting) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text(launch.title, style = MochiType.section, color = tones.ink) },
        text = { TransferDialogContent(accounts = accounts, form = form) },
        confirmButton = {
            Text(
                if (form.submitting.value) "转账中…" else "确认转账",
                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                color = if (form.submitting.value) tones.muted else tones.pine,
                modifier = Modifier.clickable {
                    submitTransfer(form, scope, onAddTransfer, onDismiss)
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferDialogContent(accounts: List<AccountWithBalance>, form: TransferFormState) {
    val tones = LocalTones.current
    Column(Modifier.height(430.dp).verticalScroll(rememberScrollState())) {
        Text("转出", style = MochiType.label, color = tones.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            accounts.forEach { row ->
                Pill(row.account.name, form.from.value == row.account.id, { form.from.value = row.account.id }, small = true)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("转入", style = MochiType.label, color = tones.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            accounts.filter { it.account.id != form.from.value }.forEach { row ->
                Pill(row.account.name, form.to.value == row.account.id, { form.to.value = row.account.id }, small = true)
            }
        }
        Spacer(Modifier.height(8.dp))
        MochiTextField(
            form.amount.value,
            { form.amount.value = it.filter { c -> c.isDigit() || c == '.' } },
            label = "金额",
            keyboardType = KeyboardType.Decimal,
        )
        Spacer(Modifier.height(8.dp))
        MochiTextField(
            form.fee.value,
            { form.fee.value = it.filter { c -> c.isDigit() || c == '.' } },
            label = "手续费（可选）",
            keyboardType = KeyboardType.Decimal,
        )
        Spacer(Modifier.height(8.dp))
        MochiTextField(form.note.value, { form.note.value = it }, label = "备注（可选）")
        Text(
            "资产账户之间转账不计收入/支出；信用卡还款会同时减少资产和负债。",
            style = MochiType.note,
            color = tones.muted,
            modifier = Modifier.padding(top = 5.dp),
        )
        form.error.value?.let { Text(it, style = MochiType.note, color = tones.coral) }
    }
}

private fun submitTransfer(
    form: TransferFormState,
    scope: CoroutineScope,
    onAddTransfer: suspend (String, String, Long, Long, String, Long) -> Result<*>,
    onDismiss: () -> Unit,
) {
    if (form.submitting.value) return
    val minor = Money.parsePositiveMinor(form.amount.value)
    val feeMinor = Money.parsePositiveMinor(form.fee.value) ?: 0
    val fromId = form.from.value
    val toId = form.to.value
    val validation = when {
        fromId == null || toId == null || fromId == toId -> "转出和转入要是两个不同账户"
        minor == null -> "请输入大于 0 的金额"
        else -> null
    }
    if (validation != null) {
        form.error.value = validation
        return
    }
    if (fromId == null || toId == null || minor == null) return
    scope.launch {
        form.submitting.value = true
        val result = onAddTransfer(fromId, toId, minor, System.currentTimeMillis(), form.note.value.trim(), feeMinor)
        form.submitting.value = false
        if (result.isSuccess) onDismiss() else form.error.value = result.exceptionOrNull()?.message
    }
}
