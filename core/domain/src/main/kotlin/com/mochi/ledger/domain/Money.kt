package com.mochi.ledger.domain

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * 金额唯一事实：整数分（Long）。任何读写数据库、求和、比较都必须走这里，
 * 显示层才把分换成元。禁止用 Double/Float 累加钱。
 */
object Money {
    private val symbols = DecimalFormatSymbols(Locale.CHINA)

    /** 解析用户输入或账单原文里的金额；失败返回 null，绝不猜一个 0。 */
    fun parseToMinor(raw: String?): Long? {
        if (raw == null) return null
        var text = raw.trim()
            .replace("¥", "")
            .replace("￥", "")
            .replace("元", "")
            .replace(",", "")
            .replace("，", "")
            .replace(" ", "")
        if (text.isEmpty()) return null
        val negative = text.startsWith("-") || text.startsWith("−")
        if (negative) text = text.substring(1)
        if (text.isEmpty()) return null
        return runCatching {
            val value = BigDecimal(text)
            if (value.scale() > 2 && value.stripTrailingZeros().scale() > 2) return null
            val minor = value.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
            if (negative) -minor else minor
        }.getOrNull()
    }

    /** 账单/表单里的正数金额；<=0 返回 null，由调用方给出明确错误。 */
    fun parsePositiveMinor(raw: String?): Long? = parseToMinor(raw)?.takeIf { it > 0 }

    fun formatMinor(
        minor: Long,
        withSymbol: Boolean = true,
        showDecimals: Boolean = DisplayStyle.showDecimals,
        mask: Boolean = true,
    ): String {
        if (DisplayStyle.maskAmounts && mask) return if (withSymbol) "¥•••" else "•••"
        val value = BigDecimal(minor).movePointLeft(2)
        val pattern = if (showDecimals) "#,##0.00" else "#,##0"
        val format = DecimalFormat(pattern, symbols).apply {
            // DecimalFormat 默认 HALF_EVEN（¥12.50 显示成 ¥12）；账目一律四舍五入。
            roundingMode = RoundingMode.HALF_UP
        }
        val text = format.format(value.abs())
        val sign = if (minor < 0) "−" else ""
        val prefix = if (withSymbol) "¥" else ""
        return "$sign$prefix$text"
    }

    fun formatYuan(minor: Long): String = formatMinor(minor)

    /** 正负语义由交易类型决定；金额本身不带方向时不要瞎加符号。 */
    fun formatForType(type: String, minor: Long): String {
        val abs = formatMinor(kotlin.math.abs(minor))
        return when (type) {
            "expense" -> "−$abs"
            "income" -> "+$abs"
            "refund" -> "+$abs"
            "reimbursement" -> "+$abs"
            "transfer" -> "↔$abs"
            "loan_out" -> "−$abs"
            "loan_in" -> "+$abs"
            else -> abs
        }
    }

    fun compact(minor: Long): String {
        if (DisplayStyle.maskAmounts) return "•••"
        val abs = kotlin.math.abs(minor)
        val sign = if (minor < 0) "−" else ""
        // abs 的单位是「分」：1 万元 = 1,000,000 分。
        return when {
            abs >= 10_000_000_000L -> compactScaled(abs, 10_000_000_000L, 2, "亿", sign)
            abs >= 1_000_000L -> compactScaled(abs, 1_000_000L, 1, "万", sign)
            abs >= 100_000L -> compactScaled(abs, 100_000L, 1, "k", sign)
            else -> sign + BigDecimal(abs).movePointLeft(2).setScale(0, RoundingMode.HALF_UP).toPlainString()
        }
    }

    private fun compactScaled(
        abs: Long,
        divisor: Long,
        scale: Int,
        suffix: String,
        sign: String,
    ): String {
        val number = BigDecimal(abs)
            .divide(BigDecimal(divisor), scale, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        return sign + number + suffix
    }

    /** 输入框显示：不带千分位，方便继续敲数字。 */
    fun inputText(minor: Long): String =
        BigDecimal(minor).movePointLeft(2).setScale(2, RoundingMode.HALF_UP).toPlainString()
}

/** 只影响显示，不改变数据库里的整数分。 */
object DisplayStyle {
    // 作为 Compose snapshot 状态，设置变更会让当前页面金额/日期显示立即重组。
    var showDecimals by mutableStateOf(true)
    var isoDates by mutableStateOf(false)

    /** 公共场景金额遮罩；只影响显示，不改变数据库与输入。 */
    var maskAmounts by mutableStateOf(false)
}
