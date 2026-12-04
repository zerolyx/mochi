package com.mochi.ledger.feature.manage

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.InstallmentItemEntity
import com.mochi.ledger.data.InstallmentPlanEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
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
fun InstallmentsRoute(
    onBack: () -> Unit,
    viewModel: PlanningManageViewModel = hiltViewModel(),
) {
    InstallmentsScreen(onBack = onBack, vm = viewModel)
}

@Composable
fun InstallmentsScreen(
    onBack: () -> Unit,
    vm: PlanningManageViewModel = hiltViewModel(),
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var plans by remember { mutableStateOf<List<InstallmentPlanEntity>>(emptyList()) }
    var items by remember { mutableStateOf<Map<String, List<InstallmentItemEntity>>>(emptyMap()) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var actionTarget by remember { mutableStateOf<InstallmentPlanEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var createError by remember { mutableStateOf<String?>(null) }
    var createSubmitting by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        plans = suspendRunCatching { vm.installmentPlans() }.getOrDefault(emptyList())
    }
    LaunchedEffect(expanded, reload) {
        expanded?.let { id ->
            items = items + (id to suspendRunCatching { vm.installmentItems(id) }.getOrDefault(emptyList()))
        }
    }

    val activePlans = plans.filter { it.status == "active" }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "分期计划",
            onBack = onBack,
            actions = { if (plans.isNotEmpty()) GlyphAction("新建", "plus", { createError = null; creating = true }) },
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
                            ManageMetric("分期总额", Money.formatMinor(activePlans.sumOf { it.totalMinor })),
                            ManageMetric("总手续费", Money.formatMinor(activePlans.sumOf { it.feeMinor })),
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
                InstallmentPlanCard(
                    plan = plan,
                    isExpanded = expanded == plan.id,
                    planItems = items[plan.id].orEmpty(),
                    onToggleExpand = { expanded = if (expanded == plan.id) null else plan.id },
                    onOpenActions = { actionTarget = plan },
                    onPayItem = { itemId ->
                        scope.launch {
                            vm.payInstallmentItem(plan.id, itemId)
                            reload++
                        }
                    },
                )
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    InstallmentDialogsHost(
        vm = vm,
        accounts = accounts.map { it.account },
        categories = categories.filter { it.entryType == "expense" && !it.archived },
        actionTarget = actionTarget,
        creating = creating,
        createSubmitting = createSubmitting,
        createError = createError,
        onDismissAction = { actionTarget = null },
        onDismissCreate = { creating = false },
        onSubmitting = { createSubmitting = it },
        onError = { createError = it },
        onReload = { reload++ },
    )
}

@Suppress("LongParameterList")
@Composable
private fun InstallmentDialogsHost(
    vm: PlanningManageViewModel,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    actionTarget: InstallmentPlanEntity?,
    creating: Boolean,
    createSubmitting: Boolean,
    createError: String?,
    onDismissAction: () -> Unit,
    onDismissCreate: () -> Unit,
    onSubmitting: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    onReload: () -> Unit,
) {
    val scope = rememberCoroutineScope()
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
                        onReload()
                    }
                },
                ManageSheetAction("取消分期计划", "trash", danger = true) {
                    scope.launch {
                        vm.setInstallmentStatus(plan.id, "cancelled")
                        onReload()
                    }
                },
            ),
            onDismiss = onDismissAction,
        )
    }

    if (creating) {
        CreateInstallmentDialog(
            accounts = accounts,
            categories = categories,
            submitting = createSubmitting,
            submitError = createError,
            onDismiss = onDismissCreate,
            onCreate = { draft ->
                if (createSubmitting) return@CreateInstallmentDialog
                onSubmitting(true)
                onError(null)
                scope.launch {
                    try {
                        val result = vm.createInstallmentPlan(draft)
                        if (result.isSuccess) {
                            onDismissCreate()
                            onReload()
                        } else {
                            onError(result.exceptionOrNull()?.message ?: "创建失败，请重试")
                        }
                    } finally {
                        onSubmitting(false)
                    }
                }
            },
        )
    }
}

@Composable
private fun InstallmentPlanCard(
    plan: InstallmentPlanEntity,
    isExpanded: Boolean,
    planItems: List<InstallmentItemEntity>,
    onToggleExpand: () -> Unit,
    onOpenActions: () -> Unit,
    onPayItem: (String) -> Unit,
) {
    MochiCard {
        InstallmentPlanHeader(plan, isExpanded, onToggleExpand, onOpenActions)
        if (isExpanded) {
            Spacer(Modifier.height(12.dp))
            InstallmentScheduleList(planItems = planItems, onPayItem = onPayItem)
        }
    }
}

@Composable
private fun InstallmentPlanHeader(
    plan: InstallmentPlanEntity,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenActions: () -> Unit,
) {
    val tones = LocalTones.current
    val perPeriod = plan.totalMinor / plan.periods
    val remainder = plan.totalMinor % plan.periods
    val statusLabel = when (plan.status) {
        "completed" -> "已完成"
        "cancelled" -> "已取消"
        else -> "进行中"
    }
    val tone = categoryTone("cat-home", null, "calendar", tones)
    val subtitleText = buildString {
        append(if (plan.mode == "purchase") "消费分期" else "账单分期")
        append(" · ${plan.periods} 期 · 每期 ${Money.formatMinor(perPeriod)}")
        if (remainder > 0) append("（首期含尾差）")
    }
    val badgeBg = if (plan.status == "active") tones.pineSoft else tones.soft
    val badgeFg = if (plan.status == "active") tones.pine else tones.muted
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggleExpand)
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
                    color = badgeFg,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(badgeBg).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text(subtitleText, style = MochiType.note, color = tones.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Money.formatMinor(plan.totalMinor), style = MochiType.subMoney.copy(fontFeatureSettings = "tnum"), color = tones.ink)
            if (plan.feeMinor > 0) Text("费 ${Money.formatMinor(plan.feeMinor)}", style = MochiType.note, color = tones.muted)
        }
        Spacer(Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenActions)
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
}

