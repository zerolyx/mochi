package com.mochi.ledger.ui.manage

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountingCore
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.HealthRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.feature.manage.DataAndSettingsViewModel
import com.mochi.ledger.feature.manage.SettingsScreen
import com.mochi.ledger.ui.resetMochiForTest
import com.mochi.ledger.ui.theme.MochiTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rCN-w800dp-h1280dp")
class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    /**
     * 回归：LazyColumn 的 item key 必须唯一。两个“privacy” key 会在真实设备
     * 打开设置页时抛 IllegalArgumentException，Robolectric 直接合成整页可捕获。
     */
    @Test
    fun settingsScreenComposesEverySectionWithoutDuplicateLazyKeys() {
        val app = ApplicationProvider.getApplicationContext<MochiApplication>()
        resetMochiForTest(app, clearPrefs = true)
        val db = app.database
        val core = AccountingCore(db)
        val vm = DataAndSettingsViewModel(
            appContext = app,
            databaseHolder = app.databaseHolder,
            preferencesDataSource = app.preferencesDataSource,
            ledgerRepo = LedgerRepository(db, core),
            accountRepo = AccountRepository(db, core),
            entryRepo = EntryRepository(db, core),
            healthRepo = HealthRepository(db),
            sessionState = app.sessionState,
        )
        try {
            rule.setContent {
                MochiTheme(darkTheme = false) {
                    SettingsScreen(onBack = {}, vm = vm)
                }
            }
            rule.waitForIdle()
            rule.onNodeWithText("记账偏好").assertExists()
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("安全与隐私"))
            rule.onNodeWithText("安全与隐私").assertExists()
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("关于 Mochi"))
            rule.onNodeWithText("关于 Mochi").assertExists()
        } finally {
            resetMochiForTest(app)
        }
    }
}
