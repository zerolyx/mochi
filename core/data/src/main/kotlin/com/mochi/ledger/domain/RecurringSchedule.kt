package com.mochi.ledger.domain

import com.mochi.ledger.data.RecurringRuleEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.WeekFields

/**
 * 周期规则的日期口径：月底按短月截断、起始日之前不出账、结束日当天仍可确认。
 * UI 与仓储共用同一套计算，避免「列表显示 31 日、确认却落在 1 日」。
 */
object RecurringSchedule {
    fun effectiveUnit(rule: RecurringRuleEntity): String {
        if (rule.intervalCount == 1 && rule.intervalUnit == "month") {
            return when (rule.frequency) {
                "weekly" -> "week"
                "yearly" -> "year"
                else -> "month"
            }
        }
        return rule.intervalUnit
    }

    fun key(date: LocalDate, frequency: String): String = when (frequency) {
        "weekly" -> {
            val week = date.get(WeekFields.ISO.weekOfWeekBasedYear())
            val year = date.get(WeekFields.ISO.weekBasedYear())
            "%04d-W%02d".format(year, week)
        }
        "yearly" -> date.year.toString()
        else -> "%04d-%02d".format(date.year, date.monthValue)
    }

    /** 间隔模式用具体日期做 key，避免同月多期互相覆盖。 */
    fun key(rule: RecurringRuleEntity, date: LocalDate): String =
        if (effectiveUnit(rule) == "day" || rule.intervalCount > 1) "I:$date" else key(date, rule.frequency)

    fun dueDate(rule: RecurringRuleEntity, key: String): LocalDate? {
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(rule.startDate).atZone(zone).toLocalDate()
        val end = rule.endDate?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        if (key.startsWith("I:")) {
            val date = runCatching { LocalDate.parse(key.removePrefix("I:")) }.getOrNull() ?: return null
            return date.takeIf { isWithinBounds(it, start, end) }
        }
        val due = computeScheduledDue(rule, key, start) ?: return null
        return due.takeIf { isWithinBounds(it, start, end) }
    }

    private fun isWithinBounds(date: LocalDate, start: LocalDate, end: LocalDate?): Boolean =
        !date.isBefore(start) && (end == null || !date.isAfter(end))

    private fun computeScheduledDue(rule: RecurringRuleEntity, key: String, start: LocalDate): LocalDate? =
        when (rule.frequency) {
            "weekly" -> {
                val parts = key.split("-W")
                val year = parts.getOrNull(0)?.toIntOrNull()
                val week = if (parts.size == 2) parts[1].toIntOrNull() else null
                if (year == null || week == null) {
                    null
                } else {
                    LocalDate.of(year, 1, 4)
                        .with(WeekFields.ISO.weekOfWeekBasedYear(), week.toLong())
                        .with(DayOfWeek.MONDAY)
                        .plusDays((start.dayOfWeek.value - 1).toLong())
                }
            }
            "yearly" -> key.toIntOrNull()?.let { year ->
                val month = start.month
                val day = minOf(start.dayOfMonth, YearMonth.of(year, month).lengthOfMonth())
                LocalDate.of(year, month, day)
            }
            else -> runCatching { YearMonth.parse(key) }.getOrNull()?.let { ym ->
                ym.atDay(minOf(rule.dayOfMonth, ym.lengthOfMonth()))
            }
        }

    /** 下一次到期日（含今天）；找不到返回 null。 */
    fun nextDueDate(rule: RecurringRuleEntity, today: LocalDate = LocalDate.now()): LocalDate? {
        val start = Instant.ofEpochMilli(rule.startDate).atZone(ZoneId.systemDefault()).toLocalDate()
        val end = rule.endDate?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        val unit = effectiveUnit(rule)
        if (unit == "day" || rule.intervalCount > 1) {
            return nextIntervalDueDate(rule, start, end, unit, today)
        }
        var cursor = today
        val attempts = when (rule.frequency) {
            "weekly" -> 10
            "yearly" -> 3
            else -> 14
        }
        repeat(attempts) {
            val due = candidateForCursor(rule, start, cursor)
            if (!due.isBefore(today) && isWithinBounds(due, start, end)) return due
            cursor = advanceCursor(cursor, rule.frequency)
        }
        return null
    }

