package com.mochi.ledger.data.bill

import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.domain.Money
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

internal object ImportRowMatcher {
    private val partialRefundRegex = Regex("""已退款[(（]?[¥￥]?([0-9]+(?:\.[0-9]{1,2})?)[)）]?""")
    private const val THIRTY_DAYS_MS = 30L * 24 * 60 * 60 * 1000
    private const val FOURTEEN_DAYS_MS = 14L * 24 * 60 * 60 * 1000
    private const val SEVEN_DAYS_MS = 7L * 24 * 60 * 60 * 1000
    private const val SPLIT_GROUP_WINDOW_MS = 300_000L

    private data class ScoredCandidate(
        val expense: ImportRowEntity,
        val score: Int,
        val timeDelta: Long,
    )

    fun normalizeMerchantForDedup(text: String): String =
        text.lowercase().replace(Regex("""[\s\-—_·.,，。/()（）【】\[\]]+"""), "")

    fun findManualDuplicateCandidate(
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
                entry.source != EntrySource.IMPORT && entry.type == row.type && entry.amountMinor == amountMinor
            }
            .mapNotNull { entry ->
                val entryDate = Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
                val dayDiff = abs(ChronoUnit.DAYS.between(entryDate, rowDate))
                if (dayDiff > 1L) return@mapNotNull null
                val entryMerchant = normalizeMerchantForDedup(entry.merchant)
                val entryNote = normalizeMerchantForDedup(entry.note)
                val textMatched = matchesManualEntryText(entryMerchant, entryNote, rowMerchant, rowNote)
                val blankSameDay = dayDiff == 0L && entryMerchant.isBlank()
                if (textMatched || blankSameDay) entry to abs(entry.occurredAt - occurredAt) else null
            }
            .minByOrNull { it.second }
            ?.first
    }

    private fun matchesManualEntryText(
        entryMerchant: String,
        entryNote: String,
        rowMerchant: String,
        rowNote: String,
    ): Boolean = when {
        entryMerchant.isNotBlank() && rowMerchant.isNotBlank() ->
            fuzzyContains(entryMerchant, rowMerchant)
        entryMerchant.isNotBlank() && rowNote.isNotBlank() ->
            entryMerchant.length >= 2 && rowNote.contains(entryMerchant)
        entryNote.isNotBlank() && rowMerchant.isNotBlank() ->
            fuzzyContains(entryNote, rowMerchant)
        else -> false
    }

    private fun fuzzyContains(a: String, b: String): Boolean =
        a == b || (minOf(a.length, b.length) >= 2 && (a.contains(b) || b.contains(a)))

    fun linkRefunds(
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

        linkSplitRefundGroups(refundsSorted, expenses, remainingRefundable, linkedResults)
        linkIndividualRefunds(refundsSorted, expenses, rawTypeById, merchantOrderById, remainingRefundable, linkedResults)

        return rows.map { row ->
            val matched = linkedResults[row.id]
            if (matched == null) row else row.copy(linkedEntryId = matched.first.ifBlank { null }, message = matched.second)
        }
    }

    private fun linkSplitRefundGroups(
        refundsSorted: List<ImportRowEntity>,
        expenses: List<ImportRowEntity>,
        remainingRefundable: MutableMap<String, Long>,
        linkedResults: MutableMap<String, Pair<String, String>>,
    ) {
        val splitGroups = refundsSorted
            .filter { ImportPlanner.normalizeRefundMerchant(it.merchant).isNotBlank() }
            .groupBy { ImportPlanner.normalizeRefundMerchant(it.merchant) }
        for ((normRef, mRefunds) in splitGroups) {
            if (mRefunds.size >= 2) {
                linkMerchantSplitGroups(normRef, mRefunds, expenses, remainingRefundable, linkedResults)
            }
        }
    }

    private fun linkMerchantSplitGroups(
        normRef: String,
        mRefunds: List<ImportRowEntity>,
        expenses: List<ImportRowEntity>,
        remainingRefundable: MutableMap<String, Long>,
        linkedResults: MutableMap<String, Pair<String, String>>,
    ) {
        var i = 0
        while (i < mRefunds.size) {
            i += tryLinkSplitClusterAt(normRef, mRefunds, i, expenses, remainingRefundable, linkedResults)
        }
    }

    private fun tryLinkSplitClusterAt(
        normRef: String,
        mRefunds: List<ImportRowEntity>,
        startIndex: Int,
        expenses: List<ImportRowEntity>,
        remainingRefundable: MutableMap<String, Long>,
        linkedResults: MutableMap<String, Pair<String, String>>,
    ): Int {
        val baseTime = mRefunds[startIndex].occurredAt ?: return 1
        val cluster = buildRefundCluster(mRefunds, startIndex, baseTime)
        val target = findUniqueSplitRefundTarget(normRef, cluster, baseTime, expenses, remainingRefundable, linkedResults)
            ?: return 1
        val clusterSum = cluster.sumOf { it.normalizedAmountMinor }
        remainingRefundable[target.id] = (remainingRefundable[target.id] ?: 0L) - clusterSum
        cluster.forEach { refund ->
            val msg = listOf(refund.message, "已合并拆分退款并建议关联第 ${target.rowIndex} 行消费")
                .filter { it.isNotBlank() }
                .joinToString("；")
            linkedResults[refund.id] = target.id to msg
        }
        return cluster.size
    }

    private fun buildRefundCluster(
        mRefunds: List<ImportRowEntity>,
        startIndex: Int,
        baseTime: Long,
    ): List<ImportRowEntity> {
        val cluster = mutableListOf(mRefunds[startIndex])
        var j = startIndex + 1
        while (j < mRefunds.size && cluster.size < 4) {
            val nextTime = mRefunds[j].occurredAt ?: return cluster
            if (nextTime - baseTime > SPLIT_GROUP_WINDOW_MS) return cluster
            cluster += mRefunds[j]
            j++
        }
        return cluster
    }

    private fun findUniqueSplitRefundTarget(
        normRef: String,
        cluster: List<ImportRowEntity>,
        baseTime: Long,
        expenses: List<ImportRowEntity>,
        remainingRefundable: Map<String, Long>,
        linkedResults: Map<String, Pair<String, String>>,
    ): ImportRowEntity? {
        if (cluster.size < 2 || cluster.any { it.id in linkedResults }) return null
        val clusterSum = cluster.sumOf { it.normalizedAmountMinor }
        val clusterEndTime = cluster.last().occurredAt ?: baseTime
        val candidates = expenses.filter { exp ->
            val expTime = exp.occurredAt ?: return@filter false
            val delta = baseTime - expTime
            val available = remainingRefundable[exp.id] ?: 0L
            val inWindowAndFunded = delta in 0L..FOURTEEN_DAYS_MS && available >= clusterSum
            if (!inWindowAndFunded) return@filter false
            val merchantOk = matchesRefundMerchant(normRef, cluster.first().merchant, exp)
            val hintMinor = parsePlatformRefundMinor(exp.platformStatus, exp.normalizedAmountMinor)
            val statusSaysRefund = exp.platformStatus.contains("退款") || exp.platformStatus.contains("退还")
            merchantOk && (hintMinor == clusterSum || (statusSaysRefund && available == clusterSum))
        }
        val target = candidates.singleOrNull() ?: return null
        return target.takeIf { clusterEndTime >= (it.occurredAt ?: 0L) }
    }

    private fun linkIndividualRefunds(
        refundsSorted: List<ImportRowEntity>,
        expenses: List<ImportRowEntity>,
        rawTypeById: Map<String, String>,
        merchantOrderById: Map<String, String>,
        remainingRefundable: MutableMap<String, Long>,
        linkedResults: MutableMap<String, Pair<String, String>>,
    ) {
        refundsSorted.forEach { refund ->
            if (refund.id in linkedResults) return@forEach
            val refundTime = refund.occurredAt ?: return@forEach
            val candidates = expenses.mapNotNull { expense ->
                scoreExpenseForRefund(refund, refundTime, expense, rawTypeById, merchantOrderById, remainingRefundable)
            }
            if (candidates.isEmpty()) return@forEach
            applyBestRefundCandidate(refund, candidates, rawTypeById, remainingRefundable, linkedResults)
        }
    }

    private fun scoreExpenseForRefund(
        refund: ImportRowEntity,
        refundTime: Long,
        expense: ImportRowEntity,
        rawTypeById: Map<String, String>,
        merchantOrderById: Map<String, String>,
        remainingRefundable: Map<String, Long>,
    ): ScoredCandidate? {
        val expTime = expense.occurredAt ?: return null
        if (expTime > refundTime) return null
        val timeDelta = (refundTime - expTime).coerceAtLeast(0L)
        if (timeDelta > THIRTY_DAYS_MS) return null
        if ((remainingRefundable[expense.id] ?: 0L) < refund.normalizedAmountMinor) return null

        val normRef = ImportPlanner.normalizeRefundMerchant(refund.merchant)
        val merchantMatch = matchesRefundMerchant(normRef, normRef, expense)
        if (hasExactOrderLink(refund, expense, merchantMatch, merchantOrderById)) {
            return ScoredCandidate(expense, 110, timeDelta)
        }
        val score = evaluateNonOrderRefundScore(refund, expense, merchantMatch, timeDelta, rawTypeById)
        return if (score > 0) ScoredCandidate(expense, score, timeDelta) else null
    }

    private fun evaluateNonOrderRefundScore(
        refund: ImportRowEntity,
        expense: ImportRowEntity,
        merchantMatch: Boolean,
        timeDelta: Long,
        rawTypeById: Map<String, String>,
    ): Int {
        scoreHintOrStatusRefund(refund, expense, merchantMatch, timeDelta, rawTypeById)?.let { return it }
        return scoreMerchantFallbackRefund(refund, expense, merchantMatch, timeDelta)
    }

    private fun scoreHintOrStatusRefund(
        refund: ImportRowEntity,
        expense: ImportRowEntity,
        merchantMatch: Boolean,
        timeDelta: Long,
        rawTypeById: Map<String, String>,
    ): Int? {
        val exactHint = hasExactRefundHint(expense, refund.normalizedAmountMinor)
        val blankTypeOk = isBlankMerchantTypeMatch(refund, expense, rawTypeById)
        val statusRefund = expense.platformStatus.contains("退款") || expense.platformStatus.contains("退还")
        return when {
            exactHint && (merchantMatch || blankTypeOk) -> 100
            exactHint && refund.merchant.isNotBlank() && timeDelta <= FOURTEEN_DAYS_MS -> 90
            statusRefund && (merchantMatch || blankTypeOk) -> 82
            else -> null
        }
    }

    private fun scoreMerchantFallbackRefund(
        refund: ImportRowEntity,
        expense: ImportRowEntity,
        merchantMatch: Boolean,
        timeDelta: Long,
    ): Int {
        if (!merchantMatch) return 0
        return when {
            isExactOrWindowMatch(refund, expense, timeDelta) -> 70
            timeDelta <= SEVEN_DAYS_MS -> 55
            else -> 0
        }
    }

    private fun hasExactRefundHint(expense: ImportRowEntity, refundAmountMinor: Long): Boolean {
        val hintMinor = parsePlatformRefundMinor(expense.platformStatus, expense.normalizedAmountMinor)
        return hintMinor != null && hintMinor == refundAmountMinor
    }

    private fun isExactOrWindowMatch(refund: ImportRowEntity, expense: ImportRowEntity, timeDelta: Long): Boolean =
        expense.normalizedAmountMinor == refund.normalizedAmountMinor && timeDelta <= FOURTEEN_DAYS_MS

    private fun hasExactOrderLink(
        refund: ImportRowEntity,
        expense: ImportRowEntity,
        merchantMatch: Boolean,
        merchantOrderById: Map<String, String>,
    ): Boolean {
        val refTx = refund.rawTransactionId
        val expTx = expense.rawTransactionId
        val txPrefixMatch = refTx.isNotBlank() && expTx.isNotBlank() &&
            refTx.length > expTx.length && refTx.startsWith(expTx)
        val refMo = merchantOrderById[refund.id].orEmpty()
        val expMo = merchantOrderById[expense.id].orEmpty()
        val merchantOrderMatch = refMo.isNotBlank() && refMo == expMo &&
            (merchantMatch || expense.normalizedAmountMinor == refund.normalizedAmountMinor)
        return txPrefixMatch || merchantOrderMatch
    }

    private fun isBlankMerchantTypeMatch(
        refund: ImportRowEntity,
        expense: ImportRowEntity,
        rawTypeById: Map<String, String>,
    ): Boolean {
        if (refund.merchant.isNotBlank()) return false
        val refundRawType = rawTypeById[refund.id].orEmpty()
        val expRawType = rawTypeById[expense.id].orEmpty()
        val transferMatch = refundRawType.contains("转账") &&
            (expRawType.contains("转账") || expense.rawDirection.contains("支出"))
        val redPacketMatch = refundRawType.contains("红包") &&
            (expRawType.contains("红包") || expense.merchant.contains("红包"))
        return transferMatch || redPacketMatch
    }

    private fun applyBestRefundCandidate(
        refund: ImportRowEntity,
        candidates: List<ScoredCandidate>,
        rawTypeById: Map<String, String>,
        remainingRefundable: MutableMap<String, Long>,
        linkedResults: MutableMap<String, Pair<String, String>>,
    ) {
        val bestScore = candidates.maxOf { it.score }
        val topCandidates = candidates.filter { it.score == bestScore }.sortedBy { it.timeDelta }
        val bestCandidate = topCandidates.first().expense
        val tieSignature = topCandidates.map {
            val expType = rawTypeById[it.expense.id].orEmpty()
            if (refund.merchant.isBlank()) {
                "${it.expense.normalizedAmountMinor}|$expType"
            } else {
                val merchantKey = ImportPlanner.normalizeRefundMerchant(it.expense.merchant)
                "${it.expense.normalizedAmountMinor}|$merchantKey|$expType"
            }
        }.distinct()
        val identicalHighScoreTie = topCandidates.size > 1 && bestScore >= 90 && tieSignature.size == 1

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

    private fun matchesRefundMerchant(normRef: String, refundNoteRef: String, expense: ImportRowEntity): Boolean {
        if (normRef.isBlank()) return false
        val normExp = ImportPlanner.normalizeRefundMerchant(expense.merchant)
        return normRef == normExp ||
            (normRef.length >= 2 && normExp.contains(normRef)) ||
            (normExp.length >= 2 && normRef.contains(normExp)) ||
            (refundNoteRef.length >= 3 && expense.note.lowercase().contains(refundNoteRef.lowercase()))
    }

    private fun parsePlatformRefundMinor(status: String, expenseAmountMinor: Long): Long? {
        if (status.isBlank()) return null
        if (status.contains("已全额退款") || status.contains("对方已退还")) return expenseAmountMinor
        val match = partialRefundRegex.find(status) ?: return null
        return Money.parsePositiveMinor(match.groupValues[1])
    }
}
