package com.mochi.ledger.data

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {
    @Query("SELECT * FROM ledger WHERE archived = 0 ORDER BY sortOrder, createdAt")
    fun observeActive(): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledger ORDER BY archived, sortOrder, createdAt")
    fun observeAll(): Flow<List<LedgerEntity>>

    @Query("SELECT * FROM ledger WHERE id = :id")
    suspend fun byId(id: String): LedgerEntity?

    @Query("SELECT * FROM ledger WHERE archived = 0 ORDER BY sortOrder, createdAt")
    suspend fun activeNow(): List<LedgerEntity>

    @Query("SELECT COUNT(*) FROM ledger WHERE archived = 0")
    suspend fun activeCount(): Int

    @Insert
    suspend fun insert(ledger: LedgerEntity)

    @Update
    suspend fun update(ledger: LedgerEntity)

    @Query("UPDATE ledger SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("UPDATE ledger SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)

    @Query("SELECT COUNT(*) FROM entry WHERE ledgerId = :ledgerId")
    suspend fun entryCount(ledgerId: String): Int
}

@Dao
interface AccountDao {
    @Query(
        """
        SELECT a.*, a.openingBalanceMinor + COALESCE((
            SELECT SUM(m.deltaMinor) FROM account_movement m
            WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate
        ), 0) AS balanceMinor
        FROM account a
        WHERE a.archived = 0
        ORDER BY CASE a.type WHEN 'asset' THEN 0 ELSE 1 END, a.sortOrder, a.createdAt
        """,
    )
    fun observeActive(): Flow<List<AccountWithBalance>>

    @Query(
        """
        SELECT a.*, a.openingBalanceMinor + COALESCE((
            SELECT SUM(m.deltaMinor) FROM account_movement m
            WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate
        ), 0) AS balanceMinor
        FROM account a WHERE a.id = :id
        """,
    )
    suspend fun byId(id: String): AccountWithBalance?

    @Query(
        """
        SELECT a.*, a.openingBalanceMinor + COALESCE((
            SELECT SUM(m.deltaMinor) FROM account_movement m
            WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate
        ), 0) AS balanceMinor
        FROM account a WHERE a.archived = 1 ORDER BY a.createdAt
        """,
    )
    fun observeArchived(): Flow<List<AccountWithBalance>>

    @Query(
        """
        SELECT COALESCE(SUM(
            a.openingBalanceMinor + COALESCE((
                SELECT SUM(m.deltaMinor) FROM account_movement m
                WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate
            ), 0)
        ), 0)
        FROM account a WHERE a.archived = 0 AND a.type = 'asset' AND a.includeInNetWorth = 1
        """,
    )
    suspend fun assetTotalNow(): Long

    @Query(
        """
        SELECT COALESCE(SUM(
            a.openingBalanceMinor + COALESCE((
                SELECT SUM(m.deltaMinor) FROM account_movement m
                WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate
            ), 0)
        ), 0)
        FROM account a WHERE a.archived = 0 AND a.type = 'liability' AND a.includeInNetWorth = 1
        """,
    )
    suspend fun liabilityTotalNow(): Long

