package com.mochi.ledger.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MainActivity
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.test.ScreenshotTest
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@Category(ScreenshotTest::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rCN-w393dp-h852dp-xxhdpi")
class MochiScreenshotTest {
    @get:Rule(order = 0)
    val databaseReset = object : TestRule {
        override fun apply(base: Statement, description: Description): Statement =
            object : Statement() {
                override fun evaluate() {
                    val app = ApplicationProvider.getApplicationContext<MochiApplication>()
                    resetMochiForTest(app, clearPrefs = true)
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

    private fun seedDemoData() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<MochiApplication>()
        val repo = app.repository
        repo.ensureSeed()
        val ledger = repo.ledgersNow().first()
        val accounts = repo.accountsNow()
        val wallet = accounts.first { it.name == "微信零钱" }
        val bank = accounts.first { it.name == "银行卡" }
        val card = accounts.first { it.name == "信用卡" }
        val now = System.currentTimeMillis()
        if (repo.entriesForMonth(ledger.id, java.time.YearMonth.now()).isEmpty()) {
            repo.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = 1800,
                    categoryId = "cat-food-lunch",
                    primaryAccountId = wallet.id,
                    occurredAt = now - 3_600_000,
                    merchant = "楼下小馆",
                    note = "午餐",
                ),
            )
            repo.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = 2790,
                    categoryId = "cat-food-dinner",
                    primaryAccountId = wallet.id,
                    occurredAt = now - 7_200_000,
                    merchant = "外卖晚餐",
                ),
            )
            repo.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.INCOME,
                    amountMinor = 240000,
                    categoryId = "cat-salary-part",
                    primaryAccountId = bank.id,
                    occurredAt = now - 86_400_000,
                    merchant = "兼职工资",
                ),
            )
            repo.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = 6800,
                    categoryId = "cat-sub-software",
                    primaryAccountId = card.id,
                    occurredAt = now - 172_800_000,
                    merchant = "会员订阅",
                ),
            )
        }
    }

    private fun waitForSplash() {
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag("mochi_splash").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun captureHomeStatsAssetsAndEntry() {
        seedDemoData()
        waitForSplash()
        captureHomeStatsAndAssets()
        captureMeSettingsAndBills()
        captureImportAndEntryFlow()
        captureRecurringAndDarkTheme()
    }

    private fun captureHomeStatsAndAssets() {
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitUntil(10_000) {
            rule.onAllNodesWithContentDescription("近七天消费趋势").fetchSemanticsNodes().isNotEmpty()
        }
        draw("00_home.png")
        rule.onNodeWithTag("tab_stats").performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("净支出").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(300)
        draw("01_stats_overview.png")
        rule.onNodeWithText("累计节奏").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("累计消费节奏").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(250)
        draw("01d_stats_pacing.png")
        rule.onNodeWithText("趋势柱图").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("stats_list").performScrollToNode(hasText("餐饮美食"))
        rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("餐饮美食").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("餐饮美食")[0].performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("查看全部流水").fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(200)
        draw("01c_stats_category_detail.png")
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithTag("stats_list").performScrollToIndex(0)
        rule.waitUntil(10_000) { rule.onAllNodesWithText("净支出").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithText("年").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("收支现金流对照").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("stats_list").performScrollToNode(hasText("年度热力图"))
        rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("年度热力图").fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(250)
        draw("01b_stats_year.png")
        rule.onNodeWithTag("tab_assets").performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("账户净额").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(200)
        draw("02_assets.png")
    }

    private fun captureMeSettingsAndBills() {
        rule.onNodeWithTag("tab_me").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("财务工具").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(200)
        draw("04_me.png")
        rule.onNodeWithTag("management_modules").performScrollToNode(hasText("偏好设置"))
        rule.onNodeWithText("偏好设置").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("记账偏好").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(200)
        draw("04b_settings.png")
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithTag("tab_home").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("全部账单", substring = true)[0].performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("搜索账单", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(250)
        draw("06_bills.png")
        // 删除撤销安全网：走真实批量删除路径，pill 挂顶层与 FAB 不重叠，撤销后整组还原。
        val app = ApplicationProvider.getApplicationContext<MochiApplication>()
        val entriesBefore = runBlocking {
            val repo = app.repository
            repo.entriesForMonth(repo.ledgersNow().first().id, java.time.YearMonth.now()).map { it.id }
        }
        rule.onNodeWithText("选择").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("全选已加载").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("全选已加载").performClick()
        rule.onNodeWithText("删除").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("移入回收站").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("移入回收站").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("trash_undo_banner").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(250)
        check(entriesBefore.isNotEmpty()) { "Expected seeded entries for batch deletion" }
        runBlocking {
            val repo = app.repository
            entriesBefore.forEach { id -> check(repo.entry(id) == null) { "Entry $id is still visible after deletion" } }
        }
        draw("06b_bills_trash_undo.png")
        rule.onNodeWithTag("trash_undo_banner_undo").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("trash_undo_banner").fetchSemanticsNodes().isEmpty()
        }
        runBlocking {
            val repo = app.repository
            entriesBefore.forEach { id -> checkNotNull(repo.entry(id)) { "撤销后 $id 应已还原" } }
            check(repo.trashEntries().isEmpty()) { "撤销后回收站应清空" }
        }
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun captureImportAndEntryFlow() {
        rule.onAllNodesWithContentDescription("更多")[0].assertExists()
        rule.onAllNodesWithContentDescription("更多")[0].performClick()
        rule.onAllNodesWithText("导入账单")[0].performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("导入会怎么处理？").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(200)
        draw("05_import.png")
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("记一笔").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("餐饮美食").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(200)
        draw("03_entry.png")
        rule.onNodeWithText("连记").assertExists()
        rule.onNodeWithText("今天").assertExists()
        rule.onAllNodesWithText("楼下小馆", substring = true)[0].assertExists()
        rule.onNodeWithText("更多选项").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("拆分到多个分类").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("多账户付款").assertExists()
        draw("03_entry_more.png")
        rule.onNodeWithText("完成").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("楼下小馆", substring = true)[0].performClick()
        rule.onNodeWithText("18.00").assertExists()
        rule.onNodeWithText("转账").performClick()
        rule.waitForIdle()
        check(rule.onAllNodesWithText("¥18.00").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("支出").performClick()
        rule.onNodeWithText("CNY ▾").performClick()
        rule.onNodeWithText("USD").assertExists()
        rule.onNodeWithText("CNY").performClick()
        rule.onAllNodesWithText("餐饮美食")[0].performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("早餐").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("晚餐").assertExists()
        rule.onAllNodesWithText("午餐")[0].performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("微信零钱", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(200)
        draw("03b_entry_category.png")
        rule.onNodeWithContentDescription("关闭").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("这一笔还没保存").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("放弃修改")[0].performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("本月支出").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun captureRecurringAndDarkTheme() {
        rule.onNodeWithTag("tab_me").performClick()
        rule.onNodeWithTag("management_modules").performScrollToNode(hasText("固定开销"))
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("固定开销").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText("固定开销")[0].performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("还没有固定开销", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(200)
        draw("07_recurring.png")

        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithTag("management_modules").performScrollToNode(hasText("偏好设置"))
        rule.onNodeWithText("偏好设置").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("深色").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("深色").performClick()
        rule.onNodeWithContentDescription("返回").performClick()
        draw("04d_management_dark.png")
        rule.onNodeWithTag("tab_assets").performClick()
        rule.onNodeWithText("支付宝").assertExists()
        draw("02b_assets_dark.png")
    }

    private fun draw(name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val width = if (view.width > 0) view.width else 1080
        val height = if (view.height > 0) view.height else 2340
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, name)).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }
}
