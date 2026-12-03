package com.mochi.ledger.notification

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.RecurringReminderPlanner
import com.mochi.ledger.domain.RecurringSchedule
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

@HiltWorker
class RecurringReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val databaseHolder: MochiDatabaseHolder,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val db = databaseHolder.database
        return try {
            val today = LocalDate.now()
            val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val dao = db.recurringDao()
            val repo = MochiRepository(db)
            for (rule in dao.activeRules()) {
                if (rule.autoPost) {
                    // 自动模式补齐遗漏期数；occurrence 主键保证重复执行不会重复生成。
                    RecurringSchedule.dueDatesUpTo(rule, today).forEach { (due, key) ->
                        if (dao.occurrence(rule.id, key) == null) {
                            runCatching {
                                repo.confirmRecurring(
                                    rule.id,
                                    key,
                                    occurredAt = due.atTime(12, 0)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .toInstant().toEpochMilli(),
                                )
                            }
                        }
                    }
                    continue
                }
                val reminder = RecurringReminderPlanner.reminderFor(rule, today) ?: continue
                if (dao.occurrence(rule.id, reminder.periodKey) != null) continue
                if (prefs.getString(rule.id, null) == reminder.periodKey) continue
                if (RecurringNotifications.notify(applicationContext, reminder)) {
                    prefs.edit().putString(rule.id, reminder.periodKey).apply()
                }
            }
            // 信用卡还款提醒：3 天内到期且仍有欠款；同一账期只提醒一次。
            db.accountDao().allNow()
                .filter { it.subtype == com.mochi.ledger.data.AccountType.CREDIT && it.dueDay > 0 && !it.archived }
                .forEach { account ->
                    val cycle = runCatching { repo.creditCardCycle(account.id, today) }.getOrNull() ?: return@forEach
                    val days = java.time.temporal.ChronoUnit.DAYS.between(today, cycle.dueDate)
                    val key = "credit:${account.id}:${cycle.dueDate}"
                    if (days in 0..3 && cycle.balanceMinor > 0 && prefs.getString(key, null) == null) {
                        if (RecurringNotifications.notifyCreditDue(
                                applicationContext,
                                account.id,
                                account.name,
                                cycle.balanceMinor,
                                cycle.dueDate.toString(),
                                days,
                            )
                        ) {
                            prefs.edit().putString(key, "1").apply()
                        }
                    }
                }
            // 已配置账户的分期计划：到期自动生成还款转账和手续费支出；单期失败已记入操作日志。
            repo.autoPayDueInstallments(today)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val PREFS = "mochi_recurring_notifications"
    }
}