    @Query(
        """
        SELECT COALESCE(SUM(
            a.openingBalanceMinor
            + COALESCE((
                SELECT SUM(m.deltaMinor) FROM account_movement m
                WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate AND m.occurredAt < :asOf
            ), 0)), 0)
        FROM account a WHERE a.type = 'asset' AND a.includeInNetWorth = 1 AND a.openingDate < :asOf
        """,
    )
    suspend fun assetTotalAt(asOf: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(
            a.openingBalanceMinor
            + COALESCE((
                SELECT SUM(m.deltaMinor) FROM account_movement m
                WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate AND m.occurredAt < :asOf
            ), 0)), 0)
        FROM account a WHERE a.type = 'liability' AND a.includeInNetWorth = 1 AND a.openingDate < :asOf
        """,
    )
    suspend fun liabilityTotalAt(asOf: Long): Long

    @Insert
    suspend fun insert(account: AccountEntity)

    @Update
    suspend fun update(account: AccountEntity)

    @Query("SELECT * FROM account ORDER BY archived, sortOrder, createdAt")
    suspend fun allNow(): List<AccountEntity>

    @Query("SELECT COUNT(*) FROM account_movement WHERE accountId = :accountId")
    suspend fun movementCount(accountId: String): Int

    @Query("SELECT DISTINCT accountId FROM account_movement WHERE accountId IN (:accountIds)")
    suspend fun accountIdsWithMovements(accountIds: List<String>): List<String>

    // 与 assetTotalAt 同口径：开账日不早于 asOf 时才计入期初；早于开账日的流水不计入余额。
    @Query(
        """
        SELECT CASE WHEN a.openingDate < :asOf THEN a.openingBalanceMinor ELSE 0 END + COALESCE((
            SELECT SUM(m.deltaMinor) FROM account_movement m
            WHERE m.accountId = a.id AND m.occurredAt >= a.openingDate AND m.occurredAt < :asOf
        ), 0)
        FROM account a WHERE a.id = :accountId
        """,
    )
    suspend fun balanceAt(accountId: String, asOf: Long): Long?

    @Query(
        """
        SELECT COALESCE(SUM(m.deltaMinor), 0) FROM account_movement m
        LEFT JOIN account a ON a.id = m.accountId
        WHERE m.accountId = :accountId AND m.occurredAt >= a.openingDate AND m.occurredAt < :asOf
        """,
    )
    suspend fun movementSumBefore(accountId: String, asOf: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(m.deltaMinor), 0) FROM account_movement m
        JOIN account a ON a.id = m.accountId
        WHERE m.accountId = :accountId AND m.kind = 'adjustment'
          AND m.occurredAt >= a.openingDate AND m.occurredAt < :asOf
        """,
    )
    suspend fun adjustmentSumBefore(accountId: String, asOf: Long): Long

    @Query("SELECT MIN(occurredAt) FROM account_movement WHERE accountId = :accountId")
    suspend fun earliestMovementAt(accountId: String): Long?

    /** 按流水种类统计区间净额：信用卡账期消费用它，合付只算本卡分摊，退款按本卡落账金额冲减。 */
    @Query(
        """
        SELECT COALESCE(SUM(deltaMinor), 0) FROM account_movement
        WHERE accountId = :accountId AND kind = :kind
          AND occurredAt >= :start AND occurredAt < :end
        """,
    )
    suspend fun movementSumInWindow(accountId: String, kind: String, start: Long, end: Long): Long

    @Query(
        """
        SELECT COUNT(*) FROM account_movement m
        JOIN account a ON a.id = m.accountId
        WHERE m.occurredAt < a.openingDate
        """,
    )
    suspend fun movementsBeforeOpeningCount(): Int

    @Insert
    suspend fun insertMovement(movement: AccountMovementEntity)

    @Insert
    suspend fun insertMovements(movements: List<AccountMovementEntity>)

    @Query("DELETE FROM account_movement WHERE sourceEntryId = :entryId")
    suspend fun deleteMovementsOfEntry(entryId: String)

    @Query(
        "SELECT * FROM account_movement WHERE accountId = :accountId " +
            "ORDER BY occurredAt DESC, createdAt DESC LIMIT :limit OFFSET :offset",
    )
    suspend fun movements(accountId: String, limit: Int, offset: Int): List<AccountMovementEntity>

    @Query("SELECT * FROM account_movement WHERE accountId = :accountId AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt")
    suspend fun movementsBetween(accountId: String, start: Long, end: Long): List<AccountMovementEntity>

    @Query("SELECT * FROM account_movement WHERE accountId = :accountId AND kind = 'adjustment' ORDER BY occurredAt DESC LIMIT :limit")
    suspend fun adjustments(accountId: String, limit: Int = 20): List<AccountMovementEntity>

    @Query(
        "SELECT COALESCE(SUM(deltaMinor), 0) FROM account_movement " +
            "WHERE accountId = :accountId AND occurredAt >= :from AND occurredAt < :to",
    )
    suspend fun movementSum(accountId: String, from: Long, to: Long): Long

    @Query("SELECT COALESCE(SUM(deltaMinor), 0) FROM account_movement WHERE accountId = :accountId AND kind = 'adjustment'")
    suspend fun adjustmentSum(accountId: String): Long

    @Query(
        """
        SELECT m.accountId AS accountId, COALESCE(SUM(m.deltaMinor), 0) AS totalMinor
        FROM account_movement m
        INNER JOIN account a ON a.id = m.accountId
        WHERE m.accountId IN (:accountIds)
        AND m.occurredAt >= a.openingDate
        AND m.occurredAt < :beforeMillis
        GROUP BY m.accountId
        """,
    )
    suspend fun movementSumsBefore(accountIds: List<String>, beforeMillis: Long): List<AccountDeltaSum>

    @Query(
        """
        SELECT m.*
        FROM account_movement m
        INNER JOIN account a ON a.id = m.accountId
        WHERE m.accountId IN (:accountIds)
        AND m.occurredAt >= MAX(:start, a.openingDate)
        AND m.occurredAt < :end
        ORDER BY m.occurredAt
        """,
    )
    suspend fun movementsForAccountsBetween(
        accountIds: List<String>,
        start: Long,
        end: Long,
    ): List<AccountMovementEntity>

    @Query("UPDATE account SET creditLimitMinor = :limitMinor WHERE id = :id")
    suspend fun updateCreditLimit(id: String, limitMinor: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM category ORDER BY entryType, CASE WHEN parentId IS NULL THEN 0 ELSE 1 END, sortOrder, name")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category ORDER BY entryType, CASE WHEN parentId IS NULL THEN 0 ELSE 1 END, sortOrder, name")
    suspend fun allNow(): List<CategoryEntity>

    @Query("SELECT * FROM category WHERE id = :id")
    suspend fun byId(id: String): CategoryEntity?

    @Query("SELECT COUNT(*) FROM category WHERE parentId = :parentId")
    suspend fun childCount(parentId: String): Int

    @Query("SELECT COUNT(*) FROM entry WHERE categoryId = :categoryId")
    suspend fun usageCount(categoryId: String): Int

    @Insert
    suspend fun insert(category: CategoryEntity)

    @Insert
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("UPDATE category SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: String, sortOrder: Int)

    @Query("UPDATE category SET iconKey = :iconKey WHERE id = :id")
    suspend fun updateIconKey(id: String, iconKey: String?)

    @Query("UPDATE category SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)

    @Query("UPDATE category SET parentId = :targetId WHERE parentId = :sourceId")
    suspend fun reassignChildren(sourceId: String, targetId: String)
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entry WHERE id = :id")
    suspend fun byId(id: String): EntryEntity?

    @Query(
        "SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) " +
            "AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt DESC, id DESC",
    )
    suspend fun between(ledgerIds: List<String>, start: Long, end: Long): List<EntryEntity>

    @Query(
        "SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) " +
            "AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt DESC, id DESC LIMIT :limit",
    )
    suspend fun betweenLimited(ledgerIds: List<String>, start: Long, end: Long, limit: Int): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) ORDER BY occurredAt DESC, id DESC LIMIT :limit")
    suspend fun recent(ledgerIds: List<String>, limit: Int): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) ORDER BY occurredAt DESC, id DESC")
    fun observeAll(ledgerIds: List<String>): Flow<List<EntryEntity>>

    /** 首页最近流水：LIMIT 下推到 SQLite，避免为 5 条摘要观察整本账。 */
    @Query("SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) ORDER BY occurredAt DESC, id DESC LIMIT :limit")
    fun observeRecent(ledgerIds: List<String>, limit: Int): Flow<List<EntryEntity>>

    @Query(
        "SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) " +
            "AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt DESC, id DESC",
    )
    fun observeBetween(ledgerIds: List<String>, start: Long, end: Long): Flow<List<EntryEntity>>

    @Query(
        "SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) " +
            "AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt DESC, id DESC LIMIT :limit OFFSET :offset",
    )
    fun observePage(ledgerIds: List<String>, start: Long, end: Long, limit: Int, offset: Int): Flow<List<EntryEntity>>

    @Query(
        "SELECT * FROM entry WHERE ledgerId IN (:ledgerIds) " +
            "AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt DESC, id DESC",
    )
    fun pagingSourceBetween(ledgerIds: List<String>, start: Long, end: Long): PagingSource<Int, EntryEntity>

    @Query("SELECT e.id FROM entry e JOIN entry_fts f ON e.rowid = f.rowid WHERE entry_fts MATCH :ftsQuery")
    suspend fun searchFtsIds(ftsQuery: String): List<String>

    @Query(
        """
        SELECT * FROM entry WHERE ledgerId IN (:ledgerIds)
        AND occurredAt >= :start AND occurredAt < :end
        AND (:type = 'all'
            OR (:type = 'special' AND type IN ('transfer', 'refund', 'reimbursement', 'loan_out', 'loan_in', 'loan_repay'))
            OR type = :type)
        AND (:categoryId IS NULL OR categoryId = :categoryId
            OR categoryId IN (SELECT id FROM category WHERE parentId = :categoryId)
            OR EXISTS (
                SELECT 1 FROM entry_split s
                INNER JOIN category split_cat ON split_cat.id = s.categoryId
                WHERE s.entryId = entry.id
                AND (split_cat.id = :categoryId OR split_cat.parentId = :categoryId)
            ))
        AND (:accountId IS NULL OR primaryAccountId = :accountId OR counterAccountId = :accountId)
        AND (:source IS NULL OR source = :source)
        AND (:minMinor IS NULL OR amountMinor >= :minMinor)
        AND (:maxMinor IS NULL OR amountMinor <= :maxMinor)
        AND (:query = ''
            OR merchant LIKE '%' || :query || '%'
            OR note LIKE '%' || :query || '%'
            OR EXISTS (SELECT 1 FROM category AS matched_category
                LEFT JOIN category AS parent_category ON parent_category.id = matched_category.parentId
                WHERE (matched_category.name LIKE '%' || :query || '%' OR parent_category.name LIKE '%' || :query || '%')
                AND (entry.categoryId = matched_category.id
                    OR EXISTS (SELECT 1 FROM entry_split s WHERE s.entryId = entry.id AND s.categoryId = matched_category.id)))
            OR primaryAccountId IN (SELECT id FROM account WHERE name LIKE '%' || :query || '%')
            OR counterAccountId IN (SELECT id FROM account WHERE name LIKE '%' || :query || '%')
            OR printf('%.2f', amountMinor / 100.0) LIKE '%' || REPLACE(:query, ',', '') || '%')
        ORDER BY occurredAt DESC, id DESC
        """,
    )
    fun observeSearch(
        ledgerIds: List<String>,
        start: Long,
        end: Long,
        type: String,
        categoryId: String?,
        accountId: String?,
        source: String?,
        minMinor: Long?,
        maxMinor: Long?,
        query: String,
    ): Flow<List<EntryEntity>>

    @Query(
        """
        SELECT * FROM entry WHERE ledgerId IN (:ledgerIds)
        AND occurredAt >= :start AND occurredAt < :end
        AND (:type = 'all' OR type = :type)
        AND (:categoryId IS NULL OR categoryId = :categoryId
            OR categoryId IN (SELECT id FROM category WHERE parentId = :categoryId)
            OR EXISTS (
                SELECT 1 FROM entry_split s
                INNER JOIN category split_cat ON split_cat.id = s.categoryId
                WHERE s.entryId = entry.id
                AND (split_cat.id = :categoryId OR split_cat.parentId = :categoryId)
            ))
        AND (:accountId IS NULL OR primaryAccountId = :accountId OR counterAccountId = :accountId)
        AND (:source IS NULL OR source = :source)
        AND (:minMinor IS NULL OR amountMinor >= :minMinor)
        AND (:maxMinor IS NULL OR amountMinor <= :maxMinor)
        AND (:tagId IS NULL OR id IN (SELECT entryId FROM entry_tag WHERE tagId = :tagId))
        AND (:importBatchId IS NULL OR entry.importBatchId = :importBatchId)
        AND (:query = '' OR merchant LIKE '%' || :query || '%'
            OR note LIKE '%' || :query || '%'
            OR EXISTS (SELECT 1 FROM category AS matched_category
                LEFT JOIN category AS parent_category ON parent_category.id = matched_category.parentId
                WHERE (matched_category.name LIKE '%' || :query || '%' OR parent_category.name LIKE '%' || :query || '%')
                AND (entry.categoryId = matched_category.id
                    OR EXISTS (SELECT 1 FROM entry_split s WHERE s.entryId = entry.id AND s.categoryId = matched_category.id)))
            OR primaryAccountId IN (SELECT id FROM account WHERE name LIKE '%' || :query || '%')
            OR counterAccountId IN (SELECT id FROM account WHERE name LIKE '%' || :query || '%')
            OR printf('%.2f', amountMinor / 100.0) LIKE '%' || REPLACE(:query, ',', '') || '%')
        ORDER BY occurredAt DESC, id DESC
        """,
    )
    @Suppress("LongParameterList")
    fun observeSearchTagged(
        ledgerIds: List<String>,
        start: Long,
        end: Long,
        type: String,
        categoryId: String?,
        accountId: String?,
        source: String?,
        minMinor: Long?,
        maxMinor: Long?,
        tagId: String?,
        query: String,
        importBatchId: String? = null,
    ): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entry WHERE linkedEntryId = :entryId ORDER BY occurredAt DESC")
    suspend fun linkedTo(entryId: String): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE id IN (SELECT entryId FROM entry_split WHERE categoryId = :categoryId)")
    suspend fun withSplitCategory(categoryId: String): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE id IN (:ids)")
    suspend fun byIds(ids: List<String>): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE importBatchId = :batchId ORDER BY occurredAt DESC")
    suspend fun byImportBatch(batchId: String): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE ledgerId = :ledgerId AND importBatchId = :batchId ORDER BY occurredAt DESC")
    fun observeByImportBatch(ledgerId: String, batchId: String): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entry WHERE externalKey = :key AND ledgerId = :ledgerId")
    suspend fun byExternalKey(ledgerId: String, key: String): List<EntryEntity>

    @Query("SELECT externalKey FROM entry WHERE ledgerId = :ledgerId AND externalKey IN (:keys) AND externalKey IS NOT NULL")
    suspend fun existingExternalKeys(ledgerId: String, keys: List<String>): List<String>

    @Query("SELECT * FROM entry WHERE ledgerId = :ledgerId AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt DESC")
    suspend fun month(ledgerId: String, start: Long, end: Long): List<EntryEntity>

    @Query("SELECT COUNT(*) FROM entry WHERE ledgerId = :ledgerId AND occurredAt >= :start AND occurredAt < :end")
    suspend fun countBetween(ledgerId: String, start: Long, end: Long): Int

    @Insert
    suspend fun insert(entry: EntryEntity)

    @Insert
    suspend fun insertAll(entries: List<EntryEntity>)

    @Update
    suspend fun update(entry: EntryEntity)

    @Query("DELETE FROM entry WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM entry WHERE importBatchId = :batchId")
    suspend fun deleteByBatch(batchId: String)

    @Query("SELECT COUNT(*) FROM entry WHERE ledgerId = :ledgerId")
    suspend fun countForLedger(ledgerId: String): Int

    @Query("SELECT DISTINCT merchant FROM entry WHERE ledgerId = :ledgerId AND merchant != '' ORDER BY occurredAt DESC LIMIT 200")
    suspend fun recentMerchants(ledgerId: String): List<String>
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tag WHERE ledgerId = :ledgerId ORDER BY sortOrder, createdAt")
    fun observe(ledgerId: String): Flow<List<TagEntity>>

    @Query("SELECT * FROM tag WHERE ledgerId = :ledgerId ORDER BY sortOrder, createdAt")
    suspend fun allNow(ledgerId: String): List<TagEntity>

    @Update
    suspend fun update(tag: TagEntity)

    @Query("SELECT * FROM tag WHERE id = :id")
    suspend fun byId(id: String): TagEntity?

    @Query("SELECT * FROM tag WHERE ledgerId = :ledgerId AND name = :name")
    suspend fun byName(ledgerId: String, name: String): TagEntity?

    @Insert
    suspend fun insert(tag: TagEntity)

    @Query("DELETE FROM entry_tag WHERE tagId = :tagId")
    suspend fun unlinkAll(tagId: String)

    @Query("DELETE FROM tag WHERE id = :id")
    suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun link(cross: EntryTagCrossRef)

    @Query("DELETE FROM entry_tag WHERE entryId = :entryId")
    suspend fun clearEntry(entryId: String)

    @Query("DELETE FROM entry_tag WHERE entryId = :entryId AND tagId = :tagId")
    suspend fun unlink(entryId: String, tagId: String)

    @Query("SELECT tagId FROM entry_tag WHERE entryId = :entryId")
    suspend fun tagIdsOf(entryId: String): List<String>

    @Query("SELECT t.* FROM tag t INNER JOIN entry_tag et ON t.id = et.tagId WHERE et.entryId = :entryId")
    suspend fun tagsOf(entryId: String): List<TagEntity>

    @Query("SELECT COUNT(*) FROM entry_tag WHERE tagId = :tagId")
    suspend fun usageCount(tagId: String): Int

    @Query("SELECT entryId FROM entry_tag WHERE tagId = :tagId")
    suspend fun entryIdsWithTag(tagId: String): List<String>

    @Query(
        "SELECT et.entryId AS entryId, t.name AS name FROM entry_tag et " +
            "INNER JOIN tag t ON t.id = et.tagId ORDER BY t.name",
    )
    suspend fun allEntryTagNames(): List<EntryTagName>

    @Query(
        "SELECT et.entryId AS entryId, t.name AS name FROM entry_tag et " +
            "INNER JOIN tag t ON t.id = et.tagId " +
            "INNER JOIN entry e ON e.id = et.entryId " +
            "WHERE e.ledgerId IN (:ledgerIds) " +
            "AND e.occurredAt >= :start AND e.occurredAt < :end " +
            "ORDER BY t.name",
    )
    suspend fun entryTagNamesBetween(ledgerIds: List<String>, start: Long, end: Long): List<EntryTagName>
}

