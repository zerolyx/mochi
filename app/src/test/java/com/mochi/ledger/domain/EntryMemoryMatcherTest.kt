package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryMemoryMatcherTest {
    private val now = 1_760_000_000_000L

    private val categories = listOf(
        CategoryEntity("cat-food", null, "expense", "餐饮美食", "bowl", 0, false, now),
        CategoryEntity("cat-food-breakfast", "cat-food", "expense", "早餐", "breakfast", 0, false, now),
        CategoryEntity("cat-food-lunch", "cat-food", "expense", "午餐", "bento", 1, false, now),
        CategoryEntity("cat-food-drink", "cat-food", "expense", "饮品", "drink", 3, false, now),
        CategoryEntity("cat-salary", null, "income", "工资收入", "banknote", 0, false, now),
        CategoryEntity("cat-salary-base", "cat-salary", "income", "工资", "banknote", 0, false, now),
    )

    private val accounts = listOf(
        AccountEntity("acc-cash", "现金", AccountType.ASSET, AccountType.CASH, 0, now, sortOrder = 0, createdAt = now),
        AccountEntity("acc-wx", "微信零钱", AccountType.ASSET, AccountType.WALLET, 0, now, sortOrder = 1, createdAt = now),
        AccountEntity("acc-bank", "银行卡", AccountType.ASSET, AccountType.BANK, 0, now, sortOrder = 2, createdAt = now),
        AccountEntity("acc-old", "旧卡", AccountType.ASSET, AccountType.BANK, 0, now, archived = true, sortOrder = 3, createdAt = now),
    )

    private fun entry(
        id: String,
        type: String = EntryType.EXPENSE,
        amountMinor: Long = 1000L,
        categoryId: String? = "cat-food-breakfast",
        accountId: String? = "acc-wx",
        merchant: String = "",
        note: String = "",
        occurredAt: Long = now,
    ) = EntryEntity(
        id = id,
        ledgerId = "l1",
        type = type,
        amountMinor = amountMinor,
        categoryId = categoryId,
        primaryAccountId = accountId,
        occurredAt = occurredAt,
        merchant = merchant,
        note = note,
        createdAt = occurredAt,
        updatedAt = occurredAt,
    )

    @Test
    fun blankQueryReturnsDeduplicatedRecentCandidatesWithoutAutoMatch() {
        val history = listOf(
            entry("e1", amountMinor = 1800, categoryId = "cat-food-lunch", merchant = "楼下小馆", occurredAt = now - 1000),
            entry("e2", amountMinor = 1800, categoryId = "cat-food-lunch", merchant = "楼下小馆", occurredAt = now - 2000),
            entry(
                "e3",
                amountMinor = 3200,
                categoryId = "cat-food-drink",
                merchant = "星巴克",
                accountId = "acc-bank",
                occurredAt = now - 3000,
            ),
            entry(
                "e4",
                type = EntryType.INCOME,
                amountMinor = 500000,
                categoryId = "cat-salary-base",
                merchant = "发薪",
                occurredAt = now - 500,
            ),
        )

        val result = EntryMemoryMatcher.match("", EntryType.EXPENSE, history, categories, accounts)

        assertNull(result.autoMatch)
        assertEquals(2, result.candidates.size)
        assertEquals("楼下小馆", result.candidates[0].title)
        assertEquals("星巴克", result.candidates[1].title)
        assertEquals("acc-bank", result.candidates[1].accountId)
    }

    @Test
    fun typingBreakfastMatchesHistoryCategoryAccountAndAmount() {
        val history = listOf(
            entry(
                "e1",
                amountMinor = 950,
                categoryId = "cat-food-breakfast",
                accountId = "acc-wx",
                merchant = "包子铺",
                note = "早餐",
                occurredAt = now - 5000,
            ),
            entry(
                "e2",
                amountMinor = 2500,
                categoryId = "cat-food-lunch",
                accountId = "acc-cash",
                merchant = "沙县小吃",
                occurredAt = now - 1000,
            ),
        )

        val result = EntryMemoryMatcher.match("早餐", EntryType.EXPENSE, history, categories, accounts)

        assertNotNull(result.autoMatch)
        assertTrue(result.autoMatch!!.fromHistory)
        assertEquals("cat-food-breakfast", result.autoMatch!!.categoryId)
        assertEquals("acc-wx", result.autoMatch!!.accountId)
        assertEquals(950L, result.autoMatch!!.suggestedAmountMinor)
        assertEquals("包子铺", result.candidates.first().title)
    }

    @Test
    fun merchantSubstringRanksExactOrPrefixMatchesHighestAndIgnoresArchivedAccounts() {
        val history = listOf(
            entry(
                "e1",
                amountMinor = 3500,
                categoryId = "cat-food-drink",
                accountId = "acc-old",
                merchant = "星巴克咖啡",
                occurredAt = now - 1000,
            ),
            entry(
                "e2",
                amountMinor = 1200,
                categoryId = "cat-food-lunch",
                accountId = "acc-wx",
                merchant = "食堂",
                note = "加了一个鸡蛋",
                occurredAt = now - 500,
            ),
        )

        val result = EntryMemoryMatcher.match("星巴", EntryType.EXPENSE, history, categories, accounts)

        assertEquals(1, result.candidates.size)
        assertEquals("星巴克咖啡", result.candidates.first().title)
        assertNotNull(result.autoMatch)
        assertEquals("cat-food-drink", result.autoMatch!!.categoryId)
        assertNull(result.autoMatch!!.accountId)
    }

    @Test
    fun zeroHistoryAliasAutoMatchesSubcategory() {
        val resultBreakfast = EntryMemoryMatcher.match("早饭", EntryType.EXPENSE, emptyList(), categories, accounts)
        assertNotNull(resultBreakfast.autoMatch)
        assertFalse(resultBreakfast.autoMatch!!.fromHistory)
        assertEquals("cat-food-breakfast", resultBreakfast.autoMatch!!.categoryId)
        assertNull(resultBreakfast.autoMatch!!.accountId)

        val resultMilkTea = EntryMemoryMatcher.match("奶茶", EntryType.EXPENSE, emptyList(), categories, accounts)
        assertNotNull(resultMilkTea.autoMatch)
        assertEquals("cat-food-drink", resultMilkTea.autoMatch!!.categoryId)
    }
}
