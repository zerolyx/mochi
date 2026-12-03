package com.mochi.ledger.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class StatsRangeType(val label: String) {
    LAST_7("近7天"),
    THIS_WEEK("本周"),
    LAST_30("近30天"),
    LAST_90("近90天"),
    THIS_MONTH("本月"),
    LAST_MONTH("上月"),
    LAST_HALF_YEAR("近半年"),
    THIS_HALF_YEAR("本半年"),
    THIS_YEAR("本年"),
    CUSTOM("自定义"),
}

enum class Granularity(val label: String) {
    DAY("按日"),
    WEEK("按周"),
    MONTH("按月"),
}

/**
 * 时间范围只回答「看哪一段」，不决定用折线还是环形。
 * 结束日首尾包含；内部查询统一用 endExclusive。
 */
data class StatsWindow(
    val start: LocalDate,
    val endInclusive: LocalDate,
    val previousStart: LocalDate,
    val previousEndInclusive: LocalDate,
    val previousCaption: String,
) {
    val endExclusive: LocalDate get() = endInclusive.plusDays(1)
    val dayCount: Int get() = ChronoUnit.DAYS.between(start, endExclusive).toInt()

    fun startMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
        start.atStartOfDay(zone).toInstant().toEpochMilli()

    fun endExclusiveMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
        endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()

    fun previousStartMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
        previousStart.atStartOfDay(zone).toInstant().toEpochMilli()

    fun previousEndExclusiveMillis(zone: ZoneId = ZoneId.systemDefault()): Long =
        previousEndInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun dateRangeText(): String =
        "${start.format(DOT_DATE)} — ${endInclusive.format(DOT_DATE)}"
}

private val DOT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd")

object BillingCycle {
    fun monthRange(month: YearMonth, startDay: Int): Pair<LocalDate, LocalDate> {
        val d = startDay.coerceIn(1, 28)
        if (d == 1) return month.atDay(1) to month.atEndOfMonth()
        val start = month.atDay(d)
        val end = month.plusMonths(1).atDay(d - 1)
        return start to end
    }

    fun currentBillingMonth(today: LocalDate, startDay: Int): YearMonth {
        val d = startDay.coerceIn(1, 28)
        val ym = YearMonth.from(today)
        return if (d == 1 || today.dayOfMonth >= d) ym else ym.minusMonths(1)
    }

    fun cycleCaption(month: YearMonth, startDay: Int): String? {
        if (startDay.coerceIn(1, 28) == 1) return null
        val (start, end) = monthRange(month, startDay)
        return "${start.monthValue}.${start.dayOfMonth}–${end.monthValue}.${end.dayOfMonth}"
    }

    fun billingMonthForWindow(window: StatsWindow, startDay: Int): YearMonth? {
        val d = startDay.coerceIn(1, 28)
        if (d == 1) {
            return YearMonth.from(window.endInclusive).takeIf { it == YearMonth.from(window.start) }
        }
        val candidate = YearMonth.from(window.start)
        val (expectedStart, expectedEnd) = monthRange(candidate, d)
        return candidate.takeIf { window.start == expectedStart && !window.endInclusive.isAfter(expectedEnd) }
    }
}

