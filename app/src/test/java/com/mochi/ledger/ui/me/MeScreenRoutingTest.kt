package com.mochi.ledger.ui.me

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountingCore
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.HealthRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.RecurringReminderTrigger
import com.mochi.ledger.domain.SystemMochiClock
import com.mochi.ledger.feature.manage.CatalogManageViewModel
import com.mochi.ledger.feature.manage.DataAndSettingsViewModel
import com.mochi.ledger.feature.manage.MeCallbacks
import com.mochi.ledger.feature.manage.MeDestination
import com.mochi.ledger.feature.manage.MeScreen
import com.mochi.ledger.feature.manage.MeSubViewModels
import com.mochi.ledger.feature.manage.MeViewModel
import com.mochi.ledger.feature.manage.PlanningManageViewModel
import com.mochi.ledger.ui.resetMochiForTest
import com.mochi.ledger.ui.theme.MochiTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class MeScreenRoutingTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var app: MochiApplication
    private lateinit var meVm: MeViewModel
    private lateinit var catalogVm: CatalogManageViewModel
    private lateinit var planningVm: PlanningManageViewModel
    private lateinit var dataVm: DataAndSettingsViewModel
    private lateinit var subViewModels: MeSubViewModels

    @Before
    fun setUp() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        resetMochiForTest(app, clearPrefs = true)
        app.repository.ensureSeed(System.currentTimeMillis())
        val db = app.database
        val core = AccountingCore(db)
        val ledgerRepo = LedgerRepository(db, core)
        val accountRepo = AccountRepository(db, core)
        val entryRepo = EntryRepository(db, core)
        val planningRepo = PlanningRepository(db, core)
        val healthRepo = HealthRepository(db)
        val ledgers = ledgerRepo.ledgersNow()
        app.sessionState.markReady(ledgers.firstOrNull()?.id)
        meVm = MeViewModel(ledgerRepo, accountRepo, entryRepo, planningRepo, app.sessionState, SystemMochiClock)
        catalogVm = CatalogManageViewModel(ledgerRepo, accountRepo, entryRepo, app.sessionState)
        planningVm = PlanningManageViewModel(
            ledgerRepo = ledgerRepo,
            accountRepo = accountRepo,
            entryRepo = entryRepo,
            planningRepo = planningRepo,
            healthRepo = healthRepo,
            sessionState = app.sessionState,
            reminderTrigger = RecurringReminderTrigger {},
        )
        dataVm = DataAndSettingsViewModel(
            appContext = app,
            databaseHolder = app.databaseHolder,
            preferencesDataSource = app.preferencesDataSource,
            ledgerRepo = ledgerRepo,
            accountRepo = accountRepo,
            entryRepo = entryRepo,
            healthRepo = healthRepo,
            sessionState = app.sessionState,
        )
        subViewModels = MeSubViewModels(catalog = catalogVm, planning = planningVm, data = dataVm)
    }

    @After
    fun tearDown() {
        meVm.viewModelScope.cancel()
        catalogVm.viewModelScope.cancel()
        planningVm.viewModelScope.cancel()
        dataVm.viewModelScope.cancel()
        resetMochiForTest(app)
    }

    private fun assertDestination(
        destination: MeDestination,
        screenText: String,
        closeText: String,
    ) {
        var consumed = false
        var closed = false
        rule.setContent {
            MochiTheme {
                MeScreen(
                    vm = meVm,
                    callbacks = MeCallbacks(),
                    destination = destination,
                    onDestinationConsumed = { consumed = true },
                    onDestinationClosed = { closed = true },
                    subViewModels = subViewModels,
                )
            }
        }
        rule.waitForIdle()
        assertTrue("destination 必须被消费", consumed)
        rule.onNodeWithText(screenText).assertExists()
        rule.onNodeWithContentDescription(closeText).performClick()
        rule.runOnIdle { assertTrue("关闭直达页必须回到来源 Tab", closed) }
    }

    @Test
    fun importDestinationOpensDirectly() {
        var consumed = false
        var openedImport = false
        rule.setContent {
            MochiTheme {
                MeScreen(
                    vm = meVm,
                    callbacks = MeCallbacks(onOpenImport = { openedImport = true }),
                    destination = MeDestination.IMPORT,
                    onDestinationConsumed = { consumed = true },
                    subViewModels = subViewModels,
                )
            }
        }
        rule.waitForIdle()
        assertTrue("destination 必须被消费", consumed)
        assertTrue("IMPORT 直达入口必须触发外部导入回调", openedImport)
    }

    @Test
    fun recurringDestinationOpensDirectly() {
        assertDestination(
            MeDestination.RECURRING,
            "还没有固定开销",
            "返回",
        )
    }

    @Test
    fun ledgerDestinationOpensDirectly() {
        assertDestination(
            MeDestination.LEDGERS,
            "我的账本",
            "返回",
        )
    }

    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
    fun managementReturnsFromFeatureToItsModuleAtLargeFont() {
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                MochiTheme {
                    MeScreen(vm = meVm, callbacks = MeCallbacks(), subViewModels = subViewModels)
                }
            }
        }
        rule.onNodeWithText("预算").assertExists()
        rule.onNodeWithText("固定开销").assertExists()
        rule.onNodeWithText("导入账单").assertExists()

        rule.onNodeWithText("固定开销").performClick()
        rule.onNodeWithText("还没有固定开销").assertExists()

        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("固定开销").assertExists()

        rule.onNode(hasScrollAction()).performScrollToNode(hasText("偏好设置"))
        rule.onNodeWithText("偏好设置").performClick()
        rule.onNodeWithText("记账偏好").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("偏好设置").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("备份与恢复"))
        rule.onNodeWithText("备份与恢复").assertExists()
    }
}
