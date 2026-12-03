package com.mochi.ledger.data

import androidx.room.Embedded

data class AccountWithBalance(
    @Embedded val account: AccountEntity,
    val balanceMinor: Long,
)

data class CategoryTotal(
    val categoryId: String?,
    val totalMinor: Long,
    val count: Int,
)

data class MerchantTotal(
    val merchant: String,
    val totalMinor: Long,
    val count: Int,
)

data class DayTotal(
    val dayStart: Long,
    val totalMinor: Long,
    val count: Int,
)

data class TagUsage(
    val tagId: String,
    val name: String,
    val usageCount: Int,
)

data class ImportBatchWithCounts(
    @Embedded val batch: ImportBatchEntity,
    val pendingCount: Int,
    val failedCount: Int,
)

data class SavingsGoalWithSaved(
    @Embedded val goal: SavingsGoalEntity,
    val savedMinor: Long,
)

data class LoanWithPaid(
    @Embedded val loan: LoanEntity,
    val paidMinor: Long,
)

data class AccountDeltaSum(
    val accountId: String,
    val totalMinor: Long,
)
