package com.mochi.ledger.feature.manage

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryTemplateStore
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.animationsEnabled
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSettingRow
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class MeSubRoute {
    ROOT,
    CATEGORIES,
    TAGS,
    TEMPLATES,
    MEMORY,
    TRASH,
    LEDGERS,
    BUDGET,
    RECURRING,
    SAVINGS,
    LOANS,
    INSTALLMENTS,
    REIMBURSEMENTS,
    BACKUP,
    HEALTH,
    SETTINGS,
    OCR;

    fun parent(): MeSubRoute = ROOT
}

/** 首页、财务及通知入口可以直达的功能页。 */
enum class MeDestination {
    LEDGERS,
    BUDGET,
    RECURRING,
    SAVINGS,
    LOANS,
    REIMBURSEMENTS,
    IMPORT,
    OCR,
}

@Immutable
data class MeCallbacks(
    val onOpenBills: () -> Unit = {},
    val onOpenImport: () -> Unit = {},
    val onOpenEntry: (String) -> Unit = {},
    val onOpenEntryDraft: (QuickDraft) -> Unit = {},
    val onSubpageChanged: (Boolean) -> Unit = {},
)

data class MeSubViewModels(
    val catalog: CatalogManageViewModel? = null,
    val planning: PlanningManageViewModel? = null,
    val data: DataAndSettingsViewModel? = null,
)

@Composable
fun MeRoute(
    callbacks: MeCallbacks,
    destination: MeDestination? = null,
    onDestinationConsumed: () -> Unit = {},
    onDestinationClosed: () -> Unit = {},
    backEnabled: Boolean = true,
    viewModel: MeViewModel = hiltViewModel(),
) {
    MeScreen(
        vm = viewModel,
        callbacks = callbacks,
        destination = destination,
        onDestinationConsumed = onDestinationConsumed,
        onDestinationClosed = onDestinationClosed,
        backEnabled = backEnabled,
    )
}

@Composable
fun MeScreen(
    vm: MeViewModel,
    callbacks: MeCallbacks,
    destination: MeDestination? = null,
    onDestinationConsumed: () -> Unit = {},
    onDestinationClosed: () -> Unit = {},
    backEnabled: Boolean = true,
    subViewModels: MeSubViewModels = MeSubViewModels(),
) {
    var routeName by rememberSaveable { mutableStateOf(initialRouteName(destination)) }
    var injectedRouteName by rememberSaveable { mutableStateOf(destination?.name) }
    var animateRouteChanges by remember { mutableStateOf(false) }
    val rootStateHolder = rememberSaveableStateHolder()
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val offset = with(LocalDensity.current) { SLIDE_OFFSET_DP.dp.toPx() }
    val route = runCatching { MeSubRoute.valueOf(routeName) }.getOrDefault(MeSubRoute.ROOT)

    fun navigate(target: String) {
        if (target == MeDestination.IMPORT.name) {
            callbacks.onOpenImport()
            return
        }
        if (routeName == target) return
        animateRouteChanges = true
        routeName = target
    }

    LaunchedEffect(route) { callbacks.onSubpageChanged(route != MeSubRoute.ROOT) }
    LaunchedEffect(destination) {
        if (destination != null) {
            navigate(destination.name)
            injectedRouteName = destination.name
            onDestinationConsumed()
        }
    }

    val open: (MeSubRoute) -> Unit = { navigate(it.name) }
    val back: () -> Unit = {
        if (injectedRouteName == route.name) {
            routeName = MeSubRoute.ROOT.name
            injectedRouteName = null
            onDestinationClosed()
        } else {
            navigate(route.parent().name)
        }
    }

    BackHandler(enabled = backEnabled && route != MeSubRoute.ROOT, onBack = back)
    Box(Modifier.fillMaxSize().background(tones.paper).clipToBounds()) {
        key(route) {
            val progress = remember { Animatable(if (animateRouteChanges && motionOn) 0f else 1f) }
            LaunchedEffect(motionOn) {
                if (!motionOn) progress.snapTo(1f)
                else if (progress.value < 1f) progress.animateTo(1f, MochiMotion.enter())
            }
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val remaining = 1f - progress.value
                    alpha = 1f - remaining * FADE_ALPHA_FRACTION
                    translationX = remaining * if (route == MeSubRoute.ROOT) -offset else offset
                },
            ) {
                MeSubRouteHost(
                    route = route,
                    vm = vm,
                    callbacks = callbacks,
                    subViewModels = subViewModels,
                    rootStateHolder = rootStateHolder,
                    onOpen = open,
                    onBack = back,
                )
            }
        }
    }
}

