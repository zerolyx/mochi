package com.mochi.ledger.data.bill

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.MochiRepository
import java.time.Instant
import java.time.ZoneId

data class ImportPlan(
    val batch: ImportBatchEntity,
    val rows: List<ImportRowEntity>,
    val fatalError: String? = null,
    val summaryRows: Int = 0,
    val totalWithdrawalFeeMinor: Long = 0L,
)

data class UnmatchedChannelSuggestion(
    val channelKey: String,
    val accountName: String,
    val accountType: String,
    val accountSubtype: String,
    val affectedRowsCount: Int,
)

/**
 * 把解析结果变成可编辑的导入计划。所有行都保留：
 * 待确认、疑似重复、解析失败都能在预览里看到，不能静默消失。
 */
object ImportPlanner {
    private val transferToSmallChangeRegex = Regex("""转入零钱通[-—]来自(.+)""")
    private val transferFromSmallChangeRegex = Regex("""零钱通转出[-—]到(.+)""")
    private val rideHailingAliases = setOf("北京鸿易博", "花小猪打车", "高德打车", "高德顺风车")
    private val promoChannelKeywords = listOf(
        "立减", "红包", "优惠", "补贴", "折扣", "减减卡", "抵扣", "积分", "集分宝", "消费券", "满减", "券",
    )

    private data class PlanBuildContext(
        val batchId: String,
        val sourcePlatform: String,
        val now: Long,
        val existingKeys: Set<String>,
        val activeAccounts: List<AccountEntity>,
        val existingManualEntries: List<EntryEntity>,
        val refundTxIds: List<String>,
        val refundMerchantOrderIds: Set<String>,
        val rawTypeById: MutableMap<String, String>,
        val merchantOrderById: MutableMap<String, String>,
    )

    fun primaryFundingChannel(channelText: String): String {
        val trimmed = channelText.trim()
        if (!trimmed.contains("&")) return trimmed
        val parts = trimmed.split("&").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return trimmed
        return parts.firstOrNull { part ->
            promoChannelKeywords.none { kw -> part.contains(kw) }
        } ?: parts.first()
    }

    fun findManualDuplicateCandidate(
        row: ParsedBillRow,
        existingManualEntries: List<EntryEntity>,
    ): EntryEntity? = ImportRowMatcher.findManualDuplicateCandidate(row, existingManualEntries)

    fun build(
        parsed: ParsedBillFile,
        fileName: String,
        fileHash: String,
        ledgerId: String,
        existingKeys: Set<String>,
        now: Long = System.currentTimeMillis(),
        accounts: List<AccountEntity> = emptyList(),
        existingManualEntries: List<EntryEntity> = emptyList(),
    ): ImportPlan {
        val batchId = MochiRepository.newId("batch")
        val batch = ImportBatchEntity(
            id = batchId,
            ledgerId = ledgerId,
            fileName = fileName,
            fileHash = fileHash,
            sourcePlatform = parsed.sourcePlatform,
            createdAt = now,
            status = ImportStatus.BATCH_PARTIAL,
            totalRows = parsed.rows.size,
            importedRows = 0,
            skippedRows = 0,
            pendingRows = 0,
            failedRows = 0,
        )
        if (parsed.fatalError != null) {
            return ImportPlan(batch, emptyList(), parsed.fatalError, parsed.summaryRows)
        }

        val ctx = PlanBuildContext(
            batchId = batchId,
            sourcePlatform = parsed.sourcePlatform,
            now = now,
            existingKeys = existingKeys,
            activeAccounts = accounts.filter { !it.archived },
            existingManualEntries = existingManualEntries,
            refundTxIds = parsed.rows.mapNotNull { row ->
                row.rawTransactionId.takeIf {
                    row.type == EntryType.REFUND && (row.amountMinor ?: 0L) > 0L && it.isNotBlank()
                }
            },
            refundMerchantOrderIds = parsed.rows.mapNotNullTo(mutableSetOf()) { row ->
                row.rawMerchantOrderId.takeIf {
                    row.type == EntryType.REFUND && (row.amountMinor ?: 0L) > 0L && it.isNotBlank()
                }
            },
            rawTypeById = HashMap(parsed.rows.size),
            merchantOrderById = HashMap(parsed.rows.size),
        )
        var totalFeeMinor = 0L
        val rows = parsed.rows.map { row ->
            if (row.feeMinor > 0L) totalFeeMinor += row.feeMinor
            buildImportRow(row, ctx)
        }

        val linkedRows = ImportRowMatcher.linkRefunds(rows, ctx.rawTypeById, ctx.merchantOrderById)
        val withRefundLinks = linkedRows.map { row ->
            if (isClosedImportExpense(row) && row.status != ImportStatus.DUPLICATE) {
                val issue = importRowSettlementIssue(row, linkedRows, now)
                if (issue != null) row.copy(status = ImportStatus.PENDING, message = issue) else row
            } else {
                row
            }
        }
        val pending = withRefundLinks.count { it.status == ImportStatus.PENDING || it.status == ImportStatus.CANDIDATE }
        return ImportPlan(
            batch = batch.copy(
                totalRows = rows.size,
                pendingRows = pending,
                failedRows = 0,
                status = ImportStatus.BATCH_PARTIAL,
            ),
            rows = withRefundLinks,
            fatalError = null,
            summaryRows = parsed.summaryRows,
            totalWithdrawalFeeMinor = totalFeeMinor,
        )
    }