data class StatsRange(
    val type: StatsRangeType = StatsRangeType.LAST_30,
    val customStart: LocalDate? = null,
    val customEnd: LocalDate? = null,
    /** Keeps natural-period comparisons when the user pages to a previous period. */
    val comparisonType: StatsRangeType? = null,
) {
    fun window(
        today: LocalDate,
        monthStartDay: Int = 1,
        weekStartMonday: Boolean = true,
    ): StatsWindow = when (type) {
        StatsRangeType.LAST_7 -> fixed(today.minusDays(6), today, today.minusDays(13), today.minusDays(7))
        StatsRangeType.THIS_WEEK -> thisWeekWindow(today, weekStartMonday)
        StatsRangeType.LAST_30 -> fixed(today.minusDays(29), today, today.minusDays(59), today.minusDays(30))
        StatsRangeType.LAST_90 -> fixed(today.minusDays(89), today, today.minusDays(179), today.minusDays(90))
        StatsRangeType.THIS_MONTH -> thisMonthWindow(today, monthStartDay.coerceIn(1, 28))
        StatsRangeType.LAST_MONTH -> lastMonthWindow(today, monthStartDay.coerceIn(1, 28))
        StatsRangeType.LAST_HALF_YEAR -> {
            // 以今天为结束日的连续 6 个月滚动窗口。
            val start = today.minusMonths(6)
            fixed(start, today, start.minusMonths(6), start.minusDays(1))
        }
        StatsRangeType.THIS_HALF_YEAR -> thisHalfYearWindow(today)
        StatsRangeType.THIS_YEAR -> thisYearWindow(today)
        StatsRangeType.CUSTOM -> customWindow(today, monthStartDay.coerceIn(1, 28))
    }

    private fun thisWeekWindow(today: LocalDate, weekStartMonday: Boolean): StatsWindow {
        val firstDow = if (weekStartMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
        val start = today.with(TemporalAdjusters.previousOrSame(firstDow))
        val elapsed = ChronoUnit.DAYS.between(start, today)
        val prevStart = start.minusWeeks(1)
        val prevEnd = prevStart.plusDays(elapsed)
        return StatsWindow(start, today, prevStart, prevEnd, "上周同期 ${elapsed + 1} 天")
    }

    private fun thisMonthWindow(today: LocalDate, startDay: Int): StatsWindow {
        val currentMonth = BillingCycle.currentBillingMonth(today, startDay)
        val (start, _) = BillingCycle.monthRange(currentMonth, startDay)
        val (prevStart, prevNaturalEnd) = BillingCycle.monthRange(currentMonth.minusMonths(1), startDay)
        val elapsed = ChronoUnit.DAYS.between(start, today)
        val prevEnd = minOf(prevStart.plusDays(elapsed), prevNaturalEnd)
        val caption = if (startDay == 1) "上月同期 1–${prevEnd.dayOfMonth} 日" else "上期同期 ${elapsed + 1} 天"
        return StatsWindow(start, today, prevStart, prevEnd, caption)
    }

    private fun lastMonthWindow(today: LocalDate, startDay: Int): StatsWindow {
        val currentMonth = BillingCycle.currentBillingMonth(today, startDay)
        val (start, end) = BillingCycle.monthRange(currentMonth.minusMonths(1), startDay)
        val (prevStart, prevEnd) = BillingCycle.monthRange(currentMonth.minusMonths(2), startDay)
        return fixed(start, end, prevStart, prevEnd)
    }

    private fun thisHalfYearWindow(today: LocalDate): StatsWindow {
        val startMonth = if (today.monthValue <= 6) 1 else 7
        val start = LocalDate.of(today.year, startMonth, 1)
        val prevStart = start.minusMonths(6)
        val elapsed = ChronoUnit.DAYS.between(start, today)
        // 上一半年与本期不等长：既不超过上一自然半年，也绝不进入本期。
        val prevEnd = minOf(prevStart.plusDays(elapsed), start.minusDays(1))
        return StatsWindow(
            start,
            today,
            prevStart,
            prevEnd,
            "上一半年同期 ${ChronoUnit.DAYS.between(prevStart, prevEnd) + 1} 天",
        )
    }

    private fun thisYearWindow(today: LocalDate): StatsWindow {
        val start = today.withDayOfYear(1)
        val lastYear = today.minusYears(1)
        val prevStart = lastYear.withDayOfYear(1)
        val previousSameMonth = YearMonth.of(lastYear.year, today.monthValue)
        val prevEnd = previousSameMonth.atDay(minOf(today.dayOfMonth, previousSameMonth.lengthOfMonth()))
        return StatsWindow(start, today, prevStart, prevEnd, "去年同期至 ${prevEnd.monthValue}月${prevEnd.dayOfMonth}日")
    }

    private fun customWindow(today: LocalDate, startDay: Int): StatsWindow {
        val start = customStart ?: today.minusDays(29)
        val end = customEnd ?: today
        require(!end.isBefore(start)) { "结束日期不能早于开始日期" }
        return when (comparisonType) {
            StatsRangeType.THIS_MONTH, StatsRangeType.LAST_MONTH -> customMonthComparison(start, end, startDay)
            StatsRangeType.THIS_YEAR -> {
                val previousStart = start.minusYears(1)
                val yearEnd = previousStart.withDayOfYear(previousStart.lengthOfYear())
                StatsWindow(start, end, previousStart, end.minusYears(1).coerceAtMost(yearEnd), "去年同期")
            }
            else -> {
                val days = ChronoUnit.DAYS.between(start, end) + 1
                val prevEnd = start.minusDays(1)
                StatsWindow(start, end, prevEnd.minusDays(days - 1), prevEnd, "之前等长 ${days} 天")
            }
        }
    }

    private fun customMonthComparison(start: LocalDate, end: LocalDate, startDay: Int): StatsWindow {
        val elapsed = ChronoUnit.DAYS.between(start, end)
        val (prevStart, prevNaturalEnd) = if (startDay == 1) {
            val pm = YearMonth.from(start).minusMonths(1)
            pm.atDay(1) to pm.atEndOfMonth()
        } else {
            val curBillMonth = BillingCycle.currentBillingMonth(start, startDay)
            BillingCycle.monthRange(curBillMonth.minusMonths(1), startDay)
        }
        val prevEnd = if (startDay == 1) {
            YearMonth.from(prevStart).atDay(minOf(end.dayOfMonth, YearMonth.from(prevStart).lengthOfMonth()))
        } else {
            minOf(prevStart.plusDays(elapsed), prevNaturalEnd)
        }
        val caption = if (startDay == 1) "上月同期 1–${prevEnd.dayOfMonth} 日" else "上期同期 ${elapsed + 1} 天"
        return StatsWindow(start, end, prevStart, prevEnd, caption)
    }

    fun granularity(today: LocalDate, monthStartDay: Int = 1, weekStartMonday: Boolean = true): Granularity = when (type) {
        StatsRangeType.LAST_7,
        StatsRangeType.THIS_WEEK,
        StatsRangeType.LAST_30,
        StatsRangeType.THIS_MONTH,
        StatsRangeType.LAST_MONTH,
        -> Granularity.DAY
        StatsRangeType.LAST_90 -> Granularity.WEEK
        StatsRangeType.LAST_HALF_YEAR,
        StatsRangeType.THIS_HALF_YEAR,
        StatsRangeType.THIS_YEAR,
        -> Granularity.MONTH
        StatsRangeType.CUSTOM -> {
            val days = window(today, monthStartDay, weekStartMonday).dayCount
            when {
                days <= 45 -> Granularity.DAY
                days <= 180 -> Granularity.WEEK
                else -> Granularity.MONTH
            }
        }
    }

    private fun fixed(
        start: LocalDate,
        end: LocalDate,
        prevStart: LocalDate,
        prevEnd: LocalDate,
    ) = StatsWindow(
        start = start,
        endInclusive = end,
        previousStart = prevStart,
        previousEndInclusive = prevEnd,
        previousCaption = if (ChronoUnit.DAYS.between(prevStart, prevEnd) + 1 ==
            ChronoUnit.DAYS.between(start, end) + 1
        ) {
            "上一等长周期"
        } else {
            "上一周期"
        },
    )
}

fun LocalDate.bucketStart(
    granularity: Granularity,
    weekStartMonday: Boolean = true,
    monthStartDay: Int = 1,
): LocalDate = when (granularity) {
    Granularity.DAY -> this
    Granularity.WEEK -> with(TemporalAdjusters.previousOrSame(if (weekStartMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY))
    Granularity.MONTH -> BillingCycle.monthRange(BillingCycle.currentBillingMonth(this, monthStartDay), monthStartDay).first
}

fun LocalDate.bucketEnd(
    granularity: Granularity,
    weekStartMonday: Boolean = true,
    monthStartDay: Int = 1,
): LocalDate = when (granularity) {
    Granularity.DAY -> this
    Granularity.WEEK -> bucketStart(granularity, weekStartMonday, monthStartDay).plusDays(6)
    Granularity.MONTH -> BillingCycle.monthRange(BillingCycle.currentBillingMonth(this, monthStartDay), monthStartDay).second
}
