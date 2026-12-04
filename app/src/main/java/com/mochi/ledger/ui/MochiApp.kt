package com.mochi.ledger.ui

import android.app.Activity
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mochi.ledger.core.navigation.MochiRoute
import com.mochi.ledger.core.navigation.StatsDrillCodec
import com.mochi.ledger.data.AppLockStore
import com.mochi.ledger.data.EntryUndoPrompt
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.TrashUndoPrompt
import com.mochi.ledger.domain.QuickDraftCodec
import com.mochi.ledger.domain.QuickEntryParser
import com.mochi.ledger.domain.toDuplicateDraft
import com.mochi.ledger.feature.assets.AssetsCallbacks
import com.mochi.ledger.feature.assets.AssetsRoute
import com.mochi.ledger.feature.billimport.ImportRoute
import com.mochi.ledger.feature.bills.BillDrillRoute
import com.mochi.ledger.feature.bills.BillsCallbacks
import com.mochi.ledger.feature.bills.BillsRoute
import com.mochi.ledger.feature.bills.EntryDetailCallbacks
import com.mochi.ledger.feature.bills.EntryDetailRoute
import com.mochi.ledger.feature.entry.EntryCallbacks
import com.mochi.ledger.feature.entry.EntryRoute
import com.mochi.ledger.feature.entry.EntryRouteInput
import com.mochi.ledger.feature.home.HomeCallbacks
import com.mochi.ledger.feature.home.HomeRoute
import com.mochi.ledger.feature.manage.InstallmentsRoute
import com.mochi.ledger.feature.manage.LoansRoute
import com.mochi.ledger.feature.manage.MeCallbacks
import com.mochi.ledger.feature.manage.MeDestination
import com.mochi.ledger.feature.manage.MeRoute
import com.mochi.ledger.feature.manage.SavingsRoute
import com.mochi.ledger.feature.stats.StatsRoute
import com.mochi.ledger.ui.MochiMotion
import com.mochi.ledger.ui.animationsEnabled
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LOCK_AFTER_BACKGROUND_MS = 30_000L
private const val UNDO_BANNER_TIMEOUT_MS = 15_000L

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
    vm: AppShellViewModel = hiltViewModel(),
) {
    val mode by vm.themeMode.collectAsStateWithLifecycle()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (mode) {
        MochiSessionState.THEME_DARK -> true
        MochiSessionState.THEME_LIGHT -> false
        else -> systemDark
    }
    MochiTheme(darkTheme = dark) {
        MochiAppHost(
            vm = vm,
            openRecurring = openRecurring,
            onOpenedRecurring = onOpenedRecurring,
            openAssets = openAssets,
            onOpenedAssets = onOpenedAssets,
            shortcut = shortcut,
            onShortcutConsumed = onShortcutConsumed,
            sharedText = sharedText,
            onSharedTextConsumed = onSharedTextConsumed,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MochiAppHost(
    vm: AppShellViewModel,
    openRecurring: Boolean,
    onOpenedRecurring: () -> Unit,
    openAssets: Boolean,
    onOpenedAssets: () -> Unit,
    shortcut: String?,
    onShortcutConsumed: () -> Unit,
    sharedText: String?,
    onSharedTextConsumed: () -> Unit,
) {
    val tones = LocalTones.current
    val navController = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val appReady by vm.ready.collectAsStateWithLifecycle()
    val appLock by vm.appLock.collectAsStateWithLifecycle()
    val sessionUnlocked by vm.sessionUnlocked.collectAsStateWithLifecycle()
    val maskAmounts by vm.maskAmounts.collectAsStateWithLifecycle()
    val needsPin = appLock && AppLockStore.hasPin(LocalView.current.context) && !sessionUnlocked
    var splashDone by rememberSaveable { mutableStateOf(false) }
    var meSubpageOpen by rememberSaveable { mutableStateOf(false) }
    var undoPrompt by remember { mutableStateOf<EntryUndoPrompt?>(null) }
    var trashUndo by remember { mutableStateOf<TrashUndoPrompt?>(null) }

    WindowSecurityAndLockEffects(
        vm = vm,
        appLock = appLock,
        maskAmounts = maskAmounts,
        sessionUnlocked = sessionUnlocked,
        snackbar = snackbar,
        onUndoPrompt = { undoPrompt = it },
        onTrashUndo = { trashUndo = it },
    )
    UndoAutoDismissEffects(
        undoPrompt = undoPrompt,
        trashUndo = trashUndo,
        onClearUndo = { undoPrompt = null },
        onClearTrashUndo = { trashUndo = null },
    )
    DeepLinkEffects(
        vm = vm,
        navController = navController,
        appReady = appReady,
        openRecurring = openRecurring,
        onOpenedRecurring = onOpenedRecurring,
        openAssets = openAssets,
        onOpenedAssets = onOpenedAssets,
        shortcut = shortcut,
        onShortcutConsumed = onShortcutConsumed,
        sharedText = sharedText,
        onSharedTextConsumed = onSharedTextConsumed,
    )

    val navBackStack by navController.currentBackStackEntryAsState()
    val currentTab = resolveCurrentTab(navBackStack)
    val entryOpen = navBackStack?.destination?.hasRoute<MochiRoute.EntryEditor>() == true
    val showNavigationChrome = currentTab != null && !(currentTab == MainTab.ME && meSubpageOpen)
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    Box(
        Modifier
            .fillMaxSize()
            .background(tones.paper)
            .semantics { testTagsAsResourceId = true },
    ) {
        MochiChromeScaffold(
            isTablet = isTablet,
            showNavigationChrome = showNavigationChrome,
            currentTab = currentTab ?: MainTab.HOME,
            onSelectTab = { tab -> navigateToTab(navController, tab) },
            onAddEntry = { navController.navigate(MochiRoute.EntryEditor()) },
        ) {
            MochiNavGraph(
                navController = navController,
                undoMessage = undoPrompt?.message,
                onMeSubpageChanged = { meSubpageOpen = it },
                onUndoFromEntry = {
                    val prompt = undoPrompt ?: return@MochiNavGraph
                    scope.launch {
                        val undone = vm.undoEntry(prompt)
                        if (undone.isSuccess) undoPrompt = null
                    }
                },
                onDismissUndo = { undoPrompt = null },
            )
        }

        RootFeedbackOverlays(
            snackbar = snackbar,
            entryOpen = entryOpen,
            undoPrompt = undoPrompt,
            trashUndo = trashUndo,
            onUndoEntry = { prompt ->
                scope.launch {
                    val undone = vm.undoEntry(prompt)
                    if (undone.isSuccess) {
                        undoPrompt = null
                        if (!entryOpen) {
                            prompt.draft?.let { draft ->
                                val restored = draft.copy(hints = (draft.hints + "已撤销上一笔").distinct())
                                navController.navigate(MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(restored)))
                            }
                        }
                    }
                }
            },
            onDismissEntryUndo = { undoPrompt = null },
            onUndoTrash = { prompt ->
                scope.launch {
                    vm.undoTrash(prompt)
                    trashUndo = null
                }
            },
            onDismissTrashUndo = { trashUndo = null },
        )

        AnimatedVisibility(
            visible = !splashDone,
            enter = EnterTransition.None,
            exit = fadeOut(
                animationSpec = tween(durationMillis = MochiMotion.millis(MochiMotion.fastMillis, animationsEnabled())),
            ),
        ) {
            MochiSplash(ready = appReady, onFinish = { splashDone = true })
        }

        AppLockOverlay(needsPin = needsPin, onUnlocked = vm::unlockSession)
    }
}

@Composable
private fun MochiChromeScaffold(
    isTablet: Boolean,
    showNavigationChrome: Boolean,
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onAddEntry: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (isTablet) {
        Row(Modifier.fillMaxSize()) {
            if (showNavigationChrome) {
                MochiNavigationRail(selected = currentTab, onSelect = onSelectTab, onAdd = onAddEntry)
            }
            Box(Modifier.weight(1f).fillMaxHeight()) { content() }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize()) { content() }
            if (showNavigationChrome) {
                MochiBottomNav(selected = currentTab, onSelect = onSelectTab, onAdd = onAddEntry)
            }
        }
    }
}

@Composable
private fun MochiNavGraph(
    navController: NavHostController,
    undoMessage: String?,
    onMeSubpageChanged: (Boolean) -> Unit,
    onUndoFromEntry: () -> Unit,
    onDismissUndo: () -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = MochiRoute.Home,
        modifier = Modifier.fillMaxSize(),
    ) {
        addPrimaryTabDestinations(navController, onMeSubpageChanged)
        addSecondaryDestinations(navController, undoMessage, onUndoFromEntry, onDismissUndo)
    }
}

