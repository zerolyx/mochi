package com.mochi.ledger.data

import com.mochi.ledger.domain.AccountMath
import com.mochi.ledger.domain.AccountingRules
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.MovementPlan
import com.mochi.ledger.domain.NewEntry
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * 账务写入与约束校验共享核心：统一维护流水、分拆明细、多账户付款、资金流水与回收站快照的一致性。
 */
class AccountingCore(val db: MochiDatabase) {
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val entryDao = db.entryDao()
    private val tagDao = db.tagDao()
    private val recurringDao = db.recurringDao()
    private val savingsDao = db.savingsDao()
    private val loanDao = db.loanDao()
    private val reimbursementDao = db.reimbursementDao()
    private val entryExtraDao = db.entryExtraDao()
    private val trashDao = db.trashDao()
    private val operationLogDao = db.operationLogDao()
    private val installmentDao = db.installmentDao()

    suspend fun coverOpeningDate(accountId: String, occurredAt: Long) {
        val account = accountDao.byId(accountId)?.account ?: error("请选择有效账户")
        if (occurredAt >= account.openingDate) return
        if (account.openingBalanceMinor != 0L) {
            val openedOn = Instant.ofEpochMilli(account.openingDate).atZone(ZoneId.systemDefault()).toLocalDate()
            error("「${account.name}」的开账日是 $openedOn，不能记录更早的资金流水；请把日期改到开账日之后")
        }
        accountDao.update(account.copy(openingDate = dayStartOf(occurredAt)))
    }

    suspend fun insertEntryLocked(draft: NewEntry, now: Long): String {
        val primary = draft.primaryAccountId?.let { accountDao.byId(it)?.account ?: error("请选择有效账户") }
        val counter = draft.counterAccountId?.let { accountDao.byId(it)?.account ?: error("请选择有效账户") }
        AccountingRules.validate(draft, primary, counter)
        primary?.let { require(!it.archived) { "账户「${it.name}」已归档，请换一个账户" } }
        counter?.let { require(!it.archived) { "账户「${it.name}」已归档，请换一个账户" } }
        validateCategory(draft)
        val affects = resolveAffectsAssets(draft, primary)
        validateRefundGuard(draft, null, affects)
        validateEntryExtensions(draft, primary, counter)
        val id = newId("e")
        val entity = buildEntryEntity(id, draft, affects, now)
        entryDao.insert(entity)
        syncEntrySplitsAndPayments(entity)
        writeMovements(entity, primary, counter, affects, now)
        writeTags(entity, draft.tagIds)
        return id
    }

    suspend fun syncEntrySplitsAndPayments(entity: EntryEntity) {
        val splitDao = db.entrySplitDao()
        splitDao.deleteForEntry(entity.id)
        val splitEntities = EntryMeta.splits(entity.splitsJson).mapIndexed { index, split ->
            EntrySplitEntity(
                id = "${entity.id}:s:$index",
                entryId = entity.id,
                categoryId = split.categoryId,
                amountMinor = split.amountMinor,
                sortOrder = index,
            )
        }
        if (splitEntities.isNotEmpty()) splitDao.insertAll(splitEntities)

        val paymentDao = db.entryPaymentDao()
        paymentDao.deleteForEntry(entity.id)
        val paymentEntities = EntryMeta.payments(entity.paymentsJson).mapIndexed { index, payment ->
            EntryPaymentEntity(
                id = "${entity.id}:p:$index",
                entryId = entity.id,
                accountId = payment.accountId,
                amountMinor = payment.amountMinor,
                sortOrder = index,
            )
        }
        if (paymentEntities.isNotEmpty()) paymentDao.insertAll(paymentEntities)
    }

    suspend fun validateEntryExtensions(
        draft: NewEntry,
        primary: AccountEntity?,
        counter: AccountEntity?,
    ) {
        validateSplitCategories(draft)
        validateMultiPayments(draft, primary)
        validateCurrencies(draft, counter)
    }

