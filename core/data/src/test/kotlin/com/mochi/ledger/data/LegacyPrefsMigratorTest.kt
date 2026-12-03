package com.mochi.ledger.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.core.datastore.MochiPreferencesDataSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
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
class LegacyPrefsMigratorTest {
    private lateinit var context: Context
    private lateinit var holder: MochiDatabaseHolder
    private lateinit var dataSource: MochiPreferencesDataSource

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(MochiDatabase.NAME)
        holder = MochiDatabaseHolder(context)
        dataSource = MochiPreferencesDataSource(context)
        LedgerRepository(holder.database).ensureSeed(1_000_000L)
    }

    @After
    fun tearDown() {
        holder.resetForTests()
        context.deleteDatabase(MochiDatabase.NAME)
    }

    @Test
    fun migratesLegacyStoresIntoRoomV7OnceAndMarksFlag() = runBlocking {
        val creditAccount = holder.database.accountDao().allNow().first { it.subtype == AccountType.CREDIT }

        context.getSharedPreferences("mochi_entry_templates", Context.MODE_PRIVATE).edit()
            .putString(
                "templates",
                JSONArray().put(
                    JSONObject()
                        .put("id", "tpl-1")
                        .put("name", "早饭")
                        .put("type", EntryType.EXPENSE)
                        .put("amountMinor", 1200L)
                        .put("categoryId", "cat-food-breakfast")
                        .put("merchant", "包子铺"),
                ).toString(),
            )
            .commit()

        ImportRuleStore.upsert(
            context = context,
            entryType = EntryType.EXPENSE,
            merchantPattern = "星巴克",
            itemPattern = "拿铁",
            categoryId = "cat-food-coffee",
        )
        MemoryStore.hideMerchant(context, "测试商户")
        MemoryStore.hideNote(context, "测试备注")
        CreditLimitStore.set(context, creditAccount.id, 500_000L)

        val migrator = LegacyPrefsMigrator(context, holder, dataSource)
        migrator.migrateIfNeeded(now = 2_000_000L)

        assertTrue(dataSource.legacyPrefsMigrated.first())
        val migratedTemplates = holder.database.entryTemplateDao().allNow()
        assertEquals(1, migratedTemplates.size)
        assertEquals("早饭", migratedTemplates.single().name)

        val migratedRules = holder.database.importRuleDao().allNow()
        assertEquals(1, migratedRules.size)
        assertEquals("星巴克", migratedRules.single().merchantPattern)

        assertEquals(listOf("测试商户"), holder.database.hiddenMemoryDao().valuesByKind("merchant"))
        assertEquals(listOf("测试备注"), holder.database.hiddenMemoryDao().valuesByKind("note"))
        assertEquals(500_000L, holder.database.accountDao().byId(creditAccount.id)!!.account.creditLimitMinor)

        // Second invocation is an idempotent no-op even if a new legacy entry appears
        MemoryStore.hideMerchant(context, "第二次不迁移商户")
        migrator.migrateIfNeeded(now = 3_000_000L)
        assertEquals(listOf("测试商户"), holder.database.hiddenMemoryDao().valuesByKind("merchant"))
    }
}
