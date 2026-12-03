package com.mochi.ledger.ui.manage

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.RecurringRuleEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.RecurringSchedule
import com.mochi.ledger.notification.RecurringReminderScheduler
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiSwitchRow
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun RecurringScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val rules by vm.recurring.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("all") }
    var showCreate by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<RecurringRuleEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<RecurringRuleEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var occurrenceRefresh by remember { mutableIntStateOf(0) }
    var occurrenceByRule by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val today = LocalDate.now()

    LaunchedEffect(rules, today, occurrenceRefresh) {
        val map = mutableMapOf<String, String>()
        rules.forEach { rule ->
            val key = RecurringSchedule.nextDueDate(rule, today)?.let { RecurringSchedule.key(rule, it) }
            if (key != null) {
                vm.recurringOccurrences(rule.id).firstOrNull { it.periodKey == key }?.let { map[rule.id] = it.status }
            }
        }
        occurrenceByRule = map
    }

    val context = LocalContext.current
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (notificationsEnabled) RecurringReminderScheduler.checkNow(context)
    }

    val activeRules = rules.filter { it.enabled }
    val pendingDueCount = activeRules.count { rule ->
        val next = RecurringSchedule.nextDueDate(rule, today)
        next != null && occurrenceByRule[rule.id] == null
    }
    val monthlyExpenseEstimate = activeRules
        .filter { it.type == EntryType.EXPENSE && it.frequency == "monthly" }
        .sumOf { it.amountMinor }

    val visibleRules = when (filter) {
        "active" -> rules.filter { it.enabled }
        "paused" -> rules.filter { !it.enabled }
        else -> rules
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "固定开销",
            onBack = onBack,
            actions = {
                if (rules.isNotEmpty()) GlyphAction("新建", "plus", { showCreate = true })
            },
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
            if (rules.isNotEmpty()) {
                item(key = "summary") {
                    ManageSummaryStrip(
                        metrics = listOf(
                            ManageMetric("启用规则", "${activeRules.size}"),
                            ManageMetric("月度支出", Money.formatMinor(monthlyExpenseEstimate)),
                            ManageMetric("待确认", "$pendingDueCount", highlight = pendingDueCount > 0),
                        ),
                    )
                }
            }
            if (!notificationsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item(key = "notification_permission") {
                    MochiCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tones.pineSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                MochiGlyph("calendar", tones.pine, Modifier.size(17.dp), strokeWidthDp = 1.8f)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("通知提醒未开启", style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                                Text("开启后到期自动发送本地提醒", style = MochiType.note, color = tones.muted)
                            }
                            Text(
                                "开启",
                                style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
                                color = tones.card,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(tones.pine)
                                    .clickable {
                                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            if (rules.isNotEmpty()) {
                item(key = "filter") {
                    MochiSegmentedControl(
                        options = listOf("all" to "全部", "active" to "启用中", "paused" to "已暂停"),
                        selected = filter,
                        onSelect = { filter = it },
                    )
                }
            }
            if (visibleRules.isEmpty()) {
                item(key = "empty") {
                    ManageEmptyCard(
                        glyph = "subscription",
                        title = if (rules.isEmpty()) "还没有固定开销" else "当前筛选无项目",
                        subtitle = if (rules.isEmpty()) "房租、会员订阅等周期账单可提前提醒或自动入账" else "切换上方状态查看其它固定规则",
                        actionLabel = if (rules.isEmpty()) "新建固定开销" else null,
                        onAction = if (rules.isEmpty()) ({ showCreate = true }) else null,
                    )
                }
            }
            items(visibleRules, key = { it.id }) { rule ->
                val next = RecurringSchedule.nextDueDate(rule, today)
                val key = next?.let { RecurringSchedule.key(rule, it) }
                val category = rule.categoryId?.let { id -> categories.firstOrNull { it.id == id } }
                val handledStatus = occurrenceByRule[rule.id]
                val account = rule.accountId?.let { id -> accounts.firstOrNull { it.account.id == id }?.account }
                val catTone = category?.let { categoryTone(it, tones) }
                    ?: categoryTone("cat-sub", null, "subscription", tones)
                val freqText = when (rule.frequency) {
                    "weekly" -> "每周"
                    "yearly" -> "每年"
                    else -> "每月 ${rule.dayOfMonth} 日"
                }

                MochiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(if (rule.enabled) catTone.bg else tones.soft),
                            contentAlignment = Alignment.Center,
                        ) {
                            CategoryGlyph(
                                key = category?.iconKey ?: "subscription",
                                tint = if (rule.enabled) catTone.fg else tones.muted,
                                modifier = Modifier.size(18.dp),
                                strokeWidthDp = 1.8f,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                rule.name,
                                style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                color = if (rule.enabled) tones.ink else tones.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(
                                    freqText,
                                    category?.name,
                                    account?.name ?: "仅记账",
                                ).joinToString(" · "),
                                style = MochiType.note,
                                color = tones.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = (if (rule.type == EntryType.INCOME) "+" else "-") + Money.formatMinor(rule.amountMinor),
                            style = MochiType.subMoney.copy(fontFeatureSettings = "tnum"),
                            color = if (rule.type == EntryType.INCOME) tones.pine else tones.coral,
                        )
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { actionTarget = rule }
                                .semantics { contentDescription = "规则操作" },
                            contentAlignment = Alignment.Center,
                        ) {
                            MochiGlyph("more", tones.muted, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Hairline()
                    Spacer(Modifier.height(10.dp))

                    val statusText = when {
                        !rule.enabled -> "已暂停"
                        next == null -> "已过结束日期"
                        handledStatus == "recorded" -> "本期已记入 · $key"
                        handledStatus == "skipped" -> "本期已跳过 · $key"
                        else -> "下次 ${next.format(DateTimeFormatter.ofPattern("M月d日"))} · $key"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            statusText,
                            style = MochiType.note,
                            color = if (rule.enabled && next != null && handledStatus == null) tones.pine else tones.muted,
                            modifier = Modifier.weight(1f),
                        )
                        if (rule.enabled && next != null && key != null && handledStatus == null) {
                            Text(
                                "跳过",
                                style = MochiType.small.copy(fontSize = 12.sp),
                                color = tones.muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(tones.soft)
                                    .clickable {
                                        scope.launch {
                                            vm.skipRecurring(rule.id, key)
                                            occurrenceRefresh++
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "本期记入",
                                style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                color = tones.card,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(tones.pine)
                                    .clickable {
                                        scope.launch {
                                            val result = vm.confirmRecurring(rule.id, key)
                                            if (result.isFailure) error = result.exceptionOrNull()?.message else occurrenceRefresh++
                                        }
                                    }
                                    .padding(horizontal = 11.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    actionTarget?.let { rule ->
        ManageActionSheetDialog(
            title = rule.name,
            subtitle = Money.formatMinor(rule.amountMinor),
            actions = listOf(
                ManageSheetAction(
                    label = if (rule.enabled) "暂停规则" else "恢复启用",
                    glyph = if (rule.enabled) "tune" else "replay",
                ) {
                    scope.launch { vm.setRecurringEnabled(rule.id, !rule.enabled) }
                },
                ManageSheetAction("删除规则", "trash", danger = true) {
                    deleteTarget = rule
                },
            ),
            onDismiss = { actionTarget = null },
        )
    }

    if (showCreate) {
        CreateRecurringDialog(
            vm = vm,
            onDismiss = { showCreate = false },
            onCreated = { RecurringReminderScheduler.checkNow(context) },
        )
    }

    deleteTarget?.let { rule ->
        MochiAlertDialog(
            title = "删除「${rule.name}」？",
            text = "已经确认入账的流水不会被删除；之后不再生成新的提醒。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                deleteTarget = null
                scope.launch { vm.deleteRecurring(rule.id) }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun CreateRecurringDialog(
    vm: MochiViewModel,
    onDismiss: () -> Unit,
    onCreated: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(EntryType.EXPENSE) }
    var amount by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<String?>(null) }
    var accountId by remember { mutableStateOf<String?>(null) }
    var frequency by remember { mutableStateOf("monthly") }
    var intervalUnit by remember { mutableStateOf("month") }
    var intervalCount by remember { mutableStateOf("1") }
    var autoPost by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf(LocalDate.now().dayOfMonth.toString()) }
    var startText by remember { mutableStateOf(LocalDate.now().toString()) }
    var endText by remember { mutableStateOf("") }
    var reminder by remember { mutableStateOf(7) }
    var error by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    val categoryOptions = categories.filter {
        it.entryType == (if (type == EntryType.INCOME) "income" else "expense") &&
            !it.archived && it.parentId == null
    }
    val accountOptions = accounts.filter {
        !it.account.archived && (type != EntryType.INCOME || it.account.type == AccountType.ASSET)
    }

    ManageEditorDialog(
        title = "新建固定开销",
        error = error,
        confirmLabel = if (submitting) "创建中…" else "创建",
        confirmEnabled = !submitting,
        onDismiss = onDismiss,
        onConfirm = {
            if (submitting) return@ManageEditorDialog
            val minor = Money.parsePositiveMinor(amount)
            val start = runCatching { LocalDate.parse(startText) }.getOrNull()
            val end = endText.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val interval = intervalCount.toIntOrNull()
            when {
                name.isBlank() -> error = "项目名称不能为空"
                minor == null -> error = "请输入大于 0 的金额"
                start == null -> error = "开始日期格式不对"
                frequency == "monthly" && (day.toIntOrNull() ?: 0) !in 1..31 -> error = "每月日期要在 1–31"
                endText.isNotBlank() && end == null -> error = "结束日期格式不对"
                end != null && start != null && end.isBefore(start) -> error = "结束日期不能早于开始日期"
                interval == null || interval !in 1..200 -> error = "间隔 N 需要在 1–200 之间"
                else -> {
                    submitting = true
                    error = null
                    scope.launch {
                        try {
                            val result = vm.createRecurring(
                                name = name.trim(),
                                type = type,
                                amountMinor = minor,
                                categoryId = categoryId,
                                accountId = accountId,
                                frequency = frequency,
                                startDate = start,
                                dayOfMonth = day.toIntOrNull() ?: start.dayOfMonth,
                                endDate = end,
                                reminderDaysBefore = reminder,
                                intervalUnit = intervalUnit,
                                intervalCount = interval,
                                autoPost = autoPost,
                            )
                            if (result.isSuccess) {
                                onDismiss()
                                onCreated()
                            } else {
                                error = result.exceptionOrNull()?.message ?: "创建失败，请重试"
                            }
                        } finally {
                            submitting = false
                        }
                    }
                }
            }
        },
    ) {
        MochiSegmentedControl(
            options = listOf(EntryType.EXPENSE to "固定支出", EntryType.INCOME to "固定收入"),
            selected = type,
            onSelect = { type = it; categoryId = null },
        )
        MochiTextField(name, { name = it }, label = "项目名称", placeholder = "例如：房租 / 宽带")
        MochiTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = "每次金额", placeholder = "0.00", keyboardType = KeyboardType.Decimal)
        Text("分类", style = MochiType.label, color = tones.muted)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            categoryOptions.forEach { category ->
                val selected = categoryId == category.id
                val catTone = categoryTone(category, tones)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tones.pine else tones.paper)
                        .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                        .clickable { categoryId = if (selected) null else category.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    CategoryGlyph(category.iconKey, if (selected) tones.card else catTone.fg, Modifier.size(14.dp), strokeWidthDp = 1.75f)
                    Text(category.name, style = MochiType.small.copy(fontSize = 12.sp), color = if (selected) tones.card else tones.ink)
                }
            }
        }
        Text("账户", style = MochiType.label, color = tones.muted)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Pill("仅记账", accountId == null, { accountId = null }, small = true)
            accountOptions.forEach { row ->
                val selected = accountId == row.account.id
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tones.pine else tones.paper)
                        .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                        .clickable { accountId = row.account.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountBrandIcon(row.account.name, row.account.type, row.account.subtype, tones.ink, Modifier.size(18.dp))
                    Text(row.account.name, style = MochiType.small.copy(fontSize = 12.sp), color = if (selected) tones.card else tones.ink)
                }
            }
        }
        Text("周期", style = MochiType.label, color = tones.muted)
        MochiSegmentedControl(
            options = listOf("monthly" to "每月", "weekly" to "每周", "yearly" to "每年"),
            selected = frequency,
            onSelect = { frequency = it },
        )
        if (frequency == "monthly") {
            MochiTextField(day, { day = it.filter { c -> c.isDigit() }.take(2) }, label = "每月几号（1–31）", keyboardType = KeyboardType.Number)
        }
        Text("重复间隔", style = MochiType.label, color = tones.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("day" to "天", "week" to "周", "month" to "月", "year" to "年").forEach { (value, label) ->
                Pill("每 N $label", intervalUnit == value, { intervalUnit = value }, small = true)
            }
        }
        MochiTextField(intervalCount, { intervalCount = it.filter { c -> c.isDigit() }.take(3) }, label = "间隔数 N（1–200）", keyboardType = KeyboardType.Number)
        MochiSwitchRow(
            title = "到期自动入账",
            subtitle = if (autoPost) "到达计划日期时自动生成流水" else "到期提醒，由你手动确认入账",
            checked = autoPost,
            onCheckedChange = { autoPost = it },
        )
        MochiTextField(startText, { startText = it }, label = "开始日期（yyyy-MM-dd）")
        MochiTextField(endText, { endText = it }, label = "结束日期（可选，yyyy-MM-dd）")
        Text("提前提醒", style = MochiType.label, color = tones.muted)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(0, 1, 3, 7, 14).forEach { value ->
                Pill(if (value == 0) "当天" else "$value 天前", reminder == value, { reminder = value }, small = true)
            }
        }
    }
}
