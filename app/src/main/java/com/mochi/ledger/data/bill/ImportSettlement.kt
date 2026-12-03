package com.mochi.ledger.data.bill

import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus

private val unsettledStatuses = listOf(
    "失败", "处理中", "退款中", "待退款", "待付款", "待支付", "待入账",
    "未支付", "未付款", "未领取", "已取消", "已撤销", "已关闭", "交易关闭",
)

internal fun isImportPlatformUnsettled(status: String): Boolean = unsettledStatuses.any { it in status }

internal fun isClosedImportExpense(row: ImportRowEntity): Boolean =
    row.normalizedType == EntryType.EXPENSE &&
        row.rawDirection.contains("支出") &&
        row.platformStatus.contains("交易关闭")

internal const val CLOSED_IMPORT_REQUIRES_REFUND = "交易已关闭，需要一笔可同时入账的关联退款"

private fun hasMatchingRefundInBatch(
    row: ImportRowEntity,
    allRows: List<ImportRowEntity>,
    now: Long,
): Boolean {
    val originalTime = row.occurredAt ?: return false
    return allRows.any { refund ->
        val refundOccurredAt = refund.occurredAt
        refund.normalizedType == EntryType.REFUND &&
            refund.linkedEntryId == row.id &&
            refund.selected &&
            refund.status != ImportStatus.DUPLICATE &&
            refund.normalizedAmountMinor in 1L..row.normalizedAmountMinor &&
            refundOccurredAt != null && refundOccurredAt >= originalTime &&
            !isProxyPaidRow(refund) &&
            importSettlementIssue(refund.platformStatus, refundOccurredAt, now) == null
    }
}

internal fun isProxyPaidRow(row: ImportRowEntity): Boolean =
    row.rawDirection.contains("不计") && row.accountName.contains("他人代付")

internal fun importSettlementIssue(status: String, occurredAt: Long?, now: Long): String? = when {
    isImportPlatformUnsettled(status) -> "平台交易尚未完成，请在状态更新后重新导入"
    occurredAt != null && occurredAt > now -> "交易时间在当前之后，请核对日期"
    else -> null
}

internal fun importRowSettlementIssue(
    row: ImportRowEntity,
    allRows: List<ImportRowEntity>,
    now: Long,
): String? = when {
    isProxyPaidRow(row) -> "他人代付交易，不计入本人收支"
    isClosedImportExpense(row) -> {
        val rowOccurredAt = row.occurredAt
        when {
            rowOccurredAt != null && rowOccurredAt > now -> "交易时间在当前之后，请核对日期"
            hasMatchingRefundInBatch(row, allRows, now) -> null
            else -> CLOSED_IMPORT_REQUIRES_REFUND
        }
    }
    else -> importSettlementIssue(row.platformStatus, row.occurredAt, now)
}

internal fun needsImportFollowUp(
    row: ImportRowEntity,
    allRows: List<ImportRowEntity>,
    now: Long = System.currentTimeMillis(),
): Boolean = when (row.status) {
    ImportStatus.FAILED -> true
    ImportStatus.PENDING, ImportStatus.CANDIDATE -> importRowSettlementIssue(row, allRows, now) == null
    else -> false
}
