package com.mochi.ledger.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LedgerEntity::class,
        AccountEntity::class,
        CategoryEntity::class,
        TagEntity::class,
        EntryEntity::class,
        EntryTagCrossRef::class,
        AccountMovementEntity::class,
        BudgetMonthEntity::class,
        BudgetCategoryEntity::class,
        RecurringRuleEntity::class,
        RecurringOccurrenceEntity::class,
        SavingsGoalEntity::class,
        SavingsAllocationEntity::class,
        LoanEntity::class,
        LoanPaymentEntity::class,
        ReimbursementEntity::class,
        ReimbursementReceiptEntity::class,
        ImportBatchEntity::class,
        ImportRowEntity::class,
        EntryAttachmentEntity::class,
        TrashEntryEntity::class,
        OperationLogEntity::class,
        InstallmentPlanEntity::class,
        InstallmentItemEntity::class,
        EntrySplitEntity::class,
        EntryPaymentEntity::class,
        EntryFtsEntity::class,
        EntryTemplateEntity::class,
        ImportCategoryRuleEntity::class,
        HiddenMemoryEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class MochiDatabase : RoomDatabase() {
    abstract fun ledgerDao(): LedgerDao
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun entryDao(): EntryDao
    abstract fun tagDao(): TagDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringDao(): RecurringDao
    abstract fun savingsDao(): SavingsDao
    abstract fun loanDao(): LoanDao
    abstract fun reimbursementDao(): ReimbursementDao
    abstract fun importDao(): ImportDao
    abstract fun entryExtraDao(): EntryExtraDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun trashDao(): TrashDao
    abstract fun operationLogDao(): OperationLogDao
    abstract fun installmentDao(): InstallmentDao
    abstract fun entrySplitDao(): EntrySplitDao
    abstract fun entryPaymentDao(): EntryPaymentDao
    abstract fun entryTemplateDao(): EntryTemplateDao
    abstract fun importRuleDao(): ImportRuleDao
    abstract fun hiddenMemoryDao(): HiddenMemoryDao

    companion object {
        const val NAME = "mochi_local.db"

        fun build(context: Context): MochiDatabase =
            Room.databaseBuilder(context.applicationContext, MochiDatabase::class.java, NAME)
                // 禁止 destructiveMigration：任何 schema 变化都必须显式迁移。
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                )
                .build()
    }
}
