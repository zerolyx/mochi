package com.mochi.ledger.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    private fun open(name: String, create: (SupportSQLiteDatabase) -> Unit): Pair<SupportSQLiteOpenHelper, SupportSQLiteDatabase> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name("$name-${System.nanoTime()}.db")
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) = create(db)
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        return helper to helper.writableDatabase
    }

    @Test
    fun fullSchema1To6UpgradesThroughRoomAndPreservesRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "full-migration-${System.nanoTime()}.db"
        val schema = javaClass.getResourceAsStream("/mochi_schema_v1.json")!!
            .bufferedReader().use { it.readText() }
        val entities = org.json.JSONObject(schema)
            .getJSONObject("database")
            .getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            val table = entity.getString("tableName")
                            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                            val indices = entity.optJSONArray("indices") ?: continue
                            for (j in 0 until indices.length()) {
                                db.execSQL(
                                    indices.getJSONObject(j).getString("createSql")
                                        .replace("\${TABLE_NAME}", table),
                                )
                            }
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        helper.writableDatabase.use { db ->
            db.execSQL("INSERT INTO ledger(id,name,sortOrder,archived,createdAt) VALUES('l1','旧账本',0,0,1)")
            db.execSQL(
                "INSERT INTO account(id,name,type,subtype,openingBalanceMinor,openingDate,currency,archived,sortOrder,createdAt) " +
                    "VALUES('a1','旧现金','asset','cash',0,0,'CNY',0,0,1)",
            )
            db.execSQL(
                "INSERT INTO entry(id,ledgerId,type,amountMinor,occurredAt,timeKnown," +
                    "merchant,note,source,affectsAssets,createdAt,updatedAt) " +
                    "VALUES('e1','l1','expense',1234,1000,1,'旧商户','旧备注','manual',0,1,1)",
            )
        }
        helper.close()

        val room = androidx.room.Room.databaseBuilder(context, MochiDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(6, room.openHelper.readableDatabase.version)
            assertEquals(1, kotlinx.coroutines.runBlocking { room.ledgerDao().activeCount() })
            val entry = kotlinx.coroutines.runBlocking { room.entryDao().byId("e1") }!!
            assertEquals("CNY", entry.currency)
            assertEquals(1_000_000L, entry.rateMicros)
            assertEquals("", entry.splitsJson)
            assertEquals("旧商户", entry.merchant)
            val account = kotlinx.coroutines.runBlocking { room.accountDao().allNow() }.single()
            assertEquals(1, if (account.includeInNetWorth) 1 else 0)
            assertEquals(false, account.hidden)
            assertEquals(0, account.statementDay)
            room.openHelper.readableDatabase.query("PRAGMA table_info(loan_payment)").use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertTrue(columns.contains("interestEntryId"))
            }
        } finally {
            room.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migration2To3PreservesRowsAndDefaultsNetWorthIncluded() {
        val (helper, db) = open("mig23") { database ->
            database.execSQL("CREATE TABLE account (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
        }
        try {
            db.execSQL("INSERT INTO account(id, name) VALUES('a', '现金')")
            MIGRATION_2_3.migrate(db)
            db.query("SELECT includeInNetWorth FROM account WHERE id='a'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            db.execSQL("INSERT INTO account(id, name, includeInNetWorth) VALUES('b', '旧卡', 0)")
            db.query("SELECT includeInNetWorth FROM account WHERE id='b'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun migration1To2KeepsRowsAndAddsUnknownTimeAsKnownByDefault() {
        val (helper, db) = open("mig12") { database ->
            database.execSQL("CREATE TABLE import_row (id TEXT NOT NULL PRIMARY KEY, batchId TEXT NOT NULL)")
        }
        try {
            db.execSQL("INSERT INTO import_row(id, batchId) VALUES('r1', 'b1')")
            MIGRATION_1_2.migrate(db)
            db.query("SELECT timeKnown, primaryAccountId, counterAccountId FROM import_row WHERE id='r1'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertNull(cursor.getString(1))
                assertNull(cursor.getString(2))
            }
        } finally {
            helper.close()
        }
    }
}
