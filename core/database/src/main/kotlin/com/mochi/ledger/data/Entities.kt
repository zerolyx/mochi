package com.mochi.ledger.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 交易类型。普通收支之外的特殊类型必须完整保留，不能静默折成收入或支出。 */
object EntryType {
    const val EXPENSE = "expense"
    const val INCOME = "income"
    const val TRANSFER = "transfer"
    const val REFUND = "refund"
    const val REIMBURSEMENT = "reimbursement"
    const val LOAN_OUT = "loan_out"
    const val LOAN_IN = "loan_in"
    const val LOAN_REPAY = "loan_repay"

    val all = setOf(EXPENSE, INCOME, TRANSFER, REFUND, REIMBURSEMENT, LOAN_OUT, LOAN_IN, LOAN_REPAY)
    val normal = setOf(EXPENSE, INCOME)
    val special = setOf(TRANSFER, REFUND, REIMBURSEMENT, LOAN_OUT, LOAN_IN, LOAN_REPAY)

    /** 必须显式匹配真实账户后才能写资金流水；导入时先保留为候选。 */
    val accountRequired = setOf(TRANSFER, LOAN_OUT, LOAN_IN, LOAN_REPAY)
    val excludedFromCashflow = setOf(TRANSFER, REIMBURSEMENT, LOAN_OUT, LOAN_IN, LOAN_REPAY)

    fun label(type: String): String = when (type) {
        EXPENSE -> "支出"
        INCOME -> "收入"
        TRANSFER -> "转账"
        REFUND -> "退款"
        REIMBURSEMENT -> "报销到账"
        LOAN_OUT -> "借出"
        LOAN_IN -> "借入"
        LOAN_REPAY -> "还款"
        else -> type
    }
}

object AccountType {
    const val ASSET = "asset"
    const val LIABILITY = "liability"

    const val WALLET = "wallet"
    const val BANK = "bank"
    const val CASH = "cash"
    const val INVESTMENT = "investment"
    const val CREDIT = "credit"
    const val RECEIVABLE = "receivable"
    const val PAYABLE = "payable"

    fun subtypeLabel(subtype: String): String = when (subtype) {
        WALLET -> "电子钱包"
        BANK -> "银行卡"
        CASH -> "现金"
        INVESTMENT -> "投资"
        CREDIT -> "信用卡"
        RECEIVABLE -> "应收"
        PAYABLE -> "应付"
        else -> "账户"
    }
}

object EntrySource {
    const val MANUAL = "manual"
    const val IMPORT = "import"
    const val OCR = "ocr"
    const val RECURRING = "recurring"
    const val TRANSFER_FEE = "transfer_fee"
}

object ImportStatus {
    const val READY = "ready"
    const val IMPORTED = "imported"
    const val SKIPPED = "skipped"
    const val PENDING = "pending"
    const val FAILED = "failed"
    const val DUPLICATE = "duplicate"

    /** 特殊交易已保留，但还没有用户明确匹配真实账户。 */
    const val CANDIDATE = "candidate"
    const val UNDONE = "undone"

    const val BATCH_COMMITTED = "committed"
    const val BATCH_PARTIAL = "partial"
    const val BATCH_UNDONE = "undone"
}

object GoalStatus {
    const val ACTIVE = "active"
    const val PAUSED = "paused"
    const val COMPLETED = "completed"
    const val ARCHIVED = "archived"
}

object LoanStatus {
    const val OPEN = "open"
    const val CLOSED = "closed"
}

object ClaimStatus {
    const val PENDING = "pending"
    const val PARTIAL = "partial"
    const val SETTLED = "settled"
    const val CANCELLED = "cancelled"
}

@Entity(tableName = "ledger")
data class LedgerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "account", indices = [Index("archived")])
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** asset / liability */
    val type: String,
    /** wallet / bank / cash / investment / credit / receivable / payable */
    val subtype: String,
    val openingBalanceMinor: Long = 0,
    /** 开账日当地 00:00 的毫秒；余额只累计这一天及之后的流水。 */
    val openingDate: Long,
    val currency: String = "CNY",
    /** 旧版账户可被排除在净资产之外；默认纳入。 */
    val includeInNetWorth: Boolean = true,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long,
    /** 隐藏后不出现在选择器，但历史与净资产口径独立控制。 */
    @ColumnInfo(defaultValue = "0") val hidden: Boolean = false,
    /** 信用卡账单日/还款日，1-28；0 表示未启用账期。 */
    @ColumnInfo(defaultValue = "0") val statementDay: Int = 0,
    @ColumnInfo(defaultValue = "0") val dueDay: Int = 0,
    /** 可选信用额度（单位：分）；0 表示未设置。 */
    @ColumnInfo(defaultValue = "0") val creditLimitMinor: Long = 0L,
)

