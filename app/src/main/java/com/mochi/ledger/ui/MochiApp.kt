package com.mochi.ledger.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mochi.ledger.data.AppLockStore
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.QuickEntryParser
import com.mochi.ledger.ui.assets.AssetsScreen
import com.mochi.ledger.ui.bills.BillsScreen
import com.mochi.ledger.ui.bills.BillDrillScreen
import com.mochi.ledger.ui.detail.DetailScreen
import com.mochi.ledger.ui.entry.EntryScreen
import com.mochi.ledger.ui.home.HomeScreen
import com.mochi.ledger.ui.me.MeDestination
import com.mochi.ledger.ui.me.MeScreen
import com.mochi.ledger.ui.stats.StatsScreen
import com.mochi.ledger.ui.stats.StatsDrill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTheme
import com.mochi.ledger.ui.theme.MochiType

enum class MainTab(val label: String, val glyph: String) {
    HOME("首页", "nav-home"),
    STATS("统计", "nav-chart"),
    ASSETS("资产", "wallet"),
    ME("我的", "nav-user"),
}

private data class EntryRequest(
    val draft: QuickDraft? = null,
    val editingId: String? = null,
    val fromQuickInput: Boolean = false,
)

private const val SAVED_NULL = "\u0000nil\u0000"

/** 后台超过该时长回到前台必须重新输入 PIN；短时间切走（看通知、系统弹窗）不打断。 */
private const val LOCK_AFTER_BACKGROUND_MS = 30_000L

private fun String?.savedValue(): String = this ?: SAVED_NULL
private fun String?.savedNullable(): String? = if (this == null || this == SAVED_NULL) null else this

/** 记账路由要跟随 Activity/进程重建恢复，返回时才能继续同一笔。 */
private val EntryRequestSaver = androidx.compose.runtime.saveable.Saver<EntryRequest?, Any>(
    save = { request ->
        if (request == null) {
            listOf(SAVED_NULL)
        } else {
            val draft = request.draft
            listOf(
                "request",
                request.editingId.savedValue(),
                if (draft == null) "0" else "1",
                draft?.raw.savedValue().orEmpty(),
                draft?.type.savedValue().orEmpty(),
                draft?.amountMinor?.toString().savedValue(),
                draft?.amountText.savedValue().orEmpty(),
                draft?.categoryId.savedValue().orEmpty(),
                draft?.accountId.savedValue().orEmpty(),
                draft?.occurredAt?.toString().savedValue(),
                draft?.merchant.savedValue().orEmpty(),
                draft?.note.savedValue().orEmpty(),
                draft?.hints?.joinToString("\u001F").savedValue().orEmpty(),
                if (draft?.timeKnown == false) "0" else "1",
                draft?.currencyCode.savedValue().orEmpty(),
                draft?.rateText.savedValue().orEmpty(),
                draft?.counterAccountId.savedValue().orEmpty(),
                draft?.counterAmountText.savedValue().orEmpty(),
                draft?.counterRateText.savedValue().orEmpty(),
                draft?.feeText.savedValue().orEmpty(),
                draft?.splitsJson.savedValue().orEmpty(),
                draft?.paymentsJson.savedValue().orEmpty(),
                draft?.linkedOriginalId.savedValue().orEmpty(),
                draft?.tagIds?.joinToString("\u001F").savedValue().orEmpty(),
                if (draft?.expressionMode == true) "1" else "0",
                draft?.expressionText.savedValue().orEmpty(),
                if (draft?.accountTouched == true) "1" else "0",
                if (draft?.counterTouched == true) "1" else "0",
                if (request.fromQuickInput) "1" else "0",
            )
        }
    },
    restore = { raw ->
        val values = raw as? List<*> ?: return@Saver null
        val strings = values.map { it?.toString() ?: SAVED_NULL }
        if (strings.firstOrNull() == SAVED_NULL) return@Saver null
        val fromQuickInput = strings.getOrNull(28) == "1"
        if (strings.getOrNull(2) != "1") {
            return@Saver EntryRequest(
                editingId = strings.getOrNull(1).savedNullable(),
                fromQuickInput = fromQuickInput,
            )
        }
        EntryRequest(
            editingId = strings.getOrNull(1).savedNullable(),
            fromQuickInput = fromQuickInput,
            draft = QuickDraft(
                raw = strings.getOrNull(3).savedNullable().orEmpty(),
                type = strings.getOrNull(4).savedNullable().orEmpty(),
                amountMinor = strings.getOrNull(5).savedNullable()?.toLongOrNull(),
                amountText = strings.getOrNull(6).savedNullable().orEmpty(),
                categoryId = strings.getOrNull(7).savedNullable(),
                accountId = strings.getOrNull(8).savedNullable(),
                occurredAt = strings.getOrNull(9).savedNullable()?.toLongOrNull() ?: 0L,
                merchant = strings.getOrNull(10).savedNullable().orEmpty(),
                note = strings.getOrNull(11).savedNullable().orEmpty(),
                hints = strings.getOrNull(12).savedNullable()
                    ?.split("\u001F")?.filter { it.isNotBlank() }.orEmpty(),
                timeKnown = strings.getOrNull(13) != "0",
                currencyCode = strings.getOrNull(14).savedNullable()?.takeIf(String::isNotBlank) ?: "CNY",
                rateText = strings.getOrNull(15).savedNullable()?.takeIf(String::isNotBlank) ?: "1",
                counterAccountId = strings.getOrNull(16).savedNullable(),
                counterAmountText = strings.getOrNull(17).savedNullable().orEmpty(),
                counterRateText = strings.getOrNull(18).savedNullable()?.takeIf(String::isNotBlank) ?: "1",
                feeText = strings.getOrNull(19).savedNullable().orEmpty(),
                splitsJson = strings.getOrNull(20).savedNullable().orEmpty(),
                paymentsJson = strings.getOrNull(21).savedNullable().orEmpty(),
                linkedOriginalId = strings.getOrNull(22).savedNullable(),
                tagIds = strings.getOrNull(23).savedNullable()
                    ?.split("\u001F")?.filter { it.isNotBlank() }.orEmpty(),
                expressionMode = strings.getOrNull(24) == "1",
                expressionText = strings.getOrNull(25).savedNullable().orEmpty(),
                accountTouched = strings.getOrNull(26) == "1",
                counterTouched = strings.getOrNull(27) == "1",
            ),
        )
    },
)

