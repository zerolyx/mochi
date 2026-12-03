package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class QuickEntryParserTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = LocalDate.of(2026, 10, 31).atTime(19, 30).atZone(zone).toInstant().toEpochMilli()

    private val categories = listOf(
        CategoryEntity("cat-food", null, "expense", "餐饮美食", "food", 0, false, 0),
        CategoryEntity("cat-food-lunch", "cat-food", "expense", "午餐", null, 0, false, 0),
        CategoryEntity("cat-food-dinner", "cat-food", "expense", "晚餐", null, 1, false, 0),
        CategoryEntity("cat-food-night", "cat-food", "expense", "夜宵", null, 2, false, 0),
        CategoryEntity("cat-food-drink", "cat-food", "expense", "饮品", null, 3, false, 0),
        CategoryEntity("cat-transport", null, "expense", "出行交通", "transport", 1, false, 0),
        CategoryEntity("cat-transport-subway", "cat-transport", "expense", "地铁", null, 0, false, 0),
        CategoryEntity("cat-salary", null, "income", "工资收入", "salary", 0, false, 0),
        CategoryEntity("cat-salary-base", "cat-salary", "income", "工资", null, 0, false, 0),
    )
    private val accounts = listOf(
        AccountEntity("a-wechat", "微信零钱", AccountType.ASSET, AccountType.WALLET, openingDate = 0, createdAt = 0),
        AccountEntity("a-bank", "银行卡", AccountType.ASSET, AccountType.BANK, openingDate = 0, createdAt = 0),
        AccountEntity("a-cash", "现金", AccountType.ASSET, AccountType.CASH, openingDate = 0, createdAt = 0),
    )

    private fun parse(text: String) = QuickEntryParser.parse(text, accounts, categories, now, zone)

    @Test
    fun chineseSentenceParsesAmountCategoryAndAccount() {
        val draft = parse("午餐 18 元，微信支付")
        assertEquals(EntryType.EXPENSE, draft.type)
        assertEquals(1800L, draft.amountMinor)
        assertEquals("cat-food-lunch", draft.categoryId)
        assertEquals("a-wechat", draft.accountId)
        assertEquals("午餐", draft.merchant)
        assertEquals(LocalDate.of(2026, 10, 31), draft.dateIn(zone))
    }

    @Test
    fun yesterdayNoonMealProducesCompleteDraft() {
        val draft = parse("昨天中午吃饭花了20块钱。")
        assertEquals(2000L, draft.amountMinor)
        assertEquals("cat-food-lunch", draft.categoryId)
        assertEquals(LocalDate.of(2026, 10, 30), draft.dateIn(zone))
        assertEquals(java.time.LocalTime.of(12, 0), Instant.ofEpochMilli(draft.occurredAt).atZone(zone).toLocalTime())
        assertEquals("午餐", draft.merchant)
        assertNull(draft.accountId)
    }

    @Test
    fun yesterdayAndDinnerAliasAreUnderstood() {
        val draft = parse("昨天晚饭花了35")
        assertEquals(3500L, draft.amountMinor)
        assertEquals("cat-food-dinner", draft.categoryId)
        assertEquals(LocalDate.of(2026, 10, 30), draft.dateIn(zone))
    }

    @Test
    fun incomeKeywordSwitchesTypeAndSalaryCategory() {
        val draft = parse("工资 2500 银行卡")
        assertEquals(EntryType.INCOME, draft.type)
        assertEquals(250000L, draft.amountMinor)
        assertEquals("cat-salary-base", draft.categoryId)
        assertEquals("a-bank", draft.accountId)
    }

    @Test
    fun specialTypesArePreserved() {
        assertEquals(EntryType.REFUND, parse("退款 30").type)
        assertEquals(EntryType.TRANSFER, parse("转账 500").type)
        assertEquals(EntryType.REIMBURSEMENT, parse("报销 80").type)
    }

    @Test
    fun missingAmountKeepsRawTextAndExplains() {
        val draft = parse("今天买了一杯咖啡")
        assertNull(draft.amountMinor)
        assertTrue(draft.hints.any { it.contains("金额") })
        assertEquals("今天买了一杯咖啡", draft.raw)
    }

    @Test
    fun drinkAliasUsesChildCategory() {
        val draft = parse("咖啡 22 支付宝")
        assertEquals("cat-food-drink", draft.categoryId)
        assertEquals(2200L, draft.amountMinor)
    }

    @Test
    fun dayOnlyDateResolvesToPastMonthWhenDayIsInFuture() {
        val draft = parse("5号午餐18元")
        assertEquals(LocalDate.of(2026, 10, 5), draft.dateIn(zone))
        assertEquals(1800L, draft.amountMinor)

        val november = LocalDate.of(2026, 11, 3).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val backward = QuickEntryParser.parse("5号午餐18元", accounts, categories, november, zone)
        assertEquals(LocalDate.of(2026, 10, 5), backward.dateIn(zone))
    }

    @Test
    fun monthDayInFutureUsesPreviousYear() {
        val draft = parse("12月31日 聚餐 100元")
        assertEquals(LocalDate.of(2025, 12, 31), draft.dateIn(zone))
    }

    @Test
    fun invalidDateKeepsTodayAndExplains() {
        val draft = parse("2月30日午餐18元")
        assertEquals(LocalDate.of(2026, 10, 31), draft.dateIn(zone))
        assertTrue(draft.hints.any { it.contains("日期") })
    }

    @Test
    fun missingPlatformAccountDoesNotFallBackToAnotherWallet() {
        val onlyAlipay = listOf(
            AccountEntity("a-alipay", "支付宝钱包", AccountType.ASSET, AccountType.WALLET, openingDate = 0, createdAt = 0),
        )
        val draft = QuickEntryParser.parse("微信午餐18元", onlyAlipay, categories, now, zone)
        assertNull(draft.accountId)
        assertTrue(draft.hints.any { it.contains("微信") })
    }

    @Test
    fun ambiguousPlatformAccountsAskForConfirmation() {
        val twoWechat = listOf(
            AccountEntity("a-wechat-1", "微信零钱", AccountType.ASSET, AccountType.WALLET, openingDate = 0, createdAt = 0),
            AccountEntity("a-wechat-2", "微信钱包", AccountType.ASSET, AccountType.WALLET, openingDate = 0, createdAt = 0),
        )
        val draft = QuickEntryParser.parse("微信午餐18元", twoWechat, categories, now, zone)
        assertNull(draft.accountId)
        assertTrue(draft.hints.any { it.contains("可能匹配") })
    }

    @Test
    fun amountWithCurrencyMarkWinsOverEarlierCount() {
        val draft = parse("2杯咖啡25元")
        assertEquals(2500L, draft.amountMinor)
        assertTrue(draft.hints.any { it.contains("25") })
    }

    @Test
    fun decimalAmountWinsOverPlainCount() {
        assertEquals(1550L, parse("买了2个 15.5").amountMinor)
    }

    @Test
    fun amountFallsBackToLargestNumber() {
        assertEquals(30000L, parse("3 件 300").amountMinor)
    }

    @Test
    fun timeKnownOnlyWhenTextCarriesAnExplicitTime() {
        assertFalse(parse("午餐 18 元").timeKnown)
        assertTrue(parse("午餐 18 元 12:30").timeKnown)
        assertTrue(parse("昨天晚上8点 晚餐 35").timeKnown)
    }

    @Test
    fun refundDraftRemindsToPickOriginalExpense() {
        val draft = parse("退款 30")
        assertEquals(EntryType.REFUND, draft.type)
        assertTrue(draft.hints.any { it.contains("原支出") })
    }

    private fun QuickDraft.dateIn(zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate()
}