@Entity(
    tableName = "category",
    indices = [Index("parentId"), Index("entryType"), Index(value = ["parentId", "sortOrder"])],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val parentId: String?,
    /** expense / income */
    val entryType: String,
    val name: String,
    val iconKey: String? = null,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "tag", indices = [Index("ledgerId"), Index(value = ["ledgerId", "name"], unique = true)])
data class TagEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val name: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
)

@Entity(
    tableName = "entry",
    indices = [
        Index("ledgerId"),
        Index("occurredAt"),
        Index(value = ["ledgerId", "occurredAt"]),
        Index("categoryId"),
        Index("primaryAccountId"),
        Index("importBatchId"),
        Index("linkedEntryId"),
        Index("externalKey"),
    ],
)
data class EntryEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    /** EntryType */
    val type: String,
    /** 正整数分。方向由 type 决定，不靠金额正负。 */
    val amountMinor: Long,
    val categoryId: String? = null,
    val primaryAccountId: String? = null,
    val counterAccountId: String? = null,
    val occurredAt: Long,
    /** 账单原文是否带可靠时间；缺时间的行不能参与时段分布。 */
    val timeKnown: Boolean = true,
    val merchant: String = "",
    val note: String = "",
    /** manual / import / ocr / recurring / transfer_fee */
    val source: String = EntrySource.MANUAL,
    val importBatchId: String? = null,
    /** 退款关联原支出、报销关联原支出等。 */
    val linkedEntryId: String? = null,
    /** 来源交易号或文件行指纹，用于重复提示；不用于静默去重。 */
    val externalKey: String? = null,
    /** 这笔是否真的写了账户资金流水。导入默认 false。 */
    val affectsAssets: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    /** 原币种；amountMinor 始终是折算后的本币分。 */
    @ColumnInfo(defaultValue = "CNY") val currency: String = "CNY",
    /** 原币最小单位金额；null 表示与 amountMinor 相同。 */
    val originalAmountMinor: Long? = null,
    /** 1 单位原币 = rateMicros / 1_000_000 本币。 */
    @ColumnInfo(defaultValue = "1000000") val rateMicros: Long = 1_000_000,
    /** 账单平台原始状态，如“已退款/退款处理中”。 */
    @ColumnInfo(defaultValue = "") val platformStatus: String = "",
    /** 一单多分类：[{"categoryId":"...","amountMinor":123}]，合计必须等于 amountMinor。 */
    @ColumnInfo(defaultValue = "") val splitsJson: String = "",
    /** 多账户付款：[{"accountId":"...","amountMinor":123}]，合计必须等于 amountMinor。 */
    @ColumnInfo(defaultValue = "") val paymentsJson: String = "",
    /** 附件 id 列表，实际文件在 entry_attachment。 */
    @ColumnInfo(defaultValue = "") val attachmentsJson: String = "",
    /** 跨币种转账：转入账户的本币金额；null 表示与 amountMinor 相同。 */
    val counterAmountMinor: Long? = null,
    /** 转入账户原币最小单位金额。 */
    val counterOriginalAmountMinor: Long? = null,
    /** 转入账户原币 -> 本币的汇率（1e6）。 */
    @ColumnInfo(defaultValue = "1000000") val counterRateMicros: Long = 1_000_000,
)

@Entity(
    tableName = "entry_tag",
    primaryKeys = ["entryId", "tagId"],
    indices = [Index("tagId")],
)
data class EntryTagCrossRef(
    val entryId: String,
    val tagId: String,
)

@Entity(
    tableName = "account_movement",
    indices = [Index("accountId"), Index(value = ["accountId", "occurredAt"]), Index("sourceEntryId")],
)
data class AccountMovementEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    /** 有符号整数分：资产支出为负，收入为正；负债欠款增加为正。 */
    val deltaMinor: Long,
    /** entry / adjustment / transfer_in / transfer_out / fee */
    val kind: String,
    val reason: String,
    val sourceEntryId: String? = null,
    val occurredAt: Long,
    val createdAt: Long,
)

@Entity(tableName = "budget_month", primaryKeys = ["ledgerId", "yearMonth"])
data class BudgetMonthEntity(
    val ledgerId: String,
    /** 2026-11 */
    val yearMonth: String,
    val totalMinor: Long,
    val updatedAt: Long,
)