private fun NavGraphBuilder.addPrimaryTabDestinations(
    navController: NavHostController,
    onMeSubpageChanged: (Boolean) -> Unit,
) {
    composable<MochiRoute.Home> {
        HomeRoute(
            callbacks = HomeCallbacks(
                onRecord = { navController.navigate(MochiRoute.EntryEditor()) },
                onOpenBills = { navController.navigate(MochiRoute.Bills()) },
                onOpenSearch = { navController.navigate(MochiRoute.Bills()) },
                onOpenEntryDraft = { draft, fromQuick ->
                    navController.navigate(
                        MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(draft), fromQuickInput = fromQuick),
                    )
                },
                onOpenDetail = { id -> navController.navigate(MochiRoute.EntryDetail(id)) },
                onEditEntry = { id -> navController.navigate(MochiRoute.EntryEditor(editingId = id)) },
                onDuplicateEntry = { entry ->
                    navController.navigate(MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(entry.toDuplicateDraft())))
                },
                onOpenLedgerManager = { navController.navigate(MochiRoute.MeSubpage(MeDestination.LEDGERS.name)) },
                onOpenRecurring = { navController.navigate(MochiRoute.MeSubpage(MeDestination.RECURRING.name)) },
                onOpenImport = { navController.navigate(MochiRoute.Import) },
                onOpenStats = { navigateToTab(navController, MainTab.STATS) },
                onOpenBudget = { navController.navigate(MochiRoute.MeSubpage(MeDestination.BUDGET.name)) },
            ),
        )
    }
    composable<MochiRoute.Stats> {
        StatsRoute(
            onDrill = { drill -> navController.navigate(MochiRoute.BillDrill(StatsDrillCodec.encode(drill))) },
            backEnabled = true,
        )
    }
    composable<MochiRoute.Assets> {
        AssetsRoute(
            callbacks = AssetsCallbacks(
                onOpenDetail = { id -> navController.navigate(MochiRoute.EntryDetail(id)) },
                onOpenInstallments = { navController.navigate(MochiRoute.Installments) },
                onOpenLoans = { navController.navigate(MochiRoute.Loans) },
                onOpenSavings = { navController.navigate(MochiRoute.Savings) },
            ),
            backEnabled = true,
        )
    }
    composable<MochiRoute.Me> {
        MeRoute(
            callbacks = MeCallbacks(
                onOpenBills = { navController.navigate(MochiRoute.Bills()) },
                onOpenImport = { navController.navigate(MochiRoute.Import) },
                onOpenEntry = { id -> navController.navigate(MochiRoute.EntryDetail(id)) },
                onOpenEntryDraft = { draft ->
                    navController.navigate(MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(draft)))
                },
                onSubpageChanged = onMeSubpageChanged,
            ),
            backEnabled = true,
        )
    }
}

