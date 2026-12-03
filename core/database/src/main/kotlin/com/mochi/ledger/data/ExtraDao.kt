package com.mochi.ledger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

/** 跨模块查询：搜索、记忆、回收站、附件、分期与整理操作。 */
@Dao
interface EntryExtraDao {
    @Query("SELECT DISTINCT note FROM entry WHERE ledgerId = :ledgerId AND note != '' ORDER BY occurredAt DESC LIMIT 200")
    suspend fun recentNotes(ledgerId: String): List<String>

    @Query("SELECT DISTINCT merchant FROM entry WHERE ledgerId = :ledgerId AND merchant != '' ORDER BY occurredAt DESC LIMIT 200")
    suspend fun recentMerchants(ledgerId: String): List<String>

    @Query(
        """
        SELECT * FROM entry WHERE ledgerId = :ledgerId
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
        LIMIT :limit OFFSET :offset
        """,
    )
    @Suppress("LongParameterList")
    suspend fun search(
        ledgerId: String,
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
        limit: Int,
        offset: Int,
    ): List<EntryEntity>

    @Query(
        """
        SELECT COUNT(*) FROM entry WHERE ledgerId = :ledgerId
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
        """,
    )
    suspend fun countSearch(
        ledgerId: String,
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
    ): Int

    @Query("SELECT COUNT(*) FROM entry WHERE categoryId = :categoryId")
    suspend fun countByCategory(categoryId: String): Int

    @Query("SELECT COUNT(*) FROM entry WHERE categoryId = :categoryId AND ledgerId = :ledgerId")
    suspend fun countByCategoryInLedger(categoryId: String, ledgerId: String): Int

    @Query("UPDATE entry SET categoryId = :toCategoryId, updatedAt = :now WHERE categoryId = :fromCategoryId")
    suspend fun reassignCategory(fromCategoryId: String, toCategoryId: String, now: Long)

    @Query("SELECT * FROM entry WHERE categoryId = :categoryId ORDER BY occurredAt DESC")
    suspend fun byCategory(categoryId: String): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE primaryAccountId = :accountId AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt")
    suspend fun byAccountAndRange(accountId: String, start: Long, end: Long): List<EntryEntity>

    @Query(
        "SELECT * FROM entry " +
            "WHERE (primaryAccountId = :accountId OR counterAccountId = :accountId) " +
            "AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt",
    )
    suspend fun forAccountRange(accountId: String, start: Long, end: Long): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE ledgerId = :ledgerId AND occurredAt >= :start AND occurredAt < :end ORDER BY occurredAt DESC")
    suspend fun forRange(ledgerId: String, start: Long, end: Long): List<EntryEntity>

    @Query("SELECT * FROM entry WHERE ledgerId = :ledgerId AND type = 'expense' ORDER BY occurredAt DESC LIMIT :limit")
    suspend fun recentExpenses(ledgerId: String, limit: Int): List<EntryEntity>

    @Query("SELECT * FROM account_movement WHERE sourceEntryId = :entryId ORDER BY occurredAt")
    suspend fun movementsOfEntry(entryId: String): List<AccountMovementEntity>

    @Query(
        "SELECT * FROM entry WHERE ledgerId = :ledgerId " +
            "AND merchant = :merchant AND type IN ('expense','income') " +
            "ORDER BY occurredAt DESC LIMIT 1",
    )
    suspend fun lastMerchantEntry(ledgerId: String, merchant: String): EntryEntity?
}

@Dao
interface AttachmentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(attachment: EntryAttachmentEntity)

    @Query("SELECT * FROM entry_attachment WHERE entryId = :entryId ORDER BY createdAt")
    suspend fun list(entryId: String): List<EntryAttachmentEntity>

    @Query("SELECT * FROM entry_attachment WHERE id = :id")
    suspend fun byId(id: String): EntryAttachmentEntity?

    @Query("DELETE FROM entry_attachment WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM entry_attachment WHERE entryId = :entryId")
    suspend fun deleteForEntry(entryId: String)

    @Query("SELECT COUNT(*) FROM entry_attachment WHERE entryId = :entryId")
    suspend fun countForEntry(entryId: String): Int
}

@Dao
interface TrashDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(trash: TrashEntryEntity)

    @Query("SELECT * FROM trash_entry ORDER BY deletedAt DESC")
    suspend fun all(): List<TrashEntryEntity>

    @Query("SELECT * FROM trash_entry WHERE id = :id")
    suspend fun byId(id: String): TrashEntryEntity?

    @Query("SELECT * FROM trash_entry WHERE groupKey = :groupKey ORDER BY deletedAt")
    suspend fun byGroup(groupKey: String): List<TrashEntryEntity>

    @Query("DELETE FROM trash_entry WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM trash_entry")
    suspend fun clear()
}

@Dao
interface OperationLogDao {
    @Insert
    suspend fun insert(log: OperationLogEntity)

    @Query("SELECT * FROM operation_log ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<OperationLogEntity>

    @Query("UPDATE operation_log SET entryId = NULL WHERE entryId = :entryId")
    suspend fun clearEntryRef(entryId: String)
}

@Dao
interface InstallmentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlan(plan: InstallmentPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<InstallmentItemEntity>)

    @Query("SELECT * FROM installment_plan WHERE ledgerId = :ledgerId ORDER BY createdAt DESC")
    suspend fun plans(ledgerId: String): List<InstallmentPlanEntity>

    @Query("SELECT * FROM installment_plan WHERE id = :id")
    suspend fun plan(id: String): InstallmentPlanEntity?

    @Query("SELECT * FROM installment_item WHERE planId = :planId ORDER BY periodIndex")
    suspend fun items(planId: String): List<InstallmentItemEntity>

    @Query("SELECT COUNT(*) FROM installment_item WHERE entryId = :entryId")
    suspend fun countEntryRefs(entryId: String): Int

    @Query("SELECT COUNT(*) FROM installment_plan WHERE sourceEntryId = :entryId")
    suspend fun countPlanSourceRefs(entryId: String): Int

    @Update
    suspend fun updateItem(item: InstallmentItemEntity)

    @Query("SELECT * FROM installment_item WHERE entryId IS NULL ORDER BY occurredAt")
    suspend fun unpaidItems(): List<InstallmentItemEntity>

    @Query("UPDATE installment_plan SET status = :status WHERE id = :id")
    suspend fun setStatus(id: String, status: String)

    @Query("DELETE FROM installment_plan WHERE id = :id")
    suspend fun deletePlan(id: String)

    @Query("DELETE FROM installment_item WHERE planId = :id")
    suspend fun deleteItems(id: String)

    @Query("UPDATE installment_plan SET categoryId = :targetId WHERE categoryId = :sourceId")
    suspend fun reassignCategory(sourceId: String, targetId: String)
}
