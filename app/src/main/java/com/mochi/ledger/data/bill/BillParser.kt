package com.mochi.ledger.data.bill

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportCategoryRule
import com.mochi.ledger.domain.Money
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ParsedBillRow(
    val rowIndex: Int,
    val rawLine: String,
    val rawCells: String,
    val rawDirection: String,
    val rawAmount: String,
    val rawTransactionId: String,
    /** 账单平台原始状态，如“已退款/退款处理中”。 */
    val rawStatus: String = "",
    val type: String,
    val amountMinor: Long?,
    val occurredAt: Long?,
    val timeKnown: Boolean,
    val merchant: String,
    val note: String,
    val categoryId: String?,
    val suggestedCategoryName: String,
    val accountName: String,
    val externalKey: String?,
    val message: String,
    /** 同一文件内交易号重复；Planner 必须据此标记 DUPLICATE。 */
    val duplicateInFile: Boolean = false,
    /** 账单原始交易类型，如“商户消费/转账/零钱提现/美团平台商户-退款”。 */
    val rawType: String = "",
    val rawMerchantOrderId: String = "",
    /** 备注或手续费列里提取的提现/转账手续费（分）。 */
    val feeMinor: Long = 0L,
    /** 第三方记账软件导出的原始一级/二级分类及转入账户。 */
    val rawCategory: String = "",
    val rawSubCategory: String = "",
    val counterAccountName: String = "",
)

data class ParsedBillFile(
    val sourcePlatform: String,
    val headerRowIndex: Int,
    val totalRows: Int,
    val summaryRows: Int,
    val rows: List<ParsedBillRow>,
    val fatalError: String? = null,
)

/**
 * 把表格解释成账单行。方向判断优先级：
 * 来源方向字段 → 明确交易类型（退款/转账/报销/借贷）→ 金额符号 → 待确认。
 * 解析不出来的行仍然保留，不能因为难判断就静默丢弃。
 */
object BillParser {
    private val timeKeys = listOf("交易时间", "交易创建时间", "付款时间", "记账时间", "创建时间", "发生时间", "交易日期", "记账日期", "入账日期", "日期", "时间")
    private val dateOnlyKeys = listOf("交易日期", "记账日期", "入账日期", "日期")
    private val clockOnlyKeys = listOf("交易时间", "记账时间", "发生时间", "时间")
    private val amountKeys = listOf("金额(元)", "金额（元）", "交易金额", "发生金额", "记账金额", "金额")
    private val debitKeys = listOf("支出金额", "借方发生额", "借方金额", "支取金额", "支取", "出账金额", "记账支出", "本期支出")
    private val creditKeys = listOf("收入金额", "贷方发生额", "贷方金额", "存入金额", "存入", "入账金额", "记账收入", "本期收入")
    private val directionKeys = listOf("收/支", "收支", "资金方向", "借贷标志", "收支类型", "交易属性", "方向")
    private val typeKeys = listOf("交易类型", "交易摘要", "业务类型", "摘要", "类型")
    private val merchantKeys = listOf("交易对方", "对方户名", "对方账户名", "商户名称", "交易场所", "对方", "商户", "商家")
    private val itemKeys = listOf("商品名称", "商品说明", "商品", "附言", "摘要", "说明")
    private val noteKeys = listOf("备注", "附言", "用途", "描述")
    private val txIdKeys = listOf("交易单号", "交易号", "订单号", "商户单号", "银行流水号", "流水号")
    private val merchantOrderKeys = listOf("商户单号", "商家订单号")
    private val paymentKeys = listOf("支付方式", "付款方式", "收/付款方式", "账户名称", "转出账户", "账户", "付款账户", "渠道", "卡号")
    private val toAccountKeys = listOf("转入账户", "流入账户", "收款账户", "目标账户")
    private val categoryKeys = listOf("一级分类", "分类", "大类", "收支类别", "类别")
    private val subCategoryKeys = listOf("二级分类", "子分类", "小类", "明细分类")
    private val feeKeys = listOf("手续费", "服务费")
    private val statusKeys = listOf("当前状态", "交易状态", "资金状态", "状态")
    private val headerKeywords = (timeKeys + amountKeys + debitKeys + creditKeys + directionKeys + typeKeys +
        merchantKeys + noteKeys + txIdKeys + paymentKeys + categoryKeys + statusKeys).distinct()
    private val ownerNicknameRegex = Regex("""微信昵称[：:]\s*\[([^\]]+)]""")
    private val serviceFeeRegex = Regex("""(?:服务费|手续费)[¥￥]?\s*([0-9]+(?:\.[0-9]{1,2})?)""")
    private val bankFileHints = listOf("银行", "bank", "工行", "工商", "招行", "招商", "建行", "建设", "农行", "农业", "中行", "交行", "交通", "中信", "平安", "信用卡", "储蓄卡")
    private val ledgerFileHints = listOf("钱迹", "一木", "随手记", "鲨鱼", "喵喵", "qianji", "yimu")

