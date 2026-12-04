package com.mochi.ledger.ui

import android.content.Context
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.feature.bills.BillsCallbacks
import com.mochi.ledger.feature.bills.BillsScreen
import com.mochi.ledger.feature.bills.BillsViewModel
import com.mochi.ledger.ui.theme.MochiTheme
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class MochiCalendarSelectionTest {
    @get:Rule(order = 0)
    val isolatedDatabase = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val app = ApplicationProvider.getApplicationContext<MochiApplication>()
                app.resetDatabaseForTests()
                app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()
                try {
                    base.evaluate()
                } finally {
                    app.resetDatabaseForTests()
                }
            }
        }
    }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun dateChangeClearsSelectionAndBulkDeleteConfirmationOnlyCountsVisibleDay() {
        val referenceDate = LocalDate.now()
        val firstDay = referenceDate.withDayOfMonth(1)
        val secondDay = firstDay.plusDays(1)
        val zone = ZoneId.systemDefault()
        val app = ApplicationProvider.getApplicationContext<MochiApplication>()
        val repo = app.repository
        runBlocking {
            repo.ensureSeed()
            val ledger = repo.ledgersNow().first()
            app.sessionState.markReady(ledger.id)
            listOf(firstDay to "日历验收甲", secondDay to "日历验收乙").forEach { (day, merchant) ->
                repo.addEntry(
                    NewEntry(
                        ledgerId = ledger.id,
                        type = EntryType.EXPENSE,
                        amountMinor = 1_000,
                        categoryId = "cat-food-lunch",
                        occurredAt = day.atStartOfDay(zone).toInstant().toEpochMilli(),
                        merchant = merchant,
                    ),
                )
            }
        }
        val vm = BillsViewModel(
            ledgerRepository = LedgerRepository(app.database),
            accountRepository = AccountRepository(app.database),
            entryRepository = EntryRepository(app.database),
            sessionState = app.sessionState,
        )
        rule.setContent {
            MochiTheme(darkTheme = false) {
                BillsScreen(
                    viewModel = vm,
                    callbacks = BillsCallbacks(onBack = {}, onOpenDetail = {}, onOpenEntry = {}),
                )
            }
        }
        waitForText("日历验收甲")
        waitForText("日历验收乙")
        rule.onNodeWithText("日历").performClick()
        waitForText("账单日历")

        rule.onNode(hasText("1") and hasClickAction()).performClick()
        waitForText("当天 1 笔")
        rule.onNodeWithText("日历验收乙").assertDoesNotExist()
        rule.onNodeWithText("选择").performClick()
        rule.onNodeWithText("全选当天已加载").performClick()
        rule.onNodeWithText("已选 1 笔").assertExists()

        rule.onNode(hasText("2") and hasClickAction()).performClick()
        rule.onNodeWithText("已选 0 笔").assertExists()
        rule.onNodeWithText("日历验收甲").assertDoesNotExist()
        rule.onNodeWithText("全选当天已加载").performClick()
        rule.onNodeWithText("删除").performClick()
        rule.onNodeWithText("把选中的 1 笔移入回收站？").assertExists()
    }

    private fun waitForText(label: String) {
        rule.waitUntil(10_000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }
}
