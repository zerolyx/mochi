package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType

/**
 * 账户余额的唯一算法：
 *   资产账户：余额 = 期初 + Σdelta
 *   负债账户：余额（欠款）= 期初 + Σdelta
 * 支出从资产扣钱为负；刷信用卡欠款增加为正；还款让负债减少为负。
 * 任何页面都不能自己拼另一套余额公式。
 */
object AccountMath {
    /** out = 钱从账户出去；in = 钱回到账户。 */
    fun delta(accountType: String, direction: String, amountMinor: Long): Long {
        require(amountMinor > 0) { "金额必须大于 0" }
        val asset = accountType == AccountType.ASSET
        return when (direction) {
            "out" -> if (asset) -amountMinor else amountMinor
            "in" -> if (asset) amountMinor else -amountMinor
            else -> error("未知资金方向：$direction")
        }
    }

    fun netWorth(assetTotal: Long, liabilityTotal: Long): Long = assetTotal - liabilityTotal
}

data class NewEntry(
    val ledgerId: String,
    val type: String,
    val amountMinor: Long,
    val categoryId: String? = null,
    val primaryAccountId: String? = null,
    val counterAccountId: String? = null,
    val occurredAt: Long,
    /** 来源是否带可靠时分秒；手动记账默认为 true。 */
    val timeKnown: Boolean = true,
    val merchant: String = "",
    val note: String = "",
    val source: String = "manual",
    val importBatchId: String? = null,
    val linkedEntryId: String? = null,
    val externalKey: String? = null,
    /** null = 由账户选择自动判断；导入显式传 false。 */
    val affectsAssets: Boolean? = null,
    val tagIds: List<String> = emptyList(),
    /** 原币种与手动汇率；amountMinor 已是本币分。 */
    val currency: String = "CNY",
    val originalAmountMinor: Long? = null,
    val rateMicros: Long = 1_000_000,
    val platformStatus: String = "",
    /** 一单多分类与多账户付款的 JSON，合计必须等于 amountMinor。 */
    val splitsJson: String = "",
    val paymentsJson: String = "",
    /** 跨币种转账：转入账户本币金额/原币金额/汇率。 */
    val counterAmountMinor: Long? = null,
    val counterOriginalAmountMinor: Long? = null,
    val counterRateMicros: Long = 1_000_000,
)

data class MovementPlan(
    val account: AccountEntity,
    val deltaMinor: Long,
    val kind: String,
    val reason: String,
)

data class AccountEntryShare(
    val shareMinor: Long,
    val totalMinor: Long,
    val deltaMinor: Long,
    val isSplit: Boolean,
    val affectsBalance: Boolean,
)

object AccountingRules {
    private val allowed = EntryType.all

    fun validate(draft: NewEntry, primary: AccountEntity?, counter: AccountEntity?) {
        require(draft.type in allowed) { "不支持的交易类型" }
        require(draft.amountMinor > 0) { "金额必须大于 0" }
        require(draft.occurredAt > 0) { "请选择有效日期" }
        // 导入只写账本，不写资金流水；转账/借贷账户只作为账单上的参考信息，允许留空。
        val importOnly = draft.source == EntrySource.IMPORT
        if (importOnly) {
            require(draft.affectsAssets != true) { "导入只能记入账本，不能写入资产流水" }
        }
        when (draft.type) {
            EntryType.TRANSFER -> {
                if (!importOnly) {
                    require(primary != null && counter != null) { "转账必须选择转出和转入账户" }
                    require(primary.id != counter.id) { "转出和转入不能是同一个账户" }
                    if (draft.affectsAssets == false) {
                        error("转账必须写入真实的账户资金流水")
                    }
                } else if (primary != null || counter != null) {
                    require(primary != null && counter != null) { "转账账户需要同时选择转出和转入" }
                    require(primary.id != counter.id) { "转出和转入不能是同一个账户" }
                }
            }
            EntryType.LOAN_REPAY -> {
                if (!importOnly) {
                    require(primary != null && counter != null) { "还款必须选择转出和转入账户" }
                    require(primary.id != counter.id) { "转出和转入不能是同一个账户" }
                    if (draft.affectsAssets == false) {
                        error("还款必须写入真实的账户资金流水")
                    }
                } else if (primary != null || counter != null) {
                    require(primary != null && counter != null) { "还款账户需要同时选择转出和转入" }
                    require(primary.id != counter.id) { "转出和转入不能是同一个账户" }
                }
            }
            EntryType.INCOME -> {
                require(primary == null || primary.type == AccountType.ASSET) { "收入请选择资产账户" }
            }
            EntryType.LOAN_OUT, EntryType.LOAN_IN -> {
                if (!importOnly) require(primary != null) { "借还款必须选择真实账户" }
            }
            EntryType.EXPENSE, EntryType.REFUND, EntryType.REIMBURSEMENT -> Unit
        }
    }

