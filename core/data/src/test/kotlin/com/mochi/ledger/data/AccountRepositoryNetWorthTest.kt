package com.mochi.ledger.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccountRepositoryNetWorthTest {
    private lateinit var db: MochiDatabase
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var entryRepo: EntryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val core = AccountingCore(db)
        ledgerRepo = LedgerRepository(db, core)
        accountRepo = AccountRepository(db, core)
        entryRepo = EntryRepository(db, core)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun bulkNetWorthHistoryMatchesSingleAccountDailyBalancesAcrossOpeningDates() = runBlocking {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.of(2026, 11, 20)
        val nowMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val ledger = ledgerRepo.createLedger("主账本", nowMillis)

        fun dayMillis(date: LocalDate): Long = date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        val cash = accountRepo.createAccount(
            name = "现金",
            type = AccountType.ASSET,
            subtype = AccountType.CASH,
            openingBalanceMinor = 10_000L,
            openingDate = dayMillis(today.minusDays(45)),
            now = nowMillis,
        )
        val bank = accountRepo.createAccount(
            name = "活期卡",
            type = AccountType.ASSET,
            subtype = AccountType.BANK,
            openingBalanceMinor = 25_000L,
            openingDate = dayMillis(today.minusDays(10)),
            now = nowMillis,
        )
        val credit = accountRepo.createAccount(
            name = "信用卡",
            type = AccountType.LIABILITY,
            subtype = AccountType.CREDIT,
            openingBalanceMinor = 5_000L,
            openingDate = dayMillis(today.minusDays(45)),
            now = nowMillis,
        )

        // Pre-window movement on cash (-1500)
        entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 1_500L,
                primaryAccountId = cash.id,
                occurredAt = dayMillis(today.minusDays(35)),
            ),
            nowMillis,
        )
        // Mid-window income on cash (+3000) and liability spend (+2000)
        entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.INCOME,
                amountMinor = 3_000L,
                primaryAccountId = cash.id,
                occurredAt = dayMillis(today.minusDays(15)),
            ),
            nowMillis,
        )
        entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 2_000L,
                primaryAccountId = credit.id,
                occurredAt = dayMillis(today.minusDays(5)),
            ),
            nowMillis,
        )
        // Transfer from bank to cash on today - 2
        entryRepo.addTransfer(
            ledgerId = ledger.id,
            fromAccountId = bank.id,
            toAccountId = cash.id,
            amountMinor = 4_000L,
            occurredAt = dayMillis(today.minusDays(2)),
            now = nowMillis,
        )

        val bulk = accountRepo.netWorthHistory(days = 30, today = today)
        val cashDaily = accountRepo.dailyBalances(cash.id, days = 30, today = today)
        val bankDaily = accountRepo.dailyBalances(bank.id, days = 30, today = today)
        val creditDaily = accountRepo.dailyBalances(credit.id, days = 30, today = today)

        assertEquals(30, bulk.size)
        for (i in 0 until 30) {
            val expected = cashDaily[i].second + bankDaily[i].second - creditDaily[i].second
            assertEquals("Day offset $i mismatch", cashDaily[i].first, bulk[i].first)
            assertEquals("Net worth mismatch at ${bulk[i].first}", expected, bulk[i].second)
        }
    }
}
