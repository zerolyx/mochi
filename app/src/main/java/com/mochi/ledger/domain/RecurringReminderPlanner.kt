package com.mochi.ledger.domain

import com.mochi.ledger.data.RecurringRuleEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 固定开销的提醒窗口口径，与通知调度共用，避免 UI 说“提前 7 天”而系统不提醒。
 */
object RecurringReminderPlanner {
    data class Reminder(
        val rule: RecurringRuleEntity,
        val periodKey: String,
        val dueDate: LocalDate,
        val daysUntilDue: Long,
    )

    fun reminderFor(rule: RecurringRuleEntity, today: LocalDate): Reminder? {
        if (!rule.enabled) return null
        val due = RecurringSchedule.nextDueDate(rule, today) ?: return null
        val daysUntil = ChronoUnit.DAYS.between(today, due)
        val lead = rule.reminderDaysBefore.coerceAtLeast(0).toLong()
        if (daysUntil < 0 || daysUntil > lead) return null
        return Reminder(
            rule = rule,
            periodKey = RecurringSchedule.key(rule, due),
            dueDate = due,
            daysUntilDue = daysUntil,
        )
    }
}
