package com.mochi.ledger.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.MainActivity
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class MochiAppSmokeTest {
    /**
     * 必须在 Activity 创建之前重置缓存，否则 Robolectric 回收连接后会留下指向已关闭库的壳。
     * 本类只保留一个用例：多个 Activity 用例会共享 Room 连接，跨用例回收会污染下一个用例。
     */
    @get:Rule(order = 0)
    val databaseReset = object : TestRule {
        override fun apply(base: Statement, description: Description): Statement =
            object : Statement() {
                override fun evaluate() {
                    val app = ApplicationProvider.getApplicationContext<MochiApplication>()
                    resetMochiForTest(app)
                    try {
                        base.evaluate()
                    } finally {
                        resetMochiForTest(app)
                    }
                }
            }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun tabsAndHomeShortcutsNavigateAndReturn() {
        val app = ApplicationProvider.getApplicationContext<MochiApplication>()
        runBlocking {
            val repo = app.repository
            repo.ensureSeed()
            val ledger = repo.ledgersNow().first()
            val wallet = repo.accountsNow().first { it.name == "微信零钱" }
            val now = System.currentTimeMillis()
            repo.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = 1800,
                    categoryId = "cat-food-lunch",
                    primaryAccountId = wallet.id,
                    occurredAt = now - 3_600_000,
                    merchant = "测试午餐",
                ),
            )
            repo.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.INCOME,
                    amountMinor = 240000,
                    categoryId = "cat-salary-part",
                    occurredAt = now - 86_400_000,
                    merchant = "测试收入",
                ),
            )
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag("mochi_splash").fetchSemanticsNodes().isEmpty()
        }
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("日常账本").assertExists()
        rule.onNodeWithText("本月支出").assertExists()

        rule.onNodeWithTag("tab_stats").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("净支出").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("净支出").assertExists()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("每日支出趋势").fetchSemanticsNodes().isNotEmpty() }

        rule.onNodeWithTag("stats_list").performScrollToIndex(2)
        rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("餐饮美食").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("餐饮美食")[0].performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("查看全部流水").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("查看全部流水").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("每日支出趋势").fetchSemanticsNodes().isNotEmpty() }

        rule.onNodeWithTag("stats_list").performScrollToIndex(4)
        rule.waitForIdle()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("消费日历").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag("tab_assets").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("账户净额").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("账户净额").assertExists()

        rule.onNodeWithTag("tab_home").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithContentDescription("更多").fetchSemanticsNodes().isNotEmpty()
        }

        // 首页 -> 导入，返回首页
        rule.onNodeWithContentDescription("更多").performClick()
        rule.onAllNodesWithText("导入账单")[0].performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("导入会怎么处理？").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("导入会怎么处理？").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }

        // 首页 -> 账本管理，返回首页
        rule.onNodeWithText("日常账本").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("管理账本").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("管理账本").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("我的账本").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("我的账本").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }

        // 记账覆盖层打开时反馈仍可达：snackbar 挂顶层，不被覆盖层遮住。
        rule.onNodeWithTag("nav_add_entry").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("确定").fetchSemanticsNodes().isNotEmpty()
        }
        runBlocking {
            val ledger = app.repository.ledgersNow().first()
            app.repository.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = 900,
                    categoryId = "cat-food-lunch",
                    occurredAt = System.currentTimeMillis(),
                    merchant = "覆盖层反馈验证",
                ),
            )
            app.sessionState.invalidateStats()
            app.sessionState.notifyDataMutated()
            app.sessionState.emitMessage("已记")
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("已记").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("已记").assertExists()
        check(rule.onAllNodesWithText("确定").fetchSemanticsNodes().isNotEmpty()) {
            "snackbar 出现时记账覆盖层应仍打开"
        }
    }
}