    /**
     * 普通收支/转账/退款/报销/借贷各自产生哪些账户流水。
     * affectsAssets=false（例如导入）永远返回空列表，这是「导入不改资产」的代码级边界。
     */
    fun movements(
        draft: NewEntry,
        primary: AccountEntity?,
        counter: AccountEntity?,
        affectsAssets: Boolean,
    ): List<MovementPlan> {
        if (!affectsAssets) return emptyList()
        val label = EntryType.label(draft.type)
        return when (draft.type) {
            EntryType.EXPENSE -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "out", draft.amountMinor),
                        kind = "entry",
                        reason = label,
                    )
                },
            )
            EntryType.INCOME -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "in", draft.amountMinor),
                        kind = "entry",
                        reason = label,
                    )
                },
            )
            EntryType.TRANSFER -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "out", draft.amountMinor),
                        kind = "transfer_out",
                        reason = "转账至 ${counter?.name ?: "对方账户"}",
                    )
                },
                counter?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "in", draft.amountMinor),
                        kind = "transfer_in",
                        reason = "来自 ${primary?.name ?: "对方账户"}",
                    )
                },
            )
            EntryType.LOAN_REPAY -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "out", draft.amountMinor),
                        kind = "transfer_out",
                        reason = "还款至 ${counter?.name ?: "对方账户"}",
                    )
                },
                counter?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "in", draft.amountMinor),
                        kind = "transfer_in",
                        reason = "来自 ${primary?.name ?: "还款账户"}",
                    )
                },
            )
            EntryType.REFUND -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "in", draft.amountMinor),
                        kind = "entry",
                        reason = "退款",
                    )
                },
            )
            EntryType.REIMBURSEMENT -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "in", draft.amountMinor),
                        kind = "entry",
                        reason = "报销到账",
                    )
                },
            )
            EntryType.LOAN_OUT -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "out", draft.amountMinor),
                        kind = "entry",
                        reason = "借出本金",
                    )
                },
            )
            EntryType.LOAN_IN -> listOfNotNull(
                primary?.let {
                    MovementPlan(
                        account = it,
                        deltaMinor = AccountMath.delta(it.type, "in", draft.amountMinor),
                        kind = "entry",
                        reason = "借入本金",
                    )
                },
            )
            else -> emptyList()
        }
    }

    fun accountShareForEntry(
        entry: EntryEntity,
        accountId: String,
        accountType: String,
    ): AccountEntryShare? {
        val payments = EntryMeta.payments(entry.paymentsJson)
        val multiAccount = payments.isNotEmpty() &&
            entry.type in setOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.REFUND)
        if (multiAccount) {
            val shareMinor = payments.filter { it.accountId == accountId }.sumOf { it.amountMinor }
            if (shareMinor <= 0L) return null
            val dir = if (entry.type == EntryType.EXPENSE) "out" else "in"
            val delta = if (entry.affectsAssets) AccountMath.delta(accountType, dir, shareMinor) else 0L
            return AccountEntryShare(
                shareMinor = shareMinor,
                totalMinor = entry.amountMinor,
                deltaMinor = delta,
                isSplit = payments.size > 1 || shareMinor != entry.amountMinor,
                affectsBalance = entry.affectsAssets,
            )
        }
        if (entry.type == EntryType.TRANSFER || entry.type == EntryType.LOAN_REPAY) {
            val (shareMinor, dir) = when (accountId) {
                entry.primaryAccountId -> entry.amountMinor to "out"
                entry.counterAccountId -> (entry.counterAmountMinor ?: entry.amountMinor) to "in"
                else -> return null
            }
            val delta = if (entry.affectsAssets) AccountMath.delta(accountType, dir, shareMinor) else 0L
            return AccountEntryShare(
                shareMinor = shareMinor,
                totalMinor = entry.amountMinor,
                deltaMinor = delta,
                isSplit = false,
                affectsBalance = entry.affectsAssets,
            )
        }
        if (entry.primaryAccountId != accountId) return null
        val dir = if (entry.type in setOf(EntryType.EXPENSE, EntryType.LOAN_OUT)) "out" else "in"
        val delta = if (entry.affectsAssets) AccountMath.delta(accountType, dir, entry.amountMinor) else 0L
        return AccountEntryShare(
            shareMinor = entry.amountMinor,
            totalMinor = entry.amountMinor,
            deltaMinor = delta,
            isSplit = false,
            affectsBalance = entry.affectsAssets,
        )
    }
}
