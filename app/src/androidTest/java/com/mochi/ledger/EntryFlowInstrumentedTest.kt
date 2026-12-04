package com.mochi.ledger

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.data.MochiDatabase
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import com.mochi.ledger.feature.bills.R as BillsR
import com.mochi.ledger.feature.entry.R as EntryR
import com.mochi.ledger.feature.home.R as HomeR

private const val SPLASH_TIMEOUT_MS = 10_000L
private const val UI_TIMEOUT_MS = 10_000L

@RunWith(AndroidJUnit4::class)
class EntryFlowInstrumentedTest {

    @get:Rule(order = 0)
    val resetRule = object : TestRule {
        override fun apply(base: Statement, description: Description): Statement =
            object : Statement() {
                override fun evaluate() {
                    val app = ApplicationProvider.getApplicationContext<MochiApplication>()
                    app.databaseHolder.resetForTests()
                    app.deleteDatabase(MochiDatabase.NAME)
                    app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()
                    app.sessionState.resetForTests()
                    try {
                        base.evaluate()
                    } finally {
                        app.databaseHolder.resetForTests()
                        app.deleteDatabase(MochiDatabase.NAME)
                        app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()
                        app.sessionState.resetForTests()
                    }
                }
            }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun recordSaveInspectDetailAndDeleteUpdatesHomeCleanly() {
        val homeAllBills = rule.activity.getString(HomeR.string.home_all_bills)
        val billsAllTitle = rule.activity.getString(BillsR.string.bills_all_title)
        val detailDelete = rule.activity.getString(BillsR.string.detail_delete)
        val confirmTrash = rule.activity.getString(BillsR.string.bills_move_to_trash)
        val keypadConfirm = rule.activity.getString(EntryR.string.entry_keypad_confirm)

        rule.waitUntil(SPLASH_TIMEOUT_MS) {
            rule.onAllNodesWithText(homeAllBills).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag("nav_add_entry").performClick()
        rule.waitUntil(UI_TIMEOUT_MS) {
            rule.onAllNodesWithText("餐饮美食").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("1").performClick()
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithText("餐饮美食").performClick()
        rule.onNodeWithText(keypadConfirm).performClick()

        rule.waitUntil(UI_TIMEOUT_MS) {
            rule.onAllNodesWithText(homeAllBills).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("15.00").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText(homeAllBills).performClick()
        rule.waitUntil(UI_TIMEOUT_MS) {
            rule.onAllNodesWithText(billsAllTitle).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onAllNodesWithText("−¥15.00")[0].performClick()
        rule.waitUntil(UI_TIMEOUT_MS) {
            rule.onAllNodesWithText(detailDelete).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText(detailDelete).performClick()
        rule.waitUntil(UI_TIMEOUT_MS) {
            rule.onAllNodesWithText(confirmTrash).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(confirmTrash).performClick()

        rule.waitUntil(UI_TIMEOUT_MS) {
            rule.onAllNodesWithText(billsAllTitle).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitUntil(UI_TIMEOUT_MS) {
            rule.onAllNodesWithText(homeAllBills).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
