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
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.theme.MochiTheme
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
    private lateinit var vm: MochiViewModel

    @Before
    fun setUp() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        app.resetDatabaseForTests()
        app.repository.ensureSeed(System.currentTimeMillis())
        vm = MochiViewModel(app)
    }

    @After
    fun tearDown() {
        vm.stopForTest()
        app.resetDatabaseForTests()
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
                    vm = vm,
                    onOpenAssets = {},
                    onOpenBills = {},
                    destination = destination,
                    onDestinationConsumed = { consumed = true },
                    onDestinationClosed = { closed = true },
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
        assertDestination(MeDestination.IMPORT, "导入会怎么处理？", "返回")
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
                    MeScreen(vm = vm, onOpenAssets = {}, onOpenBills = {})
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