    suspend fun writeMovements(
        entity: EntryEntity,
        primary: AccountEntity?,
        counter: AccountEntity?,
        affectsAssets: Boolean,
        now: Long,
    ) {
        if (!affectsAssets) return
        val payments = EntryMeta.payments(entity.paymentsJson)
        val multiAccount = payments.isNotEmpty() &&
            entity.type in setOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.REFUND)
        val touched = if (multiAccount) payments.map { it.accountId } else listOfNotNull(primary?.id, counter?.id)
        touched.distinct().forEach { coverOpeningDate(it, entity.occurredAt) }
        val isCrossCurrencyTransfer = entity.type == EntryType.TRANSFER &&
            entity.counterAmountMinor != null &&
            entity.counterAmountMinor != entity.amountMinor
        if (isCrossCurrencyTransfer && primary != null && counter != null) {
            writeCrossCurrencyTransferMovements(entity, primary, counter, now)
            return
        }
        if (multiAccount) {
            writeMultiAccountMovements(entity, payments, now)
            return
        }
        val singleDraft = NewEntry(
            ledgerId = entity.ledgerId,
            type = entity.type,
            amountMinor = entity.amountMinor,
            primaryAccountId = entity.primaryAccountId,
            counterAccountId = entity.counterAccountId,
            occurredAt = entity.occurredAt,
            affectsAssets = true,
        )
        AccountingRules.movements(singleDraft, primary, counter, true)
            .forEach { plan -> insertMovement(entity, plan, now) }
    }

    suspend fun writeTags(entity: EntryEntity, tagIds: List<String>) {
        tagIds.distinct().forEach { tagId ->
            val tag = tagDao.byId(tagId) ?: return@forEach
            require(tag.ledgerId == entity.ledgerId) { "标签不属于当前账本" }
            tagDao.link(EntryTagCrossRef(entity.id, tagId))
        }
    }

    suspend fun trashOneLocked(target: EntryEntity, groupKey: String) {
        val tags = tagDao.tagIdsOf(target.id)
        val movements = entryExtraDao.movementsOfEntry(target.id)
        val merchantSuffix = if (target.merchant.isBlank()) "" else " · ${target.merchant}"
        trashDao.insert(
            TrashEntryEntity(
                id = newId("trash"),
                entryJson = TrashCodec.encodeEntry(target),
                tagsJson = TrashCodec.encodeTags(tags),
                movementsJson = TrashCodec.encodeMovements(movements),
                summary = "${EntryType.label(target.type)} ${Money.formatMinor(target.amountMinor)}$merchantSuffix",
                deletedAt = System.currentTimeMillis(),
                groupKey = groupKey,
            ),
        )
        operationLogDao.clearEntryRef(target.id)
        accountDao.deleteMovementsOfEntry(target.id)
        tagDao.clearEntry(target.id)
        entryDao.delete(target.id)
    }

    suspend fun hasSpecialReference(entryId: String): Boolean =
        loanDao.countEntryRefs(entryId) > 0 ||
            loanDao.countPaymentRefs(entryId) > 0 ||
            savingsDao.countEntryRefs(entryId) > 0 ||
            reimbursementDao.countEntryRefs(entryId) > 0

    suspend fun hasDeletionReference(entryId: String): Boolean =
        recurringDao.countEntryRefs(entryId) > 0 ||
            installmentDao.countEntryRefs(entryId) > 0 ||
            installmentDao.countPlanSourceRefs(entryId) > 0

    suspend fun resolveActiveCategory(preferredId: String, fallbackId: String): String =
        categoryDao.byId(preferredId)?.takeIf { !it.archived }?.id ?: fallbackId

    suspend fun validateCategory(draft: NewEntry) {
        val categoryId = draft.categoryId ?: return
        val category = categoryDao.byId(categoryId) ?: error("分类不存在")
        require(!category.archived) { "这个分类已停用" }
        when (draft.type) {
            EntryType.EXPENSE, EntryType.REFUND, EntryType.REIMBURSEMENT ->
                require(category.entryType == "expense") { "支出类交易不能使用收入分类" }
            EntryType.INCOME ->
                require(category.entryType == "income") { "收入交易必须使用收入分类" }
            else -> Unit
        }
    }

    suspend fun validateRefundGuard(draft: NewEntry, editingId: String?, affectsAssets: Boolean) {
        if (draft.type != EntryType.REFUND || !affectsAssets) return
        val originalId = draft.linkedEntryId ?: error("退款必须关联原支出，请从支出详情点「退款」")
        val original = entryDao.byId(originalId) ?: error("原支出不存在")
        require(original.type == EntryType.EXPENSE) { "退款必须关联一笔支出" }
        require(original.ledgerId == draft.ledgerId) { "原支出不在当前账本" }
        val existing = entryDao.linkedTo(originalId)
            .filter { it.type == EntryType.REFUND && it.id != editingId }
            .sumOf { it.amountMinor }
        require(existing + draft.amountMinor <= original.amountMinor) {
            "退款总额不能超过原支出 ${Money.formatMinor(original.amountMinor)}"
        }
    }

    suspend fun logOperation(kind: String, detail: String, entryId: String? = null) {
        operationLogDao.insert(
            OperationLogEntity(
                id = newId("log"),
                kind = kind,
                detail = detail,
                entryId = entryId,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    private fun resolveAffectsAssets(draft: NewEntry, primary: AccountEntity?): Boolean = when {
        draft.source == EntrySource.IMPORT -> false
        draft.type == EntryType.TRANSFER -> true
        draft.affectsAssets != null -> draft.affectsAssets!!
        else -> primary != null
    }

    private fun buildEntryEntity(
        id: String,
        draft: NewEntry,
        affectsAssets: Boolean,
        now: Long,
    ): EntryEntity = EntryEntity(
        id = id,
        ledgerId = draft.ledgerId,
        type = draft.type,
        amountMinor = draft.amountMinor,
        categoryId = draft.categoryId,
        primaryAccountId = draft.primaryAccountId,
        counterAccountId = draft.counterAccountId,
        occurredAt = draft.occurredAt,
        timeKnown = draft.timeKnown,
        merchant = draft.merchant.trim(),
        note = draft.note.trim(),
        source = draft.source,
        importBatchId = draft.importBatchId,
        linkedEntryId = draft.linkedEntryId,
        externalKey = draft.externalKey,
        affectsAssets = affectsAssets,
        createdAt = now,
        updatedAt = now,
        currency = draft.currency,
        originalAmountMinor = draft.originalAmountMinor,
        rateMicros = draft.rateMicros,
        platformStatus = draft.platformStatus,
        splitsJson = draft.splitsJson,
        paymentsJson = draft.paymentsJson,
        counterAmountMinor = draft.counterAmountMinor,
        counterOriginalAmountMinor = draft.counterOriginalAmountMinor,
        counterRateMicros = draft.counterRateMicros,
    )

    private suspend fun validateSplitCategories(draft: NewEntry) {
        val splits = EntryMeta.splits(draft.splitsJson)
        EntryMeta.validateSplits(draft.amountMinor, splits)
        for (split in splits) {
            val id = split.categoryId ?: continue
            val category = categoryDao.byId(id) ?: error("拆分类别不存在")
            require(!category.archived) { "拆分类别「${category.name}」已停用" }
        }
    }

    private suspend fun validateMultiPayments(draft: NewEntry, primary: AccountEntity?) {
        val payments = EntryMeta.payments(draft.paymentsJson)
        EntryMeta.validatePayments(draft.amountMinor, payments)
        if (payments.isEmpty()) return
        require(draft.type in setOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.REFUND)) {
            "只有普通收支和退款支持多账户付款"
        }
        payments.forEach { payment ->
            val account = accountDao.byId(payment.accountId)?.account ?: error("付款账户不存在")
            require(!account.archived) { "付款账户「${account.name}」已归档" }
            if (draft.type == EntryType.INCOME) {
                require(account.type == AccountType.ASSET) { "收入需分配到资产账户" }
            }
        }
        if (primary != null) {
            require(payments.any { it.accountId == primary.id }) { "首个付款账户必须在分配中" }
        }
    }

    private fun validateCurrencies(draft: NewEntry, counter: AccountEntity?) {
        if (draft.currency != "CNY") {
            require(draft.rateMicros > 0) { "汇率必须大于 0" }
            val orig = draft.originalAmountMinor
            require(orig != null && orig > 0) { "外币记录需要原币金额" }
            val converted = CurrencyUnits.baseMinor(orig, draft.rateMicros)
            require(converted == draft.amountMinor) { "原币按汇率折算后与本币金额不一致" }
        }
        val counterMinor = draft.counterAmountMinor
        if (draft.type == EntryType.TRANSFER && counterMinor != null) {
            require(counterMinor > 0) { "转入金额必须大于 0" }
            val counterOriginal = draft.counterOriginalAmountMinor
            if (counterOriginal != null) {
                require(draft.counterRateMicros > 0) { "转入汇率必须大于 0" }
                val converted = CurrencyUnits.baseMinor(counterOriginal, draft.counterRateMicros)
                require(converted == counterMinor) { "转入原币折算后与本币金额不一致" }
            }
        } else if (counter != null && counter.currency != "CNY") {
            require(draft.amountMinor > 0) { "跨币种转账金额无效" }
        }
    }

    private suspend fun writeCrossCurrencyTransferMovements(
        entity: EntryEntity,
        primary: AccountEntity,
        counter: AccountEntity,
        now: Long,
    ) {
        accountDao.insertMovement(
            AccountMovementEntity(
                id = newId("mv"),
                accountId = primary.id,
                deltaMinor = AccountMath.delta(primary.type, "out", entity.amountMinor),
                kind = "transfer_out",
                reason = "转账至 ${counter.name}",
                sourceEntryId = entity.id,
                occurredAt = entity.occurredAt,
                createdAt = now,
            ),
        )
        accountDao.insertMovement(
            AccountMovementEntity(
                id = newId("mv"),
                accountId = counter.id,
                deltaMinor = AccountMath.delta(counter.type, "in", entity.counterAmountMinor ?: entity.amountMinor),
                kind = "transfer_in",
                reason = "来自 ${primary.name}",
                sourceEntryId = entity.id,
                occurredAt = entity.occurredAt,
                createdAt = now,
            ),
        )
    }

    private suspend fun writeMultiAccountMovements(
        entity: EntryEntity,
        payments: List<EntryPayment>,
        now: Long,
    ) {
        payments.forEach { payment ->
            val account = accountDao.byId(payment.accountId)?.account ?: return@forEach
            val partDraft = NewEntry(
                ledgerId = entity.ledgerId,
                type = entity.type,
                amountMinor = payment.amountMinor,
                primaryAccountId = payment.accountId,
                occurredAt = entity.occurredAt,
                affectsAssets = true,
            )
            AccountingRules.movements(partDraft, account, null, true)
                .forEach { plan -> insertMovement(entity, plan, now) }
        }
    }

    private suspend fun insertMovement(entity: EntryEntity, plan: MovementPlan, now: Long) {
        accountDao.insertMovement(
            AccountMovementEntity(
                id = newId("mv"),
                accountId = plan.account.id,
                deltaMinor = plan.deltaMinor,
                kind = plan.kind,
                reason = plan.reason,
                sourceEntryId = entity.id,
                occurredAt = entity.occurredAt,
                createdAt = now,
            ),
        )
    }

    companion object {
        fun newId(prefix: String): String = "$prefix-${UUID.randomUUID()}"
    }
}

/**
 * 历史数据修复（ensureSeed 启动与旧备份导入共用）：
 * 1) 开账日不应晚于今天；
 * 2) 期初为 0 的账户若已有早于开账日的资金流水，把开账日前移到最早一笔流水当天。
 */
suspend fun healOpeningDates(accountDao: AccountDao, now: Long = System.currentTimeMillis()) {
    val todayStart = dayStartOf(now)
    accountDao.allNow().forEach { stored ->
        var account = stored
        if (account.openingDate > todayStart) {
            account = account.copy(openingDate = todayStart)
            accountDao.update(account)
        }
        if (account.openingBalanceMinor != 0L) return@forEach
        val earliest = accountDao.earliestMovementAt(account.id) ?: return@forEach
        if (earliest >= account.openingDate) return@forEach
        accountDao.update(account.copy(openingDate = dayStartOf(earliest)))
    }
}

/** 某一时刻所在本地日的 0 点（毫秒）。开账日统一按本地日起算。 */
fun dayStartOf(millis: Long): Long {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
}
