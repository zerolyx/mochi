package com.mochi.ledger.data.di

import com.mochi.ledger.data.AccountDao
import com.mochi.ledger.data.AttachmentDao
import com.mochi.ledger.data.BudgetDao
import com.mochi.ledger.data.CategoryDao
import com.mochi.ledger.data.EntryDao
import com.mochi.ledger.data.EntryExtraDao
import com.mochi.ledger.data.EntryPaymentDao
import com.mochi.ledger.data.EntrySplitDao
import com.mochi.ledger.data.EntryTemplateDao
import com.mochi.ledger.data.HiddenMemoryDao
import com.mochi.ledger.data.ImportDao
import com.mochi.ledger.data.ImportRuleDao
import com.mochi.ledger.data.InstallmentDao
import com.mochi.ledger.data.LedgerDao
import com.mochi.ledger.data.LoanDao
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.OperationLogDao
import com.mochi.ledger.data.RecurringDao
import com.mochi.ledger.data.ReimbursementDao
import com.mochi.ledger.data.SavingsDao
import com.mochi.ledger.data.TagDao
import com.mochi.ledger.data.TrashDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    fun provideDatabase(holder: MochiDatabaseHolder): MochiDatabase = holder.database

    @Provides fun provideLedgerDao(db: MochiDatabase): LedgerDao = db.ledgerDao()
    @Provides fun provideAccountDao(db: MochiDatabase): AccountDao = db.accountDao()
    @Provides fun provideCategoryDao(db: MochiDatabase): CategoryDao = db.categoryDao()
    @Provides fun provideEntryDao(db: MochiDatabase): EntryDao = db.entryDao()
    @Provides fun provideTagDao(db: MochiDatabase): TagDao = db.tagDao()
    @Provides fun provideBudgetDao(db: MochiDatabase): BudgetDao = db.budgetDao()
    @Provides fun provideRecurringDao(db: MochiDatabase): RecurringDao = db.recurringDao()
    @Provides fun provideSavingsDao(db: MochiDatabase): SavingsDao = db.savingsDao()
    @Provides fun provideLoanDao(db: MochiDatabase): LoanDao = db.loanDao()
    @Provides fun provideReimbursementDao(db: MochiDatabase): ReimbursementDao = db.reimbursementDao()
    @Provides fun provideImportDao(db: MochiDatabase): ImportDao = db.importDao()
    @Provides fun provideEntryExtraDao(db: MochiDatabase): EntryExtraDao = db.entryExtraDao()
    @Provides fun provideAttachmentDao(db: MochiDatabase): AttachmentDao = db.attachmentDao()
    @Provides fun provideTrashDao(db: MochiDatabase): TrashDao = db.trashDao()
    @Provides fun provideOperationLogDao(db: MochiDatabase): OperationLogDao = db.operationLogDao()
    @Provides fun provideInstallmentDao(db: MochiDatabase): InstallmentDao = db.installmentDao()
    @Provides fun provideEntrySplitDao(db: MochiDatabase): EntrySplitDao = db.entrySplitDao()
    @Provides fun provideEntryPaymentDao(db: MochiDatabase): EntryPaymentDao = db.entryPaymentDao()
    @Provides fun provideEntryTemplateDao(db: MochiDatabase): EntryTemplateDao = db.entryTemplateDao()
    @Provides fun provideImportRuleDao(db: MochiDatabase): ImportRuleDao = db.importRuleDao()
    @Provides fun provideHiddenMemoryDao(db: MochiDatabase): HiddenMemoryDao = db.hiddenMemoryDao()
}
