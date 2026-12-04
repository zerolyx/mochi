package com.mochi.ledger.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 承接 PR #11（@chinokoyuki）`MochiViewModelTest.settingsArePersistedThroughInjectedPreferences`
 * 与账本选择持久化的行为契约：设置项与账本选择写入后，新的会话实例（等同进程重启）能完整恢复。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class MochiSessionStatePersistenceTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        clearPrefs()
    }

    @After
    fun tearDown() {
        clearPrefs()
    }

    private fun clearPrefs() {
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun newSession() = MochiSessionState(context, WidgetRefresher {})

    @Test
    fun settingsAreRestoredByNewSession() {
        newSession().apply {
            setThemeMode(MochiSessionState.THEME_DARK)
            setShowDecimals(false)
            setIsoDates(true)
            setMaskAmounts(true)
            setMonthStartDay(5)
            setWeekStartMonday(false)
            setDefaultAccountId("acc-test")
            setContinuousEntry(true)

            assertEquals(MochiSessionState.THEME_DARK, themeMode.value)
            assertFalse(showDecimals.value)
            assertTrue(isoDates.value)
            assertTrue(maskAmounts.value)
            assertEquals(5, monthStartDay.value)
            assertFalse(weekStartMonday.value)
            assertEquals("acc-test", defaultAccountId.value)
            assertTrue(continuousEntry.value)
        }

        newSession().apply {
            assertEquals(MochiSessionState.THEME_DARK, themeMode.value)
            assertFalse(showDecimals.value)
            assertTrue(isoDates.value)
            assertTrue(maskAmounts.value)
            assertEquals(5, monthStartDay.value)
            assertFalse(weekStartMonday.value)
            assertEquals("acc-test", defaultAccountId.value)
            assertTrue(continuousEntry.value)
        }
    }

    @Test
    fun ledgerSelectionIsPersistedAcrossSessions() {
        newSession().selectLedger("ledger-travel")
        assertEquals("ledger-travel", newSession().savedLedgerId())
    }
}