data class EntryTagName(val entryId: String, val name: String)

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budget_month WHERE ledgerId = :ledgerId AND yearMonth = :yearMonth")
    suspend fun month(ledgerId: String, yearMonth: String): BudgetMonthEntity?

    @Query("SELECT * FROM budget_category WHERE ledgerId = :ledgerId AND yearMonth = :yearMonth")
    suspend fun categories(ledgerId: String, yearMonth: String): List<BudgetCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonth(budget: BudgetMonthEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(budget: BudgetCategoryEntity)

    @Query("DELETE FROM budget_category WHERE ledgerId = :ledgerId AND yearMonth = :yearMonth AND categoryId = :categoryId")
    suspend fun deleteCategory(ledgerId: String, yearMonth: String, categoryId: String)

    @Query("SELECT * FROM budget_category WHERE categoryId = :categoryId")
    suspend fun byCategory(categoryId: String): List<BudgetCategoryEntity>
}

@Dao
interface RecurringDao {
    @Query("SELECT * FROM recurring_rule WHERE ledgerId = :ledgerId ORDER BY enabled DESC, createdAt")
    fun observe(ledgerId: String): Flow<List<RecurringRuleEntity>>

    @Query("SELECT * FROM recurring_rule WHERE ledgerId = :ledgerId ORDER BY enabled DESC, createdAt")
    suspend fun allNow(ledgerId: String): List<RecurringRuleEntity>

