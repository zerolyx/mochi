package com.mochi.ledger.domain

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.ZoneId

class PerformanceAndLimitsTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 11, 11)
    private val window = StatsRange(StatsRangeType.LAST_30).window(today)
    private val categories = listOf(
        CategoryEntity("cat-food", null, "expense", "餐饮", "food", 0, false, 0),
        CategoryEntity("cat-shop", null, "expense", "购物", "shop", 1, false, 0),
    )

    private fun entries(count: Int): List<EntryEntity> = (0 until count).map { index ->
        EntryEntity(
            id = "e$index",
            ledgerId = "l1",
            type = EntryType.EXPENSE,
            amountMinor = 100L + index % 5000,
            categoryId = if (index % 2 == 0) "cat-food" else "cat-shop",
            occurredAt = window.start.plusDays((index % window.dayCount).toLong())
                .atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            merchant = "商户${index % 200}",
            createdAt = 0,
            updatedAt = 0,
        )
    }

    @Test
    fun tenThousandRowsAggregateWithinBudget() {
        val input = StatsInput(
            window = window,
            granularity = Granularity.DAY,
            entries = entries(10_000),
            previousEntries = emptyList(),
            refunds = emptyList(),
            categories = categories,
            zone = zone,
        )
        val started = System.nanoTime()
        val result = StatsEngine.analyze(input)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(10_000, result.sampleCount)
        assert(elapsedMs < 5_000) { "1 万笔聚合耗时 ${elapsedMs}ms，超过 5s 预算" }
    }

    @Test
    fun fiftyThousandRowsRemainBounded() {
        val input = StatsInput(
            window = window,
            granularity = Granularity.WEEK,
            entries = entries(50_000),
            previousEntries = emptyList(),
            refunds = emptyList(),
            categories = categories,
            zone = zone,
        )
        val started = System.nanoTime()
        val result = StatsEngine.analyze(input)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertEquals(50_000, result.sampleCount)
        assert(elapsedMs < 20_000) { "5 万笔聚合耗时 ${elapsedMs}ms，超过 20s 预算" }
    }

    @Test
    fun streamingReaderRejectsOversizeWithoutBufferingWholeFile() {
        val payload = ByteArray(1024 * 1024) { 1 }
        val read = com.mochi.ledger.data.FileLimits.readAtMost(ByteArrayInputStream(payload), 2 * 1024 * 1024)
        assertEquals(payload.size, read.size)
        assertThrows(IllegalArgumentException::class.java) {
            com.mochi.ledger.data.FileLimits.readAtMost(ByteArrayInputStream(payload), 1024)
        }
    }
}