    private fun buildImportRow(row: ParsedBillRow, ctx: PlanBuildContext): ImportRowEntity {
        val key = row.externalKey
        val duplicate = row.duplicateInFile || (key != null && key in ctx.existingKeys)
        val validAmount = row.amountMinor != null && row.amountMinor > 0
        val validTime = row.occurredAt != null
        val settlementIssue = resolveSettlementIssue(row, ctx)
        val knownType = row.type in EntryType.all
        val needsAccount = row.type in EntryType.accountRequired
        val canMatchManual = !duplicate && settlementIssue == null && knownType
        val manualCandidate = if (canMatchManual && validAmount && validTime) {
            findManualDuplicateCandidate(row, ctx.existingManualEntries)
        } else {
            null
        }
        val status = resolveStatus(validAmount, validTime, settlementIssue, duplicate, knownType, needsAccount)
        val message = resolveMessage(row, settlementIssue, validAmount, validTime, duplicate, manualCandidate, knownType)
        val effectiveChannel = row.accountName.ifBlank { inferChannelFromStatus(row.rawStatus) }
        val (primaryId, counterId) = resolveRowAccounts(
            type = row.type,
            rawType = row.rawType,
            channelText = effectiveChannel,
            merchant = row.merchant,
            activeAccounts = ctx.activeAccounts,
            counterChannelText = row.counterAccountName,
            note = row.note,
            sourcePlatform = ctx.sourcePlatform,
        )
        val rowId = MochiRepository.newId("row")
        ctx.rawTypeById[rowId] = row.rawType
        ctx.merchantOrderById[rowId] = row.rawMerchantOrderId
        return ImportRowEntity(
            id = rowId,
            batchId = ctx.batchId,
            rowIndex = row.rowIndex,
            rawLine = row.rawLine,
            rawCells = row.rawCells,
            rawDirection = row.rawDirection,
            rawAmountText = row.rawAmount,
            rawTransactionId = row.rawTransactionId,
            normalizedType = row.type,
            normalizedAmountMinor = row.amountMinor ?: 0,
            merchant = row.merchant,
            note = row.note,
            occurredAt = row.occurredAt,
            timeKnown = row.timeKnown,
            categoryId = row.categoryId,
            suggestedCategoryName = row.suggestedCategoryName,
            accountName = effectiveChannel,
            primaryAccountId = primaryId,
            counterAccountId = counterId,
            status = status,
            entryId = null,
            message = message,
            // 疑似重复或疑似与手记重复默认不勾选：让用户明确决定是否导入，而不是静默带过。
            selected = !duplicate && settlementIssue == null && manualCandidate == null,
            userModified = false,
            undoStatus = "",
            createdAt = ctx.now,
            platformStatus = row.rawStatus,
        )
    }

    private fun resolveSettlementIssue(row: ParsedBillRow, ctx: PlanBuildContext): String? {
        val proxyPaid = row.rawDirection.contains("不计") && row.accountName.contains("他人代付")
        if (proxyPaid) return "他人代付交易，不计入本人收支"
        if (isClosedWithMatchingRefund(row, ctx)) return null
        return importSettlementIssue(row.rawStatus, row.occurredAt, ctx.now)
    }

    private fun isClosedWithMatchingRefund(row: ParsedBillRow, ctx: PlanBuildContext): Boolean {
        val closedExpense = row.type == EntryType.EXPENSE &&
            row.rawDirection.contains("支出") &&
            row.rawStatus.contains("交易关闭")
        if (!closedExpense) return false
        val txHit = row.rawTransactionId.length >= 12 &&
            ctx.refundTxIds.any { it.length > row.rawTransactionId.length && it.startsWith(row.rawTransactionId) }
        val moHit = row.rawMerchantOrderId.isNotBlank() && row.rawMerchantOrderId in ctx.refundMerchantOrderIds
        return txHit || moHit
    }

    private fun resolveStatus(
        validAmount: Boolean,
        validTime: Boolean,
        settlementIssue: String?,
        duplicate: Boolean,
        knownType: Boolean,
        needsAccount: Boolean,
    ): String = when {
        !validAmount || !validTime || settlementIssue != null -> ImportStatus.PENDING
        duplicate -> ImportStatus.DUPLICATE
        !knownType -> ImportStatus.PENDING
        needsAccount -> ImportStatus.CANDIDATE
        else -> ImportStatus.READY
    }