    @Query("SELECT * FROM recurring_rule WHERE enabled = 1")
    suspend fun activeRules(): List<RecurringRuleEntity>

    @Query("SELECT * FROM recurring_rule WHERE id = :id")
    suspend fun byId(id: String): RecurringRuleEntity?

    @Insert
    suspend fun insert(rule: RecurringRuleEntity)

    @Update
    suspend fun update(rule: RecurringRuleEntity)

    @Query("DELETE FROM recurring_rule WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE recurring_rule SET categoryId = :targetId WHERE categoryId = :sourceId")
    suspend fun reassignCategory(sourceId: String, targetId: String)

    @Query("DELETE FROM recurring_occurrence WHERE ruleId = :ruleId")
    suspend fun deleteOccurrences(ruleId: String)

    @Query("SELECT COUNT(*) FROM recurring_occurrence WHERE entryId = :entryId")
    suspend fun countEntryRefs(entryId: String): Int

    @Query("SELECT * FROM recurring_occurrence WHERE ruleId = :ruleId AND periodKey = :periodKey")
    suspend fun occurrence(ruleId: String, periodKey: String): RecurringOccurrenceEntity?

    @Query("SELECT * FROM recurring_occurrence WHERE ruleId = :ruleId")
    suspend fun occurrences(ruleId: String): List<RecurringOccurrenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOccurrence(occurrence: RecurringOccurrenceEntity)
}

