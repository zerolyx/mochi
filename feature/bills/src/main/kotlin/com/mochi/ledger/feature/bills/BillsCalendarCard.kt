package com.mochi.ledger.feature.bills

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Composable
internal fun BillsCalendarCard(
    month: YearMonth,
    monthEntries: List<EntryEntity>,
    selectedDay: LocalDate,
    weekStartMonday: Boolean,
    zone: ZoneId,
    onSelectDay: (LocalDate) -> Unit,
) {
    val tones = LocalTones.current
    val firstDate = month.atDay(1)
    val firstOffset = if (weekStartMonday) {
        (firstDate.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    } else {
        firstDate.dayOfWeek.value % 7
    }
    val totalDays = month.lengthOfMonth()
    val rows = ((firstOffset + totalDays + 6) / 7).coerceAtLeast(1)
    val dayTotals = buildDayTotalsMap(monthEntries, month, zone)
    val selectedSummary = dayTotals[selectedDay]
    val weekdays = if (weekStartMonday) {
        listOf("一", "二", "三", "四", "五", "六", "日")
    } else {
        listOf("日", "一", "二", "三", "四", "五", "六")
    }

    MochiCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.bills_calendar_title), style = MochiType.section, color = tones.ink)
            Text(
                stringResource(R.string.bills_calendar_day_count_format, selectedSummary?.count ?: 0),
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach { label ->
                Text(
                    label,
                    style = MochiType.note,
                    color = tones.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        for (week in 0 until rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 7) {
                    val dayIndex = week * 7 + col - firstOffset + 1
                    if (dayIndex in 1..totalDays) {
                        val date = month.atDay(dayIndex)
                        CalendarDayCell(
                            date = date,
                            summary = dayTotals[date],
                            selected = date == selectedDay,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectDay(date) },
                        )
                    } else {
                        Spacer(Modifier.weight(1f).height(46.dp))
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private data class CalendarDaySummary(val count: Int, val expenseMinor: Long, val incomeMinor: Long)

private fun buildDayTotalsMap(
    entries: List<EntryEntity>,
    month: YearMonth,
    zone: ZoneId,
): Map<LocalDate, CalendarDaySummary> {
    val start = month.atDay(1)
    val days = ChronoUnit.DAYS.between(start, month.plusMonths(1).atDay(1)).toInt().coerceAtLeast(28)
    val result = HashMap<LocalDate, CalendarDaySummary>(days)
    entries.forEach { entry ->
        val day = java.time.Instant.ofEpochMilli(entry.occurredAt).atZone(zone).toLocalDate()
        if (day.year == month.year && day.monthValue == month.monthValue) {
            val prev = result[day] ?: CalendarDaySummary(0, 0L, 0L)
            result[day] = CalendarDaySummary(
                count = prev.count + 1,
                expenseMinor = prev.expenseMinor + if (entry.type == EntryType.EXPENSE) entry.amountMinor else 0L,
                incomeMinor = prev.incomeMinor + if (entry.type == EntryType.INCOME) entry.amountMinor else 0L,
            )
        }
    }
    return result
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    summary: CalendarDaySummary?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    Column(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) tones.pineSoft else tones.card)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            date.dayOfMonth.toString(),
            style = MochiType.small.copy(
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) tones.pineDeep else tones.ink,
        )
        Spacer(Modifier.height(2.dp))
        when {
            summary != null && summary.expenseMinor > 0L -> Text(
                "-${Money.compact(summary.expenseMinor)}",
                style = MochiType.note.copy(fontSize = 9.sp),
                color = tones.coral,
                maxLines = 1,
            )
            summary != null && summary.incomeMinor > 0L -> Text(
                "+${Money.compact(summary.incomeMinor)}",
                style = MochiType.note.copy(fontSize = 9.sp),
                color = tones.pine,
                maxLines = 1,
            )
            summary != null -> Box(Modifier.size(4.dp).clip(CircleShape).background(tones.muted))
        }
    }
}
