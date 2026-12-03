package com.mochi.ledger.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EntryTemplateStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("mochi_entry_templates", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun templatesRoundTripAndReplaceByName() {
        val lunch = EntryTemplateStore.newTemplate(
            name = "工作日午餐",
            type = EntryType.EXPENSE,
            amountMinor = 1800,
            categoryId = "cat-food-lunch",
            accountId = "acc-wallet",
            merchant = "楼下小馆",
            note = "午饭",
        )
        EntryTemplateStore.add(context, lunch)
        val replaced = EntryTemplateStore.add(
            context,
            lunch.copy(id = "second", amountMinor = 2000),
        )
        assertEquals(null, replaced.error)
        assertEquals(1, replaced.templates.size)

        val loaded = EntryTemplateStore.load(context)
        assertEquals(1, loaded.size)
        assertEquals(2000L, loaded.single().amountMinor)
        assertEquals("cat-food-lunch", loaded.single().categoryId)

        val removed = EntryTemplateStore.remove(context, loaded.single().id)
        assertEquals(null, removed.error)
        assertTrue(EntryTemplateStore.load(context).isEmpty())
    }

    @Test
    fun addingTwentyFiveTemplatesKeepsEveryTemplate() {
        repeat(25) { index ->
            val mutation = EntryTemplateStore.add(
                context,
                EntryTemplateStore.newTemplate(
                    name = "模板 $index",
                    type = EntryType.EXPENSE,
                    amountMinor = 100L + index,
                    categoryId = null,
                    accountId = null,
                    merchant = "",
                    note = "",
                ),
            )
            assertEquals(null, mutation.error)
        }
        val loaded = EntryTemplateStore.load(context)
        assertEquals(25, loaded.size)
        assertTrue(loaded.any { it.name == "模板 0" })
        assertTrue(loaded.any { it.name == "模板 24" })
    }

    @Test
    fun exceedingStorageBoundaryReportsErrorAndKeepsExistingTemplates() {
        repeat(EntryTemplateStore.MAX) { index ->
            EntryTemplateStore.add(
                context,
                EntryTemplateStore.newTemplate(
                    name = "满 $index",
                    type = EntryType.EXPENSE,
                    amountMinor = 100,
                    categoryId = null,
                    accountId = null,
                    merchant = "",
                    note = "",
                ),
            )
        }
        assertEquals(EntryTemplateStore.MAX, EntryTemplateStore.load(context).size)

        val overflow = EntryTemplateStore.add(
            context,
            EntryTemplateStore.newTemplate(
                name = "第 ${EntryTemplateStore.MAX + 1} 个",
                type = EntryType.EXPENSE,
                amountMinor = 100,
                categoryId = null,
                accountId = null,
                merchant = "",
                note = "",
            ),
        )
        assertTrue(overflow.error?.contains("最多") == true)
        assertEquals(EntryTemplateStore.MAX, EntryTemplateStore.load(context).size)
        assertTrue(EntryTemplateStore.load(context).none { it.name == "第 ${EntryTemplateStore.MAX + 1} 个" })
    }
}