private fun NavGraphBuilder.addSecondaryDestinations(
    navController: NavHostController,
    undoMessage: String?,
    onUndoFromEntry: () -> Unit,
    onDismissUndo: () -> Unit,
) {
    composable<MochiRoute.MeSubpage> { entry ->
        val route = entry.toRoute<MochiRoute.MeSubpage>()
        val destination = remember(route.destination) { runCatching { MeDestination.valueOf(route.destination) }.getOrNull() }
        MeRoute(
            callbacks = MeCallbacks(
                onOpenBills = { navController.navigate(MochiRoute.Bills()) },
                onOpenImport = { navController.navigate(MochiRoute.Import) },
                onOpenEntry = { id -> navController.navigate(MochiRoute.EntryDetail(id)) },
                onOpenEntryDraft = { draft ->
                    navController.navigate(MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(draft)))
                },
            ),
            destination = destination,
            onDestinationClosed = { navController.popBackStack() },
            backEnabled = true,
        )
    }
    composable<MochiRoute.Import> {
        ImportRoute(
            onBack = { navController.popBackStack() },
            onOpenBills = { batchId -> navController.navigate(MochiRoute.Bills(batchId = batchId)) },
        )
    }
    composable<MochiRoute.Installments> {
        InstallmentsRoute(onBack = { navController.popBackStack() })
    }
    composable<MochiRoute.Loans> {
        LoansRoute(
            onBack = { navController.popBackStack() },
            onOpenEntry = { id -> navController.navigate(MochiRoute.EntryDetail(id)) },
        )
    }
    composable<MochiRoute.Savings> {
        SavingsRoute(onBack = { navController.popBackStack() })
    }
    composable<MochiRoute.Bills> { entry ->
        val route = entry.toRoute<MochiRoute.Bills>()
        BillsRoute(
            initialBatchId = route.batchId,
            callbacks = BillsCallbacks(
                onBack = { navController.popBackStack() },
                onOpenDetail = { id -> navController.navigate(MochiRoute.EntryDetail(id)) },
                onOpenEntry = { navController.navigate(MochiRoute.EntryEditor()) },
                onEditEntry = { id -> navController.navigate(MochiRoute.EntryEditor(editingId = id)) },
                onDuplicateEntry = { item ->
                    navController.navigate(MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(item.toDuplicateDraft())))
                },
            ),
        )
    }
    composable<MochiRoute.BillDrill> { entry ->
        val route = entry.toRoute<MochiRoute.BillDrill>()
        val drill = remember(route.payloadJson) { StatsDrillCodec.decodeOrNull(route.payloadJson) }
        if (drill == null) {
            LaunchedEffect(Unit) { navController.popBackStack() }
        } else {
            BillDrillRoute(
                drill = drill,
                onBack = { navController.popBackStack() },
                onOpenDetail = { id -> navController.navigate(MochiRoute.EntryDetail(id)) },
            )
        }
    }
    composable<MochiRoute.EntryDetail> { entry ->
        val route = entry.toRoute<MochiRoute.EntryDetail>()
        EntryDetailRoute(
            entryId = route.entryId,
            callbacks = EntryDetailCallbacks(
                onBack = { navController.popBackStack() },
                onEdit = { id ->
                    navController.popBackStack()
                    navController.navigate(MochiRoute.EntryEditor(editingId = id))
                },
                onDuplicate = { item ->
                    navController.popBackStack()
                    navController.navigate(MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(item.toDuplicateDraft())))
                },
                onOpenEntry = { relatedId -> navController.navigate(MochiRoute.EntryDetail(relatedId)) },
            ),
        )
    }
    composable<MochiRoute.EntryEditor> { entry ->
        val route = entry.toRoute<MochiRoute.EntryEditor>()
        val draft = remember(route.draftJson) { QuickDraftCodec.decodeOrNull(route.draftJson) }
        EntryRoute(
            input = EntryRouteInput(
                editingId = route.editingId,
                initialDraft = draft,
                fromQuickInput = route.fromQuickInput,
                undoMessage = undoMessage,
            ),
            callbacks = EntryCallbacks(
                onUndo = onUndoFromEntry,
                onDismissUndo = onDismissUndo,
                onClose = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
            ),
        )
    }
}

