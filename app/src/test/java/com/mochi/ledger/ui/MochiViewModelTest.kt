package com.mochi.ledger.ui

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiPreferences
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.DisplayStyle
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * ViewModel 现在通过构造参数接收仓储、数据库与偏好存储；
 * 这个测试只注入内存 Room 和内存偏好，不依赖 Application 里的单例。
 *
 * 这里不覆盖 Dispatchers.Main：Robolectric 的测试线程就是主线程，
 * 通过 shadowOf(Looper).idle() 推进 viewModelScope，避免污染同 JVM 的其它界面测试。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MochiViewModelTest {
    private lateinit var app: MochiApplication
    private lateinit var db: MochiDatabase
    private lateinit var repo: MochiRepository
    private lateinit var prefs: FakeMochiPreferences

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MochiRepository(db)
        prefs = FakeMochiPreferences()
    }

    @After
    fun tearDown() {
        db.close()
        DisplayStyle.showDecimals = true
        DisplayStyle.isoDates = false
        DisplayStyle.maskAmounts = false
        // 测试只注入自己的依赖，但 widget 刷新等路径仍可能碰到 Application 容器。
        app.resetDatabaseForTests()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun newViewModel(): MochiViewModel = MochiViewModel(app, repo, db, prefs)

    /** 反复推进主线程消息，直到条件满足；Room 的查询线程完成后会回到主线程。 */
    private fun awaitMain(description: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(5)
        }
        fail("等待超时：$description")
    }

    @Test
    fun initSeedsLedgerAndRestoresPersistedSelection() {
        val first = newViewModel()
        try {
            awaitMain("初始化完成") { first.ready.value }
            val seeded = first.ledgers.value.single()
            assertEquals(seeded.id, first.selectedLedgerId.value)

            val created = runBlocking { repo.createLedger("旅行账本") }
            first.selectLedger(created.id)
            assertEquals(created.id, first.selectedLedgerId.value)
        } finally {
            first.stopForTest()
        }

        val restored = newViewModel()
        try {
            awaitMain("恢复账本选择") { restored.ready.value }
            val travel = runBlocking { repo.ledgersNow() }.first { it.name == "旅行账本" }
            assertEquals(travel.id, restored.selectedLedgerId.value)
        } finally {
            restored.stopForTest()
        }
    }

    @Test
    fun monthTotalsAggregateInsertedEntries() {
        val vm = newViewModel()
        try {
            awaitMain("初始化完成") { vm.ready.value }
            val ledgerId = requireNotNull(vm.selectedLedgerId.value)
            val now = System.currentTimeMillis()

            val expense = runBlocking {
                vm.addEntry(NewEntry(ledgerId = ledgerId, type = EntryType.EXPENSE, amountMinor = 1_234, occurredAt = now))
            }
            val income = runBlocking {
                vm.addEntry(NewEntry(ledgerId = ledgerId, type = EntryType.INCOME, amountMinor = 5_000, occurredAt = now))
            }
            assertTrue(expense.isSuccess)
            assertTrue(income.isSuccess)

            awaitMain("两条流水进入本月") { vm.monthEntries.value.size == 2 }
            assertEquals(1_234L, vm.monthTotals.value.expenseMinor)
            assertEquals(5_000L, vm.monthTotals.value.incomeMinor)
            assertEquals(3_766L, vm.monthTotals.value.netMinor)
        } finally {
            vm.stopForTest()
        }
    }

    @Test
    fun settingsArePersistedThroughInjectedPreferences() {
        val first = newViewModel()
        try {
            awaitMain("初始化完成") { first.ready.value }
            first.setThemeMode(MochiViewModel.THEME_DARK)
            first.setShowDecimals(false)
            first.setIsoDates(true)
            first.setMaskAmounts(true)
            first.setMonthStartDay(5)
            first.setWeekStartMonday(false)
            first.setDefaultAccountId("acc-test")
            first.setContinuousEntry(true)

            assertEquals(MochiViewModel.THEME_DARK, first.themeMode.value)
            assertFalse(first.showDecimals.value)
            assertTrue(first.isoDates.value)
            assertTrue(first.maskAmounts.value)
            assertEquals(5, first.monthStartDay.value)
            assertFalse(first.weekStartMonday.value)
            assertEquals("acc-test", first.defaultAccountId.value)
            assertTrue(first.continuousEntry.value)
        } finally {
            first.stopForTest()
        }

        val restored = newViewModel()
        try {
            awaitMain("恢复设置") { restored.ready.value }
            assertEquals(MochiViewModel.THEME_DARK, restored.themeMode.value)
            assertFalse(restored.showDecimals.value)
            assertTrue(restored.isoDates.value)
            assertTrue(restored.maskAmounts.value)
            assertEquals(5, restored.monthStartDay.value)
            assertFalse(restored.weekStartMonday.value)
            assertEquals("acc-test", restored.defaultAccountId.value)
            assertTrue(restored.continuousEntry.value)
        } finally {
            restored.stopForTest()
        }
    }

    @Test
    fun entryFormSaveReportsStatusAndCommitsEntry() {
        val vm = newViewModel()
        try {
            awaitMain("初始化完成") { vm.ready.value }
            val ledgerId = requireNotNull(vm.selectedLedgerId.value)
            val operationId = "op-test"

            vm.submitEntryFormSave(
                operationId = operationId,
                draft = NewEntry(
                    ledgerId = ledgerId,
                    type = EntryType.EXPENSE,
                    amountMinor = 990,
                    occurredAt = System.currentTimeMillis(),
                ),
            )

            awaitMain("保存状态回写") { vm.entryFormSaveStatuses.value[operationId]?.inProgress == false }
            val status = requireNotNull(vm.entryFormSaveStatuses.value[operationId])
            assertEquals(true, status.succeeded)
            assertEquals(1, runBlocking { repo.entriesBetween(listOf(ledgerId), 0L, Long.MAX_VALUE) }.size)
        } finally {
            vm.stopForTest()
        }
    }

    /** 内存偏好：语义与 SharedPreferences 一致，putString(null) 视为移除。 */
    private class FakeMochiPreferences : MochiPreferences {
        private val values = mutableMapOf<String, Any?>()

        override fun getInt(key: String, default: Int): Int = values[key] as? Int ?: default

        override fun getBoolean(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default

        override fun getString(key: String, default: String?): String? =
            if (values.containsKey(key)) values[key] as? String else default

        override fun putInt(key: String, value: Int) {
            values[key] = value
        }

        override fun putBoolean(key: String, value: Boolean) {
            values[key] = value
        }

        override fun putString(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }
}