@Dao
interface SavingsDao {
    @Query(
        """
        SELECT g.*, COALESCE((SELECT SUM(a.amountMinor) FROM savings_allocation a WHERE a.goalId = g.id), 0) AS savedMinor
        FROM savings_goal g WHERE g.ledgerId = :ledgerId ORDER BY g.status, g.createdAt
        """,
    )
    fun observe(ledgerId: String): Flow<List<SavingsGoalWithSaved>>

    @Query(
        """
        SELECT g.*, COALESCE((SELECT SUM(a.amountMinor) FROM savings_allocation a WHERE a.goalId = g.id), 0) AS savedMinor
        FROM savings_goal g WHERE g.id = :id
        """,
    )
    suspend fun byId(id: String): SavingsGoalWithSaved?

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM savings_allocation WHERE goalId = :goalId")
    suspend fun saved(goalId: String): Long

    @Insert
    suspend fun insertGoal(goal: SavingsGoalEntity)

    @Update
    suspend fun updateGoal(goal: SavingsGoalEntity)

    @Insert
    suspend fun insertAllocation(allocation: SavingsAllocationEntity)

    @Query("SELECT * FROM savings_allocation WHERE goalId = :goalId ORDER BY createdAt")
    suspend fun allocations(goalId: String): List<SavingsAllocationEntity>

