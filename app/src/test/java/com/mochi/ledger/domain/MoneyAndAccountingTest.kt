package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MoneyAndAccountingTest {
    @Before
    fun resetDisplay() {
        DisplayStyle.showDecimals = true
        DisplayStyle.isoDates = false
        DisplayStyle.maskAmounts = false
    }

    @Test
    fun moneyIsStoredAsIntegerFen() {
        assertEquals(1800L, Money.parseToMinor("18"))
        assertEquals(1850L, Money.parseToMinor("18.5"))
        assertEquals(1855L, Money.parseToMinor("18.55"))
        assertEquals(123456L, Money.parseToMinor("¥1,234.56"))
        assertEquals(123456L, Money.parseToMinor("1234.56元"))
        assertEquals(0L, Money.parseToMinor("0"))
        assertNull(Money.parseToMinor("abc"))
        assertNull(Money.parseToMinor("18.555"))
        assertNull(Money.parsePositiveMinor("0"))
    }

    @Test
    fun formattingKeepsSignAndSymbol() {
        assertEquals("¥1,234.56", Money.formatMinor(123456))
        assertEquals("−¥18.00", Money.formatForType(EntryType.EXPENSE, 1800))
        assertEquals("+¥18.00", Money.formatForType(EntryType.INCOME, 1800))
        assertEquals("↔¥18.00", Money.formatForType(EntryType.TRANSFER, 1800))
        assertEquals("1.2万", Money.compact(12_000_00))
        DisplayStyle.showDecimals = false
        assertEquals("¥1,235", Money.formatMinor(123456))
        assertEquals("18.00", Money.inputText(1800))
    }

    @Test
    fun maskHidesEveryDisplayVariantButNotInputText() {
        DisplayStyle.maskAmounts = true
        try {
            assertEquals("¥•••", Money.formatMinor(12345))
            assertEquals("•••", Money.formatMinor(12345, withSymbol = false))
            assertEquals("•••", Money.compact(1_200_000))
            assertEquals("−¥•••", Money.formatForType(EntryType.EXPENSE, 12345))
            assertEquals("123.45", Money.inputText(12345))
        } finally {
            DisplayStyle.maskAmounts = false
        }
    }

    @Test
    fun expressionUsesDecimalAndRejectsDivisionByZero() {
        assertEquals(2000L, AmountExpression.evaluate("12+8"))
        assertEquals(2500L, AmountExpression.evaluate("100/4"))
        assertEquals(3000L, AmountExpression.evaluate("(10+20)*1"))
        assertNull(AmountExpression.evaluate("10/0"))
        assertNull(AmountExpression.evaluate("abc"))
    }

    @Test
    fun accountDeltaRespectsAssetAndLiability() {
        assertEquals(-100L, AccountMath.delta(AccountType.ASSET, "out", 100))
        assertEquals(100L, AccountMath.delta(AccountType.ASSET, "in", 100))
        assertEquals(100L, AccountMath.delta(AccountType.LIABILITY, "out", 100))
        assertEquals(-100L, AccountMath.delta(AccountType.LIABILITY, "in", 100))
        assertEquals(900L, AccountMath.netWorth(1000, 100))
    }

    @Test
    fun expenseFromCreditCardIncreasesDebtAndCountsExpense() {
        val card = account("card", "信用卡", AccountType.LIABILITY, AccountType.CREDIT)
        val draft = NewEntry(
            ledgerId = "l1",
            type = EntryType.EXPENSE,
            amountMinor = 2000,
            primaryAccountId = card.id,
            occurredAt = 1,
        )
        val plans = AccountingRules.movements(draft, card, null, true)
        assertEquals(1, plans.size)
        assertEquals(2000L, plans.first().deltaMinor)
        assertEquals("entry", plans.first().kind)
    }

    @Test
    fun transferMovesBothSidesAndRejectsSameAccount() {
        val wallet = account("wallet", "微信", AccountType.ASSET, AccountType.WALLET)
        val card = account("card", "信用卡", AccountType.LIABILITY, AccountType.CREDIT)
        val draft = NewEntry(
            ledgerId = "l1",
            type = EntryType.TRANSFER,
            amountMinor = 5000,
            primaryAccountId = wallet.id,
            counterAccountId = card.id,
            occurredAt = 1,
        )
        AccountingRules.validate(draft, wallet, card)
        val plans = AccountingRules.movements(draft, wallet, card, true)
        assertEquals(2, plans.size)
        assertEquals(-5000L, plans[0].deltaMinor)
        assertEquals(-5000L, plans[1].deltaMinor)
        // 资产 -5000、负债 -5000：净资产不变，但两条 delta 相加不是 0。
        assertEquals(-10000L, plans.sumOf { it.deltaMinor })

        val same = draft.copy(counterAccountId = wallet.id)
        assertTrue(runCatching { AccountingRules.validate(same, wallet, wallet) }.isFailure)
    }

    @Test
    fun importNeverWritesMovements() {
        val wallet = account("wallet", "微信", AccountType.ASSET, AccountType.WALLET)
        val draft = NewEntry(
            ledgerId = "l1",
            type = EntryType.EXPENSE,
            amountMinor = 1800,
            primaryAccountId = wallet.id,
            occurredAt = 1,
            source = "import",
            affectsAssets = false,
        )
        assertTrue(AccountingRules.movements(draft, wallet, null, false).isEmpty())
    }

    @Test
    fun simpleCalculatorExpressionEvaluatesAndGuardsInvalid() {
        assertEquals("20.00", com.mochi.ledger.feature.entry.evaluateSimpleAmountExpression("12+8"))
        assertEquals("64.50", com.mochi.ledger.feature.entry.evaluateSimpleAmountExpression("100-35.5"))
        assertEquals("17.00", com.mochi.ledger.feature.entry.evaluateSimpleAmountExpression("12.5+7.5−3"))
        assertNull(com.mochi.ledger.feature.entry.evaluateSimpleAmountExpression("5-10"))
        assertNull(com.mochi.ledger.feature.entry.evaluateSimpleAmountExpression(""))
        assertNull(com.mochi.ledger.feature.entry.evaluateSimpleAmountExpression("12+"))
    }

    private fun account(id: String, name: String, type: String, subtype: String) = AccountEntity(
        id = id,
        name = name,
        type = type,
        subtype = subtype,
        openingDate = 0,
        createdAt = 0,
    )
}
