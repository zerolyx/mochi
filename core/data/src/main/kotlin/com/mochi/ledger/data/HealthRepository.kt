package com.mochi.ledger.data

/**
 * 操作审计日志与只读数据体检仓储。
 */
class HealthRepository(private val db: MochiDatabase) {
    private val operationLogDao = db.operationLogDao()

    suspend fun recentOperations(limit: Int = 50): List<OperationLogEntity> = operationLogDao.recent(limit)

    suspend fun invariantIssues(): List<Pair<String, Int>> {
        val sqlite = db.openHelper.readableDatabase
        return INVARIANT_CHECKS.mapNotNull { (label, query) ->
            val count = sqlite.query(query).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            if (count > 0) label to count else null
        }
    }

    private companion object {
        val INVARIANT_CHECKS = listOf(
            "流水缺账本" to
                "SELECT COUNT(*) FROM entry e WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=e.ledgerId)",
            "流水缺分类" to
                "SELECT COUNT(*) FROM entry e WHERE e.categoryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM category c WHERE c.id=e.categoryId)",
            "流水缺账户" to
                "SELECT COUNT(*) FROM entry e WHERE e.primaryAccountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=e.primaryAccountId)",
            "流水缺对方账户" to
                "SELECT COUNT(*) FROM entry e WHERE e.counterAccountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=e.counterAccountId)",
            "流水缺导入批次" to
                "SELECT COUNT(*) FROM entry e WHERE e.importBatchId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM import_batch b WHERE b.id=e.importBatchId)",
            "流水与批次跨账本" to
                "SELECT COUNT(*) FROM entry e JOIN import_batch b ON b.id=e.importBatchId WHERE b.ledgerId<>e.ledgerId",
            "退款缺原单" to
                "SELECT COUNT(*) FROM entry e WHERE e.linkedEntryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry o WHERE o.id=e.linkedEntryId)",
            "退款与原单跨账本" to
                "SELECT COUNT(*) FROM entry e JOIN entry o ON o.id=e.linkedEntryId WHERE o.ledgerId<>e.ledgerId",
            "资金流水缺账户" to
                "SELECT COUNT(*) FROM account_movement m " +
                "WHERE NOT EXISTS (SELECT 1 FROM account a WHERE a.id=m.accountId)",
            "资金流水缺来源" to
                "SELECT COUNT(*) FROM account_movement m WHERE m.sourceEntryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=m.sourceEntryId)",
            "标签关联缺流水" to
                "SELECT COUNT(*) FROM entry_tag et WHERE NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=et.entryId)",
            "标签关联缺标签" to
                "SELECT COUNT(*) FROM entry_tag et WHERE NOT EXISTS (SELECT 1 FROM tag t WHERE t.id=et.tagId)",
            "标签关联跨账本" to
                "SELECT COUNT(*) FROM entry_tag et JOIN entry e ON e.id=et.entryId " +
                "JOIN tag t ON t.id=et.tagId WHERE e.ledgerId<>t.ledgerId",
            "导入行缺批次" to
                "SELECT COUNT(*) FROM import_row r WHERE NOT EXISTS (SELECT 1 FROM import_batch b WHERE b.id=r.batchId)",
            "导入行缺流水" to
                "SELECT COUNT(*) FROM import_row r WHERE r.entryId IS NOT NULL " +
                "AND COALESCE(r.undoStatus,'') <> 'undone' " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=r.entryId)",
            "导入行与批次跨账本" to
                "SELECT COUNT(*) FROM import_row r JOIN import_batch b ON b.id=r.batchId " +
                "JOIN entry e ON e.id=r.entryId WHERE e.ledgerId<>b.ledgerId",
            "附件缺流水" to
                "SELECT COUNT(*) FROM entry_attachment a WHERE NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=a.entryId) " +
                "AND NOT EXISTS (SELECT 1 FROM trash_entry t WHERE instr(t.entryJson, a.entryId) > 0)",
            "资金流水早于开账日（不计入余额）" to
                "SELECT COUNT(*) FROM account_movement m JOIN account a ON a.id=m.accountId " +
                "WHERE m.occurredAt < a.openingDate",
            "预算月缺账本" to
                "SELECT COUNT(*) FROM budget_month b WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=b.ledgerId)",
            "预算分类缺账本" to
                "SELECT COUNT(*) FROM budget_category b WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=b.ledgerId)",
            "预算分类缺分类" to
                "SELECT COUNT(*) FROM budget_category b WHERE NOT EXISTS (SELECT 1 FROM category c WHERE c.id=b.categoryId)",
            "周期规则缺账本" to
                "SELECT COUNT(*) FROM recurring_rule r WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=r.ledgerId)",
            "周期规则缺分类" to
                "SELECT COUNT(*) FROM recurring_rule r WHERE r.categoryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM category c WHERE c.id=r.categoryId)",
            "周期规则缺账户" to
                "SELECT COUNT(*) FROM recurring_rule r WHERE r.accountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=r.accountId)",
            "周期发生缺规则" to
                "SELECT COUNT(*) FROM recurring_occurrence o " +
                "WHERE NOT EXISTS (SELECT 1 FROM recurring_rule r WHERE r.id=o.ruleId)",
            "周期发生缺流水" to
                "SELECT COUNT(*) FROM recurring_occurrence o WHERE o.entryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=o.entryId)",
            "储蓄目标缺账本" to
                "SELECT COUNT(*) FROM savings_goal g WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=g.ledgerId)",
            "储蓄目标缺账户" to
                "SELECT COUNT(*) FROM savings_goal g WHERE g.accountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=g.accountId)",
            "储蓄划拨缺目标" to
                "SELECT COUNT(*) FROM savings_allocation a " +
                "WHERE NOT EXISTS (SELECT 1 FROM savings_goal g WHERE g.id=a.goalId)",
            "储蓄划拨缺流水" to
                "SELECT COUNT(*) FROM savings_allocation a WHERE a.entryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=a.entryId)",
            "借贷缺账本" to
                "SELECT COUNT(*) FROM loan l WHERE NOT EXISTS (SELECT 1 FROM ledger x WHERE x.id=l.ledgerId)",
            "借贷缺流水" to
                "SELECT COUNT(*) FROM loan l WHERE l.entryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=l.entryId)",
            "借贷缺账户" to
                "SELECT COUNT(*) FROM loan l WHERE l.accountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=l.accountId)",
            "还款缺借贷" to
                "SELECT COUNT(*) FROM loan_payment p WHERE NOT EXISTS (SELECT 1 FROM loan l WHERE l.id=p.loanId)",
            "还款缺流水" to
                "SELECT COUNT(*) FROM loan_payment p WHERE p.entryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=p.entryId)",
            "还款缺账户" to
                "SELECT COUNT(*) FROM loan_payment p WHERE p.accountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=p.accountId)",
            "报销缺账本" to
                "SELECT COUNT(*) FROM reimbursement r WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=r.ledgerId)",
            "报销缺原单" to
                "SELECT COUNT(*) FROM reimbursement r WHERE r.originalEntryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=r.originalEntryId)",
            "报销缺到账账户" to
                "SELECT COUNT(*) FROM reimbursement r WHERE r.targetAccountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=r.targetAccountId)",
            "报销到账缺报销" to
                "SELECT COUNT(*) FROM reimbursement_receipt r " +
                "WHERE NOT EXISTS (SELECT 1 FROM reimbursement c WHERE c.id=r.claimId)",
            "报销到账缺账户" to
                "SELECT COUNT(*) FROM reimbursement_receipt r WHERE r.accountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=r.accountId)",
            "报销到账缺流水" to
                "SELECT COUNT(*) FROM reimbursement_receipt r WHERE r.entryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=r.entryId)",
            "导入批次缺账本" to
                "SELECT COUNT(*) FROM import_batch b WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=b.ledgerId)",
            "分期计划缺账本" to
                "SELECT COUNT(*) FROM installment_plan p WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=p.ledgerId)",
            "分期计划缺原单" to
                "SELECT COUNT(*) FROM installment_plan p WHERE p.sourceEntryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=p.sourceEntryId)",
            "分期计划缺还款账户" to
                "SELECT COUNT(*) FROM installment_plan p WHERE p.accountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=p.accountId)",
            "分期计划缺信用卡" to
                "SELECT COUNT(*) FROM installment_plan p WHERE p.creditAccountId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=p.creditAccountId)",
            "分期计划缺分类" to
                "SELECT COUNT(*) FROM installment_plan p WHERE p.categoryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM category c WHERE c.id=p.categoryId)",
            "分期项缺计划" to
                "SELECT COUNT(*) FROM installment_item i " +
                "WHERE NOT EXISTS (SELECT 1 FROM installment_plan p WHERE p.id=i.planId)",
            "分期项缺流水" to
                "SELECT COUNT(*) FROM installment_item i WHERE i.entryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=i.entryId)",
            "分类缺父分类" to
                "SELECT COUNT(*) FROM category c WHERE c.parentId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM category p WHERE p.id=c.parentId)",
            "操作日志缺流水" to
                "SELECT COUNT(*) FROM operation_log l WHERE l.entryId IS NOT NULL " +
                "AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=l.entryId)",
            "拆分明细金额与原单不一致" to
                "SELECT COUNT(*) FROM entry e WHERE EXISTS (SELECT 1 FROM entry_split s WHERE s.entryId = e.id) " +
                "AND e.amountMinor <> (SELECT COALESCE(SUM(s.amountMinor), 0) FROM entry_split s WHERE s.entryId = e.id)",
            "多账户付款金额与原单不一致" to
                "SELECT COUNT(*) FROM entry e WHERE EXISTS (SELECT 1 FROM entry_payment p WHERE p.entryId = e.id) " +
                "AND e.amountMinor <> (SELECT COALESCE(SUM(p.amountMinor), 0) FROM entry_payment p WHERE p.entryId = e.id)",
        )
    }
}
