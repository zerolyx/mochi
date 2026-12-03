package com.mochi.ledger.di

import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.CoroutineDispatchers
import com.mochi.ledger.domain.MochiClock
import com.mochi.ledger.domain.SystemMochiClock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideDispatchers(): CoroutineDispatchers = object : CoroutineDispatchers {
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val main: CoroutineDispatcher = Dispatchers.Main
    }

    @Provides
    @Singleton
    fun provideClock(): MochiClock = SystemMochiClock

    @Provides
    fun provideRepository(holder: MochiDatabaseHolder): MochiRepository = MochiRepository(holder.database)
}