    @Query("SELECT COUNT(*) FROM savings_allocation WHERE entryId = :entryId")
    suspend fun countEntryRefs(entryId: String): Int
}

@Dao
interface LoanDao {
    @Query(
        """
        SELECT l.*, COALESCE((SELECT SUM(p.principalMinor) FROM loan_payment p WHERE p.loanId = l.id), 0) AS paidMinor
        FROM loan l WHERE l.ledgerId = :ledgerId ORDER BY l.status, l.occurredAt DESC
        """,
    )
    fun observe(ledgerId: String): Flow<List<LoanWithPaid>>

    @Query("SELECT * FROM loan WHERE id = :id")
    suspend fun byId(id: String): LoanEntity?

    @Insert
    suspend fun insert(loan: LoanEntity)

    @Update
    suspend fun update(loan: LoanEntity)

    @Insert
    suspend fun insertPayment(payment: LoanPaymentEntity)

    @Query("SELECT * FROM loan_payment WHERE loanId = :loanId ORDER BY occurredAt")
    suspend fun payments(loanId: String): List<LoanPaymentEntity>

    @Query("SELECT COUNT(*) FROM loan WHERE entryId = :entryId")
    suspend fun countEntryRefs(entryId: String): Int

    @Query("SELECT COUNT(*) FROM loan_payment WHERE entryId = :entryId")
    suspend fun countPaymentRefs(entryId: String): Int