/** 统计下钻同样要在重建后保留筛选条件。 */
private val StatsDrillSaver = androidx.compose.runtime.saveable.Saver<StatsDrill?, Any>(
    save = { drill ->
        if (drill == null) {
            listOf(SAVED_NULL)
        } else {
            val scopeIds = drill.categoryScopeIds
            val outlierIds = drill.excludedOutlierExpenseIds
            val includeIds = drill.includeEntryIds
            listOf(
                "drill",
                drill.start.toString(),
                drill.endInclusive.toString(),
                drill.categoryId.savedValue(),
                drill.merchant.savedValue(),
                drill.accountId.savedValue(),
                drill.source.savedValue(),
                drill.type.savedValue(),
                drill.amountMinMinor?.toString().savedValue(),
                drill.amountMaxMinor?.toString().savedValue(),
                if (drill.includeChildren) "1" else "0",
                if (drill.excludeFixed) "1" else "0",
                drill.contributionDimension.savedValue(),
                drill.contributionKey.savedValue(),
                if (drill.uncategorizedOnly) "1" else "0",
                drill.refundWindowStart?.toString().savedValue(),
                drill.refundWindowEndInclusive?.toString().savedValue(),
                scopeIds?.size?.toString().savedValue(),
                outlierIds.size.toString(),
                includeIds?.size?.toString().savedValue(),
            ) + scopeIds.orEmpty() + outlierIds + includeIds.orEmpty()
        }
    },
    restore = { raw ->
        val values = raw as? List<*> ?: return@Saver null
        val strings = values.map { it?.toString() ?: SAVED_NULL }
        if (strings.firstOrNull() == SAVED_NULL) return@Saver null
        runCatching {
            val categoryScopeSize = strings.getOrNull(17).savedNullable()?.toIntOrNull()?.coerceAtLeast(0)
            val outlierSize = strings.getOrNull(18)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val includeSize = strings.getOrNull(19).savedNullable()?.toIntOrNull()?.coerceAtLeast(0)
            var cursor = 20
            val scopeSet = categoryScopeSize?.let { n ->
                strings.drop(cursor).take(n).toSet().also { cursor += n }
            }
            val outlierSet = strings.drop(cursor).take(outlierSize).toSet().also { cursor += outlierSize }
            val includeSet = includeSize?.let { n ->
                strings.drop(cursor).take(n).toSet()
            }
            StatsDrill(
                start = java.time.LocalDate.parse(strings[1]),
                endInclusive = java.time.LocalDate.parse(strings[2]),
                categoryId = strings[3].savedNullable(),
                merchant = strings[4].savedNullable(),
                accountId = strings[5].savedNullable(),
                source = strings[6].savedNullable(),
                type = strings[7].savedNullable(),
                amountMinMinor = strings.getOrNull(8).savedNullable()?.toLongOrNull(),
                amountMaxMinor = strings.getOrNull(9).savedNullable()?.toLongOrNull(),
                includeChildren = strings.getOrNull(10) != "0",
                excludeFixed = strings.getOrNull(11) == "1",
                contributionDimension = strings.getOrNull(12).savedNullable(),
                contributionKey = strings.getOrNull(13).savedNullable(),
                uncategorizedOnly = strings.getOrNull(14) == "1",
                refundWindowStart = strings.getOrNull(15).savedNullable()?.let(java.time.LocalDate::parse),
                refundWindowEndInclusive = strings.getOrNull(16).savedNullable()?.let(java.time.LocalDate::parse),
                categoryScopeIds = scopeSet,
                excludedOutlierExpenseIds = outlierSet,
                includeEntryIds = includeSet,
            )
        }.getOrNull()
    },
)