@Entity(tableName = "budget_category", primaryKeys = ["ledgerId", "yearMonth", "categoryId"])
data class BudgetCategoryEntity(
    val ledgerId: String,
    val yearMonth: String,
    val categoryId: String,
    val limitMinor: Long,
    val updatedAt: Long,
)

@Entity(tableName = "recurring_rule", indices = [Index("ledgerId")])
data class RecurringRuleEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val name: String,
    /** expense / income */
    val type: String,
    val amountMinor: Long,
    val categoryId: String?,
    val accountId: String?,
    /** monthly / weekly / yearly */
    val frequency: String,
    /** 1-31；每月 31 日在短月按月末处理。 */
    val dayOfMonth: Int = 1,
    /** 2026-01-01 当地日期。 */
    val startDate: Long,
    /** 可空；结束日当天仍可确认。 */
    val endDate: Long? = null,
    /** 0 / 1 / 3 / 7 / 14 天前在首页提醒。 */
    val reminderDaysBefore: Int = 7,
    val enabled: Boolean = true,
    val createdAt: Long,
    /** day / week / month / year */
    @ColumnInfo(defaultValue = "month") val intervalUnit: String = "month",
    /** 每 N 个 intervalUnit；1 表示每个周期。 */
    @ColumnInfo(defaultValue = "1") val intervalCount: Int = 1,
    /** true=到期自动入账；false=首页提醒后手动确认。 */
    @ColumnInfo(defaultValue = "0") val autoPost: Boolean = false,
)

@Entity(tableName = "recurring_occurrence", primaryKeys = ["ruleId", "periodKey"])
data class RecurringOccurrenceEntity(
    val ruleId: String,
    /** 2026-11 / 2026-W45 / 2026 */
    val periodKey: String,
    /** recorded / skipped */
    val status: String,
    val entryId: String? = null,
    val handledAt: Long,
)

@Entity(tableName = "savings_goal", indices = [Index("ledgerId")])
data class SavingsGoalEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val name: String,
    val targetMinor: Long,
    val targetDate: Long? = null,
    /** 资金实际所在的账户；划拨必须写真实转账。 */
    val accountId: String? = null,
    /** active / paused / completed / archived */
    val status: String = GoalStatus.ACTIVE,
    val createdAt: Long,
)

@Entity(tableName = "savings_allocation", indices = [Index("goalId"), Index("entryId")])
data class SavingsAllocationEntity(
    @PrimaryKey val id: String,
    val goalId: String,
    /** 对应的真实转账 entry；删除目标不删除这笔资金流水。 */
    val entryId: String?,
    /** 正数=存入，负数=取出 */
    val amountMinor: Long,
    val createdAt: Long,
)

@Entity(tableName = "loan", indices = [Index("ledgerId"), Index("status")])
data class LoanEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val counterparty: String,
    /** lend=借出（应收），borrow=借入（应付） */
    val direction: String,
    val principalMinor: Long,
    val accountId: String?,
    val occurredAt: Long,
    val dueDate: Long? = null,
    val note: String = "",
    /** open / closed */
    val status: String = LoanStatus.OPEN,
    /** 创建这笔借贷时的流水；本金用特殊类型，不进普通收支。 */
    val entryId: String? = null,
    val createdAt: Long,
)

@Entity(tableName = "loan_payment", indices = [Index("loanId")])
data class LoanPaymentEntity(
    @PrimaryKey val id: String,
    val loanId: String,
    val principalMinor: Long,
    /** 利息/手续费是普通支出，本金不是。 */
    val interestMinor: Long,
    val accountId: String?,
    val occurredAt: Long,
    val entryId: String? = null,
    /** 利息/手续费对应的普通支出流水；删除借贷时一起撤销，避免遗留孤儿费用。 */
    val interestEntryId: String? = null,
    val createdAt: Long,
)

@Entity(tableName = "reimbursement", indices = [Index("ledgerId"), Index("originalEntryId")])
data class ReimbursementEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val originalEntryId: String?,
    val title: String,
    val amountMinor: Long,
    val receivedMinor: Long = 0,
    val targetAccountId: String?,
    /** pending / partial / settled / cancelled */
    val status: String = ClaimStatus.PENDING,
    val createdAt: Long,
)

@Entity(tableName = "reimbursement_receipt", indices = [Index("claimId")])
data class ReimbursementReceiptEntity(
    @PrimaryKey val id: String,
    val claimId: String,
    val amountMinor: Long,
    val accountId: String?,
    val entryId: String?,
    val occurredAt: Long,
    val createdAt: Long,
)

