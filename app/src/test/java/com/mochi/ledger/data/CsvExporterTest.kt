package com.mochi.ledger.data

import com.mochi.ledger.domain.DisplayStyle
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class CsvExporterTest {
    @After
    fun resetDisplayStyle() {
        DisplayStyle.showDecimals = true
    }

    @Test
    fun amountAlwaysKeepsTwoDecimalsEvenWhenDisplayRounds() {
        DisplayStyle.showDecimals = false
        val entry = EntryEntity(
            id = "e1",
            ledgerId = "l1",
            type = EntryType.EXPENSE,
            amountMinor = 1890,
            occurredAt = 0,
            createdAt = 0,
            updatedAt = 0,
        )

        val csv = CsvExporter.entries(
            entries = listOf(entry),
            categories = emptyMap(),
            accounts = emptyMap(),
            zone = ZoneId.of("UTC"),
            tags = mapOf("e1" to listOf("报销", "出差")),
        )

        assertTrue(csv.contains("18.90"))
        assertTrue(!csv.contains(",19,"))
        assertTrue(csv.contains("流水ID"))
        assertTrue(csv.contains("e1"))
        assertTrue(csv.contains("报销|出差"))
        assertTrue(csv.contains("时间是否精确"))
    }

    @Test
    fun spreadsheetTextIsNeutralizedBeforeCsvQuoting() {
        val entry = EntryEntity(
            id = "e1",
            ledgerId = "l1",
            type = EntryType.EXPENSE,
            amountMinor = 1890,
            occurredAt = 0,
            createdAt = 0,
            updatedAt = 0,
            merchant = "=商户",
            note = "  +备注,\"明细\"",
            platformStatus = "\t状态",
        )

        val row = CsvExporter.entries(
            entries = listOf(entry),
            categories = emptyMap(),
            accounts = emptyMap(),
            zone = ZoneId.of("UTC"),
            tags = mapOf("e1" to listOf("@标签")),
        ).lineSequence().drop(1).first()

        assertTrue(row.contains(",18.90,,'=商户,\"'  +备注,\"\"明细\"\"\",,,'@标签,"))
        assertTrue(row.endsWith(",'\t状态"))
    }
}
