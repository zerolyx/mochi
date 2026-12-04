package com.mochi.ledger.data.bill

import com.mochi.ledger.domain.Money
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal object BillTimeAndAmountParser {
    data class ResolvedAmount(
        val signedMinor: Long?,
        val displayText: String,
        val inferredDirection: String = "",
    )

    fun parseLooseSignedMinor(raw: String): Long? {
        val text = raw.trim()
        if (text.isBlank()) return null
        val hasParenNeg = text.startsWith("(") && text.endsWith(")")
        var cleaned = text
            .removePrefix("(").removeSuffix(")")
            .replace(Regex("""(?i)\b(?:RMB|CNY|USD|HKD|JPY|EUR|GBP|AUD|CAD)\b"""), "")
            .replace("$", "").replace("€", "").replace("£", "")
            .replace("+", "")
            .trim()
        val neg = hasParenNeg || cleaned.startsWith("-") || cleaned.startsWith("−") || cleaned.endsWith("-")
        if (cleaned.endsWith("-")) cleaned = cleaned.dropLast(1)
        val parsed = Money.parseToMinor(cleaned) ?: return null
        return if (neg) -kotlin.math.abs(parsed) else parsed
    }

    fun parseLoosePositiveMinor(raw: String): Long? =
        parseLooseSignedMinor(raw)?.let { kotlin.math.abs(it) }?.takeIf { it > 0L }

    fun resolveRowAmount(
        rawAmountCell: String,
        rawDebitCell: String,
        rawCreditCell: String,
    ): ResolvedAmount {
        val singleMinor = parseLooseSignedMinor(rawAmountCell)
        if (singleMinor != null && singleMinor != 0L) {
            return ResolvedAmount(singleMinor, rawAmountCell)
        }
        val debitMinor = parseLoosePositiveMinor(rawDebitCell)
        val creditMinor = parseLoosePositiveMinor(rawCreditCell)
        return when {
            debitMinor != null && (creditMinor == null || creditMinor == 0L) ->
                ResolvedAmount(-debitMinor, rawDebitCell, "支出")
            creditMinor != null && (debitMinor == null || debitMinor == 0L) ->
                ResolvedAmount(creditMinor, rawCreditCell, "收入")
            else -> ResolvedAmount(singleMinor, rawAmountCell.ifBlank { rawDebitCell.ifBlank { rawCreditCell } })
        }
    }

    fun combineDateAndTime(primaryTime: String, dateOnly: String, clockOnly: String): String {
        val p = primaryTime.trim()
        val hasDateAndClock = (p.contains("-") || p.contains("/") || p.contains("年")) && p.contains(":")
        if (hasDateAndClock) return p
        val hasSeparateParts = dateOnly.isNotBlank() && clockOnly.isNotBlank()
        val clockIsTimeOnly = !clockOnly.contains("-") && !clockOnly.contains("/")
        if (hasSeparateParts && clockIsTimeOnly) return "$dateOnly $clockOnly"
        return p.ifBlank { dateOnly }
    }

    fun parseTime(raw: String, zone: ZoneId): Pair<Long, Boolean>? {
        val text = raw.trim()
        if (text.isBlank()) return null
        if (text.matches(Regex("""\d{5}(\.\d+)?"""))) {
            return parseExcelSerialTime(text, zone)
        }
        if (text.matches(Regex("""\d{8}"""))) {
            val year = text.substring(0, 4).toIntOrNull() ?: return null
            val month = text.substring(4, 6).toIntOrNull() ?: return null
            val day = text.substring(6, 8).toIntOrNull() ?: return null
            return runCatching {
                LocalDate.of(year, month, day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli() to false
            }.getOrNull()
        }
        val normalized = text
            .replace("年", "-")
            .replace("月", "-")
            .replace("日", " ")
            .replace("/", "-")
            .replace(".", "-")
            .replace("T", " ")
            .trim()
        val hasTime = normalized.contains(":")
        val patterns = if (hasTime) {
            listOf("uuuu-M-d H:m:s", "uuuu-M-d H:m", "uuuu-M-d HH:mm:ss", "uuuu-M-d HH:mm")
        } else {
            listOf("uuuu-M-d", "uuuu-M-d HH:mm")
        }
        patterns.forEach { pattern ->
            runCatching {
                val formatter = DateTimeFormatter.ofPattern(pattern)
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT)
                val time = if (hasTime) {
                    LocalDateTime.parse(normalized, formatter)
                } else {
                    LocalDate.parse(normalized, formatter).atTime(12, 0)
                }
                return time.atZone(zone).toInstant().toEpochMilli() to hasTime
            }
        }
        return null
    }

    private fun parseExcelSerialTime(text: String, zone: ZoneId): Pair<Long, Boolean>? {
        val value = text.toDoubleOrNull() ?: return null
        if (value !in 20_000.0..80_000.0) return null
        val whole = value.toLong()
        val fraction = value - whole
        val date = LocalDate.of(1899, 12, 30).plusDays(whole)
        val seconds = (fraction * 86_400).toLong()
        val time = LocalTime.of((seconds / 3600).toInt(), ((seconds % 3600) / 60).toInt(), (seconds % 60).toInt())
        return date.atTime(time).atZone(zone).toInstant().toEpochMilli() to true
    }
}
