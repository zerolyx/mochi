package com.mochi.ledger.data.bill

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportCategoryRule
import com.mochi.ledger.domain.Money
import java.time.ZoneId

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
    private val headerKeywords = (
        timeKeys + amountKeys + debitKeys + creditKeys + directionKeys + typeKeys +
            merchantKeys + noteKeys + txIdKeys + paymentKeys + categoryKeys + statusKeys
        ).distinct()
    private val ownerNicknameRegex = Regex("""微信昵称[：:]\s*\[([^\]]+)]""")
    private val serviceFeeRegex = Regex("""(?:服务费|手续费)[¥￥]?\s*([0-9]+(?:\.[0-9]{1,2})?)""")
    private val bankFileHints = listOf(
        "银行", "bank", "工行", "工商", "招行", "招商", "建行", "建设",
        "农行", "农业", "中行", "交行", "交通", "中信", "平安", "信用卡", "储蓄卡",
    )
    private val bankHeaderHints = listOf("借方发生额", "贷方发生额", "记账日期", "对方户名", "钞汇", "卡号后四位")
    private val ledgerFileHints = listOf("钱迹", "一木", "随手记", "鲨鱼", "喵喵", "qianji", "yimu")
    private val internalTransferHints = listOf(
        "跨行转账", "本行转账", "卡内互转", "朝朝宝", "余利宝", "活期宝",
        "银证转账", "理财申购", "理财赎回", "基金申购", "基金赎回",
    )
    private val transferPhraseHints = listOf("钱包转到", "转到零钱", "转入零钱", "转出到", "余额转入")

    private data class ColumnIndices(
        val time: Int?,
        val dateOnly: Int?,
        val clockOnly: Int?,
        val amount: Int?,
        val debit: Int?,
        val credit: Int?,
        val direction: Int?,
        val type: Int?,
        val merchant: Int?,
        val item: Int?,
        val note: Int?,
        val txId: Int?,
        val merchantOrder: Int?,
        val payment: Int?,
        val toAccount: Int?,
        val category: Int?,
        val subCategory: Int?,
        val fee: Int?,
        val status: Int?,
    )

    private data class ParseContext(
        val platform: String,
        val fileHash: String,
        val ownerNickname: String?,
        val zone: ZoneId,
        val categories: List<CategoryEntity>,
        val historyHints: Map<String, String>,
        val customRules: List<ImportCategoryRule>,
        val seenKeys: MutableSet<String> = mutableSetOf(),
        val fingerprintCounts: MutableMap<String, Int> = mutableMapOf(),
    )

    fun detectPlatform(fileName: String, header: List<String>): String {
        val name = fileName.lowercase()
        val headerText = header.joinToString("|")
        return when {
            name.contains("微信") || name.contains("wechat") || headerText.contains("微信") -> "wechat"
            name.contains("支付宝") || name.contains("alipay") || headerText.contains("支付宝") -> "alipay"
            isLedgerExport(name, header) -> "ledger"
            isBankStatement(name, headerText) -> "bank"
            else -> "generic"
        }
    }

    private fun isLedgerExport(name: String, header: List<String>): Boolean {
        val hasCategoryAndAccount = column(header, categoryKeys) != null &&
            (column(header, paymentKeys) != null || column(header, directionKeys) != null)
        return ledgerFileHints.any { name.contains(it) } || hasCategoryAndAccount
    }

    private fun isBankStatement(name: String, headerText: String): Boolean =
        bankFileHints.any { name.contains(it) } || bankHeaderHints.any { headerText.contains(it) }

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
        val header = table.rows[headerIndex]
        val platform = detectPlatform(table.fileName, header)
        val cols = resolveColumns(header)
        if (cols.amount == null && cols.debit == null && cols.credit == null) {
            return ParsedBillFile(
                sourcePlatform = platform,
                headerRowIndex = headerIndex,
                totalRows = table.rows.size - headerIndex - 1,
                summaryRows = 0,
                rows = emptyList(),
                fatalError = "表头里没有找到金额列（或支出/收入金额列）。请确认保留账单原始表头。",
            )
        }

        val ctx = ParseContext(
            platform = platform,
            fileHash = fileHash,
            ownerNickname = extractOwnerNickname(table.rows.take(headerIndex)),
            zone = zone,
            categories = categories,
            historyHints = historyHints,
            customRules = customRules,
        )
        val result = mutableListOf<ParsedBillRow>()
        var summaryRows = 0
        for (index in headerIndex + 1 until table.rows.size) {
            val row = table.rows[index]
            if (isSummaryRow(row)) {
                summaryRows++
            } else if (!row.all { it.isBlank() }) {
                result += parseDataRow(index, row, cols, ctx)
            }
        }
        return ParsedBillFile(
            sourcePlatform = platform,
            headerRowIndex = headerIndex,
            totalRows = table.rows.size - headerIndex - 1,
            summaryRows = summaryRows,
            rows = result,
        )
    }

    private fun resolveColumns(header: List<String>): ColumnIndices {
        val dateOnlyCol = column(header, dateOnlyKeys)
        val typeCol = column(header, typeKeys)
        val merchantCol = column(header, merchantKeys)
        val itemCol = column(header, itemKeys)?.takeIf { it != typeCol && it != merchantCol }
        return ColumnIndices(
            time = column(header, timeKeys),
            dateOnly = dateOnlyCol,
            clockOnly = column(header, clockOnlyKeys)?.takeIf { it != dateOnlyCol },
            amount = column(header, amountKeys, exclude = listOf("余额", "可用额度", "手续费", "服务费", "积分"))
                ?: column(header, listOf("成功退款", "退款金额")),
            debit = column(header, debitKeys, exclude = listOf("余额")),
            credit = column(header, creditKeys, exclude = listOf("余额")),
            direction = column(header, directionKeys),
            type = typeCol,
            merchant = merchantCol,
            item = itemCol,
            note = column(header, noteKeys)?.takeIf { it != typeCol && it != itemCol },
            txId = column(header, txIdKeys),
            merchantOrder = column(header, merchantOrderKeys),
            payment = column(header, paymentKeys, exclude = listOf("对方")),
            toAccount = column(header, toAccountKeys),
            category = column(header, categoryKeys, exclude = listOf("子分类", "二级分类")),
            subCategory = column(header, subCategoryKeys),
            fee = column(header, feeKeys),
            status = column(header, statusKeys),
        )
    }

    private fun isSummaryRow(row: List<String>): Boolean {
        val first = row.firstOrNull().orEmpty()
        return first.contains("合计") || first.contains("总计") || first.contains("共 ") || first.contains("共记")
    }

    private data class RawRowFields(
        val effectiveDirection: String,
        val parsedAmount: BillTimeAndAmountParser.ResolvedAmount,
        val typeRaw: String,
        val merchantRaw: String,
        val item: String,
        val noteRaw: String,
        val txId: String,
        val merchantOrderId: String,
        val payment: String,
        val toAccount: String,
        val rawCategory: String,
        val rawSubCategory: String,
        val rawFeeCell: String,
        val status: String,
        val timeRaw: String,
    )

    private fun List<String>.rawCell(col: Int?): String =
        if (col != null && col in indices) this[col] else ""

    private fun List<String>.cleanField(col: Int?): String = cleanCell(rawCell(col))

    private fun extractRowFields(row: List<String>, cols: ColumnIndices): RawRowFields {
        val parsedAmount = BillTimeAndAmountParser.resolveRowAmount(
            rawAmountCell = row.rawCell(cols.amount),
            rawDebitCell = row.rawCell(cols.debit),
            rawCreditCell = row.rawCell(cols.credit),
        )
        return RawRowFields(
            effectiveDirection = row.rawCell(cols.direction).ifBlank { parsedAmount.inferredDirection },
            parsedAmount = parsedAmount,
            typeRaw = row.rawCell(cols.type),
            merchantRaw = row.cleanField(cols.merchant),
            item = row.cleanField(cols.item),
            noteRaw = row.cleanField(cols.note),
            txId = row.cleanField(cols.txId),
            merchantOrderId = row.cleanField(cols.merchantOrder),
            payment = row.cleanField(cols.payment),
            toAccount = row.cleanField(cols.toAccount),
            rawCategory = row.cleanField(cols.category),
            rawSubCategory = row.cleanField(cols.subCategory),
            rawFeeCell = row.cleanField(cols.fee),
            status = row.cleanField(cols.status),
            timeRaw = BillTimeAndAmountParser.combineDateAndTime(
                primaryTime = row.rawCell(cols.time),
                dateOnly = row.rawCell(cols.dateOnly).trim(),
                clockOnly = row.rawCell(cols.clockOnly).trim(),
            ),
        )
    }

    private fun parseDataRow(index: Int, row: List<String>, cols: ColumnIndices, ctx: ParseContext): ParsedBillRow {
        val fields = extractRowFields(row, cols)
        val parsedTime = BillTimeAndAmountParser.parseTime(fields.timeRaw, ctx.zone)
        val occurredAt = parsedTime?.first
        val timeKnown = parsedTime?.second ?: false
        val amountMinor = fields.parsedAmount.signedMinor
        val type = classifyType(
            direction = fields.effectiveDirection,
            typeRaw = fields.typeRaw,
            status = fields.status,
            amountRaw = fields.parsedAmount.displayText,
            amountMinor = amountMinor,
            merchant = fields.merchantRaw,
            item = fields.item,
            note = fields.noteRaw,
            ownerNickname = ctx.ownerNickname,
        )
        val baseMessage = buildList {
            if (parsedTime == null) add("缺少可识别的时间")
            if (amountMinor == null || amountMinor == 0L) add("缺少有效金额")
        }.joinToString("；")

        val amount = amountMinor?.let { kotlin.math.abs(it) }
        if (amount == 0L) {
            return buildZeroAmountRow(index, row, fields, occurredAt, timeKnown, baseMessage)
        }
        return buildNonZeroRow(index, row, fields, type, amount, occurredAt, timeKnown, baseMessage, ctx)
    }

    private fun buildZeroAmountRow(
        index: Int,
        row: List<String>,
        fields: RawRowFields,
        occurredAt: Long?,
        timeKnown: Boolean,
        baseMessage: String,
    ): ParsedBillRow = ParsedBillRow(
        rowIndex = index,
        rawLine = row.joinToString(","),
        rawCells = row.joinToString("\u001F"),
        rawDirection = fields.effectiveDirection,
        rawAmount = fields.parsedAmount.displayText,
        rawTransactionId = fields.txId,
        rawStatus = fields.status,
        type = EntryType.EXPENSE,
        amountMinor = null,
        occurredAt = occurredAt,
        timeKnown = timeKnown,
        merchant = fields.merchantRaw.take(80),
        note = formatCleanNote(fields.item, fields.merchantRaw, fields.noteRaw),
        categoryId = null,
        suggestedCategoryName = "",
        accountName = fields.payment,
        externalKey = null,
        message = baseMessage.ifBlank { "金额为 0" },
        rawType = fields.typeRaw,
        rawMerchantOrderId = fields.merchantOrderId,
        feeMinor = 0L,
        rawCategory = fields.rawCategory,
        rawSubCategory = fields.rawSubCategory,
        counterAccountName = fields.toAccount,
    )

    private fun buildNonZeroRow(
        index: Int,
        row: List<String>,
        fields: RawRowFields,
        type: String,
        amount: Long?,
        occurredAt: Long?,
        timeKnown: Boolean,
        baseMessage: String,
        ctx: ParseContext,
    ): ParsedBillRow {
        val cleanMerchant = resolveMerchantName(type, fields.merchantRaw, fields.item)
        val category = BillCategoryClassifier.classify(
            BillCategoryInput(
                merchant = cleanMerchant,
                item = fields.item,
                noteRaw = fields.noteRaw,
                rawType = fields.typeRaw,
                type = type,
                amountMinor = amount,
                occurredAt = occurredAt,
                timeKnown = timeKnown,
                zone = ctx.zone,
                categories = ctx.categories,
                historyHints = ctx.historyHints,
                customRules = ctx.customRules,
                rawCategory = fields.rawCategory,
                rawSubCategory = fields.rawSubCategory,
                explicitLedgerCategory = ctx.platform == "ledger" || fields.rawSubCategory.isNotBlank(),
            ),
        )
        val feeFromNote = extractFeeMinor(fields.noteRaw)
        val feeFromCell = BillTimeAndAmountParser.parseLoosePositiveMinor(fields.rawFeeCell) ?: 0L
        val feeMinor = maxOf(feeFromNote, feeFromCell)
        val effectiveNoteRaw = if (feeFromCell > 0L && feeFromNote == 0L) {
            listOf(fields.noteRaw, "服务费¥${Money.inputText(feeFromCell)}").filter { it.isNotBlank() }.joinToString(" · ")
        } else {
            fields.noteRaw
        }
        val key = resolveExternalKey(index, fields.txId, type, amount, cleanMerchant, occurredAt, ctx)
        val duplicateInFile = fields.txId.isNotBlank() && !ctx.seenKeys.add(key)
        val message = buildRowMessage(baseMessage, duplicateInFile, occurredAt, type)
        return ParsedBillRow(
            rowIndex = index,
            rawLine = row.joinToString(","),
            rawCells = row.joinToString("\u001F"),
            rawDirection = fields.effectiveDirection,
            rawAmount = fields.parsedAmount.displayText,
            rawTransactionId = fields.txId,
            rawStatus = fields.status,
            type = type,
            amountMinor = amount,
            occurredAt = occurredAt,
            timeKnown = timeKnown,
            merchant = cleanMerchant.take(80),
            note = formatCleanNote(fields.item, cleanMerchant, effectiveNoteRaw),
            categoryId = category?.id,
            suggestedCategoryName = category?.name.orEmpty(),
            accountName = fields.payment,
            externalKey = key,
            message = message,
            duplicateInFile = duplicateInFile,
            rawType = fields.typeRaw,
            rawMerchantOrderId = fields.merchantOrderId,
            feeMinor = feeMinor,
            rawCategory = fields.rawCategory,
            rawSubCategory = fields.rawSubCategory,
            counterAccountName = fields.toAccount,
        )
    }

    private fun resolveMerchantName(type: String, merchantRaw: String, item: String): String {
        if (type == EntryType.REFUND) return merchantRaw
        val fallback = if (type == EntryType.TRANSFER) "转账" else "未填写商户"
        return merchantRaw.ifBlank { item }.ifBlank { fallback }
    }

    private fun buildRowMessage(base: String, duplicateInFile: Boolean, occurredAt: Long?, type: String): String {
        val parts = mutableListOf<String>()
        if (base.isNotBlank()) parts += base
        if (duplicateInFile) parts += "同一文件里交易号重复"
        val futureNormalEntry = occurredAt != null &&
            type in setOf(EntryType.EXPENSE, EntryType.INCOME) &&
            occurredAt > System.currentTimeMillis()
        if (futureNormalEntry) parts += "时间在当前之后"
        return parts.joinToString("；")
    }

    private fun resolveExternalKey(
        index: Int,
        txId: String,
        type: String,
        amount: Long?,
        cleanMerchant: String,
        occurredAt: Long?,
        ctx: ParseContext,
    ): String = when {
        txId.isNotBlank() -> "${ctx.platform}:$txId"
        occurredAt != null && amount != null -> {
            val baseFp = fallbackBaseFingerprint(ctx.platform, occurredAt, type, amount, cleanMerchant)
            val occ = (ctx.fingerprintCounts[baseFp] ?: 0) + 1
            ctx.fingerprintCounts[baseFp] = occ
            fallbackExternalKey(ctx.platform, occurredAt, type, amount, cleanMerchant, occ)
        }
        else -> "${ctx.platform}:${ctx.fileHash}:$index"
    }

    private fun formatCleanNote(item: String, merchant: String, noteRaw: String): String = when {
        item.isNotBlank() && item != merchant && noteRaw.isNotBlank() && noteRaw != item -> "$item · $noteRaw"
        item.isNotBlank() && item != merchant -> item
        else -> noteRaw
    }.take(120)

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

    fun fallbackBaseFingerprint(
        platform: String,
        occurredAt: Long,
        type: String,
        amountMinor: Long,
        merchant: String,
    ): String = "$platform:fp:$occurredAt:$type:$amountMinor:${merchant.trim().take(24)}"

    fun fallbackExternalKey(
        platform: String,
        occurredAt: Long,
        type: String,
        amountMinor: Long,
        merchant: String,
        occurrence: Int,
    ): String = "${fallbackBaseFingerprint(platform, occurredAt, type, amountMinor, merchant)}#$occurrence"

    fun extractFeeMinor(noteRaw: String): Long {
        if (noteRaw.isBlank()) return 0L
        val match = serviceFeeRegex.find(noteRaw) ?: return 0L
        return Money.parsePositiveMinor(match.groupValues[1]) ?: 0L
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
        val explicitOut = hasAny(direction, "支出", "付款", "转出", "借")
        val explicitIn = hasAny(direction, "收入", "收款", "转入", "贷")
        classifyRefundOrLoan(typeRaw, status, amountRaw, amountMinor, explicitOut, explicitIn, "$typeRaw $merchant $item $note")
            ?.let { return it }
        classifyTransferFlow(typeRaw, merchant, item, ownerNickname, explicitOut, explicitIn, "$typeRaw $merchant $item $note")
            ?.let { return it }
        return classifyByDirectionOrSign(direction, typeRaw, amountRaw, amountMinor, explicitOut, explicitIn)
    }

    private fun classifyRefundOrLoan(
        typeRaw: String,
        status: String,
        amountRaw: String,
        amountMinor: Long?,
        explicitOut: Boolean,
        explicitIn: Boolean,
        contextText: String,
    ): String? {
        if (isExplicitRefundRow(typeRaw, status, amountRaw, amountMinor, explicitOut, explicitIn)) {
            return EntryType.REFUND
        }
        val typeText = "$typeRaw $status"
        if (typeText.contains("报销")) return EntryType.REIMBURSEMENT
        if (hasAny(typeText, "借出", "借入", "借款")) {
            return if (explicitIn) EntryType.LOAN_IN else EntryType.LOAN_OUT
        }
        if (typeRaw.contains("还款") || contextText.contains("信用卡还款") || contextText.contains("自动还款")) {
            return EntryType.LOAN_REPAY
        }
        return null
    }

    private fun isExplicitRefundRow(
        typeRaw: String,
        status: String,
        amountRaw: String,
        amountMinor: Long?,
        explicitOut: Boolean,
        explicitIn: Boolean,
    ): Boolean {
        if (typeRaw.contains("退款")) return true
        val refundIncoming = explicitIn || amountRaw.trim().startsWith("+") ||
            (!explicitOut && amountMinor != null && amountMinor > 0)
        if (!refundIncoming) return false
        return hasAny(typeRaw, "退货", "冲正", "撤单") || hasAny(status, "退款成功", "退款到账", "已退款")
    }

    private fun classifyTransferFlow(
        typeRaw: String,
        merchant: String,
        item: String,
        ownerNickname: String?,
        explicitOut: Boolean,
        explicitIn: Boolean,
        contextText: String,
    ): String? {
        val explicitSelfAccount = hasAny(typeRaw, "提现", "充值", "零钱通", "余额宝") ||
            internalTransferHints.any { contextText.contains(it) }
        if (explicitSelfAccount) return EntryType.TRANSFER
        if (typeRaw.contains("转账")) {
            return when {
                !ownerNickname.isNullOrBlank() && merchant == ownerNickname -> EntryType.TRANSFER
                explicitOut -> EntryType.EXPENSE
                explicitIn -> EntryType.INCOME
                else -> EntryType.TRANSFER
            }
        }
        if (!explicitOut && !explicitIn && transferPhraseHints.any { "$merchant $item".contains(it) }) {
            return EntryType.TRANSFER
        }
        return null
    }

    private fun classifyByDirectionOrSign(
        direction: String,
        typeRaw: String,
        amountRaw: String,
        amountMinor: Long?,
        explicitOut: Boolean,
        explicitIn: Boolean,
    ): String {
        val trimmed = amountRaw.trim()
        val negativeSign = trimmed.startsWith("-") || trimmed.startsWith("−") || trimmed.startsWith("(")
        return when {
            explicitOut -> EntryType.EXPENSE
            explicitIn -> EntryType.INCOME
            direction.contains("不计") -> EntryType.TRANSFER
            negativeSign -> EntryType.EXPENSE
            trimmed.startsWith("+") -> EntryType.INCOME
            amountMinor != null && amountMinor < 0 -> EntryType.EXPENSE
            amountMinor != null && amountMinor > 0 && hasAny(typeRaw, "红包", "收入") -> EntryType.INCOME
            else -> "unknown"
        }
    }

    private fun hasAny(text: String, vararg terms: String): Boolean = terms.any { text.contains(it) }
}
