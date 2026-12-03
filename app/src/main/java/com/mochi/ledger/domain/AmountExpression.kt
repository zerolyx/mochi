package com.mochi.ledger.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 记账时的算式：12+8、100/4、3*12.5。内部用 BigDecimal，结果再转整数分。
 * 只支持 + - × ÷ 和括号，不执行任意表达式。
 */
object AmountExpression {
    fun evaluate(text: String): Long? {
        val parser = Parser(text.replace("×", "*").replace("÷", "/").replace("−", "-"))
        return runCatching {
            val value = parser.parseExpression()
            parser.skipSpaces()
            if (!parser.atEnd()) return null
            if (value < BigDecimal.ZERO) return null
            value.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
        }.getOrNull()
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun atEnd(): Boolean = pos >= src.length

        fun skipSpaces() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseExpression(): BigDecimal {
            var value = parseTerm()
            while (true) {
                skipSpaces()
                if (atEnd()) break
                when (src[pos]) {
                    '+' -> { pos++; value = value.add(parseTerm()) }
                    '-' -> { pos++; value = value.subtract(parseTerm()) }
                    else -> break
                }
            }
            return value
        }

        private fun parseTerm(): BigDecimal {
            var value = parseFactor()
            while (true) {
                skipSpaces()
                if (atEnd()) break
                when (src[pos]) {
                    '*' -> { pos++; value = value.multiply(parseFactor()) }
                    '/' -> {
                        pos++
                        val divisor = parseFactor()
                        if (divisor.compareTo(BigDecimal.ZERO) == 0) error("除以 0")
                        value = value.divide(divisor, 6, RoundingMode.HALF_UP)
                    }
                    else -> break
                }
            }
            return value
        }

        private fun parseFactor(): BigDecimal {
            skipSpaces()
            if (pos < src.length && src[pos] == '(') {
                pos++
                val value = parseExpression()
                skipSpaces()
                require(pos < src.length && src[pos] == ')') { "括号没闭合" }
                pos++
                return value
            }
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            require(start != pos) { "缺少数字" }
            return BigDecimal(src.substring(start, pos))
        }
    }
}
