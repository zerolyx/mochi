package com.mochi.ledger.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode

/** 一单多分类的子项。金额是原单内部拆分，合计必须等于原单金额。 */
data class EntrySplit(
    val categoryId: String?,
    val amountMinor: Long,
)

/** 多账户付款分配。合计必须等于原单金额。 */
data class EntryPayment(
    val accountId: String,
    val amountMinor: Long,
)

object EntryMeta {
    fun splits(json: String): List<EntrySplit> = runCatching {
        if (json.isBlank()) return emptyList()
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { index ->
            val node = array.optJSONObject(index) ?: return@mapNotNull null
            val id = node.optString("categoryId").takeIf { it.isNotBlank() }
            val amount = node.optLong("amountMinor")
            if (amount <= 0) null else EntrySplit(id, amount)
        }
    }.getOrDefault(emptyList())

    fun encodeSplits(splits: List<EntrySplit>): String {
        if (splits.isEmpty()) return ""
        val array = JSONArray()
        splits.forEach { split ->
            array.put(
                JSONObject()
                    .put("categoryId", split.categoryId ?: "")
                    .put("amountMinor", split.amountMinor),
            )
        }
        return array.toString()
    }

    fun payments(json: String): List<EntryPayment> = runCatching {
        if (json.isBlank()) return emptyList()
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { index ->
            val node = array.optJSONObject(index) ?: return@mapNotNull null
            val id = node.optString("accountId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val amount = node.optLong("amountMinor")
            if (amount <= 0) null else EntryPayment(id, amount)
        }
    }.getOrDefault(emptyList())

    fun encodePayments(payments: List<EntryPayment>): String {
        if (payments.isEmpty()) return ""
        val array = JSONArray()
        payments.forEach { payment ->
            array.put(JSONObject().put("accountId", payment.accountId).put("amountMinor", payment.amountMinor))
        }
        return array.toString()
    }

    fun attachmentIds(json: String): List<String> = runCatching {
        if (json.isBlank()) return emptyList()
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { id -> id.isNotBlank() } }
    }.getOrDefault(emptyList())

    fun encodeAttachmentIds(ids: List<String>): String {
        if (ids.isEmpty()) return ""
        val array = JSONArray()
        ids.forEach { array.put(it) }
        return array.toString()
    }

    fun validateSplits(totalMinor: Long, splits: List<EntrySplit>) {
        if (splits.isEmpty()) return
        require(splits.all { it.amountMinor > 0 }) { "拆分子项金额必须大于 0" }
        require(splits.sumOf { it.amountMinor } == totalMinor) {
            "拆分子项合计必须等于原单金额"
        }
    }

    fun validatePayments(totalMinor: Long, payments: List<EntryPayment>) {
        if (payments.isEmpty()) return
        require(payments.all { it.amountMinor > 0 }) { "付款分配金额必须大于 0" }
        require(payments.map { it.accountId }.distinct().size == payments.size) { "同一账户不能重复分配" }
        require(payments.sumOf { it.amountMinor } == totalMinor) {
            "付款分配合计必须等于原单金额"
        }
    }

    /** 退款按原付款比例回到对应账户；尾差给最后一个账户。 */
    fun scalePayments(json: String, refundMinor: Long): String {
        val payments = payments(json)
        if (payments.isEmpty() || refundMinor <= 0) return ""
        val total = payments.sumOf { it.amountMinor }
        if (total <= 0) return ""
        val scaled = payments.map { payment ->
            BigDecimal(payment.amountMinor).multiply(BigDecimal(refundMinor))
                .divide(BigDecimal(total), 0, RoundingMode.DOWN)
                .toLong()
        }.toMutableList()
        var remainder = refundMinor - scaled.sum()
        var index = scaled.lastIndex
        while (remainder > 0 && index >= 0) {
            scaled[index] += 1
            remainder--
            index--
        }
        return encodePayments(payments.mapIndexed { i, p -> p.copy(amountMinor = scaled[i]) })
    }

    /** 分类统计使用：有拆分按拆分，否则按整单分类。 */
    fun categoryShares(entry: EntryEntity): List<Pair<String?, Long>> {
        val splits = splits(entry.splitsJson)
        return if (splits.isEmpty()) {
            listOf(entry.categoryId to entry.amountMinor)
        } else {
            splits.map { it.categoryId to it.amountMinor }
        }
    }
}

/** 原币与本币换算。amountMinor 始终是 CNY 分；原币按自己的最小单位保存。 */
object CurrencyUnits {
    data class Unit(val code: String, val symbol: String, val decimals: Int, val label: String)

    val units = listOf(
        Unit("CNY", "¥", 2, "人民币"),
        Unit("USD", "$", 2, "美元"),
        Unit("EUR", "€", 2, "欧元"),
        Unit("JPY", "¥", 0, "日元"),
        Unit("HKD", "HK$", 2, "港币"),
        Unit("GBP", "£", 2, "英镑"),
    )

    fun of(code: String): Unit = units.firstOrNull { it.code == code } ?: units.first()

    fun baseMinor(originalMinor: Long, rateMicros: Long): Long =
        BigDecimal(originalMinor)
            .multiply(BigDecimal(rateMicros))
            .divide(BigDecimal(1_000_000), 0, RoundingMode.HALF_UP)
            .longValueExact()

    fun originalText(originalMinor: Long, code: String): String {
        val unit = of(code)
        val value = BigDecimal(originalMinor).movePointLeft(unit.decimals).setScale(unit.decimals, RoundingMode.HALF_UP)
        return "${unit.symbol}${value.toPlainString()}"
    }

    /** 手动输入的原币金额 -> 最小单位；精度必须符合币种。 */
    fun parseOriginal(raw: String?, code: String): Long? {
        if (raw.isNullOrBlank()) return null
        val unit = of(code)
        return runCatching {
            val value = BigDecimal(raw.trim())
            if (value.scale() > unit.decimals && value.stripTrailingZeros().scale() > unit.decimals) return null
            value.setScale(unit.decimals, RoundingMode.HALF_UP).movePointRight(unit.decimals).longValueExact()
        }.getOrNull()
    }
}