    @Query("DELETE FROM loan_payment WHERE loanId = :loanId")
    suspend fun deletePayments(loanId: String)

    @Query("DELETE FROM loan WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ReimbursementDao {
    @Query("SELECT * FROM reimbursement WHERE ledgerId = :ledgerId ORDER BY status, createdAt DESC")
    fun observe(ledgerId: String): Flow<List<ReimbursementEntity>>

    @Query("SELECT * FROM reimbursement WHERE id = :id")
    suspend fun byId(id: String): ReimbursementEntity?

    @Query("SELECT * FROM reimbursement WHERE originalEntryId = :entryId")
    suspend fun byOriginal(entryId: String): List<ReimbursementEntity>

    @Insert
    suspend fun insert(claim: ReimbursementEntity)

    @Update
    suspend fun update(claim: ReimbursementEntity)

    @Query("DELETE FROM reimbursement WHERE id = :id")
    suspend fun delete(id: String)

    @Insert
    suspend fun insertReceipt(receipt: ReimbursementReceiptEntity)

    @Query("SELECT * FROM reimbursement_receipt WHERE claimId = :claimId ORDER BY occurredAt")
    suspend fun receipts(claimId: String): List<ReimbursementReceiptEntity>

    @Query("SELECT COUNT(*) FROM reimbursement_receipt WHERE entryId = :entryId")
    suspend fun countEntryRefs(entryId: String): Int
}

@Dao
interface ImportDao {
    @Query("SELECT * FROM import_batch WHERE ledgerId = :ledgerId ORDER BY createdAt DESC")
    fun observeBatches(ledgerId: String): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batch WHERE id = :id")
    suspend fun batch(id: String): ImportBatchEntity?

