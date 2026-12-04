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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryTemplate
import com.mochi.ledger.data.EntryTemplateStore
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.CategoryTone
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone

@Composable
fun TemplatesScreen(
    onBack: () -> Unit,
    vm: CatalogManageViewModel = hiltViewModel(),
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val ledger by vm.selectedLedger.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var all by remember { mutableStateOf<List<EntryTemplate>>(emptyList()) }
    var typeFilter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var actionTarget by remember { mutableStateOf<EntryTemplate?>(null) }
    var editing by remember { mutableStateOf<EntryTemplate?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<EntryTemplate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    LaunchedEffect(ledger?.id) { all = EntryTemplateStore.load(context, ledger?.id) }

    val visible = all.filter { template ->
        (typeFilter == "all" || template.type == typeFilter) && matchesTemplateQuery(template, query)
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "模板管理",
            onBack = onBack,
            actions = { if (all.isNotEmpty()) GlyphAction("新建", "plus", { saveError = null; creating = true }) },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { message -> item(key = "error") { Text(message, style = MochiType.note, color = tones.coral) } }
            if (all.isNotEmpty()) {
                item(key = "controls") {
                    TemplatesControlsSection(
                        all = all,
                        typeFilter = typeFilter,
                        query = query,
                        onFilterChange = { typeFilter = it },
                        onQueryChange = { query = it },
                    )
                }
            }
            item(key = "list") {
                TemplatesListSection(
                    allEmpty = all.isEmpty(),
                    visible = visible,
                    categories = categories,
                    accounts = accounts,
                    onCreate = { saveError = null; creating = true },
                    onSelect = { actionTarget = it },
                )
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    actionTarget?.let { template ->
        val pos = all.indexOfFirst { it.id == template.id }
        ManageActionSheetDialog(
            title = template.name,
            subtitle = "${EntryType.label(template.type)} · ${Money.formatMinor(template.amountMinor)}",
            actions = listOf(
                ManageSheetAction("编辑模板", "pen") { saveError = null; editing = template },
                ManageSheetAction("上移", "arrow-up", enabled = pos > 0) {
                    val mutation = EntryTemplateStore.move(context, template.id, -1)
                    all = mutation.templates
                    error = mutation.error
                },
                ManageSheetAction("下移", "arrow-down", enabled = pos >= 0 && pos < all.lastIndex) {
                    val mutation = EntryTemplateStore.move(context, template.id, 1)
                    all = mutation.templates
                    error = mutation.error
                },
                ManageSheetAction("删除模板", "trash", danger = true) { deleting = template },
            ),
            onDismiss = { actionTarget = null },
        )
    }

    deleting?.let { template ->
        MochiAlertDialog(
            title = "删除模板「${template.name}」？",
            text = "删除后不再出现在快捷模板中，已用它记下的流水不受影响。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                val mutation = EntryTemplateStore.remove(context, template.id)
                all = mutation.templates
                error = mutation.error
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }

    if (creating || editing != null) {
        TemplateEditorDialog(
            initial = editing,
            allCategories = categories.filter { !it.archived },
            accounts = accounts.map { it.account }.filter { !it.archived },
            submitting = submitting,
            submitError = saveError,
            onDismiss = { creating = false; editing = null },
            onSave = { template ->
                if (submitting) return@TemplateEditorDialog
                submitting = true
                try {
                    val mutation = if (editing == null) EntryTemplateStore.add(context, template)
                    else EntryTemplateStore.update(context, template)
                    all = mutation.templates
                    saveError = mutation.error
                    if (mutation.error == null) {
                        creating = false
                        editing = null
                    }
                } finally {
                    submitting = false
                }
            },
        )
    }
}

private fun matchesTemplateQuery(template: EntryTemplate, query: String): Boolean =
    query.isBlank() ||
        template.name.contains(query, ignoreCase = true) ||
        template.merchant.contains(query, ignoreCase = true) ||
        template.note.contains(query, ignoreCase = true)

@Composable
private fun TemplatesControlsSection(
    all: List<EntryTemplate>,
    typeFilter: String,
    query: String,
    onFilterChange: (String) -> Unit,
    onQueryChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ManageSummaryStrip(
            metrics = listOf(
                ManageMetric(label = "全部模板", value = "${all.size}"),
                ManageMetric(label = "支出", value = "${all.count { it.type == EntryType.EXPENSE }}"),
                ManageMetric(label = "收入", value = "${all.count { it.type == EntryType.INCOME }}"),
            ),
        )
        MochiSegmentedControl(
            options = listOf("all" to "全部", EntryType.EXPENSE to "支出", EntryType.INCOME to "收入"),
            selected = typeFilter,
            onSelect = onFilterChange,
        )
        ManageSearchBar(value = query, onValueChange = onQueryChange, placeholder = "搜索模板名称、商户或备注")
    }
}

@Composable
private fun TemplatesListSection(
    allEmpty: Boolean,
    visible: List<EntryTemplate>,
    categories: List<CategoryEntity>,
    accounts: List<AccountWithBalance>,
    onCreate: () -> Unit,
    onSelect: (EntryTemplate) -> Unit,
) {
    if (visible.isEmpty()) {
        ManageEmptyCard(
            glyph = "copy",
            title = if (allEmpty) "暂无快捷模板" else "没有匹配的模板",
            subtitle = if (allEmpty) "高频消费可存为模板，记账时一键填入" else "更换筛选或关键词试试",
            actionLabel = if (allEmpty) "新建模板" else null,
            onAction = if (allEmpty) onCreate else null,
        )
        return
    }
    SectionHead("快捷模板", "${visible.size} 项")
    MochiCard {
        visible.forEachIndexed { index, template ->
            if (index > 0) Hairline()
            TemplateRowItem(template, categories, accounts, onClick = { onSelect(template) })
        }
    }
}

@Composable
private fun templateToneAndGlyph(
    template: EntryTemplate,
    category: CategoryEntity?,
): Pair<CategoryTone, String> {
    val tones = LocalTones.current
    val tone = category?.let { categoryTone(it, tones) } ?: categoryTone(
        categoryId = if (template.type == EntryType.INCOME) "cat-salary" else "cat-food",
        parentId = null,
        iconKey = if (template.type == EntryType.INCOME) "salary" else null,
        tones = tones,
    )
    val fallbackGlyph = if (template.type == EntryType.INCOME) "salary" else "note"
    return tone to (category?.iconKey ?: fallbackGlyph)
}

@Composable
private fun templateAmountStyle(type: String): Pair<String, Color> {
    val tones = LocalTones.current
    return when (type) {
        EntryType.INCOME -> "+" to tones.pine
        EntryType.TRANSFER -> "" to tones.ink
        else -> "-" to tones.coral
    }
}

@Composable
private fun TemplateRowItem(
    template: EntryTemplate,
    categories: List<CategoryEntity>,
    accounts: List<AccountWithBalance>,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val category = categories.find { it.id == template.categoryId }
    val account = accounts.find { it.account.id == template.accountId }?.account
    val (tone, glyphKey) = templateToneAndGlyph(template, category)
    val (amountPrefix, amountColor) = templateAmountStyle(template.type)
    val meta = buildList {
        category?.name?.let(::add)
        account?.name?.let(::add)
        template.merchant.takeIf { it.isNotBlank() }?.let(::add)
        if (template.ledgerId.isNotBlank()) add("当前账本")
    }.joinToString(" · ").ifBlank { EntryType.label(template.type) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(tone.bg), contentAlignment = Alignment.Center) {
            CategoryGlyph(key = glyphKey, tint = tone.fg, modifier = Modifier.size(18.dp), strokeWidthDp = 1.8f)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                template.name,
                style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                color = tones.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(meta, style = MochiType.note, color = tones.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "$amountPrefix${Money.formatMinor(template.amountMinor)}",
            style = MochiType.subMoney.copy(fontFeatureSettings = "tnum"),
            color = amountColor,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Box(
            modifier = Modifier.size(28.dp).semantics { contentDescription = "模板操作" },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph("more", tones.muted, Modifier.size(16.dp), strokeWidthDp = 1.8f)
        }
    }
}

@Composable
private fun TemplateEditorDialog(
    initial: EntryTemplate?,
    allCategories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    submitting: Boolean,
    submitError: String?,
    onDismiss: () -> Unit,
    onSave: (EntryTemplate) -> Unit,
) {
    val tones = LocalTones.current
    var entryType by remember {
        mutableStateOf(if (initial?.type == EntryType.INCOME) EntryType.INCOME else EntryType.EXPENSE)
    }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var amount by remember { mutableStateOf(initial?.amountMinor?.let { Money.inputText(it) }.orEmpty()) }
    var merchant by remember { mutableStateOf(initial?.merchant.orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var categoryId by remember { mutableStateOf(initial?.categoryId) }
    var accountId by remember { mutableStateOf(initial?.accountId) }
    var error by remember { mutableStateOf<String?>(null) }

    val typedCategories = allCategories.filter { it.entryType == entryType }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(336.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(tones.card)
                .border(0.8.dp, tones.line, RoundedCornerShape(22.dp))
                .padding(20.dp),
        ) {
            Text(if (initial == null) "新建模板" else "编辑模板", style = MochiType.section.copy(fontSize = 17.sp), color = tones.ink)
            (error ?: submitError)?.let {
                Text(it, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = DIALOG_MAX_HEIGHT).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiSegmentedControl(
                    options = listOf(EntryType.EXPENSE to "支出模板", EntryType.INCOME to "收入模板"),
                    selected = entryType,
                    onSelect = { next ->
                        if (next != entryType) {
                            entryType = next
                            if (allCategories.find { it.id == categoryId }?.entryType != next) categoryId = null
                        }
                    },
                )
                MochiTextField(name, { name = it }, label = "模板名称", placeholder = "例如：早安咖啡 / 地铁通勤")
                MochiTextField(
                    amount,
                    { amount = it.filter { c -> c.isDigit() || c == '.' } },
                    label = "默认金额",
                    placeholder = "0.00",
                    keyboardType = KeyboardType.Decimal,
                )
                MochiTextField(merchant, { merchant = it }, label = "商户 / 对象（可选）", placeholder = "例如：Manner / 公司食堂")
                MochiTextField(note, { note = it }, label = "备注（可选）", placeholder = "例如：固定早餐")
                TemplateCategoryPickerSection(typedCategories, categoryId, onSelectCategory = { categoryId = it })
                TemplateAccountPickerSection(accounts, accountId, onSelectAccount = { accountId = it })
            }
            Spacer(Modifier.height(16.dp))
            TemplateEditorActionsRow(
                submitting = submitting,
                onDismiss = onDismiss,
                onConfirm = {
                    val minor = Money.parsePositiveMinor(amount)
                    error = null
                    when {
                        name.isBlank() -> error = "请填写模板名称"
                        minor == null -> error = "请填写有效金额"
                        else -> onSave(buildTemplateResult(initial, entryType, name, minor, merchant, note, categoryId, accountId))
                    }
                },
            )
        }
    }
}

@Suppress("LongParameterList")
private fun buildTemplateResult(
    initial: EntryTemplate?,
    entryType: String,
    name: String,
    minor: Long,
    merchant: String,
    note: String,
    categoryId: String?,
    accountId: String?,
): EntryTemplate = (initial ?: EntryTemplateStore.newTemplate(name, entryType, minor, null, null, "", "")).copy(
    name = name.trim(),
    type = entryType,
    amountMinor = minor,
    merchant = merchant.trim(),
    note = note.trim(),
    categoryId = categoryId,
    accountId = accountId,
)

@Composable
private fun TemplateEditorActionsRow(
    submitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Text(
            "取消",
            style = MochiType.small.copy(fontSize = 12.5.sp),
            color = tones.muted,
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "保存",
            style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = tones.card,
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(if (submitting) tones.muted.copy(alpha = 0.4f) else tones.pine)
                .clickable(enabled = !submitting, onClick = onConfirm)
                .padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun TemplateCategoryPickerSection(
    typedCategories: List<CategoryEntity>,
    categoryId: String?,
    onSelectCategory: (String?) -> Unit,
) {
    val tones = LocalTones.current
    val parentCategories = typedCategories.filter { it.parentId == null }.sortedBy { it.sortOrder }
    val selectedCategory = typedCategories.find { it.id == categoryId }
    val activeParentId = selectedCategory?.parentId ?: selectedCategory?.id
    val childCategories = activeParentId?.let { pid ->
        typedCategories.filter { it.parentId == pid }.sortedBy { it.sortOrder }
    }.orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("默认分类（可选）", style = MochiType.label, color = tones.muted)
        TemplateParentCategoryRow(parentCategories, activeParentId, onSelectCategory)
        if (childCategories.isNotEmpty()) {
            TemplateChildCategoryRow(childCategories, categoryId, activeParentId, onSelectCategory)
        }
    }
}

@Composable
private fun TemplateParentCategoryRow(
    parentCategories: List<CategoryEntity>,
    activeParentId: String?,
    onSelectCategory: (String?) -> Unit,
) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        parentCategories.forEach { category ->
            val selected = activeParentId == category.id
            val catTone = categoryTone(category, tones)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) tones.pine else tones.paper)
                    .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                    .clickable { onSelectCategory(if (selected) null else category.id) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                CategoryGlyph(category.iconKey, if (selected) tones.card else catTone.fg, Modifier.size(14.dp), strokeWidthDp = 1.8f)
                Text(
                    category.name,
                    style = MochiType.small.copy(
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (selected) tones.card else tones.ink,
                )
            }
        }
    }
}

@Composable
private fun TemplateChildCategoryRow(
    childCategories: List<CategoryEntity>,
    categoryId: String?,
    activeParentId: String?,
    onSelectCategory: (String?) -> Unit,
) {
    val tones = LocalTones.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        childCategories.forEach { child ->
            val selected = categoryId == child.id
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) tones.pineSoft else tones.soft)
                    .border(0.8.dp, if (selected) tones.pine else tones.line.copy(alpha = 0.7f), RoundedCornerShape(9.dp))
                    .clickable { onSelectCategory(if (selected) activeParentId else child.id) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CategoryGlyph(child.iconKey, if (selected) tones.pine else tones.inkSoft, Modifier.size(12.dp), strokeWidthDp = 1.75f)
                Text(
                    child.name,
                    style = MochiType.note.copy(
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (selected) tones.pine else tones.inkSoft,
                )
            }
        }
    }
}

@Composable
private fun TemplateAccountPickerSection(
    accounts: List<AccountEntity>,
    accountId: String?,
    onSelectAccount: (String?) -> Unit,
) {
    val tones = LocalTones.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("默认账户（可选）", style = MochiType.label, color = tones.muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.forEach { account ->
                val selected = accountId == account.id
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) tones.pine else tones.paper)
                        .border(0.8.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(10.dp))
                        .clickable { onSelectAccount(if (selected) null else account.id) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AccountBrandIcon(account.name, account.type, account.subtype, tones.ink, Modifier.size(18.dp))
                    Text(
                        account.name,
                        style = MochiType.small.copy(
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (selected) tones.card else tones.ink,
                    )
                }
            }
        }
    }
}

private val DIALOG_MAX_HEIGHT = 520.dp