private fun initialRouteName(destination: MeDestination?): String = when {
    destination == null || destination == MeDestination.IMPORT -> MeSubRoute.ROOT.name
    else -> destination.name
}

@Composable
private fun MeSubRouteHost(
    route: MeSubRoute,
    vm: MeViewModel,
    callbacks: MeCallbacks,
    subViewModels: MeSubViewModels,
    rootStateHolder: androidx.compose.runtime.saveable.SaveableStateHolder,
    onOpen: (MeSubRoute) -> Unit,
    onBack: () -> Unit,
) {
    when (route) {
        MeSubRoute.ROOT -> rootStateHolder.SaveableStateProvider("management-root") {
            MeRoot(vm = vm, open = onOpen, onOpenImport = callbacks.onOpenImport)
        }
        MeSubRoute.CATEGORIES, MeSubRoute.TAGS, MeSubRoute.TEMPLATES,
        MeSubRoute.MEMORY, MeSubRoute.LEDGERS, MeSubRoute.OCR,
        -> MeCatalogSubRoute(route, callbacks, subViewModels, onBack)
        else -> MePlanningOrDataSubRoute(route, callbacks, subViewModels, onBack)
    }
}

@Composable
private fun MeCatalogSubRoute(
    route: MeSubRoute,
    callbacks: MeCallbacks,
    subViewModels: MeSubViewModels,
    onBack: () -> Unit,
) {
    val catalogVm = subViewModels.catalog ?: hiltViewModel()
    when (route) {
        MeSubRoute.CATEGORIES -> CategoriesScreen(onBack = onBack, vm = catalogVm)
        MeSubRoute.TAGS -> TagsScreen(onBack = onBack, vm = catalogVm)
        MeSubRoute.TEMPLATES -> TemplatesScreen(onBack = onBack, vm = catalogVm)
        MeSubRoute.MEMORY -> MemoryScreen(onBack = onBack, vm = catalogVm)
        MeSubRoute.LEDGERS -> LedgersScreen(onBack = onBack, vm = catalogVm)
        MeSubRoute.OCR -> OcrScreen(onBack = onBack, onOpenEntryDraft = callbacks.onOpenEntryDraft, vm = catalogVm)
        else -> Unit
    }
}

@Composable
private fun MePlanningOrDataSubRoute(
    route: MeSubRoute,
    callbacks: MeCallbacks,
    subViewModels: MeSubViewModels,
    onBack: () -> Unit,
) {
    val planningVm = subViewModels.planning ?: hiltViewModel()
    val dataVm = subViewModels.data ?: hiltViewModel()
    when (route) {
        MeSubRoute.TRASH -> TrashScreen(onBack = onBack, vm = dataVm)
        MeSubRoute.BUDGET -> BudgetScreen(onBack = onBack, vm = planningVm)
        MeSubRoute.RECURRING -> RecurringScreen(onBack = onBack, vm = planningVm)
        MeSubRoute.SAVINGS -> SavingsScreen(onBack = onBack, vm = planningVm)
        MeSubRoute.LOANS -> LoanScreen(onBack = onBack, onOpenEntry = callbacks.onOpenEntry, vm = planningVm)
        MeSubRoute.INSTALLMENTS -> InstallmentsScreen(onBack = onBack, vm = planningVm)
        MeSubRoute.REIMBURSEMENTS -> ReimbursementScreen(onBack = onBack, onOpenBills = callbacks.onOpenBills, vm = planningVm)
        MeSubRoute.BACKUP -> BackupScreen(onBack = onBack, vm = dataVm)
        MeSubRoute.HEALTH -> HealthScreen(onBack = onBack, vm = planningVm)
        MeSubRoute.SETTINGS -> SettingsScreen(onBack = onBack, vm = dataVm)
        else -> Unit
    }
}

