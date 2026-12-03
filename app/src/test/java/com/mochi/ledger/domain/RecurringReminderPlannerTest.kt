package com.mochi.ledger.domain

import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.RecurringRuleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RecurringReminderPlannerTest {
    private val zone = ZoneId.systemDefault()
    private val start = LocalDate.of(2026, 1, 15).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun rule(reminderDaysBefore: Int = 3, enabled: Boolean = true) = RecurringRuleEntity(
        id = "rule-rent",
        ledgerId = "ledger-1",
        name = "房租",
        type = EntryType.EXPENSE,
        amountMinor = 240_000,
        categoryId = null,
        accountId = null,
        frequency = "monthly",
        dayOfMonth = 15,
        startDate = start,
        endDate = null,
        reminderDaysBefore = reminderDaysBefore,
        enabled = enabled,
        createdAt = start,
    )

    @Test
    fun remindsInsideLeadWindow() {
        val reminder = RecurringReminderPlanner.reminderFor(rule(), LocalDate.of(2026, 11, 12))
        assertEquals("2026-11", reminder?.periodKey)
        assertEquals(LocalDate.of(2026, 11, 15), reminder?.dueDate)
        assertEquals(3L, reminder?.daysUntilDue)
    }

    @Test
    fun doesNotRemindTooEarly() {
        assertNull(RecurringReminderPlanner.reminderFor(rule(), LocalDate.of(2026, 11, 11)))
    }

    @Test
    fun remindsOnDueDay() {
        val reminder = RecurringReminderPlanner.reminderFor(rule(), LocalDate.of(2026, 11, 15))
        assertEquals(0L, reminder?.daysUntilDue)
    }

    @Test
    fun disabledRuleNeverReminds() {
        assertNull(RecurringReminderPlanner.reminderFor(rule(enabled = false), LocalDate.of(2026, 11, 12)))
    }
}
