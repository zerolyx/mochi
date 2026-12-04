package com.mochi.ledger.feature.entry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EntryExpressionTest {
    @Test
    fun evaluateSimpleAmountExpressionHandlesArithmeticAndInvalidInput() {
        assertEquals("20.00", evaluateSimpleAmountExpression("12+8"))
        assertEquals("64.50", evaluateSimpleAmountExpression("100-35.5"))
        assertEquals("17.00", evaluateSimpleAmountExpression("12.5+7.5−3"))
        assertNull(evaluateSimpleAmountExpression("5-10"))
        assertNull(evaluateSimpleAmountExpression(""))
        assertNull(evaluateSimpleAmountExpression("12+"))
    }

    @Test
    fun keypadHelpersAppendDigitsDotsAndOperatorsSafely() {
        var text = ""
        text = appendAmount(text, '1')
        text = appendAmount(text, '2')
        text = appendDecimalDot(text)
        text = appendAmount(text, '5')
        text = appendAmountOperator(text, '+')
        text = appendAmount(text, '3')
        assertEquals("12.5+3", text)
        assertEquals("12.5+3-", appendAmountOperator(text, '-'))
    }
}