@Composable
fun MochiRoot(
    openRecurring: Boolean = false,
    onOpenedRecurring: () -> Unit = {},
    openAssets: Boolean = false,
    onOpenedAssets: () -> Unit = {},
    shortcut: String? = null,
    onShortcutConsumed: () -> Unit = {},
    sharedText: String? = null,
    onSharedTextConsumed: () -> Unit = {},
    vm: MochiViewModel = viewModel(),
) {
    val mode by vm.themeMode.collectAsStateWithLifecycle()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (mode) {
        MochiViewModel.THEME_DARK -> true
        MochiViewModel.THEME_LIGHT -> false
        else -> systemDark
    }
    MochiTheme(darkTheme = dark) {
        val view = LocalView.current
        val appLock by vm.appLock.collectAsStateWithLifecycle()
        val sessionUnlocked by vm.sessionUnlocked.collectAsStateWithLifecycle()
        val maskAmounts by vm.maskAmounts.collectAsStateWithLifecycle()
        // 600dp 是平板/横屏的常用断点：导航从底栏移到侧栏，正文限宽避免长行。
        val wideLayout = LocalConfiguration.current.screenWidthDp >= 600
        val lifecycleOwner = LocalLifecycleOwner.current
        SideEffect {
            val activity = view.context as? android.app.Activity
            if (activity != null) {
                WindowCompat.getInsetsController(activity.window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
                val secure = appLock || maskAmounts
                val flagged = (activity.window.attributes.flags and
                    android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0
                // 只在状态真正变化时改窗口 flag：重复 addFlags 不会出问题，但能避免与系统截图开关互相打架。
                if (secure && !flagged) {
                    activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                } else if (!secure && flagged) {
                    activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        // 页面/进程退出时兜底清除，避免关闭应用锁或金额遮罩后仍有残留的安全标记。
        DisposableEffect(view) {
            onDispose {
                (view.context as? android.app.Activity)?.window
                    ?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        val tones = LocalTones.current
        var splashDone by rememberSaveable { mutableStateOf(false) }
        val splashMotionOn = animationsEnabled()
        val appReady by vm.ready.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) {
            vm.messages.collect { snackbar.showSnackbar(it) }
        }
        var tab by rememberSaveable { mutableStateOf(MainTab.HOME) }
        var meDestinationName by rememberSaveable { mutableStateOf<String?>(null) }
        var meReturnTabName by rememberSaveable { mutableStateOf<String?>(null) }
        var meSubpageOpen by rememberSaveable { mutableStateOf(false) }
        val meDestination = meDestinationName?.let {
            runCatching { MeDestination.valueOf(it) }.getOrNull()
        }
        fun openMe(destination: MeDestination) {
            meDestinationName = destination.name
            meReturnTabName = tab.name
            meSubpageOpen = true
            tab = MainTab.ME
        }
        fun closeMe() {
            meDestinationName = null
            meSubpageOpen = false
            meReturnTabName?.let { name ->
                runCatching { MainTab.valueOf(name) }.getOrNull()?.let { tab = it }
            }
            meReturnTabName = null
        }
        fun selectTab(selected: MainTab) {
            tab = selected
            if (selected != MainTab.ME) {
                meDestinationName = null
                meReturnTabName = null
            }
        }
        LaunchedEffect(openRecurring) {
            if (openRecurring) {
                openMe(MeDestination.RECURRING)
                onOpenedRecurring()
            }
        }
        LaunchedEffect(openAssets) {
            if (openAssets) {
                tab = MainTab.ASSETS
                onOpenedAssets()
            }
        }
        var billsOpen by rememberSaveable { mutableStateOf(false) }
        var billsAutoFocusSearch by rememberSaveable { mutableStateOf(false) }
        var billBatchId by rememberSaveable { mutableStateOf<String?>(null) }
        val saveableStateHolder = rememberSaveableStateHolder()
        var entryRequest by rememberSaveable(stateSaver = EntryRequestSaver) { mutableStateOf<EntryRequest?>(null) }
        var quickSavedNonce by rememberSaveable { mutableIntStateOf(0) }
        var detailId by rememberSaveable { mutableStateOf<String?>(null) }
        var detailHistory by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
        var overlayReturn by remember { mutableIntStateOf(0) }
        fun closeDetail() {
            detailId = detailHistory.lastOrNull()
            detailHistory = ArrayList(detailHistory.dropLast(1))
            if (detailId == null) overlayReturn += 1
        }
        fun openDetail(id: String) {
            detailId = id
            detailHistory = arrayListOf()
        }
        var billDrill by rememberSaveable(stateSaver = StatsDrillSaver) { mutableStateOf<StatsDrill?>(null) }
        fun closeDrill() {
            billDrill = null
            overlayReturn += 1
        }
        var undoPrompt by remember { mutableStateOf<MochiViewModel.EntryUndoPrompt?>(null) }
        var trashUndo by remember { mutableStateOf<MochiViewModel.TrashUndoPrompt?>(null) }
        var pinText by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }
        var verifying by remember { mutableStateOf(false) }
        // 记录进入后台的时刻；保存到配置里，旋转/重建后仍能判断是否超时。
        var lockBackgroundAt by rememberSaveable { mutableStateOf(0L) }
        val undoScope = rememberCoroutineScope()
        val needsPin = appLock && AppLockStore.hasPin(view.context) && !sessionUnlocked

        DisposableEffect(lifecycleOwner, appLock, sessionUnlocked) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> {
                        if (appLock && AppLockStore.hasPin(view.context)) {
                            lockBackgroundAt = SystemClock.elapsedRealtime()
                        }
                    }
                    Lifecycle.Event.ON_START -> {
                        val leftAt = lockBackgroundAt
                        if (leftAt > 0 && appLock && AppLockStore.hasPin(view.context) &&
                            SystemClock.elapsedRealtime() - leftAt >= LOCK_AFTER_BACKGROUND_MS
                        ) {
                            vm.lockSession()
                            pinText = ""
                            pinError = null
                        }
                        lockBackgroundAt = 0L
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        LaunchedEffect(shortcut) {
            when (shortcut) {
                "record" -> entryRequest = EntryRequest()
                "import" -> openMe(MeDestination.IMPORT)
            }
            if (shortcut != null) onShortcutConsumed()
        }

        val shareAccounts by vm.accounts.collectAsStateWithLifecycle()
        val shareCategories by vm.categories.collectAsStateWithLifecycle()
        LaunchedEffect(sharedText, appReady) {
            val incoming = sharedText?.trim()?.takeIf { it.isNotBlank() }
            if (appReady && incoming != null) {
                val parsed = QuickEntryParser.parse(
                    raw = incoming,
                    accounts = shareAccounts.map { it.account },
                    categories = shareCategories,
                )
                entryRequest = EntryRequest(draft = parsed)
                onSharedTextConsumed()
            }
        }

        LaunchedEffect(Unit) {
            vm.undoPrompts.collect { undoPrompt = it }
        }
        LaunchedEffect(undoPrompt) {
            val prompt = undoPrompt ?: return@LaunchedEffect
            kotlinx.coroutines.delay(15000)
            if (undoPrompt?.entryId == prompt.entryId) undoPrompt = null
        }
        LaunchedEffect(Unit) {
            vm.trashUndoPrompts.collect { trashUndo = it }
        }
        LaunchedEffect(trashUndo) {
            val prompt = trashUndo ?: return@LaunchedEffect
            kotlinx.coroutines.delay(15000)
            if (trashUndo?.groupKeys == prompt.groupKeys) trashUndo = null
        }

        BackHandler(enabled = entryRequest != null || detailId != null || billsOpen || billDrill != null || meSubpageOpen) {
            when {
                entryRequest != null -> entryRequest = null
                detailId != null -> closeDetail()
                billDrill != null -> closeDrill()
                billsOpen -> billsOpen = false
                meSubpageOpen -> closeMe()
            }
        }

        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(tones.paper)
                    .mochiPageMotion(
                        destination = (entryRequest ?: if (billsOpen) "bills" else "main") to overlayReturn,
                        horizontal = if (entryRequest != null) 0.dp else if (billsOpen) 14.dp else (-8).dp,
                        vertical = if (entryRequest != null) 14.dp else 0.dp,
                    ),
            ) {
            if (entryRequest != null) {
                val request = entryRequest!!
                if (request.editingId != null) {
                    var editing by remember(request.editingId) { mutableStateOf<EntryEntity?>(null) }
                    var editingTags by remember(request.editingId) { mutableStateOf<List<String>>(emptyList()) }
                    LaunchedEffect(request.editingId) {
                        val loadedEntry = vm.entry(request.editingId)
                        val loadedTags = vm.entryTagIds(request.editingId)
                        editing = loadedEntry
                        editingTags = loadedTags
                    }
                    val item = editing
                    if (item == null) {
                        Text("正在读这笔流水…", style = MochiType.small, color = tones.muted, modifier = Modifier.padding(20.dp))
                    } else {
                        EntryScreen(
                            vm = vm,
                            initialDraft = request.draft,
                            editing = item,
                            initialTagIds = editingTags,
                            undoMessage = undoPrompt?.message,
                            onUndo = {
                                val prompt = undoPrompt
                                if (prompt != null) undoScope.launch {
                                    if (vm.undoEntry(prompt).isSuccess) undoPrompt = null
                                }
                            },
                            onDismissUndo = { undoPrompt = null },
                            onClose = { entryRequest = null },
                            onSaved = { entryRequest = null },
                        )
                    }
                } else {
                    EntryScreen(
                        vm = vm,
                        initialDraft = request.draft,
                        undoMessage = undoPrompt?.message,
                        onUndo = {
                            val prompt = undoPrompt
                            if (prompt != null) undoScope.launch {
                                if (vm.undoEntry(prompt).isSuccess) undoPrompt = null
                            }
                        },
                        onDismissUndo = { undoPrompt = null },
                        onClose = { entryRequest = null },
                        onSaved = {
                            if (request.fromQuickInput) quickSavedNonce += 1
                            entryRequest = null
                        },
                    )
                }
            } else {
                // 下钻和明细都以覆盖层出现，底层列表/统计/借贷页保持组合，返回时筛选与滚动位置不丢。
                val mainTabHandlesBack = billDrill == null && detailId == null
                Box(Modifier.fillMaxSize()) {
                    when {
                        billsOpen -> saveableStateHolder.SaveableStateProvider("bills") {
                            BillsScreen(
                                vm = vm,
                                onBack = { billsOpen = false; billsAutoFocusSearch = false },
                                batchId = billBatchId,
                                autoFocusSearch = billsAutoFocusSearch,
                                onOpenDetail = ::openDetail,
                                onEditEntry = { id -> entryRequest = EntryRequest(editingId = id) },
                                onDuplicateEntry = { entry -> entryRequest = EntryRequest(draft = entry.toDuplicateDraft()) },
                                onOpenEntry = { entryRequest = EntryRequest() },
                                onOpenEntryAt = { millis ->
                                    entryRequest = EntryRequest(
                                        draft = QuickDraft(
                                            raw = "",
                                            type = com.mochi.ledger.data.EntryType.EXPENSE,
                                            amountMinor = null,
                                            amountText = "",
                                            categoryId = null,
                                            accountId = null,
                                            occurredAt = millis,
                                            merchant = "",
                                            timeKnown = false,
                                        ),
                                    )
                                },
                            )
                        }
                        else -> Scaffold(
                            containerColor = tones.paper,
                            bottomBar = {
                                // 导入、账本管理等是完整子页面，不保留导航，避免“身处二级页还在切主 Tab”。
                                if (!wideLayout && !meSubpageOpen) {
                                    MochiBottomNav(
                                        selected = tab,
                                        onSelect = ::selectTab,
                                        onRecord = { entryRequest = EntryRequest() },
                                    )
                                }
                            },
                        ) { padding ->
                            Row(Modifier.fillMaxSize().padding(padding)) {
                                if (wideLayout && !meSubpageOpen) {
                                    MochiNavigationRail(
                                        selected = tab,
                                        onSelect = ::selectTab,
                                        onRecord = { entryRequest = EntryRequest() },
                                    )
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(tones.line))
                                }
                                Box(
                                    Modifier.weight(1f).fillMaxHeight(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    // 平板上正文限宽，避免统计卡片和设置行被拉成超长横线。
                                    Box(
                                        Modifier.widthIn(max = if (tab == MainTab.HOME) 650.dp else 840.dp)
                                            .fillMaxWidth().fillMaxHeight()
                                            .mochiPageMotion(tab, vertical = 5.dp),
                                    ) {
                                        saveableStateHolder.SaveableStateProvider("tab:${tab.name}") {
                                            when (tab) {
                                                MainTab.HOME -> HomeScreen(
                                                    vm = vm,
                                                    onRecord = { entryRequest = EntryRequest() },
                                                    onOpenBills = {
                                                        billDrill = null
                                                        billBatchId = null
                                                        billsAutoFocusSearch = false
                                                        billsOpen = true
                                                    },
                                                    onOpenSearch = {
                                                        billDrill = null
                                                        billBatchId = null
                                                        billsAutoFocusSearch = true
                                                        billsOpen = true
                                                    },
                                                    onOpenEntryDraft = { draft, fromQuick ->
                                                        entryRequest = EntryRequest(draft = draft, fromQuickInput = fromQuick)
                                                    },
                                                    onOpenDetail = ::openDetail,
                                                    onEditEntry = { id -> entryRequest = EntryRequest(editingId = id) },
                                                    onDuplicateEntry = { entry -> entryRequest = EntryRequest(draft = entry.toDuplicateDraft()) },
                                                    onOpenLedgerManager = { openMe(MeDestination.LEDGERS) },
                                                    onOpenRecurring = { openMe(MeDestination.RECURRING) },
                                                    onOpenImport = { openMe(MeDestination.IMPORT) },
                                                    onOpenStats = { tab = MainTab.STATS },
                                                    onOpenBudget = { openMe(MeDestination.BUDGET) },
                                                    quickSavedNonce = quickSavedNonce,
                                                )
                                                MainTab.STATS -> StatsScreen(
                                                    vm,
                                                    onDrill = { billDrill = it },
                                                    backEnabled = mainTabHandlesBack,
                                                )
                                                MainTab.ASSETS -> AssetsScreen(
                                                    vm = vm,
                                                    onOpenDetail = ::openDetail,
                                                    backEnabled = mainTabHandlesBack,
                                                )
                                                MainTab.ME -> MeScreen(
                                                    vm = vm,
                                                    onOpenAssets = { tab = MainTab.ASSETS },
                                                    onOpenBills = { billBatchId = null; billsOpen = true },
                                                    onOpenImportBatch = { id -> billBatchId = id; billsOpen = true },
                                                    onOpenEntry = ::openDetail,
                                                    destination = meDestination,
                                                    onDestinationConsumed = { meDestinationName = null },
                                                    onDestinationClosed = { closeMe() },
                                                    onSubpageChanged = { meSubpageOpen = it },
                                                    backEnabled = mainTabHandlesBack,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (billDrill != null) {
                        Box(Modifier.fillMaxSize()
                            .mochiPageMotion(billDrill, horizontal = 12.dp, vertical = 0.dp, animateFirst = true)
                            .background(tones.paper),
                        ) {
                            BillDrillScreen(
                                vm = vm,
                                drill = billDrill!!,
                                onBack = ::closeDrill,
                                onOpenDetail = ::openDetail,
                            )
                        }
                    }
                    if (detailId != null) {
                        Box(Modifier.fillMaxSize()
                            .mochiPageMotion(detailId, horizontal = 14.dp, vertical = 0.dp, animateFirst = true)
                            .background(tones.paper),
                        ) {
                            key(detailId) { DetailScreen(
                                vm = vm,
                                entryId = detailId!!,
                                onBack = ::closeDetail,
                                onOpenRelated = { id ->
                                    val prior = detailHistory.indexOf(id)
                                    detailHistory = if (prior >= 0) {
                                        ArrayList(detailHistory.take(prior))
                                    } else {
                                        ArrayList(detailHistory + requireNotNull(detailId))
                                    }
                                    detailId = id
                                },
                                onEdit = { entry ->
                                    detailId = null
                                    detailHistory = arrayListOf()
                                    entryRequest = EntryRequest(editingId = entry.id)
                                },
                                onCopy = { entry ->
                                    detailId = null
                                    detailHistory = arrayListOf()
                                    entryRequest = EntryRequest(draft = entry.toDraft())
                                },
                            ) }
                        }
                    }
                }
            }
            }

            undoPrompt?.takeIf { entryRequest == null }?.let { prompt ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 78.dp),
                ) {
                    UndoPill(
                        message = prompt.message,
                        tag = "undo_banner",
                        onUndo = {
                            undoScope.launch {
                                val undone = vm.undoEntry(prompt)
                                if (undone.isSuccess) {
                                    undoPrompt = null
                                    if (entryRequest == null) prompt.draft?.let { draft ->
                                        entryRequest = EntryRequest(
                                            draft = draft.copy(
                                                hints = (draft.hints + "已撤销上一笔").distinct(),
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                        onDismiss = { undoPrompt = null },
                    )
                }
            }

            trashUndo?.takeIf { entryRequest == null }?.let { prompt ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = if (undoPrompt != null) 130.dp else 78.dp),
                ) {
                    UndoPill(
                        message = prompt.message,
                        tag = "trash_undo_banner",
                        onUndo = {
                            undoScope.launch {
                                vm.undoTrash(prompt)
                                trashUndo = null
                            }
                        },
                        onDismiss = { trashUndo = null },
                    )
                }
            }

            // 反馈层挂顶层：记账/账单覆盖层打开时 snackbar 仍可见（原先挂主 Scaffold 内会被覆盖层遮住，宽屏分支更是完全没有）。
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp)
                    .padding(
                        bottom = when {
                            undoPrompt != null && trashUndo != null -> 182.dp
                            undoPrompt != null || trashUndo != null -> 130.dp
                            else -> 78.dp
                        },
                    ),
            )

            AnimatedVisibility(
                visible = !splashDone,
                enter = EnterTransition.None,
                exit = fadeOut(
                    animationSpec = tween(
                        durationMillis = MochiMotion.millis(MochiMotion.fastMillis, splashMotionOn),
                    ),
                ),
            ) {
                MochiSplash(
                    ready = appReady,
                    onFinish = { splashDone = true },
                )
            }

            // 锁屏期间系统返回不得穿透到底层页面；触摸事件在 Main pass 被消费，底层控件收不到点击。
            BackHandler(enabled = needsPin) {}
            if (needsPin) {
                val canBiometric = remember(view.context) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        val pm = view.context.packageManager
                        pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT) ||
                            pm.hasSystemFeature("android.hardware.biometrics.face")
                    } else false
                }
                var lockoutSeconds by remember { mutableStateOf(0L) }
                LaunchedEffect(needsPin) {
                    if (needsPin) {
                        lockoutSeconds = AppLockStore.lockoutRemainingSeconds(view.context)
                    }
                }
                LaunchedEffect(lockoutSeconds) {
                    if (lockoutSeconds > 0L) {
                        kotlinx.coroutines.delay(1_000L)
                        lockoutSeconds = AppLockStore.lockoutRemainingSeconds(view.context)
                        if (lockoutSeconds == 0L && pinError?.startsWith("错误次数过多") == true) {
                            pinError = null
                        }
                    }
                }
                fun submitPin() {
                    if (!verifying && pinText.isNotEmpty() && lockoutSeconds <= 0L) {
                        undoScope.launch {
                            verifying = true
                            // PBKDF2 是故意慢的：放到后台线程，避免解锁瞬间掉帧。
                            val result = withContext(Dispatchers.Default) {
                                AppLockStore.verifyWithLockout(view.context, pinText)
                            }
                            verifying = false
                            when (result) {
                                AppLockStore.PinVerifyResult.Success -> {
                                    vm.unlockSession()
                                    pinText = ""
                                    pinError = null
                                    lockoutSeconds = 0L
                                }
                                is AppLockStore.PinVerifyResult.Invalid -> {
                                    pinError = if (result.remainingAttemptsBeforeLockout > 0) {
                                        "PIN 不正确（还可尝试 ${result.remainingAttemptsBeforeLockout} 次）"
                                    } else {
                                        "PIN 不正确"
                                    }
                                }
                                is AppLockStore.PinVerifyResult.LockedOut -> {
                                    lockoutSeconds = result.remainingSeconds
                                    pinText = ""
                                    pinError = "错误次数过多，请 ${result.remainingSeconds} 秒后再试"
                                }
                            }
                        }
                    }
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(tones.paper)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        }
                        .statusBarsPadding()
                        .padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Mochi 已锁定", style = MochiType.title.copy(fontSize = 24.sp), color = tones.ink)
                    Text("输入 PIN 解锁账本", style = MochiType.small, color = tones.muted, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 14.dp),
                    ) {
                        val slotCount = maxOf(6, pinText.length).coerceAtMost(8)
                        repeat(slotCount) { index ->
                            val filled = index < pinText.length
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(if (filled) tones.pine else tones.soft)
                                    .border(1.dp, if (filled) tones.pine else tones.line, CircleShape),
                            )
                        }
                    }
                    val activeLockoutText = if (lockoutSeconds > 0L) {
                        "错误次数过多，请 $lockoutSeconds 秒后再试"
                    } else {
                        pinError
                    }
                    if (activeLockoutText != null) {
                        Text(activeLockoutText, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(bottom = 10.dp))
                    }
                    val inputEnabled = !verifying && lockoutSeconds <= 0L
                    Column(
                        modifier = Modifier.widthIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            listOf("1", "2", "3"),
                            listOf("4", "5", "6"),
                            listOf("7", "8", "9"),
                            listOf("clear", "0", "back"),
                        ).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { key ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                            .background(tones.soft)
                                            .clickable(enabled = inputEnabled) {
                                                pinError = null
                                                when (key) {
                                                    "clear" -> pinText = ""
                                                    "back" -> pinText = pinText.dropLast(1)
                                                    else -> if (pinText.length < 8) pinText += key
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        when (key) {
                                            "clear" -> Text("清空", style = MochiType.small, color = tones.inkSoft)
                                            "back" -> MochiGlyph(
                                                "backspace",
                                                tones.inkSoft,
                                                Modifier.size(20.dp).semantics { contentDescription = "退格" },
                                                strokeWidthDp = 1.8f,
                                            )
                                            else -> Text(key, style = MochiType.title.copy(fontSize = 20.sp), color = tones.ink)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    com.mochi.ledger.ui.components.MochiButton(
                        when {
                            verifying -> "校验中…"
                            lockoutSeconds > 0L -> "已锁定（${lockoutSeconds}s）"
                            else -> "解锁"
                        },
                        ::submitPin,
                        enabled = inputEnabled && pinText.isNotEmpty(),
                    )
                    if (canBiometric && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .background(tones.pineSoft)
                                .clickable {
                                    val executor = view.context.mainExecutor
                                    val cancelSignal = android.os.CancellationSignal()
                                    val prompt = android.hardware.biometrics.BiometricPrompt.Builder(view.context)
                                        .setTitle("指纹或面容解锁 Mochi")
                                        .setSubtitle("验证身份以查看本地账本")
                                        .setNegativeButton("改用 PIN", executor) { _, _ -> }
                                        .build()
                                    prompt.authenticate(
                                        cancelSignal,
                                        executor,
                                        object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                                            override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) {
                                                vm.unlockSession()
                                                pinText = ""
                                                pinError = null
                                            }
                                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                                                if (errorCode != android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                                                    errorCode != android.hardware.biometrics.BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                                                ) {
                                                    pinError = errString?.toString()
                                                }
                                            }
                                        },
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MochiGlyph("fingerprint", tones.pine, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                            Text("生物识别解锁", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.pine)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MochiBottomNav(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    onRecord: () -> Unit,
) {
    val tones = LocalTones.current
    val haptics = LocalHapticFeedback.current
    val motionOn = animationsEnabled()
    Column(Modifier.fillMaxWidth().background(tones.paper).testTag("mobile_navigation_bar")) {
        HorizontalDivider(color = tones.line, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .navigationBarsPadding()
                .padding(start = 7.dp, end = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun NavTabItem(tab: MainTab) {
                val on = tab == selected
                val tint by animateColorAsState(
                    targetValue = if (on) tones.pineDeep else tones.muted,
                    animationSpec = tween(
                        MochiMotion.millis(MochiMotion.fastMillis, motionOn),
                        easing = FastOutSlowInEasing,
                    ),
                    label = "navTint",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (on) 1.06f else 1f,
                    animationSpec = tween(
                        MochiMotion.millis(MochiMotion.fastMillis, motionOn),
                        easing = FastOutSlowInEasing,
                    ),
                    label = "navIcon",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 66.dp)
                        .testTag("tab_${tab.name.lowercase()}")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(tab)
                        }
                        .semantics {
                            contentDescription = tab.label
                            this.selected = on
                            role = Role.Tab
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                        contentAlignment = Alignment.Center,
                    ) {
                        MochiGlyph(
                            key = tab.glyph,
                            tint = tint,
                            modifier = Modifier.size(20.dp),
                            strokeWidthDp = 1.95f,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tab.label,
                        style = MochiType.small.copy(
                            fontSize = 10.sp,
                            fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Normal,
                            letterSpacing = .2.sp,
                        ),
                        color = tint,
                    )
                }
            }
            NavTabItem(MainTab.HOME)
            NavTabItem(MainTab.STATS)
            Box(
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(tones.pine)
                    .testTag("nav_add_entry")
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRecord()
                    }
                    .semantics {
                        contentDescription = "快速记账"
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(
                    key = "plus",
                    tint = tones.card,
                    modifier = Modifier.size(20.dp),
                    strokeWidthDp = 2.2f,
                )
            }
            NavTabItem(MainTab.ASSETS)
            NavTabItem(MainTab.ME)
        }
    }
}

/** 平板/横屏的常驻侧栏：与底栏共用同一套 Tab 模型和 testTag，避免两套导航状态。 */
@Composable
private fun MochiNavigationRail(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    onRecord: () -> Unit,
) {
    val tones = LocalTones.current
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(88.dp)
            .background(tones.paper)
            .padding(vertical = 16.dp)
            .testTag("tablet_navigation_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Mochi",
            style = MochiType.small.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp),
            color = tones.pineDeep,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(tones.pine)
                .testTag("nav_add_entry")
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRecord()
                }
                .semantics {
                    contentDescription = "快速记账"
                    role = Role.Button
                },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph("plus", tones.card, Modifier.size(20.dp), strokeWidthDp = 2.2f)
        }
        Spacer(Modifier.height(4.dp))
        MainTab.entries.forEach { tab ->
            val on = tab == selected
            Column(
                modifier = Modifier
                    .width(72.dp)
                    .height(60.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .background(if (on) tones.pineSoft else tones.paper)
                    .testTag("tab_" + tab.name.lowercase())
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (!on) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(tab)
                    }
                    .semantics {
                        contentDescription = tab.label
                        this.selected = on
                        role = Role.Tab
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                MochiGlyph(
                    key = tab.glyph,
                    tint = if (on) tones.pineDeep else tones.muted,
                    modifier = Modifier.size(21.dp),
                    strokeWidthDp = 1.95f,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    tab.label,
                    style = MochiType.small.copy(
                        fontSize = 10.sp,
                        fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Normal,
                        letterSpacing = .2.sp,
                    ),
                    color = if (on) tones.pineDeep else tones.muted,
                )
            }
        }
    }
}


/** 底部撤销胶囊：保存撤销与回收站撤销共用同一视觉与触控规格（点击区 ≥44dp，图形仍保持小尺寸）。 */
@Composable
private fun UndoPill(
    message: String,
    tag: String,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(999.dp),
                ambientColor = tones.ink.copy(alpha = 0.08f),
                spotColor = tones.ink.copy(alpha = 0.14f),
            )
            .clip(RoundedCornerShape(999.dp))
            .background(tones.card)
            .border(0.9.dp, tones.ink.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
            .padding(start = 10.dp, end = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(tones.pineSoft),
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                key = "check",
                tint = tones.pine,
                modifier = Modifier.size(11.dp),
                strokeWidthDp = 2.2f,
            )
        }
        Text(
            message,
            style = MochiType.small.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum",
            ),
            color = tones.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Box(
            Modifier
                .width(1.dp)
                .height(14.dp)
                .background(tones.line),
        )
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onUndo)
                .padding(horizontal = 4.dp)
                .testTag(tag + "_undo"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "撤销",
                style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                color = tones.coral,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(tones.coralSoft)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss)
                .semantics { contentDescription = "关闭" }
                .testTag(tag + "_dismiss"),
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                key = "close",
                tint = tones.muted,
                modifier = Modifier.size(11.dp),
                strokeWidthDp = 1.8f,
            )
        }
    }
}

private fun EntryEntity.toDraft(): QuickDraft = QuickDraft(
    raw = "",
    type = type,
    amountMinor = amountMinor,
    amountText = com.mochi.ledger.domain.Money.inputText(amountMinor),
    categoryId = categoryId,
    accountId = primaryAccountId,
    occurredAt = occurredAt,
    merchant = merchant,
    note = note,
    timeKnown = timeKnown,
    splitsJson = splitsJson,
    paymentsJson = paymentsJson,
)

private fun EntryEntity.toDuplicateDraft(now: Long = System.currentTimeMillis()): QuickDraft = QuickDraft(
    raw = "",
    type = type,
    amountMinor = amountMinor,
    amountText = com.mochi.ledger.domain.Money.inputText(amountMinor),
    categoryId = categoryId,
    accountId = primaryAccountId,
    counterAccountId = counterAccountId,
    occurredAt = now,
    merchant = merchant,
    note = note,
    timeKnown = true,
    splitsJson = splitsJson,
    paymentsJson = paymentsJson,
    accountTouched = primaryAccountId != null,
    counterTouched = counterAccountId != null,
)
