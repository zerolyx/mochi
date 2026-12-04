package com.mochi.ledger.notification

import android.content.Context
import android.content.SharedPreferences
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.RecurringDao
import com.mochi.ledger.data.RecurringRuleEntity
import com.mochi.ledger.domain.RecurringReminderPlanner
import com.mochi.ledger.domain.RecurringSchedule
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private const val CREDIT_REMINDER_MAX_DAYS = 3L
private const val AUTO_POST_HOUR = 12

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
            processRecurringRules(dao, repo, prefs, today)
            processCreditCardReminders(db.accountDao().allNow(), repo, prefs, today)
            // 已配置账户的分期计划：到期自动生成还款转账和手续费支出；单期失败已记入操作日志。
            repo.autoPayDueInstallments(today)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    private suspend fun processRecurringRules(
        dao: RecurringDao,
        repo: MochiRepository,
        prefs: SharedPreferences,
        today: LocalDate,
    ) {
        dao.activeRules().forEach { rule ->
            processSingleRecurringRule(rule, dao, repo, prefs, today)
        }
    }

    private suspend fun processSingleRecurringRule(
        rule: RecurringRuleEntity,
        dao: RecurringDao,
        repo: MochiRepository,
        prefs: SharedPreferences,
        today: LocalDate,
    ) {
        if (rule.autoPost) {
            // 自动模式补齐遗漏期数；occurrence 主键保证重复执行不会重复生成。
            RecurringSchedule.dueDatesUpTo(rule, today).forEach { (due, key) ->
                if (dao.occurrence(rule.id, key) == null) {
                    val occurredAt = due.atTime(AUTO_POST_HOUR, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    runCatching { repo.confirmRecurring(rule.id, key, occurredAt = occurredAt) }
                }
            }
            return
        }
        val reminder = RecurringReminderPlanner.reminderFor(rule, today) ?: return
        if (dao.occurrence(rule.id, reminder.periodKey) != null) return
        if (prefs.getString(rule.id, null) == reminder.periodKey) return
        if (RecurringNotifications.notify(applicationContext, reminder)) {
            prefs.edit().putString(rule.id, reminder.periodKey).apply()
        }
    }

    private suspend fun processCreditCardReminders(
        accounts: List<com.mochi.ledger.data.AccountEntity>,
        repo: MochiRepository,
        prefs: SharedPreferences,
        today: LocalDate,
    ) {
        // 信用卡还款提醒：3 天内到期且仍有欠款；同一账期只提醒一次。
        accounts
            .filter { it.subtype == AccountType.CREDIT && it.dueDay > 0 && !it.archived }
            .forEach { account -> maybeNotifyCreditAccount(account, repo, prefs, today) }
    }

    private suspend fun maybeNotifyCreditAccount(
        account: com.mochi.ledger.data.AccountEntity,
        repo: MochiRepository,
        prefs: SharedPreferences,
        today: LocalDate,
    ) {
        val cycle = runCatching { repo.creditCardCycle(account.id, today) }.getOrNull() ?: return
        val days = ChronoUnit.DAYS.between(today, cycle.dueDate)
        val key = "credit:${account.id}:${cycle.dueDate}"
        val shouldNotify = days in 0L..CREDIT_REMINDER_MAX_DAYS &&
            cycle.balanceMinor > 0 &&
            prefs.getString(key, null) == null
        if (!shouldNotify) return
        val notified = RecurringNotifications.notifyCreditDue(
            context = applicationContext,
            accountId = account.id,
            accountName = account.name,
            amountMinor = cycle.balanceMinor,
            dueText = cycle.dueDate.toString(),
            daysUntilDue = days,
        )
        if (notified) {
            prefs.edit().putString(key, "1").apply()
        }
    }

    companion object {
        const val PREFS = "mochi_recurring_notifications"
    }
}