    private fun resolveMessage(
        row: ParsedBillRow,
        settlementIssue: String?,
        validAmount: Boolean,
        validTime: Boolean,
        duplicate: Boolean,
        manualCandidate: EntryEntity?,
        knownType: Boolean,
    ): String = when {
        settlementIssue != null -> settlementIssue
        row.message.isNotBlank() -> row.message
        !validAmount -> "缺少有效金额"
        !validTime -> "缺少可识别的时间"
        duplicate -> if (row.duplicateInFile) "同一文件里交易号重复，导入前请核对" else "账本里已有同交易号记录，导入前请核对"
        manualCandidate != null -> {
            val candidateDate = Instant.ofEpochMilli(manualCandidate.occurredAt)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
            val candidateLabel = manualCandidate.merchant.ifBlank { manualCandidate.note.ifBlank { "手动记账" } }
            "疑似与手记重复（$candidateDate · $candidateLabel），确认非同一笔可勾选写入"
        }
        !knownType -> "方向待确认，请在行内选择支出或收入"
        else -> ""
    }

    fun normalizeRefundMerchant(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return ""
        val base = trimmed
            .replace("-退款", "")
            .replace("—退款", "")
            .replace("退款", "")
            .trim()
        if (base in rideHailingAliases) return "__ride_hailing__"
        return base
            .replace("商城平台商户", "")
            .replace("平台商户", "")
            .replace("商城平台", "")
            .replace("平台", "")
            .replace("有限责任公司", "")
            .replace("股份有限公司", "")
            .replace("有限公司", "")
            .replace("分公司", "")
            .replace(Regex("""[()（）\s·\-_]"""), "")
    }

    fun inferChannelFromStatus(status: String): String = when {
        status.contains("零钱通") -> "零钱通"
        status.contains("存入零钱") || status.contains("已到账") || status.contains("已收钱") -> "零钱"
        status.contains("余额宝") -> "余额宝"
        else -> ""
    }

    fun resolveRowAccounts(
        type: String,
        rawType: String,
        channelText: String,
        merchant: String,
        activeAccounts: List<AccountEntity>,
        counterChannelText: String = "",
        note: String = "",
        sourcePlatform: String = "",
    ): Pair<String?, String?> = ImportAccountResolver.resolveRowAccounts(
        type = type,
        rawType = rawType,
        channelText = channelText,
        merchant = merchant,
        activeAccounts = activeAccounts,
        counterChannelText = counterChannelText,
        note = note,
        sourcePlatform = sourcePlatform,
    )

    fun inferRawTypeFromRow(row: ImportRowEntity): String {
        val cells = row.rawCells.split("\u001F")
        return cells.firstOrNull {
            transferToSmallChangeRegex.containsMatchIn(it) || transferFromSmallChangeRegex.containsMatchIn(it)
        } ?: cells.getOrNull(1).orEmpty()
    }

    fun detectUnmatchedChannels(
        rows: List<ImportRowEntity>,
        activeAccounts: List<AccountEntity>,
    ): List<UnmatchedChannelSuggestion> = ImportAccountResolver.detectUnmatchedChannels(rows, activeAccounts)

    fun remapAccounts(
        rows: List<ImportRowEntity>,
        activeAccounts: List<AccountEntity>,
        forceRemapChannels: Set<String> = emptySet(),
        sourcePlatform: String = "",
    ): List<ImportRowEntity> {
        val usable = activeAccounts.filter { !it.archived }
        if (usable.isEmpty()) return rows
        return rows.map { row ->
            if (row.status == ImportStatus.IMPORTED) return@map row
            val rawType = inferRawTypeFromRow(row)
            val pairedIncomplete = row.normalizedType in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY) &&
                (row.primaryAccountId == null || row.counterAccountId == null)
            val hitsForcedChannel = forceRemapChannels.any { kw ->
                row.accountName.contains(kw) || rawType.contains(kw)
            }
            if (row.userModified && !pairedIncomplete && !hitsForcedChannel) {
                return@map row
            }
            val (primaryId, counterId) = resolveRowAccounts(
                type = row.normalizedType,
                rawType = rawType,
                channelText = row.accountName.ifBlank { inferChannelFromStatus(row.platformStatus) },
                merchant = row.merchant,
                activeAccounts = usable,
                note = row.note,
                sourcePlatform = sourcePlatform,
            )
            if (primaryId == row.primaryAccountId && counterId == row.counterAccountId) {
                row
            } else {
                row.copy(primaryAccountId = primaryId, counterAccountId = counterId)
            }
        }
    }

    fun matchAccountId(
        channelText: String,
        activeAccounts: List<AccountEntity>,
        sourcePlatform: String = "",
    ): String? = ImportAccountResolver.matchAccountId(channelText, activeAccounts, sourcePlatform)
}
