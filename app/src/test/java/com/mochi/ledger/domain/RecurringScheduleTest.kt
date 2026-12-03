package com.mochi.ledger.domain

import com.mochi.ledger.data.RecurringRuleEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 固定开销到期日：间隔规则不能随短月漂移，也不能忽略用户设置的「每月几号」。 */
class RecurringScheduleTest {
    private val zone = ZoneId.systemDefault()

    private fun rule(
        start: LocalDate,
        frequency: String = "monthly",
        day: Int = start.dayOfMonth,
        intervalUnit: String = "month",
        intervalCount: Int = 1,
        end: LocalDate? = null,
    ) = RecurringRuleEntity(
        id = "rule-1",
        ledgerId = "ledger-1",
        name = "test",
        type = "expense",
        amountMinor = 100,
        categoryId = null,
        accountId = null,
        frequency = frequency,
        dayOfMonth = day,
        startDate = start.atStartOfDay(zone).toInstant().toEpochMilli(),
        endDate = end?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
        reminderDaysBefore = 7,
        enabled = true,
        createdAt = start.atStartOfDay(zone).toInstant().toEpochMilli(),
        intervalUnit = intervalUnit,
        intervalCount = intervalCount,
        autoPost = false,
    )

    @Test
    fun everyTwoMonthsFromMonthEndKeepsMonthEnd() {
        val r = rule(LocalDate.of(2026, 1, 31), day = 31, intervalCount = 2)
        val dues = RecurringSchedule.dueDatesUpTo(r, LocalDate.of(2026, 6, 1)).map { it.first }
        assertEquals(
            listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 5, 31)),
            dues,
        )
        assertEquals(
            LocalDate.of(2026, 5, 31),
            RecurringSchedule.nextDueDate(r, LocalDate.of(2026, 4, 1)),
        )
    }

    @Test
    fun monthIntervalHonorsConfiguredDayOfMonth() {
        val r = rule(LocalDate.of(2026, 11, 20), day = 31, intervalCount = 2)
        assertEquals(
            LocalDate.of(2026, 11, 30),
            RecurringSchedule.nextDueDate(r, LocalDate.of(2026, 11, 25)),
        )
        val dues = RecurringSchedule.dueDatesUpTo(r, LocalDate.of(2027, 2, 1)).map { it.first }
        assertEquals(
            listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2027, 1, 31)),
            dues,
        )
    }

    @Test
    fun monthlyClampsShortMonthThenReturnsToConfiguredDay() {
        val r = rule(LocalDate.of(2026, 1, 31), day = 31)
        val dues = RecurringSchedule.dueDatesUpTo(r, LocalDate.of(2026, 4, 1)).map { it.first }
        assertEquals(
            listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31)),
            dues,
        )
    }

    @Test
    fun weeklyRuleAnchorsOnStartWeekday() {
        val r = rule(LocalDate.of(2026, 11, 4), frequency = "weekly", day = 4)
        assertEquals(
            LocalDate.of(2026, 11, 25),
            RecurringSchedule.nextDueDate(r, LocalDate.of(2026, 11, 20)),
        )
    }

    @Test
    fun intervalOccurrenceKeysCarryExactDate() {
        val r = rule(LocalDate.of(2026, 1, 31), day = 31, intervalCount = 2)
        val dues = RecurringSchedule.dueDatesUpTo(r, LocalDate.of(2026, 3, 31))
        assertEquals("I:2026-01-31", dues[0].second)
        assertTrue(dues.all { it.second.startsWith("I:") })
    }
}
