package com.mochi.ledger.feature.manage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.WidgetRefresher
import com.mochi.ledger.domain.MochiClock
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class MeViewModelTest {
    private lateinit var db: MochiDatabase
    private lateinit var sessionState: MochiSessionState
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var entryRepo: EntryRepository
    private lateinit var viewModel: MeViewModel

    private val fixedToday = LocalDate.of(2026, 12, 4)
    private val testClock = object : MochiClock {
        override fun nowMillis(): Long = fixedToday.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        override fun today(): LocalDate = fixedToday
        override fun zoneId(): ZoneId = ZoneId.systemDefault()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java).allowMainThreadQueries().build()
        sessionState = MochiSessionState(context, WidgetRefresher {})
        ledgerRepo = LedgerRepository(db)
        accountRepo = AccountRepository(db)
        entryRepo = EntryRepository(db)
        viewModel = MeViewModel(
            ledgerRepo = ledgerRepo,
            accountRepo = accountRepo,
            entryRepo = entryRepo,
            planningRepo = PlanningRepository(db),
            sessionState = sessionState,
            clock = testClock,
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun ledgerOverviewStatsAndCsvExportReflectEntries() = runBlocking {
        ledgerRepo.ensureSeed()
        val ledger = ledgerRepo.ledgersNow().first()
        val account = accountRepo.accountsNow().first { it.name == "微信零钱" }
        sessionState.markReady(ledger.id)

        val zone = ZoneId.systemDefault()
        entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 2500L,
                categoryId = "cat-food-lunch",
                primaryAccountId = account.id,
                occurredAt = fixedToday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                merchant = "测试餐厅",
            ),
        )
        entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 1500L,
                categoryId = "cat-food-lunch",
                primaryAccountId = account.id,
                occurredAt = fixedToday.minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli(),
                merchant = "便利店",
            ),
        )

        val stats = viewModel.ledgerOverviewStats(ledger.id)
        assertEquals(2, stats.entryCount)
        assertEquals(2, stats.activeDays)
        assertEquals(2, stats.streakDays)

        val csv = viewModel.exportCsv()
        assertNotNull(csv)
        assertTrue(csv!!.contains("测试餐厅"))
    }
}
