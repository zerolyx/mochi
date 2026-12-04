package com.mochi.ledger.feature.manage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.HealthRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.RecurringReminderTrigger
import com.mochi.ledger.data.WidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class PlanningManageViewModelTest {
    private lateinit var db: MochiDatabase
    private lateinit var sessionState: MochiSessionState
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var planningRepo: PlanningRepository
    private var reminderTriggeredCount = 0
    private lateinit var viewModel: PlanningManageViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java).allowMainThreadQueries().build()
        sessionState = MochiSessionState(context, WidgetRefresher {})
        ledgerRepo = LedgerRepository(db)
        accountRepo = AccountRepository(db)
        planningRepo = PlanningRepository(db)
        reminderTriggeredCount = 0
        viewModel = PlanningManageViewModel(
            ledgerRepo = ledgerRepo,
            accountRepo = accountRepo,
            entryRepo = EntryRepository(db),
            planningRepo = planningRepo,
            healthRepo = HealthRepository(db),
            sessionState = sessionState,
            reminderTrigger = RecurringReminderTrigger { reminderTriggeredCount++ },
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun recurringBudgetInstallmentAndReminderTriggerWork() = runBlocking {
        ledgerRepo.ensureSeed()
        val ledger = ledgerRepo.ledgersNow().first()
        val wallet = accountRepo.accountsNow().first { it.name == "微信零钱" }
        sessionState.markReady(ledger.id)

        val month = YearMonth.of(2026, 12)
        viewModel.setMonthlyBudget(month, 500_000L).getOrThrow()
        assertEquals(500_000L, viewModel.monthlyBudget(month)?.totalMinor)

        viewModel.createRecurring(
            RecurringDraft(
                name = "房租",
                type = EntryType.EXPENSE,
                amountMinor = 250_000L,
                categoryId = "cat-home",
                accountId = wallet.id,
                schedule = RecurringScheduleSpec(
                    frequency = "monthly",
                    startDate = LocalDate.of(2026, 12, 1),
                    dayOfMonth = 5,
                    endDate = null,
                ),
                reminderDaysBefore = 3,
            ),
        ).getOrThrow()
        assertEquals(1, planningRepo.recurringRules(ledger.id).size)

        viewModel.checkRecurringReminders()
        assertEquals(1, reminderTriggeredCount)

        viewModel.createLoan(
            LoanDraft(
                counterparty = "同事小王",
                direction = "lend",
                principalMinor = 10_000L,
                accountId = wallet.id,
                dueDate = LocalDate.of(2026, 12, 31),
                note = "垫付",
            ),
        ).getOrThrow()
        assertTrue(viewModel.allEntries().isNotEmpty())
    }
}
