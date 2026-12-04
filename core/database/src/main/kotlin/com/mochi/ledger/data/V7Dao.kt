package com.mochi.ledger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EntrySplitDao {
    @Query("SELECT * FROM entry_split WHERE entryId = :entryId ORDER BY sortOrder, id")
    suspend fun forEntry(entryId: String): List<EntrySplitEntity>

    @Query("SELECT * FROM entry_split WHERE entryId IN (:entryIds) ORDER BY sortOrder, id")
    suspend fun forEntries(entryIds: List<String>): List<EntrySplitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(splits: List<EntrySplitEntity>)

    @Query("DELETE FROM entry_split WHERE entryId = :entryId")
    suspend fun deleteForEntry(entryId: String)

    @Query("UPDATE entry_split SET categoryId = :targetId WHERE categoryId = :sourceId")
    suspend fun reassignCategory(sourceId: String, targetId: String)

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM entry_split WHERE entryId = :entryId")
    suspend fun sumForEntry(entryId: String): Long
}

@Dao
interface EntryPaymentDao {
    @Query("SELECT * FROM entry_payment WHERE entryId = :entryId ORDER BY sortOrder, id")
    suspend fun forEntry(entryId: String): List<EntryPaymentEntity>

    @Query("SELECT * FROM entry_payment WHERE entryId IN (:entryIds) ORDER BY sortOrder, id")
    suspend fun forEntries(entryIds: List<String>): List<EntryPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(payments: List<EntryPaymentEntity>)

    @Query("DELETE FROM entry_payment WHERE entryId = :entryId")
    suspend fun deleteForEntry(entryId: String)

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM entry_payment WHERE entryId = :entryId")
    suspend fun sumForEntry(entryId: String): Long
}

@Dao
interface EntryTemplateDao {
    @Query("SELECT * FROM entry_template ORDER BY sortOrder, createdAt DESC")
    fun observeAll(): Flow<List<EntryTemplateEntity>>

    @Query("SELECT * FROM entry_template WHERE ledgerId = '' OR ledgerId = :ledgerId ORDER BY sortOrder, createdAt DESC")
    fun observeForLedger(ledgerId: String): Flow<List<EntryTemplateEntity>>

    @Query("SELECT * FROM entry_template ORDER BY sortOrder, createdAt DESC")
    suspend fun allNow(): List<EntryTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(template: EntryTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(templates: List<EntryTemplateEntity>)

    @Query("DELETE FROM entry_template WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM entry_template")
    suspend fun count(): Int
}

@Dao
interface ImportRuleDao {
    @Query("SELECT * FROM import_category_rule ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ImportCategoryRuleEntity>>

    @Query("SELECT * FROM import_category_rule ORDER BY createdAt DESC")
    suspend fun allNow(): List<ImportCategoryRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: ImportCategoryRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<ImportCategoryRuleEntity>)

    @Query("DELETE FROM import_category_rule WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM import_category_rule")
    suspend fun clearAll()
}

@Dao
interface HiddenMemoryDao {
    @Query("SELECT value FROM hidden_memory WHERE kind = :kind ORDER BY createdAt DESC")
    fun observeByKind(kind: String): Flow<List<String>>

    @Query("SELECT value FROM hidden_memory WHERE kind = :kind ORDER BY createdAt DESC")
    suspend fun valuesByKind(kind: String): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: HiddenMemoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<HiddenMemoryEntity>)

    @Query("DELETE FROM hidden_memory WHERE kind = :kind AND value = :value")
    suspend fun delete(kind: String, value: String)

    @Query("DELETE FROM hidden_memory")
    suspend fun clearAll()
}
