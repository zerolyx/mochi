package com.mochi.ledger.data.bill

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.Money
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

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
    private val fourDigitsRegex = Regex("""\d{4}""")
    private val partialRefundRegex = Regex("""已退款[(（]?[¥￥]?([0-9]+(?:\.[0-9]{1,2})?)[)）]?""")
    private val transferToSmallChangeRegex = Regex("""转入零钱通[-—]来自(.+)""")
    private val transferFromSmallChangeRegex = Regex("""零钱通转出[-—]到(.+)""")
    private val rideHailingAliases = setOf("北京鸿易博", "花小猪打车", "高德打车", "高德顺风车")
    private val promoChannelKeywords = listOf(
        "立减", "红包", "优惠", "补贴", "折扣", "减减卡", "抵扣", "积分", "集分宝", "消费券", "满减", "券",
    )

    internal fun primaryFundingChannel(channelText: String): String {
        val trimmed = channelText.trim()
        if (!trimmed.contains("&")) return trimmed
        val parts = trimmed.split("&").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return trimmed
        return parts.firstOrNull { part ->
            promoChannelKeywords.none { kw -> part.contains(kw) }
        } ?: parts.first()
    }

    private fun normalizeMerchantForDedup(text: String): String =
        text.lowercase().replace(Regex("""[\s\-—_·.,，。/()（）【】\[\]]+"""), "")

    internal fun findManualDuplicateCandidate(
        row: ParsedBillRow,
        existingManualEntries: List<EntryEntity>,
    ): EntryEntity? {
        val amountMinor = row.amountMinor ?: return null
        val occurredAt = row.occurredAt ?: return null
        if (amountMinor <= 0L || row.type !in EntryType.all || existingManualEntries.isEmpty()) return null
        val zone = ZoneId.systemDefault()
        val rowDate = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate()
        val rowMerchant = normalizeMerchantForDedup(row.merchant)
        val rowNote = normalizeMerchantForDedup(row.note)
        return existingManualEntries.asSequence()
            .filter { entry ->
                entry.source != EntrySource.IMPORT &&
                    entry.type == row.type &&
                    entry.amountMinor == amountMinor
            }
            .mapNotNull { entry ->
                val entryDate = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
                val dayDiff = abs(ChronoUnit.DAYS.between(entryDate, rowDate))
                if (dayDiff > 1L) return@mapNotNull null
                val entryMerchant = normalizeMerchantForDedup(entry.merchant)
                val entryNote = normalizeMerchantForDedup(entry.note)
                val textMatched = when {
                    entryMerchant.isNotBlank() && rowMerchant.isNotBlank() ->
                        entryMerchant == rowMerchant ||
                            (minOf(entryMerchant.length, rowMerchant.length) >= 2 &&
                                (entryMerchant.contains(rowMerchant) || rowMerchant.contains(entryMerchant)))
                    entryMerchant.isNotBlank() && rowNote.isNotBlank() ->
                        entryMerchant.length >= 2 && rowNote.contains(entryMerchant)
                    entryNote.isNotBlank() && rowMerchant.isNotBlank() ->
                        minOf(entryNote.length, rowMerchant.length) >= 2 &&
                            (entryNote.contains(rowMerchant) || rowMerchant.contains(entryNote))
                    else -> false
                }
                val blankSameDay = dayDiff == 0L && entryMerchant.isBlank()
                if (textMatched || blankSameDay) entry to abs(entry.occurredAt - occurredAt) else null
            }
            .minByOrNull { it.second }
            ?.first
    }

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

        val activeAccounts = accounts.filter { !it.archived }
        val rawTypeById = HashMap<String, String>(parsed.rows.size)
        val merchantOrderById = HashMap<String, String>(parsed.rows.size)
        val refundTxIds = parsed.rows.mapNotNull { r ->
            if (r.type == EntryType.REFUND && (r.amountMinor ?: 0L) > 0L && r.rawTransactionId.isNotBlank()) {
                r.rawTransactionId
            } else {
                null
            }
        }
        val refundMerchantOrderIds = parsed.rows.mapNotNull { r ->
            if (r.type == EntryType.REFUND && (r.amountMinor ?: 0L) > 0L && r.rawMerchantOrderId.isNotBlank()) {
                r.rawMerchantOrderId
            } else {
                null
            }
        }.toSet()

        fun isClosedWithMatchingRefund(row: ParsedBillRow): Boolean {
            if (row.type != EntryType.EXPENSE || !row.rawDirection.contains("支出") || !row.rawStatus.contains("交易关闭")) {
                return false
            }
            val txHit = row.rawTransactionId.length >= 12 &&
                refundTxIds.any { it.length > row.rawTransactionId.length && it.startsWith(row.rawTransactionId) }
            val moHit = row.rawMerchantOrderId.isNotBlank() && row.rawMerchantOrderId in refundMerchantOrderIds
            return txHit || moHit
        }

        var totalFeeMinor = 0L

        val rows = parsed.rows.map { row ->
            val key = row.externalKey
            val duplicate = row.duplicateInFile || (key != null && key in existingKeys)
            val validAmount = row.amountMinor != null && row.amountMinor > 0
            val validTime = row.occurredAt != null
            val proxyPaid = row.rawDirection.contains("不计") && row.accountName.contains("他人代付")
            val settlementIssue = when {
                proxyPaid -> "他人代付交易，不计入本人收支"
                isClosedWithMatchingRefund(row) -> null
                else -> importSettlementIssue(row.rawStatus, row.occurredAt, now)
            }
            val knownType = row.type in EntryType.all
            val needsAccount = row.type in EntryType.accountRequired
            val manualCandidate = if (!duplicate && settlementIssue == null && validAmount && validTime && knownType) {
                findManualDuplicateCandidate(row, existingManualEntries)
            } else {
                null
            }
            val status = when {
                !validAmount || !validTime || settlementIssue != null -> ImportStatus.PENDING
                duplicate -> ImportStatus.DUPLICATE
                !knownType -> ImportStatus.PENDING
                needsAccount -> ImportStatus.CANDIDATE
                else -> ImportStatus.READY
            }
            val message = when {
                settlementIssue != null -> settlementIssue
                row.message.isNotBlank() -> row.message
                !validAmount -> "缺少有效金额"
                !validTime -> "缺少可识别的时间"
                duplicate -> if (row.duplicateInFile) "同一文件里交易号重复，导入前请核对" else "账本里已有同交易号记录，导入前请核对"
                manualCandidate != null -> {
                    val candidateDate = Instant.ofEpochMilli(manualCandidate.occurredAt)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                    val candidateLabel = manualCandidate.merchant.ifBlank {
                        manualCandidate.note.ifBlank { "手动记账" }
                    }
                    "疑似与手记重复（$candidateDate · $candidateLabel），确认非同一笔可勾选写入"
                }
                !knownType -> "方向待确认，请在行内选择支出或收入"
                needsAccount -> ""
                else -> ""
            }
            val effectiveChannel = row.accountName.ifBlank { inferChannelFromStatus(row.rawStatus) }
            val (primaryId, counterId) = resolveRowAccounts(
                type = row.type,
                rawType = row.rawType,
                channelText = effectiveChannel,
                merchant = row.merchant,
                activeAccounts = activeAccounts,
                counterChannelText = row.counterAccountName,
                note = row.note,
                sourcePlatform = parsed.sourcePlatform,
            )
            if (row.feeMinor > 0L) totalFeeMinor += row.feeMinor
            val rowId = MochiRepository.newId("row")
            rawTypeById[rowId] = row.rawType
            merchantOrderById[rowId] = row.rawMerchantOrderId
            ImportRowEntity(
                id = rowId,
                batchId = batchId,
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
                createdAt = now,
                platformStatus = row.rawStatus,
            )
        }

        val linkedRows = linkRefunds(rows, rawTypeById, merchantOrderById)
        val withRefundLinks = linkedRows.map { row ->
            if (isClosedImportExpense(row) && row.status != ImportStatus.DUPLICATE) {
                val issue = importRowSettlementIssue(row, linkedRows, now)
                if (issue != null) row.copy(status = ImportStatus.PENDING, message = issue) else row
            } else row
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

    private fun linkRefunds(
        rows: List<ImportRowEntity>,
        rawTypeById: Map<String, String>,
        merchantOrderById: Map<String, String> = emptyMap(),
    ): List<ImportRowEntity> {
        val expenses = rows.filter {
            it.normalizedType == EntryType.EXPENSE && it.occurredAt != null && it.status != ImportStatus.PENDING
        }
        val remainingRefundable = expenses.associate { it.id to it.normalizedAmountMinor }.toMutableMap()
        val refundsSorted = rows
            .filter {
                it.normalizedType == EntryType.REFUND && it.occurredAt != null &&
                    it.normalizedAmountMinor > 0L && it.status != ImportStatus.PENDING
            }
            .sortedBy { it.occurredAt }

        val linkedResults = HashMap<String, Pair<String, String>>()
        val thirtyDaysMs = 30L * 24 * 60 * 60 * 1000
        val fourteenDaysMs = 14L * 24 * 60 * 60 * 1000
        val sevenDaysMs = 7L * 24 * 60 * 60 * 1000
        val splitGroupWindowMs = 300_000L

        fun matchesMerchant(normRef: String, refundNoteRef: String, expense: ImportRowEntity): Boolean {
            if (normRef.isBlank()) return false
            val normExp = normalizeRefundMerchant(expense.merchant)
            return normRef == normExp ||
                (normRef.length >= 2 && normExp.contains(normRef)) ||
                (normExp.length >= 2 && normRef.contains(normExp)) ||
                (refundNoteRef.length >= 3 && expense.note.lowercase().contains(refundNoteRef.lowercase()))
        }

        // Pass 1: 同秒或 5 分钟内同商户多笔拆分退款（如 1.60 + 20.80 = 22.40）求和匹配唯一原消费
        val splitGroups = refundsSorted
            .filter { normalizeRefundMerchant(it.merchant).isNotBlank() }
            .groupBy { normalizeRefundMerchant(it.merchant) }
        for ((normRef, mRefunds) in splitGroups) {
            if (mRefunds.size < 2) continue
            var i = 0
            while (i < mRefunds.size) {
                val baseTime = mRefunds[i].occurredAt ?: break
                val cluster = mutableListOf(mRefunds[i])
                var j = i + 1
                while (j < mRefunds.size && cluster.size < 4) {
                    val nextTime = mRefunds[j].occurredAt ?: break
                    if (nextTime - baseTime <= splitGroupWindowMs) {
                        cluster += mRefunds[j]
                        j++
                    } else break
                }
                if (cluster.size >= 2 && cluster.none { it.id in linkedResults }) {
                    val clusterSum = cluster.sumOf { it.normalizedAmountMinor }
                    val clusterEndTime = cluster.last().occurredAt ?: baseTime
                    val candidates = expenses.filter { exp ->
                        val expTime = exp.occurredAt ?: return@filter false
                        val delta = baseTime - expTime
                        if (delta < 0L || delta > fourteenDaysMs) return@filter false
                        val available = remainingRefundable[exp.id] ?: 0L
                        if (available < clusterSum) return@filter false
                        val mOk = matchesMerchant(normRef, cluster.first().merchant, exp)
                        val hintMinor = parsePlatformRefundMinor(exp.platformStatus, exp.normalizedAmountMinor)
                        val statusSaysRefund = exp.platformStatus.contains("退款") || exp.platformStatus.contains("退还")
                        mOk && (hintMinor == clusterSum || (statusSaysRefund && available == clusterSum))
                    }
                    if (candidates.size == 1 && clusterEndTime >= (candidates.single().occurredAt ?: 0L)) {
                        val target = candidates.single()
                        remainingRefundable[target.id] = (remainingRefundable[target.id] ?: 0L) - clusterSum
                        cluster.forEach { refund ->
                            val msg = listOf(refund.message, "已合并拆分退款并建议关联第 ${target.rowIndex} 行消费")
                                .filter { it.isNotBlank() }
                                .joinToString("；")
                            linkedResults[refund.id] = target.id to msg
                        }
                        i = j
                        continue
                    }
                }
                i++
            }
        }

        // Pass 2: 单笔高信心打分关联（支持同日同额高分消费的确定性 1:1 消解）
        refundsSorted.forEach { refund ->
            if (refund.id in linkedResults) return@forEach
            val refundTime = refund.occurredAt ?: return@forEach
            val refundRawType = rawTypeById[refund.id].orEmpty()
            val normRef = normalizeRefundMerchant(refund.merchant)

            data class ScoredCandidate(
                val expense: ImportRowEntity,
                val score: Int,
                val timeDelta: Long,
            )

            val candidates = mutableListOf<ScoredCandidate>()
            for (expense in expenses) {
                val expTime = expense.occurredAt ?: continue
                // 原消费必须早于或接近同时发生于退款，绝不关联未来消费。
                if (expTime > refundTime) continue
                val timeDelta = (refundTime - expTime).coerceAtLeast(0L)
                if (timeDelta > thirtyDaysMs) continue
                val available = remainingRefundable[expense.id] ?: 0L
                if (available < refund.normalizedAmountMinor) continue

                val hintMinor = parsePlatformRefundMinor(expense.platformStatus, expense.normalizedAmountMinor)
                val exactHintMatch = hintMinor != null && hintMinor == refund.normalizedAmountMinor
                val statusSaysRefund = expense.platformStatus.contains("退款") || expense.platformStatus.contains("退还")
                val merchantMatch = matchesMerchant(normRef, normRef, expense)
                val expRawType = rawTypeById[expense.id].orEmpty()
                val refTx = refund.rawTransactionId
                val expTx = expense.rawTransactionId
                val exactTxPrefixMatch = refTx.isNotBlank() && expTx.isNotBlank() &&
                    refTx.length > expTx.length && refTx.startsWith(expTx)
                val refMo = merchantOrderById[refund.id].orEmpty()
                val expMo = merchantOrderById[expense.id].orEmpty()
                val exactMerchantOrderMatch = refMo.isNotBlank() && refMo == expMo &&
                    (merchantMatch || expense.normalizedAmountMinor == refund.normalizedAmountMinor)
                val blankMerchantTypeCompatible = refund.merchant.isBlank() && (
                    (refundRawType.contains("转账") && (expRawType.contains("转账") || expense.rawDirection.contains("支出"))) ||
                        (refundRawType.contains("红包") && (expRawType.contains("红包") || expense.merchant.contains("红包")))
                    )

                val score = when {
                    exactTxPrefixMatch || exactMerchantOrderMatch -> 110
                    exactHintMatch && (merchantMatch || blankMerchantTypeCompatible) -> 100
                    exactHintMatch && refund.merchant.isNotBlank() && timeDelta <= fourteenDaysMs -> 90
                    statusSaysRefund && (merchantMatch || blankMerchantTypeCompatible) -> 82
                    merchantMatch && expense.normalizedAmountMinor == refund.normalizedAmountMinor && timeDelta <= fourteenDaysMs -> 70
                    merchantMatch && timeDelta <= sevenDaysMs -> 55
                    else -> 0
                }
                if (score > 0) candidates += ScoredCandidate(expense, score, timeDelta)
            }

            if (candidates.isEmpty()) return@forEach
            val bestScore = candidates.maxOf { it.score }
            val topCandidates = candidates.filter { it.score == bestScore }.sortedBy { it.timeDelta }
            val bestCandidate = topCandidates.first().expense

            val identicalHighScoreTie = topCandidates.size > 1 && bestScore >= 90 &&
                topCandidates.map {
                    if (refund.merchant.isBlank()) {
                        "${it.expense.normalizedAmountMinor}|${rawTypeById[it.expense.id].orEmpty()}"
                    } else {
                        "${it.expense.normalizedAmountMinor}|${normalizeRefundMerchant(it.expense.merchant)}|${rawTypeById[it.expense.id].orEmpty()}"
                    }
                }.distinct().size == 1

            if (bestScore >= 70 && (topCandidates.size == 1 || identicalHighScoreTie)) {
                remainingRefundable[bestCandidate.id] = (remainingRefundable[bestCandidate.id] ?: 0L) - refund.normalizedAmountMinor
                val msg = listOf(refund.message, "建议关联第 ${bestCandidate.rowIndex} 行消费，可手动改")
                    .filter { it.isNotBlank() }
                    .joinToString("；")
                linkedResults[refund.id] = bestCandidate.id to msg
            } else {
                linkedResults[refund.id] = "" to "有待核对的原消费，关联后才会冲减支出"
            }
        }

        return rows.map { row ->
            val matched = linkedResults[row.id]
            if (matched == null) row else row.copy(linkedEntryId = matched.first.ifBlank { null }, message = matched.second)
        }
    }

    internal fun normalizeRefundMerchant(name: String): String {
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

    private fun parsePlatformRefundMinor(status: String, expenseAmountMinor: Long): Long? {
        if (status.isBlank()) return null
        if (status.contains("已全额退款") || status.contains("对方已退还")) return expenseAmountMinor
        val match = partialRefundRegex.find(status) ?: return null
        return Money.parsePositiveMinor(match.groupValues[1])
    }

    internal fun inferChannelFromStatus(status: String): String = when {
        status.contains("零钱通") -> "零钱通"
        status.contains("存入零钱") || status.contains("已到账") || status.contains("已收钱") -> "零钱"
        status.contains("余额宝") -> "余额宝"
        else -> ""
    }

    internal fun resolveRowAccounts(
        type: String,
        rawType: String,
        channelText: String,
        merchant: String,
        activeAccounts: List<AccountEntity>,
        counterChannelText: String = "",
        note: String = "",
        sourcePlatform: String = "",
    ): Pair<String?, String?> {
        if (activeAccounts.isEmpty()) return null to null
        val cleanChannel = primaryFundingChannel(channelText)
        if (type == EntryType.TRANSFER) {
            val fromSmallIn = transferToSmallChangeRegex.find(rawType)
            val toSmallOut = transferFromSmallChangeRegex.find(rawType)
            val defaultWallet = if (sourcePlatform == "alipay") "支付宝" else "零钱"
            val (fromChannel, toChannel) = when {
                fromSmallIn != null -> fromSmallIn.groupValues[1].trim() to "零钱通"
                toSmallOut != null -> "零钱通" to toSmallOut.groupValues[1].trim()
                rawType.contains("提现") || note.contains("提现") -> cleanChannel.ifBlank { defaultWallet } to
                    if (merchant.contains("银行") || merchant.contains("卡")) merchant else "银行卡"
                rawType.contains("充值") || note.contains("充值") -> cleanChannel.ifBlank { "银行卡" } to defaultWallet
                counterChannelText.isNotBlank() -> cleanChannel to counterChannelText
                else -> return null to null
            }
            val primary = matchAccountId(fromChannel, activeAccounts, sourcePlatform)
            val counter = matchAccountId(toChannel, activeAccounts, sourcePlatform)
            return if (primary != null && counter != null && primary != counter) {
                primary to counter
            } else {
                null to null
            }
        }
        if (type == EntryType.LOAN_REPAY && counterChannelText.isNotBlank()) {
            val primary = matchAccountId(cleanChannel, activeAccounts, sourcePlatform)
            val counter = matchAccountId(counterChannelText, activeAccounts, sourcePlatform)
            return if (primary != null && counter != null && primary != counter) {
                primary to counter
            } else {
                null to null
            }
        }
        if (type in setOf(EntryType.LOAN_OUT, EntryType.LOAN_IN, EntryType.LOAN_REPAY)) {
            return null to null
        }
        val primary = matchAccountId(channelText, activeAccounts, sourcePlatform)
        return primary to null
    }

    fun inferRawTypeFromRow(row: ImportRowEntity): String {
        val cells = row.rawCells.split("\u001F")
        return cells.firstOrNull {
            transferToSmallChangeRegex.containsMatchIn(it) || transferFromSmallChangeRegex.containsMatchIn(it)
        } ?: cells.getOrNull(1).orEmpty()
    }

    fun detectUnmatchedChannels(
        rows: List<ImportRowEntity>,
        activeAccounts: List<AccountEntity>,
    ): List<UnmatchedChannelSuggestion> {
        val importable = rows.filter { it.status != ImportStatus.IMPORTED }
        if (importable.isEmpty()) return emptyList()
        val counts = LinkedHashMap<String, UnmatchedChannelSuggestion>()

        fun bump(key: String, name: String, type: String, subtype: String) {
            val existing = counts[key]
            counts[key] = if (existing == null) {
                UnmatchedChannelSuggestion(key, name, type, subtype, 1)
            } else {
                existing.copy(affectedRowsCount = existing.affectedRowsCount + 1)
            }
        }

        importable.forEach { row ->
            val rawType = inferRawTypeFromRow(row)
            val channelText = primaryFundingChannel(row.accountName)
            val mentionsLingqiantong = channelText.contains("零钱通") || rawType.contains("零钱通")
            if (mentionsLingqiantong && activeAccounts.none { it.name.contains("零钱通") }) {
                bump("零钱通", "零钱通", AccountType.ASSET, AccountType.WALLET)
            }
            val mentionsYuebao = channelText.contains("余额宝") || rawType.contains("余额宝")
            if (mentionsYuebao && activeAccounts.none { it.name.contains("余额宝") }) {
                bump("余额宝", "余额宝", AccountType.ASSET, AccountType.WALLET)
            }
            val mentionsHuabei = channelText.contains("花呗")
            if (mentionsHuabei && activeAccounts.none { it.name.contains("花呗") }) {
                bump("花呗", "花呗", AccountType.LIABILITY, AccountType.CREDIT)
            }
            val cardSource = when {
                channelText.contains("银行") || channelText.contains("储蓄卡") || channelText.contains("信用卡") -> channelText
                rawType.contains("来自") -> rawType.substringAfter("来自").trim()
                rawType.contains("到") -> rawType.substringAfter("到").trim()
                else -> ""
            }
            val digits = fourDigitsRegex.find(cardSource)?.value
            if (digits != null && activeAccounts.none { it.name.contains(digits) }) {
                val isCredit = cardSource.contains("信用卡")
                val bankBase = cardSource.substringBefore("储蓄卡").substringBefore("信用卡").substringBefore("(").substringBefore("（").trim()
                val cleanName = if (bankBase.isNotBlank()) "$bankBase($digits)" else if (isCredit) "信用卡($digits)" else "银行卡($digits)"
                bump(
                    digits,
                    cleanName,
                    if (isCredit) AccountType.LIABILITY else AccountType.ASSET,
                    if (isCredit) AccountType.CREDIT else AccountType.BANK,
                )
            }
        }

        return counts.values
            .filter { it.affectedRowsCount >= 2 }
            .sortedByDescending { it.affectedRowsCount }
    }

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

    internal fun matchAccountId(
        channelText: String,
        activeAccounts: List<AccountEntity>,
        sourcePlatform: String = "",
    ): String? {
        if (activeAccounts.isEmpty()) return null
        val rawTrimmed = channelText.trim()
        if (rawTrimmed.contains("他人代付")) return null
        val channel = primaryFundingChannel(rawTrimmed)

        // 1. 精确名称匹配
        if (channel.isNotEmpty()) {
            activeAccounts.firstOrNull { it.name.equals(channel, ignoreCase = true) }?.let { return it.id }
        }

        // 1.5 支付宝「余额 / 账户余额」及空白/纯红包收付款兜底归入支付宝账户
        if (channel == "余额" || channel == "账户余额" || (sourcePlatform == "alipay" && (channel.isBlank() || channel == "红包"))) {
            return activeAccounts.firstOrNull { it.name.contains("支付宝") }?.id
        }
        if (channel.isEmpty()) return null

        // 2. 银行卡尾号匹配
        val digits = fourDigitsRegex.find(channel)?.value
        if (digits != null) {
            activeAccounts.firstOrNull { it.name.contains(digits) }?.let { return it.id }
        }

        // 3. 零钱通（必须在「零钱」之前判定，避免「零钱通」被「零钱」误截）
        if (channel.contains("零钱通")) {
            return activeAccounts.firstOrNull { it.name.contains("零钱通") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("微信") || it.name.contains("零钱") }?.id
        }

        // 4. 微信零钱 / 微信支付
        if (channel.contains("零钱") || channel.contains("微信")) {
            return activeAccounts.firstOrNull { it.name.contains("微信") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("零钱") && !it.name.contains("零钱通") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("零钱") }?.id
        }

        // 5. 余额宝 / 支付宝 / 花呗
        if (channel.contains("余额宝")) {
            return activeAccounts.firstOrNull { it.name.contains("余额宝") }?.id
                ?: activeAccounts.firstOrNull { it.name.contains("支付宝") }?.id
        }
        if (channel.contains("花呗")) {
            return activeAccounts.firstOrNull { it.name.contains("花呗") }?.id
                ?: activeAccounts.firstOrNull { it.type == AccountType.LIABILITY }?.id
        }
        if (channel.contains("支付宝")) {
            return activeAccounts.firstOrNull { it.name.contains("支付宝") }?.id
        }

        // 6. 信用卡 / 白条
        if (channel.contains("信用卡") || channel.contains("白条")) {
            return activeAccounts.firstOrNull { it.type == AccountType.LIABILITY && it.subtype == AccountType.CREDIT }?.id
                ?: activeAccounts.firstOrNull { it.type == AccountType.LIABILITY }?.id
        }

        // 7. 储蓄卡 / 银行卡
        if (channel.contains("银行") || channel.contains("储蓄卡") || channel.contains("借记卡")) {
            val bankPrefix = channel.substringBefore("银行", "")
            if (bankPrefix.length >= 2) {
                activeAccounts.firstOrNull { it.name.contains(bankPrefix, ignoreCase = true) }?.let { return it.id }
            }
            return activeAccounts.firstOrNull { it.subtype == AccountType.BANK }?.id
        }

        // 8. 现金
        if (channel.contains("现金")) {
            return activeAccounts.firstOrNull { it.subtype == AccountType.CASH }?.id
        }

        // 9. 最长名称包含兜底
        return activeAccounts
            .filter { it.name.length >= 2 && channel.contains(it.name, ignoreCase = true) }
            .maxByOrNull { it.name.length }
            ?.id
    }
}