    fun detectPlatform(fileName: String, header: List<String>): String {
        val name = fileName.lowercase()
        val headerText = header.joinToString("|")
        return when {
            name.contains("微信") || name.contains("wechat") || headerText.contains("微信") -> "wechat"
            name.contains("支付宝") || name.contains("alipay") || headerText.contains("支付宝") -> "alipay"
            ledgerFileHints.any { name.contains(it) } ||
                (column(header, categoryKeys) != null && (column(header, paymentKeys) != null || column(header, directionKeys) != null)) -> "ledger"
            bankFileHints.any { name.contains(it) } ||
                headerText.contains("借方发生额") || headerText.contains("贷方发生额") ||
                headerText.contains("记账日期") || headerText.contains("对方户名") ||
                headerText.contains("钞汇") || headerText.contains("卡号后四位") -> "bank"
            else -> "generic"
        }
    }

    fun parse(
        table: RawTable,
        categories: List<CategoryEntity>,
        fileHash: String,
        zone: ZoneId = ZoneId.systemDefault(),
        historyHints: Map<String, String> = emptyMap(),
        customRules: List<ImportCategoryRule> = emptyList(),
    ): ParsedBillFile {
        val headerIndex = findHeader(table.rows)
            ?: return ParsedBillFile(
                sourcePlatform = detectPlatform(table.fileName, emptyList()),
                headerRowIndex = -1,
                totalRows = 0,
                summaryRows = 0,
                rows = emptyList(),
                fatalError = "没找到表头。请确认文件是微信/支付宝/银行卡或通用记账软件导出的账单，且保留字段名行。",
            )
        val ownerNickname = extractOwnerNickname(table.rows.take(headerIndex))
        val header = table.rows[headerIndex]
        val platform = detectPlatform(table.fileName, header)
        val timeCol = column(header, timeKeys)
        val dateOnlyCol = column(header, dateOnlyKeys)
        val clockOnlyCol = column(header, clockOnlyKeys)?.takeIf { it != dateOnlyCol }
        val amountCol = column(header, amountKeys, exclude = listOf("余额", "可用额度", "手续费", "服务费", "积分"))
            ?: column(header, listOf("成功退款", "退款金额"))
        val debitCol = column(header, debitKeys, exclude = listOf("余额"))
        val creditCol = column(header, creditKeys, exclude = listOf("余额"))
        val directionCol = column(header, directionKeys)
        val typeCol = column(header, typeKeys)
        val merchantCol = column(header, merchantKeys)
        val itemCol = column(header, itemKeys)?.takeIf { it != typeCol && it != merchantCol }
        val noteCol = column(header, noteKeys)?.takeIf { it != typeCol && it != itemCol }
        val txIdCol = column(header, txIdKeys)
        val merchantOrderCol = column(header, merchantOrderKeys)
        val paymentCol = column(header, paymentKeys, exclude = listOf("对方"))
        val toAccountCol = column(header, toAccountKeys)
        val categoryCol = column(header, categoryKeys, exclude = listOf("子分类", "二级分类"))
        val subCategoryCol = column(header, subCategoryKeys)
        val feeCol = column(header, feeKeys)
        val statusCol = column(header, statusKeys)

        if (amountCol == null && debitCol == null && creditCol == null) {
            return ParsedBillFile(
                sourcePlatform = platform,
                headerRowIndex = headerIndex,
                totalRows = table.rows.size - headerIndex - 1,
                summaryRows = 0,
                rows = emptyList(),
                fatalError = "表头里没有找到金额列（或支出/收入金额列）。请确认保留账单原始表头。",
            )
        }

        val result = mutableListOf<ParsedBillRow>()
        var summaryRows = 0
        val seenKeys = mutableSetOf<String>()
        val fingerprintCounts = mutableMapOf<String, Int>()
        for (index in headerIndex + 1 until table.rows.size) {
            val row = table.rows[index]
            if (row.all { it.isBlank() }) continue
            val first = row.firstOrNull().orEmpty()
            if (first.contains("合计") || first.contains("总计") || first.contains("共 ") || first.contains("共记")) {
                summaryRows++
                continue
            }
            val dateOnlyRaw = row.getOrNull(dateOnlyCol ?: -1).orEmpty().trim()
            val clockOnlyRaw = row.getOrNull(clockOnlyCol ?: -1).orEmpty().trim()
            val timeRaw = combineDateAndTime(
                primaryTime = row.getOrNull(timeCol ?: -1).orEmpty(),
                dateOnly = dateOnlyRaw,
                clockOnly = clockOnlyRaw,
            )
            val parsedAmount = resolveRowAmount(
                rawAmountCell = row.getOrNull(amountCol ?: -1).orEmpty(),
                rawDebitCell = row.getOrNull(debitCol ?: -1).orEmpty(),
                rawCreditCell = row.getOrNull(creditCol ?: -1).orEmpty(),
            )
            val amountRaw = parsedAmount.displayText
            var amountMinor = parsedAmount.signedMinor
            val effectiveDirectionRaw = row.getOrNull(directionCol ?: -1).orEmpty().ifBlank { parsedAmount.inferredDirection }
            val typeRaw = row.getOrNull(typeCol ?: -1).orEmpty()
            val merchantRaw = cleanCell(row.getOrNull(merchantCol ?: -1).orEmpty())
            val item = cleanCell(row.getOrNull(itemCol ?: -1).orEmpty())
            val noteRaw = cleanCell(row.getOrNull(noteCol ?: -1).orEmpty())
            val txId = cleanCell(row.getOrNull(txIdCol ?: -1).orEmpty())
            val merchantOrderId = cleanCell(row.getOrNull(merchantOrderCol ?: -1).orEmpty())
            val payment = cleanCell(row.getOrNull(paymentCol ?: -1).orEmpty())
            val toAccount = cleanCell(row.getOrNull(toAccountCol ?: -1).orEmpty())
            val rawCategory = cleanCell(row.getOrNull(categoryCol ?: -1).orEmpty())
            val rawSubCategory = cleanCell(row.getOrNull(subCategoryCol ?: -1).orEmpty())
            val rawFeeCell = cleanCell(row.getOrNull(feeCol ?: -1).orEmpty())
            val status = cleanCell(row.getOrNull(statusCol ?: -1).orEmpty())

            val parsedTime = parseTime(timeRaw, zone)
            val type = classifyType(
                direction = effectiveDirectionRaw,
                typeRaw = typeRaw,
                status = status,
                amountRaw = amountRaw,
                amountMinor = amountMinor,
                merchant = merchantRaw,
                item = item,
                note = noteRaw,
                ownerNickname = ownerNickname,
            )
            var message = ""
            if (parsedTime == null) message = "缺少可识别的时间"
            if (amountMinor == null || amountMinor == 0L) message = listOf(message, "缺少有效金额").filter { it.isNotBlank() }.joinToString("；")
            val amount = amountMinor?.let { kotlin.math.abs(it) }
            if (amount == 0L) {
                result += rowOf(
                    index, row, effectiveDirectionRaw, amountRaw, txId, EntryType.EXPENSE, null,
                    parsedTime?.first, parsedTime?.second ?: false, merchantRaw, item, noteRaw,
                    categoryId = null, suggested = "", payment, null, message.ifBlank { "金额为 0" },
                    rawStatus = status, rawType = typeRaw, rawMerchantOrderId = merchantOrderId, feeMinor = 0L,
                    rawCategory = rawCategory, rawSubCategory = rawSubCategory, counterAccountName = toAccount,
                )
                continue
            }
            val cleanMerchant = if (type == EntryType.REFUND) {
                merchantRaw
            } else {
                merchantRaw.ifBlank { item }.ifBlank { if (type == EntryType.TRANSFER) "转账" else "未填写商户" }
            }
            val occurredAt = parsedTime?.first
            val timeKnown = parsedTime?.second ?: false
            val category = BillCategoryClassifier.classify(
                merchant = cleanMerchant,
                item = item,
                noteRaw = noteRaw,
                rawType = typeRaw,
                type = type,
                amountMinor = amount,
                occurredAt = occurredAt,
                timeKnown = timeKnown,
                zone = zone,
                categories = categories,
                historyHints = historyHints,
                customRules = customRules,
                rawCategory = rawCategory,
                rawSubCategory = rawSubCategory,
                explicitLedgerCategory = platform == "ledger" || rawSubCategory.isNotBlank(),
            )
            val feeFromNote = extractFeeMinor(noteRaw)
            val feeFromCell = parseLoosePositiveMinor(rawFeeCell) ?: 0L
            val feeMinor = maxOf(feeFromNote, feeFromCell)
            val effectiveNoteRaw = if (feeFromCell > 0L && feeFromNote == 0L) {
                listOf(noteRaw, "服务费¥${Money.inputText(feeFromCell)}").filter { it.isNotBlank() }.joinToString(" · ")
            } else {
                noteRaw
            }
            val key = when {
                txId.isNotBlank() -> "$platform:$txId"
                occurredAt != null && amount != null -> {
                    val baseFp = fallbackBaseFingerprint(platform, occurredAt, type, amount, cleanMerchant)
                    val occ = (fingerprintCounts[baseFp] ?: 0) + 1
                    fingerprintCounts[baseFp] = occ
                    fallbackExternalKey(platform, occurredAt, type, amount, cleanMerchant, occ)
                }
                else -> "$platform:$fileHash:$index"
            }
            var duplicateInFile = false
            if (txId.isNotBlank() && !seenKeys.add(key)) {
                duplicateInFile = true
                message = listOf(message, "同一文件里交易号重复").filter { it.isNotBlank() }.joinToString("；")
            }
            if (occurredAt != null && type in setOf(EntryType.EXPENSE, EntryType.INCOME) && occurredAt > System.currentTimeMillis()) {
                message = listOf(message, "时间在当前之后").filter { it.isNotBlank() }.joinToString("；")
            }
            result += rowOf(
                index = index,
                row = row,
                direction = effectiveDirectionRaw,
                amountRaw = amountRaw,
                txId = txId,
                type = type,
                amountMinor = amount,
                occurredAt = occurredAt,
                timeKnown = timeKnown,
                merchant = cleanMerchant,
                item = item,
                noteRaw = effectiveNoteRaw,
                categoryId = category?.id,
                suggested = category?.name.orEmpty(),
                accountName = payment,
                externalKey = key,
                message = message,
                rawStatus = status,
                duplicateInFile = duplicateInFile,
                rawType = typeRaw,
                rawMerchantOrderId = merchantOrderId,
                feeMinor = feeMinor,
                rawCategory = rawCategory,
                rawSubCategory = rawSubCategory,
                counterAccountName = toAccount,
            )
        }
        return ParsedBillFile(
            sourcePlatform = platform,
            headerRowIndex = headerIndex,
            totalRows = table.rows.size - headerIndex - 1,
            summaryRows = summaryRows,
            rows = result,
        )
    }

