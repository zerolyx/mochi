package com.mochi.ledger.data.di

import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountingCore
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.HealthRepository
import com.mochi.ledger.data.ImportRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.PlanningRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    fun provideAccountingCore(holder: MochiDatabaseHolder): AccountingCore = AccountingCore(holder.database)

    @Provides
    fun provideLedgerRepository(holder: MochiDatabaseHolder): LedgerRepository =
        LedgerRepository(holder.database, AccountingCore(holder.database))

    @Provides
    fun provideAccountRepository(holder: MochiDatabaseHolder): AccountRepository =
        AccountRepository(holder.database, AccountingCore(holder.database))

    @Provides
    fun provideEntryRepository(holder: MochiDatabaseHolder): EntryRepository =
        EntryRepository(holder.database, AccountingCore(holder.database))

    @Provides
    fun providePlanningRepository(holder: MochiDatabaseHolder): PlanningRepository =
        PlanningRepository(holder.database, AccountingCore(holder.database))

    @Provides
    fun provideImportRepository(holder: MochiDatabaseHolder): ImportRepository =
        ImportRepository(holder.database, AccountingCore(holder.database))

    @Provides
    fun provideHealthRepository(holder: MochiDatabaseHolder): HealthRepository =
        HealthRepository(holder.database)

    @Provides
    fun provideMochiRepository(holder: MochiDatabaseHolder): MochiRepository = MochiRepository(holder.database)
}