@Entity(tableName = "import_batch", indices = [Index("ledgerId"), Index("createdAt")])
data class ImportBatchEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    val fileName: String,
    val fileHash: String,
    /** wechat / alipay / bank / generic */
    val sourcePlatform: String,
    val createdAt: Long,
    /** committed / partial / undone */
    val status: String,
    val totalRows: Int,
    val importedRows: Int,
    val skippedRows: Int,
    val pendingRows: Int,
    val failedRows: Int,
    val duplicateRows: Int = 0,
)

@Entity(
    tableName = "import_row",
    indices = [Index("batchId"), Index("status"), Index("entryId")],
)
data class ImportRowEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val rowIndex: Int,
    /** 原始行仅在本机保存，用于追溯；不上传、不写日志。 */
    val rawLine: String,
    val rawCells: String,
    val rawDirection: String = "",
    val rawAmountText: String = "",
    val rawTransactionId: String = "",
    /** expense / income / transfer / refund / reimbursement / loan_out / loan_in / unknown */
    val normalizedType: String = "unknown",
    val normalizedAmountMinor: Long = 0,
    val merchant: String = "",
    val note: String = "",
    val occurredAt: Long? = null,
    /** 来源是否带可靠时分秒；date-only 行为 false，不进入小时分布。 */
    val timeKnown: Boolean = true,
    val categoryId: String? = null,
    val suggestedCategoryName: String = "",
    val accountName: String = "",
    /** 用户在预览页明确匹配的真实账户；为空表示尚未匹配。 */
    val primaryAccountId: String? = null,
    val counterAccountId: String? = null,
    /** imported / skipped / pending / failed / duplicate */
    val status: String = ImportStatus.PENDING,
    val entryId: String? = null,
    val message: String = "",
    val selected: Boolean = true,
    val userModified: Boolean = false,
    /** 批次撤销后写 undone，保留原始 status/entryId 供审计。 */
    val undoStatus: String = "",
    val createdAt: Long,
    /** 平台原始状态，如“已退款/退款处理中”。 */
    @ColumnInfo(defaultValue = "") val platformStatus: String = "",
    /** 退款行用户确认关联的原消费 entryId。 */
    val linkedEntryId: String? = null,
)

@Entity(tableName = "entry_attachment", indices = [Index("entryId"), Index("createdAt")])
data class EntryAttachmentEntity(
    @PrimaryKey val id: String,
    val entryId: String,
    val fileName: String,
    val mime: String,
    /** 原图字节；备份/恢复与账本一起携带。 */
    val bytes: ByteArray,
    val createdAt: Long,
)

/** 回收站：删除时保存完整关系快照，恢复后附件仍按 entryId 关联。 */
@Entity(tableName = "trash_entry", indices = [Index("deletedAt")])
data class TrashEntryEntity(
    @PrimaryKey val id: String,
    val entryJson: String,
    val tagsJson: String,
    val movementsJson: String,
    val summary: String,
    val deletedAt: Long,
    /** 同一笔删除带出的关联流水共享分组；恢复时整组写回。 */
    @ColumnInfo(defaultValue = "") val groupKey: String = "",
)

@Entity(tableName = "operation_log", indices = [Index("createdAt"), Index("entryId")])
data class OperationLogEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val detail: String,
    val entryId: String? = null,
    val createdAt: Long,
)

@Entity(tableName = "installment_plan", indices = [Index("ledgerId"), Index("status")])
data class InstallmentPlanEntity(
    @PrimaryKey val id: String,
    val ledgerId: String,
    /** purchase=消费分期，statement=账单分期 */
    val mode: String,
    val title: String,
    val totalMinor: Long,
    val periods: Int,
    val feeMinor: Long = 0,
    val startDate: Long,
    val sourceEntryId: String? = null,
    val status: String = "active",
    val createdAt: Long,
    /** 还款转出账户与信用卡账户；都设置后才会自动生成还款转账。 */
    val accountId: String? = null,
    val creditAccountId: String? = null,
    /** 手续费支出的分类。 */
    val categoryId: String? = null,
)

@Entity(tableName = "installment_item", indices = [Index("planId")])
data class InstallmentItemEntity(
    @PrimaryKey val id: String,
    val planId: String,
    val periodIndex: Int,
    val amountMinor: Long,
    val feeMinor: Long,
    val occurredAt: Long,
    val entryId: String? = null,
    val createdAt: Long,
)
