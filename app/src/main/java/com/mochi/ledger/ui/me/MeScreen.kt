package com.mochi.ledger.ui.me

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.ui.LedgerOverviewStats
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.animationsEnabled
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSettingRow
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.import.ImportScreen
import com.mochi.ledger.ui.manage.BackupScreen
import com.mochi.ledger.ui.manage.BudgetScreen
import com.mochi.ledger.ui.manage.CategoriesScreen
import com.mochi.ledger.ui.manage.HealthScreen
import com.mochi.ledger.ui.manage.InstallmentsScreen
import com.mochi.ledger.ui.manage.LedgersScreen
import com.mochi.ledger.ui.manage.LoanScreen
import com.mochi.ledger.ui.manage.MemoryScreen
import com.mochi.ledger.ui.manage.OcrScreen
import com.mochi.ledger.ui.manage.RecurringScreen
import com.mochi.ledger.ui.manage.ReimbursementScreen
import com.mochi.ledger.ui.manage.SavingsScreen
import com.mochi.ledger.ui.manage.SettingsScreen
import com.mochi.ledger.ui.manage.TagsScreen
import com.mochi.ledger.ui.manage.TemplatesScreen
import com.mochi.ledger.ui.manage.TrashScreen
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private enum class MeRoute {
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
    IMPORT,
    BACKUP,
    HEALTH,
    SETTINGS,
    OCR;

    fun parent(): MeRoute = MeRoute.ROOT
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

@Composable
fun MeScreen(
    vm: MochiViewModel,
    @Suppress("UNUSED_PARAMETER") onOpenAssets: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenImportBatch: (String) -> Unit = {},
    onOpenEntry: (String) -> Unit = {},
    destination: MeDestination? = null,
    onDestinationConsumed: () -> Unit = {},
    onDestinationClosed: () -> Unit = {},
    onSubpageChanged: (Boolean) -> Unit = {},
    backEnabled: Boolean = true,
) {
    var routeName by rememberSaveable { mutableStateOf(destination?.name ?: MeRoute.ROOT.name) }
    var injectedRouteName by rememberSaveable { mutableStateOf(destination?.name) }
    var animateRouteChanges by remember { mutableStateOf(false) }
    val rootStateHolder = rememberSaveableStateHolder()
    val tones = LocalTones.current
    val motionOn = animationsEnabled()
    val offset = with(LocalDensity.current) { 14.dp.toPx() }
    val route = runCatching { MeRoute.valueOf(routeName) }.getOrDefault(MeRoute.ROOT)
    fun navigate(target: String) {
        if (routeName == target) return
        animateRouteChanges = true
        routeName = target
    }

    LaunchedEffect(route) { onSubpageChanged(route != MeRoute.ROOT) }
    LaunchedEffect(destination) {
        if (destination != null) {
            navigate(destination.name)
            injectedRouteName = destination.name
            onDestinationConsumed()
        }
    }

    val open: (MeRoute) -> Unit = { navigate(it.name) }
    val back: () -> Unit = {
        if (injectedRouteName == route.name) {
            routeName = MeRoute.ROOT.name
            injectedRouteName = null
            onDestinationClosed()
        } else {
            navigate(route.parent().name)
        }
    }

    BackHandler(enabled = backEnabled && route != MeRoute.ROOT, onBack = back)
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
                    alpha = 1f - remaining * .18f
                    translationX = remaining * if (route == MeRoute.ROOT) -offset else offset
                },
            ) {
                when (route) {
                    MeRoute.ROOT -> rootStateHolder.SaveableStateProvider("management-root") { MeRoot(vm, open) }
                    MeRoute.CATEGORIES -> CategoriesScreen(vm, back)
                    MeRoute.TAGS -> TagsScreen(vm, back)
                    MeRoute.TEMPLATES -> TemplatesScreen(vm, back)
                    MeRoute.MEMORY -> MemoryScreen(vm, back)
                    MeRoute.TRASH -> TrashScreen(vm, back)
                    MeRoute.LEDGERS -> LedgersScreen(vm, back)
                    MeRoute.BUDGET -> BudgetScreen(vm, back)
                    MeRoute.RECURRING -> RecurringScreen(vm, back)
                    MeRoute.SAVINGS -> SavingsScreen(vm, back)
                    MeRoute.LOANS -> LoanScreen(vm, onBack = back, onOpenEntry = onOpenEntry)
                    MeRoute.INSTALLMENTS -> InstallmentsScreen(vm, back)
                    MeRoute.REIMBURSEMENTS -> ReimbursementScreen(vm, back, onOpenBills)
                    MeRoute.IMPORT -> ImportScreen(vm, onBack = back, onOpenBills = onOpenImportBatch)
                    MeRoute.BACKUP -> BackupScreen(vm, back)
                    MeRoute.HEALTH -> HealthScreen(vm, back)
                    MeRoute.SETTINGS -> SettingsScreen(vm, back)
                    MeRoute.OCR -> OcrScreen(vm, back)
                }
            }
        }
    }
}

