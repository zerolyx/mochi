package com.mochi.ledger

import android.content.Context
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mochi.ledger.data.AppLockStore
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.widget.MochiWidgetProvider
import com.mochi.ledger.widget.computeWidgetNetExpenseMinor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val LOCKOUT_TRIGGER_ATTEMPTS = 5
private const val NOW_MS = 1_730_000_000_000L
private const val EXPENSE_MINOR = 3_500L
private const val REFUND_MINOR = 1_200L

@RunWith(AndroidJUnit4::class)
class WidgetPrivacyLockInstrumentedTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun appLockEnforcesMinimumPinAndLocksOutAfterRepeatedFailures() {
        val rejectedShort = runCatching { AppLockStore.setPin(context, "1234") }
        assertTrue(rejectedShort.exceptionOrNull() is IllegalArgumentException)
        assertFalse(AppLockStore.hasPin(context))

        AppLockStore.setPin(context, "246810")
        assertTrue(AppLockStore.hasPin(context))
        assertTrue(AppLockStore.verify(context, "246810"))

        var lockedOut = false
        for (attempt in 1..LOCKOUT_TRIGGER_ATTEMPTS) {
            val result = AppLockStore.verifyWithLockout(context, "000000", nowMs = NOW_MS)
            if (attempt == LOCKOUT_TRIGGER_ATTEMPTS) {
                assertTrue(result is AppLockStore.PinVerifyResult.LockedOut)
                lockedOut = true
            } else {
                assertTrue(result is AppLockStore.PinVerifyResult.Invalid)
            }
        }
        assertTrue(lockedOut)
        assertTrue(AppLockStore.lockoutRemainingSeconds(context, nowMs = NOW_MS) > 0L)

        AppLockStore.clearPin(context)
        assertFalse(AppLockStore.hasPin(context))
        assertEquals(0L, AppLockStore.lockoutRemainingSeconds(context, nowMs = NOW_MS))
    }

    @Test
    fun widgetHidesAmountsUnderPrivacyFlagsAndComputesNetExpense() {
        val prefs = context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        assertFalse(MochiWidgetProvider.amountsHidden(context))

        prefs.edit().putBoolean("mask_amounts", true).commit()
        assertTrue(MochiWidgetProvider.amountsHidden(context))
        prefs.edit().putBoolean("mask_amounts", false).putBoolean("app_lock", true).commit()
        assertTrue(MochiWidgetProvider.amountsHidden(context))

        val remoteViews = MochiWidgetProvider.buildRemoteViews(context, "本月净支出", "¥•••")
        val parent = FrameLayout(context)
        val inflated = remoteViews.apply(context, parent)
        val amountView = inflated.findViewById<TextView>(R.id.widget_amount)
        assertEquals("¥•••", amountView.text.toString())

        val expense = sampleEntry("e1", EntryType.EXPENSE, EXPENSE_MINOR)
        val refund = sampleEntry("r1", EntryType.REFUND, REFUND_MINOR, linkedEntryId = "e1")
        assertEquals(EXPENSE_MINOR - REFUND_MINOR, computeWidgetNetExpenseMinor(listOf(expense, refund)))
    }

    private fun sampleEntry(
        id: String,
        type: String,
        amountMinor: Long,
        linkedEntryId: String? = null,
    ): EntryEntity = EntryEntity(
        id = id,
        ledgerId = "l1",
        type = type,
        amountMinor = amountMinor,
        categoryId = "cat-food-lunch",
        primaryAccountId = "acc-1",
        counterAccountId = null,
        occurredAt = NOW_MS,
        timeKnown = true,
        merchant = "WidgetCheck",
        note = "",
        source = EntrySource.MANUAL,
        importBatchId = null,
        linkedEntryId = linkedEntryId,
        externalKey = null,
        affectsAssets = true,
        createdAt = NOW_MS,
        updatedAt = NOW_MS,
    )
}
