package com.mochi.ledger.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatsRangeTest {
    private val today = LocalDate.of(2026, 10, 31)

    @Test
    fun lastThirtyDaysIncludesTodayAndPreviousWindowIsSameLength() {
        val window = StatsRange(StatsRangeType.LAST_30).window(today)
        assertEquals(LocalDate.of(2026, 10, 2), window.start)
        assertEquals(today, window.endInclusive)
        assertEquals(30, window.dayCount)
        assertEquals(LocalDate.of(2026, 9, 2), window.previousStart)
        assertEquals(LocalDate.of(2026, 10, 1), window.previousEndInclusive)
        assertEquals(Granularity.DAY, StatsRange(StatsRangeType.LAST_30).granularity(today))
    }

    @Test
    fun lastSevenAndNinetyFollowRollingDays() {
        val seven = StatsRange(StatsRangeType.LAST_7).window(today)
        assertEquals(LocalDate.of(2026, 10, 25), seven.start)
        assertEquals(7, seven.dayCount)
        val ninety = StatsRange(StatsRangeType.LAST_90).window(today)
        assertEquals(LocalDate.of(2026, 8, 3), ninety.start)
        assertEquals(LocalDate.of(2026, 5, 5), ninety.previousStart)
        assertEquals(LocalDate.of(2026, 8, 2), ninety.previousEndInclusive)
        assertEquals(Granularity.WEEK, StatsRange(StatsRangeType.LAST_90).granularity(today))
    }

    @Test
    fun thisMonthComparesToLastMonthSameDays() {
        val window = StatsRange(StatsRangeType.THIS_MONTH).window(today)
        assertEquals(LocalDate.of(2026, 10, 1), window.start)
        assertEquals(LocalDate.of(2026, 9, 1), window.previousStart)
        assertEquals(LocalDate.of(2026, 9, 30), window.previousEndInclusive)
        assertEquals("上月同期 1–30 日", window.previousCaption)
    }

    @Test
    fun lastMonthAndHalfYearUseNaturalPeriods() {
        val lastMonth = StatsRange(StatsRangeType.LAST_MONTH).window(today)
        assertEquals(LocalDate.of(2026, 9, 1), lastMonth.start)
        assertEquals(LocalDate.of(2026, 9, 30), lastMonth.endInclusive)
        assertEquals(LocalDate.of(2026, 8, 1), lastMonth.previousStart)
        assertEquals(LocalDate.of(2026, 8, 31), lastMonth.previousEndInclusive)

        val half = StatsRange(StatsRangeType.LAST_HALF_YEAR).window(today)
        assertEquals(LocalDate.of(2026, 4, 30), half.start)
        assertEquals(today, half.endInclusive)
        assertEquals(LocalDate.of(2025, 10, 30), half.previousStart)
        assertEquals(LocalDate.of(2026, 4, 29), half.previousEndInclusive)
        assertEquals(Granularity.MONTH, StatsRange(StatsRangeType.LAST_HALF_YEAR).granularity(today))
    }

    @Test
    fun thisWeekUsesNaturalMondayToToday() {
        val window = StatsRange(StatsRangeType.THIS_WEEK).window(today)
        assertEquals(LocalDate.of(2026, 10, 26), window.start)
        assertEquals(today, window.endInclusive)
        assertEquals(LocalDate.of(2026, 10, 19), window.previousStart)
        assertEquals(LocalDate.of(2026, 10, 24), window.previousEndInclusive)
        assertEquals(Granularity.DAY, StatsRange(StatsRangeType.THIS_WEEK).granularity(today))
    }

    @Test
    fun thisHalfYearUsesNaturalHalfAndMarksPreviousSameSpan() {
        val window = StatsRange(StatsRangeType.THIS_HALF_YEAR).window(today)
        assertEquals(LocalDate.of(2026, 7, 1), window.start)
        assertEquals(today, window.endInclusive)
        assertEquals(LocalDate.of(2026, 1, 1), window.previousStart)
        assertEquals(LocalDate.of(2026, 5, 3), window.previousEndInclusive)
        assertEquals(Granularity.MONTH, StatsRange(StatsRangeType.THIS_HALF_YEAR).granularity(today))

        val firstHalf = StatsRange(StatsRangeType.THIS_HALF_YEAR).window(LocalDate.of(2026, 3, 15))
        assertEquals(LocalDate.of(2026, 1, 1), firstHalf.start)
        assertEquals(LocalDate.of(2025, 7, 1), firstHalf.previousStart)
        // 上半年已过 73 天，上一半年窗口按同天数平移，且不能推入本期。
        assertEquals(LocalDate.of(2025, 9, 12), firstHalf.previousEndInclusive)
        assertTrue(!firstHalf.previousEndInclusive.isAfter(firstHalf.start.minusDays(1)))
    }

    @Test
    fun yearUsesYearToDateAndLastYearSameSpan() {
        val window = StatsRange(StatsRangeType.THIS_YEAR).window(today)
        assertEquals(LocalDate.of(2026, 1, 1), window.start)
        assertEquals(LocalDate.of(2025, 1, 1), window.previousStart)
        assertEquals(LocalDate.of(2025, 10, 31), window.previousEndInclusive)
        assertEquals(Granularity.MONTH, StatsRange(StatsRangeType.THIS_YEAR).granularity(today))
    }

    @Test
    fun customRangeIncludesBothEndsAndRejectsReversedDates() {
        val range = StatsRange(
            StatsRangeType.CUSTOM,
            LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 10, 10),
        )
        val window = range.window(today)
        assertEquals(10, window.dayCount)
        assertEquals(LocalDate.of(2026, 9, 21), window.previousStart)
        assertEquals(LocalDate.of(2026, 9, 30), window.previousEndInclusive)
        assertEquals(Granularity.DAY, range.granularity(today))

        val reversed = StatsRange(
            StatsRangeType.CUSTOM,
            LocalDate.of(2026, 10, 10),
            LocalDate.of(2026, 10, 1),
        )
        assertThrows(IllegalArgumentException::class.java) { reversed.window(today) }
    }

    @Test
    fun customGranularityAdaptsToSpan() {
        fun granularity(days: Int): Granularity {
            val start = LocalDate.of(2026, 1, 1)
            return StatsRange(StatsRangeType.CUSTOM, start, start.plusDays(days.toLong() - 1)).granularity(today)
        }
        assertEquals(Granularity.DAY, granularity(30))
        assertEquals(Granularity.WEEK, granularity(100))
        assertEquals(Granularity.MONTH, granularity(200))
    }

    @Test
    fun rangeTextAlwaysShowsBothDates() {
        val window = StatsRange(StatsRangeType.LAST_30).window(today)
        assertEquals("2026.10.02 — 2026.10.31", window.dateRangeText())
    }

    @Test
    fun customMonthStartDayAndSundayWeekStartDriveBillingCyclesAndWindows() {
        val nov20 = LocalDate.of(2026, 11, 20)
        val nov26 = LocalDate.of(2026, 11, 26)
        assertEquals(YearMonth.of(2026, 10), BillingCycle.currentBillingMonth(nov20, startDay = 25))
        assertEquals(YearMonth.of(2026, 11), BillingCycle.currentBillingMonth(nov26, startDay = 25))

        val (octStart, octEnd) = BillingCycle.monthRange(YearMonth.of(2026, 10), startDay = 25)
        assertEquals(LocalDate.of(2026, 10, 25), octStart)
        assertEquals(LocalDate.of(2026, 11, 24), octEnd)

        val monthWin = StatsRange(StatsRangeType.THIS_MONTH).window(nov20, monthStartDay = 25)
        assertEquals(LocalDate.of(2026, 10, 25), monthWin.start)
        assertEquals(LocalDate.of(2026, 11, 20), monthWin.endInclusive)
        assertEquals(LocalDate.of(2026, 9, 25), monthWin.previousStart)
        assertEquals(LocalDate.of(2026, 10, 21), monthWin.previousEndInclusive)

        val lastMonthWin = StatsRange(StatsRangeType.LAST_MONTH).window(nov20, monthStartDay = 25)
        assertEquals(LocalDate.of(2026, 9, 25), lastMonthWin.start)
        assertEquals(LocalDate.of(2026, 10, 24), lastMonthWin.endInclusive)

        val wed = LocalDate.of(2026, 11, 25)
        val sundayWeek = StatsRange(StatsRangeType.THIS_WEEK).window(wed, weekStartMonday = false)
        assertEquals(LocalDate.of(2026, 11, 22), sundayWeek.start)
        assertEquals(wed, sundayWeek.endInclusive)
        assertEquals(LocalDate.of(2026, 11, 15), sundayWeek.previousStart)
        assertEquals(LocalDate.of(2026, 11, 18), sundayWeek.previousEndInclusive)
        val mondayWeek = StatsRange(StatsRangeType.THIS_WEEK).window(wed, weekStartMonday = true)
        assertEquals(LocalDate.of(2026, 11, 23), mondayWeek.start)
        assertEquals(wed, mondayWeek.endInclusive)
        assertEquals(LocalDate.of(2026, 11, 16), mondayWeek.previousStart)
        assertEquals(LocalDate.of(2026, 11, 18), mondayWeek.previousEndInclusive)
    }
}
