package com.mochi.ledger.feature.stats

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
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.StatsEngine
import com.mochi.ledger.domain.StatsInput
import com.mochi.ledger.domain.StatsRange
import com.mochi.ledger.domain.StatsRangeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {
    private lateinit var db: MochiDatabase
    private lateinit var viewModel: StatsViewModel
    private lateinit var sessionState: MochiSessionState

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java).allowMainThreadQueries().build()
        sessionState = MochiSessionState(context, WidgetRefresher {})
        viewModel = StatsViewModel(
            ledgerRepository = LedgerRepository(db),
            accountRepository = AccountRepository(db),
            entryRepository = EntryRepository(db),
            planningRepository = PlanningRepository(db),
            sessionState = sessionState,
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun statsSnapshotLoadsEntriesAndAnalysisCacheHitsByExactKey() = runBlocking {
        val ledgerRepo = LedgerRepository(db)
        ledgerRepo.ensureSeed()
        val ledger = ledgerRepo.ledgersNow().first()
        sessionState.markReady(ledger.id)
        val entryRepo = EntryRepository(db)
        entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 3_500L,
                categoryId = "cat-food-lunch",
                occurredAt = System.currentTimeMillis(),
                merchant = "午饭测试",
            ),
        )
        val range = StatsRange(StatsRangeType.THIS_MONTH)
        val snap = viewModel.statsSnapshot(ledger.id, range, LocalDate.now())
        assertEquals(true, snap.current.any { it.merchant == "午饭测试" })

        val key = StatsAnalysisCacheKey(
            ledgerId = ledger.id,
            range = range,
            zoneId = ZoneId.systemDefault().id,
            sourceSnapshot = snap,
            type = "all",
            categoryId = null,
            accountId = null,
            source = null,
            amountMinMinor = null,
            amountMaxMinor = null,
        )
        assertNull(viewModel.cachedStatsAnalysis(key))
        val analyzed = StatsEngine.analyze(
            StatsInput(
                window = snap.window,
                granularity = range.granularity(LocalDate.now()),
                entries = snap.current,
                previousEntries = snap.previous,
                refunds = snap.refunds,
                categories = snap.categories,
            ),
        )
        viewModel.rememberStatsAnalysis(key, CachedStatsAnalysis(snap, analyzed))
        assertNotNull(viewModel.cachedStatsAnalysis(key))
    }
}