@Composable
private fun WindowSecurityAndLockEffects(
    vm: AppShellViewModel,
    appLock: Boolean,
    maskAmounts: Boolean,
    sessionUnlocked: Boolean,
    snackbar: SnackbarHostState,
    onUndoPrompt: (EntryUndoPrompt) -> Unit,
    onTrashUndo: (TrashUndoPrompt) -> Unit,
) {
    WindowSecureFlagEffect(appLock = appLock, maskAmounts = maskAmounts)
    SessionLockLifecycleEffect(vm = vm, appLock = appLock, sessionUnlocked = sessionUnlocked)
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { vm.undoPrompts.collect(onUndoPrompt) }
    LaunchedEffect(Unit) { vm.trashUndoPrompts.collect(onTrashUndo) }
}

@Composable
private fun WindowSecureFlagEffect(appLock: Boolean, maskAmounts: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, appLock, maskAmounts) {
        val activity = view.context as? Activity
        if (activity != null) {
            val secure = appLock || maskAmounts
            val flagged = (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            if (secure && !flagged) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else if (!secure && flagged) {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose {}
    }
    DisposableEffect(view) {
        onDispose { (view.context as? Activity)?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
private fun SessionLockLifecycleEffect(
    vm: AppShellViewModel,
    appLock: Boolean,
    sessionUnlocked: Boolean,
) {
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var lockBackgroundAt by rememberSaveable { mutableLongStateOf(0L) }
    DisposableEffect(lifecycleOwner, appLock, sessionUnlocked) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> if (appLock && AppLockStore.hasPin(view.context)) {
                    lockBackgroundAt = SystemClock.elapsedRealtime()
                }
                Lifecycle.Event.ON_START -> {
                    val leftAt = lockBackgroundAt
                    lockBackgroundAt = 0L
                    val timedOut = leftAt > 0L && SystemClock.elapsedRealtime() - leftAt >= LOCK_AFTER_BACKGROUND_MS
                    if (timedOut && appLock && AppLockStore.hasPin(view.context)) {
                        vm.lockSession()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun UndoAutoDismissEffects(
    undoPrompt: EntryUndoPrompt?,
    trashUndo: TrashUndoPrompt?,
    onClearUndo: () -> Unit,
    onClearTrashUndo: () -> Unit,
) {
    LaunchedEffect(undoPrompt) {
        undoPrompt ?: return@LaunchedEffect
        delay(UNDO_BANNER_TIMEOUT_MS)
        onClearUndo()
    }
    LaunchedEffect(trashUndo) {
        trashUndo ?: return@LaunchedEffect
        delay(UNDO_BANNER_TIMEOUT_MS)
        onClearTrashUndo()
    }
}

@Composable
private fun DeepLinkEffects(
    vm: AppShellViewModel,
    navController: NavHostController,
    appReady: Boolean,
    openRecurring: Boolean,
    onOpenedRecurring: () -> Unit,
    openAssets: Boolean,
    onOpenedAssets: () -> Unit,
    shortcut: String?,
    onShortcutConsumed: () -> Unit,
    sharedText: String?,
    onSharedTextConsumed: () -> Unit,
) {
    val shareAccounts by vm.accounts.collectAsStateWithLifecycle()
    val shareCategories by vm.categories.collectAsStateWithLifecycle()

    LaunchedEffect(openRecurring) {
        if (openRecurring) {
            navController.navigate(MochiRoute.MeSubpage(MeDestination.RECURRING.name))
            onOpenedRecurring()
        }
    }
    LaunchedEffect(openAssets) {
        if (openAssets) {
            navigateToTab(navController, MainTab.ASSETS)
            onOpenedAssets()
        }
    }
    LaunchedEffect(shortcut) {
        when (shortcut) {
            "record" -> navController.navigate(MochiRoute.EntryEditor())
            "import" -> navController.navigate(MochiRoute.Import)
        }
        if (shortcut != null) onShortcutConsumed()
    }
    LaunchedEffect(sharedText, appReady) {
        val incoming = sharedText?.trim()?.takeIf { it.isNotBlank() }
        if (appReady && incoming != null) {
            val parsed = QuickEntryParser.parse(incoming, shareAccounts.map { it.account }, shareCategories)
            navController.navigate(MochiRoute.EntryEditor(draftJson = QuickDraftCodec.encode(parsed)))
            onSharedTextConsumed()
        }
    }
}

@Composable
private fun RootFeedbackOverlays(
    snackbar: SnackbarHostState,
    entryOpen: Boolean,
    undoPrompt: EntryUndoPrompt?,
    trashUndo: TrashUndoPrompt?,
    onUndoEntry: (EntryUndoPrompt) -> Unit,
    onDismissEntryUndo: () -> Unit,
    onUndoTrash: (TrashUndoPrompt) -> Unit,
    onDismissTrashUndo: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        undoPrompt?.takeIf { !entryOpen }?.let { prompt ->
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
                    onUndo = { onUndoEntry(prompt) },
                    onDismiss = onDismissEntryUndo,
                )
            }
        }
        trashUndo?.takeIf { !entryOpen }?.let { prompt ->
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
                    onUndo = { onUndoTrash(prompt) },
                    onDismiss = onDismissTrashUndo,
                )
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(
                    bottom = when {
                        undoPrompt != null && trashUndo != null -> 182.dp
                        undoPrompt != null || trashUndo != null -> 130.dp
                        else -> 78.dp
                    },
                ),
        )
    }
}

private fun resolveCurrentTab(entry: NavBackStackEntry?): MainTab? {
    val destination = entry?.destination ?: return MainTab.HOME
    return when {
        destination.hasRoute<MochiRoute.Home>() -> MainTab.HOME
        destination.hasRoute<MochiRoute.Stats>() -> MainTab.STATS
        destination.hasRoute<MochiRoute.Assets>() -> MainTab.ASSETS
        destination.hasRoute<MochiRoute.Me>() -> MainTab.ME
        else -> null
    }
}

private fun navigateToTab(navController: NavHostController, tab: MainTab) {
    val route: MochiRoute = when (tab) {
        MainTab.HOME -> MochiRoute.Home
        MainTab.STATS -> MochiRoute.Stats
        MainTab.ASSETS -> MochiRoute.Assets
        MainTab.ME -> MochiRoute.Me
    }
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