    private fun cleanCell(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed == "/" || trimmed == "-" || trimmed == "—") "" else trimmed
    }

    private fun extractOwnerNickname(preambleRows: List<List<String>>): String? {
        preambleRows.forEach { row ->
            val joined = row.joinToString(" ")
            val match = ownerNicknameRegex.find(joined) ?: return@forEach
            val nick = match.groupValues[1].trim()
            if (nick.isNotBlank() && nick != "已脱敏") return nick
        }
        return null
    }

    internal fun fallbackBaseFingerprint(
        platform: String,
        occurredAt: Long,
        type: String,
        amountMinor: Long,
        merchant: String,
    ): String = "$platform:fp:$occurredAt:$type:$amountMinor:${merchant.trim().take(24)}"

    internal fun fallbackExternalKey(
        platform: String,
        occurredAt: Long,
        type: String,
        amountMinor: Long,
        merchant: String,
        occurrence: Int,
    ): String = "${fallbackBaseFingerprint(platform, occurredAt, type, amountMinor, merchant)}#$occurrence"

    internal fun extractFeeMinor(noteRaw: String): Long {
        if (noteRaw.isBlank()) return 0L
        val match = serviceFeeRegex.find(noteRaw) ?: return 0L
        return Money.parsePositiveMinor(match.groupValues[1]) ?: 0L
    }

    private data class ResolvedAmount(
        val signedMinor: Long?,
        val displayText: String,
        val inferredDirection: String = "",
    )

    private fun parseLooseSignedMinor(raw: String): Long? {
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

    private fun parseLoosePositiveMinor(raw: String): Long? =
        parseLooseSignedMinor(raw)?.let { kotlin.math.abs(it) }?.takeIf { it > 0L }

    private fun resolveRowAmount(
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

    private fun combineDateAndTime(primaryTime: String, dateOnly: String, clockOnly: String): String {
        val p = primaryTime.trim()
        val hasDateAndClock = (p.contains("-") || p.contains("/") || p.contains("年")) && p.contains(":")
        if (hasDateAndClock) return p
        if (dateOnly.isNotBlank() && clockOnly.isNotBlank() && !clockOnly.contains("-") && !clockOnly.contains("/")) {
            return "$dateOnly $clockOnly"
        }
        return p.ifBlank { dateOnly }
    }

    private fun rowOf(
        index: Int,
        row: List<String>,
        direction: String,
        amountRaw: String,
        txId: String,
        type: String,
        amountMinor: Long?,
        occurredAt: Long?,
        timeKnown: Boolean,
        merchant: String,
        item: String,
        noteRaw: String,
        categoryId: String?,
        suggested: String,
        accountName: String,
        externalKey: String?,
        message: String,
        rawStatus: String = "",
        duplicateInFile: Boolean = false,
        rawType: String = "",
        rawMerchantOrderId: String = "",
        feeMinor: Long = 0L,
        rawCategory: String = "",
        rawSubCategory: String = "",
        counterAccountName: String = "",
    ): ParsedBillRow {
        val cleanNote = when {
            item.isNotBlank() && item != merchant && noteRaw.isNotBlank() && noteRaw != item -> "$item · $noteRaw"
            item.isNotBlank() && item != merchant -> item
            else -> noteRaw
        }.take(120)
        return ParsedBillRow(
            rowIndex = index,
            rawLine = row.joinToString(","),
            rawCells = row.joinToString("\u001F"),
            rawDirection = direction,
            rawAmount = amountRaw,
            rawTransactionId = txId,
            rawStatus = rawStatus,
            type = type,
            amountMinor = amountMinor,
            occurredAt = occurredAt,
            timeKnown = timeKnown,
            merchant = merchant.take(80),
            note = cleanNote,
            categoryId = categoryId,
            suggestedCategoryName = suggested,
            accountName = accountName,
            externalKey = externalKey,
            message = message,
            duplicateInFile = duplicateInFile,
            rawType = rawType,
            rawMerchantOrderId = rawMerchantOrderId,
            feeMinor = feeMinor,
            rawCategory = rawCategory,
            rawSubCategory = rawSubCategory,
            counterAccountName = counterAccountName,
        )
    }

    private fun findHeader(rows: List<List<String>>): Int? {
        var best = -1
        var bestScore = 0
        rows.take(40).forEachIndexed { index, row ->
            val text = row.joinToString("|")
            val score = headerKeywords.count { keyword -> text.contains(keyword) }
            if (score > bestScore) {
                best = index
                bestScore = score
            }
        }
        return best.takeIf { bestScore >= 3 }
    }

    private fun column(header: List<String>, keys: List<String>, exclude: List<String> = emptyList()): Int? {
        keys.forEach { key ->
            val index = header.indexOfFirst { cell ->
                val normalized = cell.replace(" ", "")
                normalized.contains(key, ignoreCase = true) &&
                    exclude.none { ex -> normalized.contains(ex, ignoreCase = true) }
            }
            if (index >= 0) return index
        }
        return null
    }

    private fun classifyType(
        direction: String,
        typeRaw: String,
        status: String,
        amountRaw: String,
        amountMinor: Long?,
        merchant: String = "",
        item: String = "",
        note: String = "",
        ownerNickname: String? = null,
    ): String {
        val typeText = "$typeRaw $status"
        val contextText = "$typeRaw $merchant $item $note"
        val explicitOut = direction.contains("支出") || direction.contains("付款") || direction.contains("转出") || direction.contains("借")
        val explicitIn = direction.contains("收入") || direction.contains("收款") || direction.contains("转入") || direction.contains("贷")
        val refundStatus = status.contains("退款成功") || status.contains("退款到账") || status.contains("已退款")
        val refundIncoming = explicitIn || amountRaw.trim().startsWith("+") ||
            (!explicitOut && amountMinor != null && amountMinor > 0)
        // 「交易类型=退款」才是独立退款；原消费的状态即使写「已退款」也不能改掉原交易性质。
        if (typeRaw.contains("退款") || (refundIncoming && (typeRaw.contains("退货") || typeRaw.contains("冲正") || typeRaw.contains("撤单")))) {
            return EntryType.REFUND
        }
        // 状态成功且方向为入账时按独立退款记录；处理中/失败仍保留原消费。
        if (refundStatus && refundIncoming) return EntryType.REFUND
        if (typeText.contains("报销")) return EntryType.REIMBURSEMENT
        if (typeText.contains("借出") || typeText.contains("借入") || typeText.contains("借款")) {
            return if (explicitIn) EntryType.LOAN_IN else EntryType.LOAN_OUT
        }
        if (typeRaw.contains("还款") || contextText.contains("信用卡还款") || contextText.contains("自动还款")) {
            return EntryType.LOAN_REPAY
        }
        // 只把真正的自己账户划转当内部转账：提现、充值、零钱通、余额宝、银行卡内/理财申赎。
        if (typeRaw.contains("提现") || typeRaw.contains("充值") ||
            typeRaw.contains("零钱通") || typeRaw.contains("余额宝") ||
            listOf("跨行转账", "本行转账", "卡内互转", "朝朝宝", "余利宝", "活期宝", "银证转账", "理财申购", "理财赎回", "基金申购", "基金赎回").any {
                contextText.contains(it)
            }
        ) {
            return EntryType.TRANSFER
        }
        // 转给自己微信昵称的转账视为内部划转。
        if (typeRaw.contains("转账") && !ownerNickname.isNullOrBlank() && merchant == ownerNickname) {
            return EntryType.TRANSFER
        }
        // 单独一个「转账」可能转给他人：有明确收支方向时按收支计入，方向不明才当内部划转。
        if (typeRaw.contains("转账")) {
            return when {
                explicitOut -> EntryType.EXPENSE
                explicitIn -> EntryType.INCOME
                else -> EntryType.TRANSFER
            }
        }
        if (!explicitOut && !explicitIn) {
            val transferPhrase = "$merchant $item"
            if (transferPhrase.contains("钱包转到") || transferPhrase.contains("转到零钱") ||
                transferPhrase.contains("转入零钱") || transferPhrase.contains("转出到") ||
                transferPhrase.contains("余额转入")
            ) {
                return EntryType.TRANSFER
            }
        }
        return when {
            explicitOut -> EntryType.EXPENSE
            explicitIn -> EntryType.INCOME
            direction.contains("不计") -> EntryType.TRANSFER
            amountRaw.trim().startsWith("-") || amountRaw.trim().startsWith("−") || amountRaw.trim().startsWith("(") -> EntryType.EXPENSE
            amountRaw.trim().startsWith("+") -> EntryType.INCOME
            amountMinor != null && amountMinor < 0 -> EntryType.EXPENSE
            amountMinor != null && amountMinor > 0 && (typeRaw.contains("红包") || typeRaw.contains("收入")) -> EntryType.INCOME
            else -> "unknown"
        }
    }

    private fun parseTime(raw: String, zone: ZoneId): Pair<Long, Boolean>? {
        val text = raw.trim()
        if (text.isBlank()) return null
        if (text.matches(Regex("""\d{5}(\.\d+)?"""))) {
            val value = text.toDoubleOrNull() ?: return null
            if (value in 20_000.0..80_000.0) {
                val whole = value.toLong()
                val fraction = value - whole
                val date = LocalDate.of(1899, 12, 30).plusDays(whole)
                val seconds = (fraction * 86_400).toLong()
                val time = LocalTime.of((seconds / 3600).toInt(), ((seconds % 3600) / 60).toInt(), (seconds % 60).toInt())
                return date.atTime(time).atZone(zone).toInstant().toEpochMilli() to true
            }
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
}