private data class MeToolItem(
    val title: String,
    val glyph: String,
    val fg: Color,
    val bg: Color,
    val badge: String? = null,
    val onClick: () -> Unit,
)

@Composable
private fun MeRoot(
    vm: MeViewModel,
    open: (MeSubRoute) -> Unit,
    onOpenImport: () -> Unit,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ledger by vm.selectedLedger.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val reimbursements by vm.reimbursements.collectAsStateWithLifecycle()
    val statsRevision by vm.statsRevision.collectAsStateWithLifecycle()
    var overview by remember { mutableStateOf(LedgerOverviewStats()) }
    var templateCount by remember { mutableIntStateOf(0) }
    var exportMessage by rememberSaveable { mutableStateOf("") }
    var showAutomationInfo by remember { mutableStateOf(false) }

    LaunchedEffect(ledger?.id, statsRevision) {
        val ledgerId = ledger?.id
        withFrameNanos { }
        overview = withContext(Dispatchers.Default) { vm.ledgerOverviewStats(ledgerId) }
        templateCount = withContext(Dispatchers.IO) { EntryTemplateStore.load(context, ledgerId).size }
    }

    val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            exportMessage = writeCsvToUri(context, uri, vm)
        }
    }

    val recurringCount = recurring.count { it.enabled }
    val pendingClaimCount = reimbursements.count { it.status != "settled" && it.status != "cancelled" }
    val tools = buildMeToolItems(recurringCount, pendingClaimCount, open, onOpenImport)
    val columns = if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) 2 else GRID_COLUMNS

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(tones.paper).testTag("management_modules"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
    ) {
        item(key = "top") { MochiTopBar(title = "我的", horizontalPadding = 0.dp) }
        item(key = "overview") { MeOverviewCard(ledger, overview) { open(MeSubRoute.LEDGERS) } }
        item(key = "tools_head") { MeToolsGridSection(tools, columns) }
        item(key = "record_tools") { MeCatalogSection(categories, tags.size, templateCount, open) }
        item(key = "local_smart") { MeQuickSmartSection(open) }
        item(key = "data_settings") {
            MeDataSettingsSection(
                exportMessage = exportMessage,
                onExportCsv = { createCsv.launch("mochi-${ledger?.name ?: "ledger"}-${LocalDate.now()}.csv") },
                onShowAutomationInfo = { showAutomationInfo = true },
                open = open,
            )
        }
    }

    if (showAutomationInfo) {
        AlertDialog(
            onDismissRequest = { showAutomationInfo = false },
            containerColor = tones.card,
            title = { Text("本地自动记账 / MCP", style = MochiType.section, color = tones.ink) },
            text = {
                Text(
                    "后续将支持本地支付通知解析与本地 MCP 接入，数据全程留在设备本地。",
                    style = MochiType.body,
                    color = tones.inkSoft,
                )
            },
            confirmButton = {
                Text(
                    "知道了",
                    style = MochiType.body.copy(fontWeight = FontWeight.SemiBold),
                    color = tones.pine,
                    modifier = Modifier.clickable { showAutomationInfo = false }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            },
        )
    }
}

private suspend fun writeCsvToUri(
    context: Context,
    uri: android.net.Uri,
    vm: MeViewModel,
): String = withContext(Dispatchers.IO) {
    val csv = vm.exportCsv() ?: return@withContext "当前账本没有可导出的流水"
    suspendRunCatching {
        context.contentResolver.openOutputStream(uri)?.use {
            it.write(csv.toByteArray(Charsets.UTF_8))
        } ?: error("无法写入文件")
    }.fold({ "CSV 已导出" }, { "CSV 导出失败" })
}