private data class MeToolItem(
    val title: String,
    val glyph: String,
    val fg: Color,
    val bg: Color,
    val badge: String? = null,
    val route: MeRoute,
)

@Composable
private fun MeRoot(vm: MochiViewModel, open: (MeRoute) -> Unit) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ledger by vm.selectedLedger.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val loans by vm.loans.collectAsStateWithLifecycle()
    val reimbursements by vm.reimbursements.collectAsStateWithLifecycle()
    val statsRevision by vm.statsRevision.collectAsStateWithLifecycle()
    var overview by remember { mutableStateOf(LedgerOverviewStats()) }
    var templateCount by remember { mutableStateOf(0) }
    var exportMessage by rememberSaveable { mutableStateOf("") }
    var showAutomationInfo by remember { mutableStateOf(false) }

    LaunchedEffect(ledger?.id, statsRevision) {
        val ledgerId = ledger?.id
        withFrameNanos { }
        overview = withContext(Dispatchers.Default) { vm.ledgerOverviewStats(ledgerId) }
        templateCount = withContext(Dispatchers.IO) {
            com.mochi.ledger.data.EntryTemplateStore.load(context, ledgerId).size
        }
    }

    val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            scope.launch {
                exportMessage = withContext(Dispatchers.IO) {
                    val csv = vm.exportCsv() ?: return@withContext "当前账本没有可导出的流水"
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("无法写入文件")
                    }.fold({ "CSV 已导出" }, { "CSV 导出失败" })
                }
            }
        }
    }

    val recurringCount = recurring.count { it.enabled }
    val pendingLoanCount = loans.count { it.loan.status == "open" }
    val pendingClaimCount = reimbursements.count { it.status != "settled" && it.status != "cancelled" }

    val foodTone = categoryTone("cat-food", null, null, tones)
    val funTone = categoryTone("cat-fun", null, null, tones)
    val healthTone = categoryTone("cat-health", null, null, tones)
    val transportTone = categoryTone("cat-transport", null, null, tones)
    val homeTone = categoryTone("cat-home", null, null, tones)
    val shopTone = categoryTone("cat-shop", null, null, tones)
    val subTone = categoryTone("cat-sub", null, null, tones)
    val salaryTone = categoryTone("cat-salary", null, null, tones)
    val incomeTone = categoryTone("cat-other-income", null, null, tones)

    val tools = listOf(
        MeToolItem("预算", "pie", foodTone.fg, foodTone.bg, route = MeRoute.BUDGET),
        MeToolItem(
            "固定开销",
            "subscription",
            funTone.fg,
            funTone.bg,
            badge = recurringCount.takeIf { it > 0 }?.toString(),
            route = MeRoute.RECURRING,
        ),
        MeToolItem("分期计划", "calendar", homeTone.fg, homeTone.bg, route = MeRoute.INSTALLMENTS),
        MeToolItem(
            "报销",
            "receipt",
            shopTone.fg,
            shopTone.bg,
            badge = pendingClaimCount.takeIf { it > 0 }?.toString(),
            route = MeRoute.REIMBURSEMENTS,
        ),
        MeToolItem("导入账单", "download", subTone.fg, subTone.bg, route = MeRoute.IMPORT),
        MeToolItem("账本管理", "book-open", salaryTone.fg, salaryTone.bg, route = MeRoute.LEDGERS),
    )

    val columns = if (LocalDensity.current.fontScale >= 1.4f) 2 else 3

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .testTag("management_modules"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
    ) {
        item(key = "top") {
            MochiTopBar(title = "我的", horizontalPadding = 0.dp)
        }

        item(key = "overview") {
            Spacer(Modifier.height(6.dp))
            MochiCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { open(MeRoute.LEDGERS) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(tones.pineSoft),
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

        item(key = "tools_head") {
            SectionHead("财务工具")
            MochiCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    tools.chunked(columns).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowItems.forEach { item ->
                                ToolGridCell(item = item, modifier = Modifier.weight(1f)) {
                                    open(item.route)
                                }
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        item(key = "record_tools") {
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
                    onClick = { open(MeRoute.CATEGORIES) },
                )
                MochiSettingRow(
                    title = "标签管理",
                    value = if (tags.isEmpty()) "未创建" else "${tags.size} 个",
                    glyph = "tag",
                    glyphBg = transportTone.bg,
                    glyphTint = transportTone.fg,
                    showDivider = true,
                    onClick = { open(MeRoute.TAGS) },
                )
                MochiSettingRow(
                    title = "模板管理",
                    value = if (templateCount == 0) "未创建" else "$templateCount 个",
                    glyph = "copy",
                    glyphBg = funTone.bg,
                    glyphTint = funTone.fg,
                    showDivider = false,
                    onClick = { open(MeRoute.TEMPLATES) },
                )
            }
        }

        item(key = "local_smart") {
            SectionHead("快捷与扩展")
            MochiCard {
                MochiSettingRow(
                    title = "一句话速记",
                    subtitle = "文字解析记账",
                    glyph = "pen",
                    glyphBg = subTone.bg,
                    glyphTint = subTone.fg,
                    showDivider = true,
                    onClick = { open(MeRoute.OCR) },
                )
                MochiSettingRow(
                    title = "记账记忆",
                    subtitle = "常用备注自动匹配",
                    glyph = "note",
                    glyphBg = incomeTone.bg,
                    glyphTint = incomeTone.fg,
                    showDivider = false,
                    onClick = { open(MeRoute.MEMORY) },
                )
            }
        }

        item(key = "data_settings") {
            SectionHead("数据与设置")
            MochiCard {
                MochiSettingRow(
                    title = "备份与恢复",
                    glyph = "file",
                    glyphBg = tones.pineSoft,
                    glyphTint = tones.pine,
                    showDivider = true,
                    onClick = { open(MeRoute.BACKUP) },
                )
                MochiSettingRow(
                    title = "导出 CSV",
                    subtitle = exportMessage.takeIf { it.isNotBlank() },
                    glyph = "upload",
                    glyphBg = tones.pineSoft,
                    glyphTint = tones.pine,
                    showDivider = true,
                    onClick = {
                        createCsv.launch("mochi-${ledger?.name ?: "ledger"}-${LocalDate.now()}.csv")
                    },
                )
                MochiSettingRow(
                    title = "数据体检",
                    glyph = "heart-pulse",
                    glyphBg = tones.pineSoft,
                    glyphTint = tones.pine,
                    showDivider = true,
                    onClick = { open(MeRoute.HEALTH) },
                )
                MochiSettingRow(
                    title = "回收站",
                    glyph = "trash",
                    glyphBg = tones.pineSoft,
                    glyphTint = tones.pine,
                    showDivider = true,
                    onClick = { open(MeRoute.TRASH) },
                )
                MochiSettingRow(
                    title = "偏好设置",
                    glyph = "tune",
                    glyphBg = tones.pineSoft,
                    glyphTint = tones.pine,
                    showDivider = true,
                    onClick = { open(MeRoute.SETTINGS) },
                )
                MochiSettingRow(
                    title = "高级与实验功能",
                    subtitle = "查看本地自动记账接入计划",
                    glyph = "link",
                    glyphBg = tones.pineSoft,
                    glyphTint = tones.pine,
                    showDivider = false,
                    onClick = { showAutomationInfo = true },
                )
            }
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
