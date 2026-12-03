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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.InstallmentItemEntity
import com.mochi.ledger.data.InstallmentPlanEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@Composable
fun InstallmentsScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var plans by remember { mutableStateOf<List<InstallmentPlanEntity>>(emptyList()) }
    var items by remember { mutableStateOf<Map<String, List<InstallmentItemEntity>>>(emptyMap()) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var actionTarget by remember { mutableStateOf<InstallmentPlanEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var createError by remember { mutableStateOf<String?>(null) }
    var createSubmitting by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        plans = runCatching { vm.installmentPlans() }.getOrDefault(emptyList())
    }
    LaunchedEffect(expanded, reload) {
        expanded?.let { id -> items = items + (id to runCatching { vm.installmentItems(id) }.getOrDefault(emptyList())) }
    }

    val activePlans = plans.filter { it.status == "active" }
    val totalPrincipal = activePlans.sumOf { it.totalMinor }
    val totalFee = activePlans.sumOf { it.feeMinor }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "分期计划",
            onBack = onBack,
            actions = {
                if (plans.isNotEmpty()) GlyphAction("新建", "plus", { createError = null; creating = true })
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (plans.isNotEmpty()) {
                item(key = "summary") {
                    ManageSummaryStrip(
                        metrics = listOf(
                            ManageMetric("进行中", "${activePlans.size}"),
                            ManageMetric("分期总额", Money.formatMinor(totalPrincipal)),
                            ManageMetric("总手续费", Money.formatMinor(totalFee)),
                        ),
                    )
                }
            }
            if (plans.isEmpty()) {
                item(key = "empty") {
                    ManageEmptyCard(
                        glyph = "calendar",
                        title = "暂无分期计划",
                        subtitle = "追踪消费或账单分期的每期本金、手续费与入账进度",
                        actionLabel = "新建分期",
                        onAction = { createError = null; creating = true },
                    )
                }
            }
            items(plans, key = { it.id }) { plan ->
                val isExpanded = expanded == plan.id
                val perPeriod = plan.totalMinor / plan.periods
                val remainder = plan.totalMinor % plan.periods
                val statusLabel = when (plan.status) {
                    "completed" -> "已完成"
                    "cancelled" -> "已取消"
                    else -> "进行中"
                }
                val tone = categoryTone("cat-home", null, "calendar", tones)
                MochiCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { expanded = if (isExpanded) null else plan.id }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(if (plan.status == "active") tone.bg else tones.soft),
                            contentAlignment = Alignment.Center,
                        ) {
                            MochiGlyph(
                                key = if (plan.mode == "purchase") "credit-card" else "calendar",
                                tint = if (plan.status == "active") tone.fg else tones.muted,
                                modifier = Modifier.size(18.dp),
                                strokeWidthDp = 1.8f,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    plan.title,
                                    style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (plan.status == "cancelled") tones.muted else tones.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    statusLabel,
                                    style = MochiType.note.copy(fontSize = 10.sp),
                                    color = if (plan.status == "active") tones.pine else tones.muted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (plan.status == "active") tones.pineSoft else tones.soft)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                "${if (plan.mode == "purchase") "消费分期" else "账单分期"} · ${plan.periods} 期 · 每期 ${Money.formatMinor(perPeriod)}" +
                                    if (remainder > 0) "（首期含尾差）" else "",
                                style = MochiType.note,
                                color = tones.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                Money.formatMinor(plan.totalMinor),
                                style = MochiType.subMoney.copy(fontFeatureSettings = "tnum"),
                                color = tones.ink,
                            )
                            if (plan.feeMinor > 0) {
                                Text("费 ${Money.formatMinor(plan.feeMinor)}", style = MochiType.note, color = tones.muted)
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { actionTarget = plan }
                                .semantics { contentDescription = "分期操作" },
                            contentAlignment = Alignment.Center,
                        ) {
                            MochiGlyph("more", tones.muted, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                        }
                        MochiGlyph(
                            key = if (isExpanded) "chevron-up" else "chevron-down",
                            tint = tones.muted,
                            modifier = Modifier.size(15.dp),
                            strokeWidthDp = 1.8f,
                        )
                    }
                    if (isExpanded) {
                        val planItems = items[plan.id].orEmpty()
                        Spacer(Modifier.height(12.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(tones.paper)
                                .border(0.8.dp, tones.line.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            planItems.forEachIndexed { idx, item ->
                                if (idx > 0) Hairline()
                                val dateStr = Instant.ofEpochMilli(item.occurredAt)
                                    .atZone(ZoneId.systemDefault()).toLocalDate().toString()
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "第 ${item.periodIndex + 1} 期 · $dateStr",
                                        style = MochiType.small.copy(fontSize = 12.sp),
                                        color = tones.inkSoft,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        Money.formatMinor(item.amountMinor) +
                                            if (item.feeMinor > 0) " + ${Money.formatMinor(item.feeMinor)}" else "",
                                        style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                                        color = tones.ink,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    if (item.entryId == null) {
                                        Text(
                                            "记本期",
                                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                                            color = tones.card,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(tones.pine)
                                                .clickable {
                                                    scope.launch {
                                                        vm.payInstallmentItem(plan.id, item.id)
                                                        reload++
                                                    }
                                                }
                                                .padding(horizontal = 9.dp, vertical = 4.dp),
                                        )
                                    } else {
                                        Text(
                                            "已入账",
                                            style = MochiType.note,
                                            color = tones.muted,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(tones.soft)
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    actionTarget?.let { plan ->
        ManageActionSheetDialog(
            title = plan.title,
            subtitle = "${plan.periods} 期 · 总额 ${Money.formatMinor(plan.totalMinor)}",
            actions = listOf(
                ManageSheetAction(
                    label = if (plan.status == "active") "标记已完成" else "恢复进行中",
                    glyph = if (plan.status == "active") "check" else "replay",
                ) {
                    scope.launch {
                        vm.setInstallmentStatus(plan.id, if (plan.status == "active") "completed" else "active")
                        reload++
                    }
                },
                ManageSheetAction("取消分期计划", "trash", danger = true) {
                    scope.launch {
                        vm.setInstallmentStatus(plan.id, "cancelled")
                        reload++
                    }
                },
            ),
            onDismiss = { actionTarget = null },
        )
    }

    if (creating) {
        CreateInstallmentDialog(
            accounts = accounts.map { it.account },
            categories = categories.filter { it.entryType == "expense" && !it.archived },
            submitting = createSubmitting,
            submitError = createError,
            onDismiss = { creating = false },
            onCreate = { mode, title, total, periods, fee, start, from, credit, feeCategory ->
                if (createSubmitting) return@CreateInstallmentDialog
                createSubmitting = true
                createError = null
                scope.launch {
                    try {
                        val result = vm.createInstallmentPlan(
                            mode, title, total, periods, fee, start, from, credit, feeCategory,
                        )
                        if (result.isSuccess) {
                            creating = false
                            reload++
                        } else {
                            createError = result.exceptionOrNull()?.message ?: "创建失败，请重试"
                        }
                    } finally {
                        createSubmitting = false
                    }
                }
            },
        )
    }
}

@Composable
private fun CreateInstallmentDialog(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onCreate: (String, String, Long, Int, Long, Long, String?, String?, String?) -> Unit,
) {
    val tones = LocalTones.current
    var mode by remember { mutableStateOf("purchase") }
    var title by remember { mutableStateOf("") }
    var total by remember { mutableStateOf("") }
    var periods by remember { mutableStateOf("12") }
    var fee by remember { mutableStateOf("0") }
    var fromAccount by remember { mutableStateOf<String?>(accounts.firstOrNull { it.type == "asset" }?.id) }
    var creditAccount by remember { mutableStateOf<String?>(accounts.firstOrNull { it.subtype == "credit" }?.id) }
    var feeCategory by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    ManageEditorDialog(
        title = "新建分期计划",
        subtitle = "首期自动吸收尾差，分期计划不重复生成消费流水",
        error = error ?: submitError,
        confirmLabel = if (submitting) "创建中…" else "创建",
        confirmEnabled = !submitting,
        onDismiss = onDismiss,
        onConfirm = {
            val totalMinor = Money.parsePositiveMinor(total)
            val feeMinor = Money.parsePositiveMinor(fee) ?: 0L
            val periodCount = periods.toIntOrNull() ?: 0
            when {
                title.isBlank() -> error = "请填写名称"
                totalMinor == null -> error = "总额需大于 0"
                periodCount !in 1..120 -> error = "期数需在 1–120 之间"
                else -> {
                    error = null
                    onCreate(
                        mode,
                        title.trim(),
                        totalMinor,
                        periodCount,
                        feeMinor,
                        System.currentTimeMillis(),
                        fromAccount,
                        creditAccount,
                        feeCategory,
                    )
                }
            }
        },
    ) {
        MochiSegmentedControl(
            options = listOf("purchase" to "消费分期", "statement" to "账单分期"),
            selected = mode,
            onSelect = { mode = it },
        )
        MochiTextField(title, { title = it }, label = "分期名称", placeholder = "例如：手机 12 期")
        MochiTextField(total, { total = it.filter { c -> c.isDigit() || c == '.' } }, label = "分期总额", placeholder = "0.00", keyboardType = KeyboardType.Decimal)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                MochiTextField(periods, { periods = it.filter { c -> c.isDigit() }.take(3) }, label = "期数（1–120）", keyboardType = KeyboardType.Number)
            }
            Box(Modifier.weight(1f)) {
                MochiTextField(fee, { fee = it.filter { c -> c.isDigit() || c == '.' } }, label = "总手续费", keyboardType = KeyboardType.Decimal)
            }
        }
        Text("还款账户（可选）", style = MochiType.label, color = tones.muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.filter { it.type == "asset" && !it.archived }.forEach { account ->
                val selected = fromAccount == account.id
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tones.pine else tones.paper)
                        .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                        .clickable { fromAccount = if (selected) null else account.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountBrandIcon(account.name, account.type, account.subtype, tones.ink, Modifier.size(18.dp))
                    Text(account.name, style = MochiType.small.copy(fontSize = 12.sp), color = if (selected) tones.card else tones.ink)
                }
            }
        }
        Text("信用卡账户（可选）", style = MochiType.label, color = tones.muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.filter { it.subtype == "credit" && !it.archived }.forEach { account ->
                val selected = creditAccount == account.id
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tones.pine else tones.paper)
                        .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                        .clickable { creditAccount = if (selected) null else account.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountBrandIcon(account.name, account.type, account.subtype, tones.ink, Modifier.size(18.dp))
                    Text(account.name, style = MochiType.small.copy(fontSize = 12.sp), color = if (selected) tones.card else tones.ink)
                }
            }
        }
        Text("手续费分类（可选）", style = MochiType.label, color = tones.muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.filter { it.parentId == null }.forEach { category ->
                val selected = feeCategory == category.id
                val catTone = categoryTone(category, tones)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tones.pine else tones.paper)
                        .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                        .clickable { feeCategory = if (selected) null else category.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    CategoryGlyph(category.iconKey, if (selected) tones.card else catTone.fg, Modifier.size(14.dp), strokeWidthDp = 1.75f)
                    Text(category.name, style = MochiType.small.copy(fontSize = 12.sp), color = if (selected) tones.card else tones.ink)
                }
            }
        }
    }
}