    private fun nextIntervalDueDate(
        rule: RecurringRuleEntity,
        start: LocalDate,
        end: LocalDate?,
        unit: String,
        today: LocalDate,
    ): LocalDate? {
        repeat(5000) { index ->
            val due = step(rule, start, unit, rule.intervalCount, index)
            if (!due.isBefore(today)) {
                return if (end != null && due.isAfter(end)) null else due
            }
        }
        return null
    }

    private fun candidateForCursor(rule: RecurringRuleEntity, start: LocalDate, cursor: LocalDate): LocalDate =
        when (rule.frequency) {
            "weekly" -> cursor.with(DayOfWeek.MONDAY).plusDays((start.dayOfWeek.value - 1).toLong())
            "yearly" -> {
                val month = start.month
                val day = minOf(start.dayOfMonth, YearMonth.of(cursor.year, month).lengthOfMonth())
                LocalDate.of(cursor.year, month, day)
            }
            else -> {
                val ym = YearMonth.from(cursor)
                ym.atDay(minOf(rule.dayOfMonth, ym.lengthOfMonth()))
            }
        }

    private fun advanceCursor(cursor: LocalDate, frequency: String): LocalDate = when (frequency) {
        "weekly" -> cursor.plusWeeks(1)
        "yearly" -> cursor.plusYears(1)
        else -> cursor.plusMonths(1)
    }

    fun nextPeriodKey(rule: RecurringRuleEntity, today: LocalDate = LocalDate.now()): String? =
        nextDueDate(rule, today)?.let { key(rule, it) }

    /** 从规则起点到 today 的所有到期日，用于自动入账补齐遗漏期数。 */
    fun dueDatesUpTo(rule: RecurringRuleEntity, today: LocalDate = LocalDate.now()): List<Pair<LocalDate, String>> {
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(rule.startDate).atZone(zone).toLocalDate()
        val end = rule.endDate?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val out = mutableListOf<Pair<LocalDate, String>>()
        val unit = effectiveUnit(rule)
        var index = 0
        while (index < 5000) {
            val due = dueDateAtIndex(rule, start, unit, index)
            if (due != null && due.isAfter(today)) return out
            if (due != null && isWithinBounds(due, start, end)) {
                out += due to key(rule, due)
            }
            index++
        }
        return out
    }

    private fun dueDateAtIndex(rule: RecurringRuleEntity, start: LocalDate, unit: String, index: Int): LocalDate? {
        if (unit == "day" || rule.intervalCount > 1) {
            return step(rule, start, unit, rule.intervalCount, index)
        }
        val cursor = when (unit) {
            "week" -> start.plusWeeks(index.toLong())
            "year" -> start.plusYears(index.toLong())
            else -> start.plusMonths(index.toLong())
        }
        return dueDate(rule, key(rule, cursor))
    }

    /**
     * 第 index 期：始终从起点加「间隔 × 期数」，而不是在当前（可能已被短月截断的）日期上累加，
     * 否则 1 月 31 日起的「每 2 月」会漂成 4 月 28 日。按月间隔时用规则里的「每月几号」，
     * 短月截断到月末，起点日只作为起始边界。
     */
    private fun step(rule: RecurringRuleEntity, start: LocalDate, unit: String, count: Int, index: Int): LocalDate {
        val n = count.toLong() * index
        return when (unit) {
            "day" -> start.plusDays(n)
            "week" -> start.plusWeeks(n)
            "year" -> start.plusYears(n)
            else -> {
                val ym = YearMonth.from(start).plusMonths(n)
                ym.atDay(minOf(rule.dayOfMonth, ym.lengthOfMonth()))
            }
        }
    }
}
