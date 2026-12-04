package com.mochi.ledger.di

import android.content.Context
import com.mochi.ledger.data.RecurringReminderTrigger
import com.mochi.ledger.data.WidgetRefresher
import com.mochi.ledger.domain.CoroutineDispatchers
import com.mochi.ledger.domain.MochiClock
import com.mochi.ledger.domain.SystemMochiClock
import com.mochi.ledger.notification.RecurringReminderScheduler
import com.mochi.ledger.widget.MochiWidgetProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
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
    @Singleton
    fun provideWidgetRefresher(@ApplicationContext context: Context): WidgetRefresher =
        WidgetRefresher { runCatching { MochiWidgetProvider.refresh(context) } }

    @Provides
    @Singleton
    fun provideRecurringReminderTrigger(@ApplicationContext context: Context): RecurringReminderTrigger =
        RecurringReminderTrigger { RecurringReminderScheduler.checkNow(context) }
}