@Composable
private fun buildMeToolItems(
    recurringCount: Int,
    pendingClaimCount: Int,
    open: (MeSubRoute) -> Unit,
    onOpenImport: () -> Unit,
): List<MeToolItem> {
    val tones = LocalTones.current
    val foodTone = categoryTone("cat-food", null, null, tones)
    val funTone = categoryTone("cat-fun", null, null, tones)
    val homeTone = categoryTone("cat-home", null, null, tones)
    val shopTone = categoryTone("cat-shop", null, null, tones)
    val subTone = categoryTone("cat-sub", null, null, tones)
    val salaryTone = categoryTone("cat-salary", null, null, tones)
    return listOf(
        MeToolItem("预算", "pie", foodTone.fg, foodTone.bg) { open(MeSubRoute.BUDGET) },
        MeToolItem(
            "固定开销",
            "subscription",
            funTone.fg,
            funTone.bg,
            badge = recurringCount.takeIf { it > 0 }?.toString(),
        ) { open(MeSubRoute.RECURRING) },
        MeToolItem("分期计划", "calendar", homeTone.fg, homeTone.bg) { open(MeSubRoute.INSTALLMENTS) },
        MeToolItem(
            "报销",
            "receipt",
            shopTone.fg,
            shopTone.bg,
            badge = pendingClaimCount.takeIf { it > 0 }?.toString(),
        ) { open(MeSubRoute.REIMBURSEMENTS) },
        MeToolItem("导入账单", "download", subTone.fg, subTone.bg, onClick = onOpenImport),
        MeToolItem("账本管理", "book-open", salaryTone.fg, salaryTone.bg) { open(MeSubRoute.LEDGERS) },
    )
}

@Composable
private fun MeOverviewCard(
    ledger: LedgerEntity?,
    overview: LedgerOverviewStats,
    onOpenLedgers: () -> Unit,
) {
    val tones = LocalTones.current
    Spacer(Modifier.height(6.dp))
    MochiCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenLedgers)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(tones.pineSoft),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("book-open", tones.pine, Modifier.size(19.dp), strokeWidthDp = 1.8f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ledger?.name ?: "日常账本",
                    style = MochiType.section.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("当前记账账本", style = MochiType.small, color = tones.muted)
            }
            Text("切换账本", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.pine)
            Spacer(Modifier.width(4.dp))
            MochiGlyph("chevron-right", tones.pine, Modifier.size(14.dp), strokeWidthDp = 1.8f)
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = tones.line.copy(alpha = 0.65f))
        Row(Modifier.fillMaxWidth()) {
            OverviewStatCell("${overview.activeDays}", "记账天数", Modifier.weight(1f))
            OverviewStatCell("${overview.entryCount}", "累计笔数", Modifier.weight(1f))
            OverviewStatCell("${overview.streakDays}", "连续天数", Modifier.weight(1f))
        }
    }
}

