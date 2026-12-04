package com.mochi.ledger.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
@Config(sdk = [35], qualifiers = "zh-rCN-w360dp-h800dp-xxhdpi")
class MochiCompactScreenshotTest {
    @get:Rule(order = 0)
    val databaseReset = object : TestRule {
        override fun apply(base: Statement, description: Description): Statement =
            object : Statement() {
                override fun evaluate() {
                    val app = ApplicationProvider.getApplicationContext<MochiApplication>()
                    app.resetDatabaseForTests()
                    app.getSharedPreferences("mochi_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
                    try {
                        base.evaluate()
                    } finally {
                        app.resetDatabaseForTests()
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

    @Test
    fun captureStatsCompactWidth() {
        seedDemoData()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag("mochi_splash").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithTag("tab_stats").performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("净支出").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(250)
        draw("01_stats_compact.png")
    }

    private fun draw(name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val width = if (view.width > 0) view.width else 1080
        val height = if (view.height > 0) view.height else 2400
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
