package com.mochi.ledger.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EntryRepositorySplitSyncTest {
    private lateinit var db: MochiDatabase
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var entryRepo: EntryRepository
    private lateinit var healthRepo: HealthRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val core = AccountingCore(db)
        ledgerRepo = LedgerRepository(db, core)
        accountRepo = AccountRepository(db, core)
        entryRepo = EntryRepository(db, core)
        healthRepo = HealthRepository(db)
        ledgerRepo.ensureSeed(1_000_000L)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun splitPaymentAndFtsStaySynchronizedAcrossCrudTrashRestoreAndMerge() = runBlocking {
        val ledger = ledgerRepo.ledgersNow().first()
        val accounts = accountRepo.accountsNow()
        val now = 2_000_000L

        val entryId = entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 10_000L,
                categoryId = "cat-food-lunch",
                primaryAccountId = accounts[0].id,
                occurredAt = now,
                merchant = "Starbucks Roastery",
                note = "team espresso",
                splitsJson = """[{"categoryId":"cat-food-lunch","amountMinor":6000},{"categoryId":"cat-food-drink","amountMinor":4000}]""",
                paymentsJson = "[{\"accountId\":\"${accounts[0].id}\",\"amountMinor\":7000}," +
                    "{\"accountId\":\"${accounts[1].id}\",\"amountMinor\":3000}]",
            ),
            now,
        )

        assertEquals(2, db.entrySplitDao().forEntry(entryId).size)
        assertEquals(2, db.entryPaymentDao().forEntry(entryId).size)
        assertEquals(listOf(entryId), entryRepo.searchFtsIds("Starbucks"))
        assertTrue(healthRepo.invariantIssues().isEmpty())

        val drinkMatches = entryRepo.observeEntrySearch(
            ledgerIds = listOf(ledger.id),
            start = 0L,
            endExclusive = 5_000_000L,
            type = "all",
            categoryId = "cat-food-drink",
            accountId = null,
            source = null,
            minMinor = null,
            maxMinor = null,
            query = "",
        ).first()
        assertEquals(listOf(entryId), drinkMatches.map { it.id })

        // Update splits & merchant -> triggers FTS & re-syncs entry_split/entry_payment
        entryRepo.updateEntry(
            entryId,
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 10_000L,
                categoryId = "cat-food-lunch",
                primaryAccountId = accounts[0].id,
                occurredAt = now,
                merchant = "Peets Coffee",
                splitsJson = """[{"categoryId":"cat-food-coffee","amountMinor":10000}]""",
                paymentsJson = """[{"accountId":"${accounts[0].id}","amountMinor":10000}]""",
            ),
            now + 1_000L,
        )
        assertEquals(listOf("cat-food-coffee"), db.entrySplitDao().forEntry(entryId).map { it.categoryId })
        assertEquals(1, db.entryPaymentDao().forEntry(entryId).size)
        assertTrue(entryRepo.searchFtsIds("Starbucks").isEmpty())
        assertEquals(listOf(entryId), entryRepo.searchFtsIds("Peets"))

        // Merge cat-food-coffee into cat-food-drink updates both splitsJson and entry_split rows
        ledgerRepo.mergeCategory("cat-food-coffee", "cat-food-drink", now + 2_000L)
        assertEquals(listOf("cat-food-drink"), db.entrySplitDao().forEntry(entryId).map { it.categoryId })

        // Delete moves to trash & CASCADE cleans entry_split/entry_payment + FTS; restore brings them back
        entryRepo.deleteEntry(entryId)
        assertTrue(db.entrySplitDao().forEntry(entryId).isEmpty())
        assertTrue(db.entryPaymentDao().forEntry(entryId).isEmpty())
        assertTrue(entryRepo.searchFtsIds("Peets").isEmpty())

        val trashId = entryRepo.trashEntries().single().id
        entryRepo.restoreTrash(trashId)
        assertEquals(listOf("cat-food-drink"), db.entrySplitDao().forEntry(entryId).map { it.categoryId })
        assertEquals(1, db.entryPaymentDao().forEntry(entryId).size)
        assertEquals(listOf(entryId), entryRepo.searchFtsIds("Peets"))
    }
}