@Composable
private fun MeToolsGridSection(
    tools: List<MeToolItem>,
    columns: Int,
) {
    SectionHead("财务工具")
    MochiCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            tools.chunked(columns).forEach { rowItems ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowItems.forEach { item -> ToolGridCell(item = item, modifier = Modifier.weight(1f), onClick = item.onClick) }
                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MeCatalogSection(
    categories: List<CategoryEntity>,
    tagCount: Int,
    templateCount: Int,
    open: (MeSubRoute) -> Unit,
) {
    val tones = LocalTones.current
    val foodTone = categoryTone("cat-food", null, null, tones)
    val transportTone = categoryTone("cat-transport", null, null, tones)
    val funTone = categoryTone("cat-fun", null, null, tones)
    val activeParentCount = categories.count { it.parentId == null && !it.archived }
    val activeChildCount = categories.count { it.parentId != null && !it.archived }
    SectionHead("分类与模板")
    MochiCard {
        MochiSettingRow(
            title = "分类管理",
            value = "$activeParentCount 大类 · $activeChildCount 子项",
            glyph = "folder",
            glyphBg = foodTone.bg,
            glyphTint = foodTone.fg,
            showDivider = true,
            onClick = { open(MeSubRoute.CATEGORIES) },
        )
        MochiSettingRow(
            title = "标签管理",
            value = if (tagCount == 0) "未创建" else "$tagCount 个",
            glyph = "tag",
            glyphBg = transportTone.bg,
            glyphTint = transportTone.fg,
            showDivider = true,
            onClick = { open(MeSubRoute.TAGS) },
        )
        MochiSettingRow(
            title = "模板管理",
            value = if (templateCount == 0) "未创建" else "$templateCount 个",
            glyph = "copy",
            glyphBg = funTone.bg,
            glyphTint = funTone.fg,
            showDivider = false,
            onClick = { open(MeSubRoute.TEMPLATES) },
        )
    }
}

@Composable
private fun MeQuickSmartSection(open: (MeSubRoute) -> Unit) {
    val tones = LocalTones.current
    val subTone = categoryTone("cat-sub", null, null, tones)
    val incomeTone = categoryTone("cat-other-income", null, null, tones)
    SectionHead("快捷与扩展")
    MochiCard {
        MochiSettingRow(
            title = "一句话速记",
            subtitle = "文字解析记账",
            glyph = "pen",
            glyphBg = subTone.bg,
            glyphTint = subTone.fg,
            showDivider = true,
            onClick = { open(MeSubRoute.OCR) },
        )
        MochiSettingRow(
            title = "记账记忆",
            subtitle = "常用备注自动匹配",
            glyph = "note",
            glyphBg = incomeTone.bg,
            glyphTint = incomeTone.fg,
            showDivider = false,
            onClick = { open(MeSubRoute.MEMORY) },
        )
    }
}

@Composable
private fun MeDataSettingsSection(
    exportMessage: String,
    onExportCsv: () -> Unit,
    onShowAutomationInfo: () -> Unit,
    open: (MeSubRoute) -> Unit,
) {
    val tones = LocalTones.current
    SectionHead("数据与设置")
    MochiCard {
        MochiSettingRow(
            title = "备份与恢复",
            glyph = "file",
            glyphBg = tones.pineSoft,
            glyphTint = tones.pine,
            showDivider = true,
            onClick = { open(MeSubRoute.BACKUP) },
        )
        MochiSettingRow(
            title = "导出 CSV",
            subtitle = exportMessage.takeIf { it.isNotBlank() },
            glyph = "upload",
            glyphBg = tones.pineSoft,
            glyphTint = tones.pine,
            showDivider = true,
            onClick = onExportCsv,
        )
        MochiSettingRow(
            title = "数据体检",
            glyph = "heart-pulse",
            glyphBg = tones.pineSoft,
            glyphTint = tones.pine,
            showDivider = true,
            onClick = { open(MeSubRoute.HEALTH) },
        )
        MochiSettingRow(
            title = "回收站",
            glyph = "trash",
            glyphBg = tones.pineSoft,
            glyphTint = tones.pine,
            showDivider = true,
            onClick = { open(MeSubRoute.TRASH) },
        )
        MochiSettingRow(
            title = "偏好设置",
            glyph = "tune",
            glyphBg = tones.pineSoft,
            glyphTint = tones.pine,
            showDivider = true,
            onClick = { open(MeSubRoute.SETTINGS) },
        )
        MochiSettingRow(
            title = "高级与实验功能",
            subtitle = "查看本地自动记账接入计划",
            glyph = "link",
            glyphBg = tones.pineSoft,
            glyphTint = tones.pine,
            showDivider = false,
            onClick = onShowAutomationInfo,
        )
    }
}

@Composable
private fun OverviewStatCell(value: String, label: String, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MochiType.section.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = tones.ink,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(label, style = MochiType.small, color = tones.muted, maxLines = 1)
    }
}

@Composable
private fun ToolGridCell(
    item: MeToolItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    Column(
        modifier = modifier
            .heightIn(min = 74.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(item.bg),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(item.glyph, item.fg, Modifier.size(20.dp), strokeWidthDp = 1.8f)
            }
            if (item.badge != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(tones.coral)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.badge,
                        style = MochiType.small.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = tones.card,
                    )
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            item.title,
            style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
            color = tones.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private const val SLIDE_OFFSET_DP = 14
private const val FADE_ALPHA_FRACTION = 0.18f
private const val LARGE_FONT_SCALE = 1.4f
private const val GRID_COLUMNS = 3
