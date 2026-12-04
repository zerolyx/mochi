package com.mochi.ledger

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mochi.ledger.data.MIGRATION_1_2
import com.mochi.ledger.data.MIGRATION_2_3
import com.mochi.ledger.data.MIGRATION_3_4
import com.mochi.ledger.data.MIGRATION_4_5
import com.mochi.ledger.data.MIGRATION_5_6
import com.mochi.ledger.data.MIGRATION_6_7
import com.mochi.ledger.data.MochiDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TEST_MIGRATION_DB = "migration-instrumented-test.db"
private const val SAMPLE_TIME_MS = 1_730_000_000_000L
private const val SAMPLE_AMOUNT_MINOR = 2_000L
private const val SPLIT_FOOD_MINOR = 1_500L
private const val SPLIT_DRINK_MINOR = 500L

@RunWith(AndroidJUnit4::class)
class RoomMigrationInstrumentedTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MochiDatabase::class.java,
    )

    private val allMigrations = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
    )

    @Test
    fun migrate1To7PreservesCoreRows() {
        helper.createDatabase(TEST_MIGRATION_DB, 1).apply {
            execSQL(
                "INSERT INTO ledger (id, name, sortOrder, archived, createdAt) " +
                    "VALUES ('l-v1', 'V1Ledger', 0, 0, $SAMPLE_TIME_MS)",
            )
            execSQL(
                "INSERT INTO account (id, name, type, subtype, openingBalanceMinor, openingDate, " +
                    "currency, archived, sortOrder, createdAt) " +
                    "VALUES ('a-v1', 'Cash', 'ASSET', 'cash', 10000, $SAMPLE_TIME_MS, 'CNY', 0, 0, $SAMPLE_TIME_MS)",
            )
            execSQL(
                "INSERT INTO entry (id, ledgerId, type, amountMinor, categoryId, primaryAccountId, " +
                    "counterAccountId, occurredAt, timeKnown, merchant, note, source, importBatchId, " +
                    "linkedEntryId, externalKey, affectsAssets, createdAt, updatedAt) " +
                    "VALUES ('e-v1', 'l-v1', 'expense', 1200, NULL, 'a-v1', NULL, $SAMPLE_TIME_MS, 1, " +
                    "'V1Merchant', 'v1-note', 'manual', NULL, NULL, NULL, 1, $SAMPLE_TIME_MS, $SAMPLE_TIME_MS)",
            )
            close()
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val migratedDb = Room.databaseBuilder(context, MochiDatabase::class.java, TEST_MIGRATION_DB)
            .addMigrations(*allMigrations)
            .build()
        try {
            val writable = migratedDb.openHelper.writableDatabase
            writable.query("SELECT id, name FROM ledger WHERE id = 'l-v1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("V1Ledger", c.getString(1))
            }
            writable.query("SELECT id, includeInNetWorth, creditLimitMinor FROM account WHERE id = 'a-v1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(1))
                assertEquals(0L, c.getLong(2))
            }
            writable.query("SELECT id, merchant, currency FROM entry WHERE id = 'e-v1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("V1Merchant", c.getString(1))
                assertEquals("CNY", c.getString(2))
            }
        } finally {
            migratedDb.close()
            context.deleteDatabase(TEST_MIGRATION_DB)
        }
    }

    @Test
    fun migrate6To7BackfillsSplitsPaymentsAndPopulatesFts() {
        val splitsJson = """[{"categoryId":"cat-food-lunch","amountMinor":1500},{"categoryId":"cat-food-drink","amountMinor":500}]"""
        val paymentsJson = """[{"accountId":"a-v6","amountMinor":2000}]"""

        helper.createDatabase(TEST_MIGRATION_DB, 6).apply {
            execSQL(
                "INSERT INTO ledger (id, name, sortOrder, archived, createdAt) " +
                    "VALUES ('l-v6', 'V6Ledger', 0, 0, $SAMPLE_TIME_MS)",
            )
            execSQL(
                "INSERT INTO account (id, name, type, subtype, openingBalanceMinor, openingDate, " +
                    "currency, includeInNetWorth, archived, sortOrder, createdAt) " +
                    "VALUES ('a-v6', 'Wallet', 'ASSET', 'wallet', 50000, $SAMPLE_TIME_MS, " +
                    "'CNY', 1, 0, 0, $SAMPLE_TIME_MS)",
            )
            execSQL(
                "INSERT INTO entry (id, ledgerId, type, amountMinor, categoryId, primaryAccountId, " +
                    "counterAccountId, occurredAt, timeKnown, merchant, note, source, importBatchId, " +
                    "linkedEntryId, externalKey, affectsAssets, createdAt, updatedAt, splitsJson, paymentsJson) " +
                    "VALUES ('e-v6', 'l-v6', 'expense', $SAMPLE_AMOUNT_MINOR, 'cat-food-lunch', 'a-v6', " +
                    "NULL, $SAMPLE_TIME_MS, 1, 'StarbucksV6Migration', 'lunch receipt', 'manual', " +
                    "NULL, NULL, NULL, 1, $SAMPLE_TIME_MS, $SAMPLE_TIME_MS, '$splitsJson', '$paymentsJson')",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_MIGRATION_DB, 7, true, MIGRATION_6_7)
        try {
            db.query("SELECT categoryId, amountMinor FROM entry_split WHERE entryId = 'e-v6' ORDER BY sortOrder").use { c ->
                assertEquals(2, c.count)
                assertTrue(c.moveToFirst())
                assertEquals("cat-food-lunch", c.getString(0))
                assertEquals(SPLIT_FOOD_MINOR, c.getLong(1))
                assertTrue(c.moveToNext())
                assertEquals("cat-food-drink", c.getString(0))
                assertEquals(SPLIT_DRINK_MINOR, c.getLong(1))
            }
            db.query("SELECT accountId, amountMinor FROM entry_payment WHERE entryId = 'e-v6' ORDER BY sortOrder").use { c ->
                assertEquals(1, c.count)
                assertTrue(c.moveToFirst())
                assertEquals("a-v6", c.getString(0))
                assertEquals(SAMPLE_AMOUNT_MINOR, c.getLong(1))
            }
            db.query("SELECT docid FROM entry_fts WHERE entry_fts MATCH 'StarbucksV6Migration'").use { c ->
                assertEquals(1, c.count)
            }
        } finally {
            db.close()
        }
    }
}