    @Query("SELECT * FROM import_batch WHERE fileHash = :hash AND ledgerId = :ledgerId ORDER BY createdAt DESC LIMIT 1")
    suspend fun batchByHash(ledgerId: String, hash: String): ImportBatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(batch: ImportBatchEntity)

    @Update
    suspend fun updateBatch(batch: ImportBatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRows(rows: List<ImportRowEntity>)

    @Update
    suspend fun updateRow(row: ImportRowEntity)

    @Query("SELECT * FROM import_row WHERE batchId = :batchId ORDER BY rowIndex")
    suspend fun rows(batchId: String): List<ImportRowEntity>

    @Query("SELECT * FROM import_row WHERE batchId = :batchId AND status = :status ORDER BY rowIndex")
    suspend fun rowsByStatus(batchId: String, status: String): List<ImportRowEntity>

    @Query("SELECT * FROM import_row WHERE id = :id")
    suspend fun row(id: String): ImportRowEntity?

    @Query("UPDATE import_row SET status = :status, entryId = :entryId, message = :message WHERE id = :id")
    suspend fun markRow(id: String, status: String, entryId: String?, message: String)

    @Query("DELETE FROM import_row WHERE batchId = :batchId")
    suspend fun deleteRows(batchId: String)

    @Query(
        """
        UPDATE import_row SET
            undoStatus = :undoStatus,
            status = CASE WHEN :undoStatus = 'undone' THEN 'undone' ELSE status END,
            entryId = CASE WHEN :undoStatus = 'undone' THEN NULL ELSE entryId END
        WHERE batchId = :batchId
        """,
    )
    suspend fun markUndoStatus(batchId: String, undoStatus: String)

    @Query("SELECT * FROM import_row WHERE batchId = :batchId AND entryId = :entryId")
    suspend fun rowByEntry(batchId: String, entryId: String): List<ImportRowEntity>

    @Query("DELETE FROM import_batch WHERE id = :batchId")
    suspend fun deleteBatch(batchId: String)

    @Query("SELECT COUNT(*) FROM import_row WHERE batchId = :batchId AND status = :status")
    suspend fun countRows(batchId: String, status: String): Int
}
