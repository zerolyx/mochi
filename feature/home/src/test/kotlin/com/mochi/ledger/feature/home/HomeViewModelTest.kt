package com.mochi.ledger.feature.home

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class HomeViewModelTest {
    private lateinit var context: Context
    private lateinit var db: MochiDatabase
    private lateinit var ledgerRepository: LedgerRepository
    private lateinit var accountRepository: AccountRepository
    private lateinit var entryRepository: EntryRepository
    private lateinit var planningRepository: PlanningRepository
    private lateinit var sessionState: MochiSessionState

    @Before
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ledgerRepository = LedgerRepository(db)
        accountRepository = AccountRepository(db)
        entryRepository = EntryRepository(db)
        planningRepository = PlanningRepository(db)
        sessionState = MochiSessionState(context, WidgetRefresher {})
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun uiStateTracksSeededLedgerEntriesAndTotals() = runBlocking {
        ledgerRepository.ensureSeed()
        val ledger = ledgerRepository.ledgersNow().first()
        val wallet = accountRepository.accountsNow().first { it.name == "微信零钱" }
        sessionState.markReady(ledger.id)
        entryRepository.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 2500,
                categoryId = "cat-food-lunch",
                primaryAccountId = wallet.id,
                occurredAt = System.currentTimeMillis() - 60_000,
                merchant = "测试食堂",
            ),
        )
        val vm = HomeViewModel(
            ledgerRepository = ledgerRepository,
            accountRepository = accountRepository,
            entryRepository = entryRepository,
            planningRepository = planningRepository,
            sessionState = sessionState,
        )
        val collector = launch(Dispatchers.Default) { vm.uiState.collect {} }
        try {
            val state = withTimeout(10_000) {
                vm.uiState.first { it.ready && it.monthEntriesLoaded && it.monthEntries.isNotEmpty() }
            }
            assertTrue(state.ledgers.isNotEmpty())
            assertEquals(2500L, state.totals.effectiveExpenseMinor)
            assertEquals("测试食堂", state.monthEntries.first().merchant)
        } finally {
            collector.cancel()
        }
    }

    /** 承接 PR #11（@chinokoyuki）`monthTotalsAggregateInsertedEntries`：本月收支与结余聚合。 */
    @Test
    fun monthTotalsAggregateExpenseIncomeAndNet() = runBlocking {
        ledgerRepository.ensureSeed()
        val ledger = ledgerRepository.ledgersNow().first()
        sessionState.markReady(ledger.id)
        val now = System.currentTimeMillis() - 60_000
        entryRepository.addEntry(
            NewEntry(ledgerId = ledger.id, type = EntryType.EXPENSE, amountMinor = 1_234, occurredAt = now),
        )
        entryRepository.addEntry(
            NewEntry(ledgerId = ledger.id, type = EntryType.INCOME, amountMinor = 5_000, occurredAt = now),
        )
        val vm = HomeViewModel(
            ledgerRepository = ledgerRepository,
            accountRepository = accountRepository,
            entryRepository = entryRepository,
            planningRepository = planningRepository,
            sessionState = sessionState,
        )
        val collector = launch(Dispatchers.Default) { vm.uiState.collect {} }
        try {
            val state = withTimeout(10_000) {
                vm.uiState.first { it.ready && it.monthEntriesLoaded && it.monthEntries.size == 2 }
            }
            assertEquals(1_234L, state.totals.expenseMinor)
            assertEquals(5_000L, state.totals.incomeMinor)
            assertEquals(3_766L, state.totals.netMinor)
        } finally {
            collector.cancel()
        }
    }
}