@Composable
private fun InstallmentScheduleList(
    planItems: List<InstallmentItemEntity>,
    onPayItem: (String) -> Unit,
) {
    val tones = LocalTones.current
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
            val dateStr = Instant.ofEpochMilli(item.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            val amountLabel = Money.formatMinor(item.amountMinor) +
                if (item.feeMinor > 0) " + ${Money.formatMinor(item.feeMinor)}" else ""
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "第 ${item.periodIndex + 1} 期 · $dateStr",
                    style = MochiType.small.copy(fontSize = 12.sp),
                    color = tones.inkSoft,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    amountLabel,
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
                            .clickable { onPayItem(item.id) }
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

@Composable
private fun CreateInstallmentDialog(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onCreate: (InstallmentPlanDraft) -> Unit,
) {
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
            validateInstallmentDraft(
                mode = mode,
                title = title,
                totalText = total,
                periodsText = periods,
                feeText = fee,
                fromAccount = fromAccount,
                creditAccount = creditAccount,
                feeCategory = feeCategory,
            ).fold(
                onFailure = { error = it.message },
                onSuccess = { draft ->
                    error = null
                    onCreate(draft)
                },
            )
        },
    ) {
        MochiSegmentedControl(
            options = listOf("purchase" to "消费分期", "statement" to "账单分期"),
            selected = mode,
            onSelect = { mode = it },
        )
        MochiTextField(title, { title = it }, label = "分期名称", placeholder = "例如：手机 12 期")
        MochiTextField(
            total,
            { total = it.filter { c -> c.isDigit() || c == '.' } },
            label = "分期总额",
            placeholder = "0.00",
            keyboardType = KeyboardType.Decimal,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                MochiTextField(
                    periods,
                    { periods = it.filter { c -> c.isDigit() }.take(3) },
                    label = "期数（1–120）",
                    keyboardType = KeyboardType.Number,
                )
            }
            Box(Modifier.weight(1f)) {
                MochiTextField(
                    fee,
                    { fee = it.filter { c -> c.isDigit() || c == '.' } },
                    label = "总手续费",
                    keyboardType = KeyboardType.Decimal,
                )
            }
        }
        InstallmentAccountChips("还款账户（可选）", accounts.filter { it.type == "asset" && !it.archived }, fromAccount) {
            fromAccount = if (fromAccount == it) null else it
        }
        InstallmentAccountChips("信用卡账户（可选）", accounts.filter { it.subtype == "credit" && !it.archived }, creditAccount) {
            creditAccount = if (creditAccount == it) null else it
        }
        InstallmentFeeCategoryChips(categories.filter { it.parentId == null }, feeCategory) {
            feeCategory = if (feeCategory == it) null else it
        }
    }
}

private fun validateInstallmentDraft(
    mode: String,
    title: String,
    totalText: String,
    periodsText: String,
    feeText: String,
    fromAccount: String?,
    creditAccount: String?,
    feeCategory: String?,
): Result<InstallmentPlanDraft> {
    val totalMinor = Money.parsePositiveMinor(totalText)
    val feeMinor = Money.parsePositiveMinor(feeText) ?: 0L
    val periodCount = periodsText.toIntOrNull() ?: 0
    val message = when {
        title.isBlank() -> "请填写名称"
        totalMinor == null -> "总额需大于 0"
        periodCount !in 1..MAX_PERIODS -> "期数需在 1–120 之间"
        else -> null
    }
    return if (message != null) {
        Result.failure(IllegalArgumentException(message))
    } else {
        Result.success(
            InstallmentPlanDraft(
                mode = mode,
                title = title.trim(),
                totalMinor = totalMinor!!,
                periods = periodCount,
                feeMinor = feeMinor,
                startDate = System.currentTimeMillis(),
                accountId = fromAccount,
                creditAccountId = creditAccount,
                categoryId = feeCategory,
            ),
        )
    }
}

@Composable
private fun InstallmentAccountChips(
    label: String,
    accounts: List<AccountEntity>,
    selectedId: String?,
    onToggle: (String) -> Unit,
) {
    val tones = LocalTones.current
    Text(label, style = MochiType.label, color = tones.muted)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        accounts.forEach { account ->
            val selected = selectedId == account.id
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) tones.pine else tones.paper)
                    .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                    .clickable { onToggle(account.id) }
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

@Composable
private fun InstallmentFeeCategoryChips(
    categories: List<CategoryEntity>,
    selectedId: String?,
    onToggle: (String) -> Unit,
) {
    val tones = LocalTones.current
    Text("手续费分类（可选）", style = MochiType.label, color = tones.muted)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        categories.forEach { category ->
            val selected = selectedId == category.id
            val catTone = categoryTone(category, tones)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) tones.pine else tones.paper)
                    .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                    .clickable { onToggle(category.id) }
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

private const val MAX_PERIODS = 120
