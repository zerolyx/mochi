package com.mochi.ledger.data.bill

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * 真实微信导出的脱敏 fixture：保留 17 行前言、11 列表头、扫码付款状态“已转账”、
 * 零钱通转入/转出、提现/充值、退款、红包、缺失方向等边界，但所有商户/金额/单号均已替换。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SanitizedWechatBillTest {
    private fun bytes(): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/sanitized_wechat_bill.xlsx")) {
            "缺少 sanitized_wechat_bill.xlsx"
        }.use { it.readBytes() }

    @Test
    fun parsesRealWechatLayoutWithoutMisclassifyingQrPayments() {
        val table = TableReader.read(bytes(), "sanitized_wechat_bill.xlsx")
        val parsed = BillParser.parse(RawTable(table.rows, "sanitized_wechat_bill.xlsx"), emptyList(), "fixture")
        val plan = ImportPlanner.build(
            parsed = parsed,
            fileName = "sanitized_wechat_bill.xlsx",
            fileHash = "fixture",
            ledgerId = "l1",
            existingKeys = emptySet(),
        )

        assertEquals(12, parsed.rows.size)
        val types = parsed.rows.groupingBy { it.type }.eachCount()
        // 明确标注「支出/收入」的转账是给他人/来自他人的收支，不再当作内部划转。
        assertEquals(3, types[EntryType.EXPENSE])
        assertEquals(3, types[EntryType.INCOME])
        assertEquals(4, types[EntryType.TRANSFER])
        assertEquals(1, types[EntryType.REFUND])
        assertEquals(1, types["unknown"])

        assertEquals(7, plan.rows.count { it.status == ImportStatus.READY })
        assertEquals(4, plan.rows.count { it.status == ImportStatus.CANDIDATE })
        assertEquals(1, plan.rows.count { it.status == ImportStatus.PENDING })
        assertTrue(parsed.rows.all { it.amountMinor != null && it.occurredAt != null })
        assertTrue(parsed.rows.none { it.duplicateInFile })
    }

    @Test
    fun commitFixtureImportsBillsOnlyAndKeepsBalances() = runBlocking {
        val table = TableReader.read(bytes(), "sanitized_wechat_bill.xlsx")
        val parsed = BillParser.parse(RawTable(table.rows, "sanitized_wechat_bill.xlsx"), emptyList(), "fixture")

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = MochiRepository(db)
            val now = LocalDate.of(2026, 11, 3).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            repo.ensureSeed(now)
            val ledger = repo.ledgersNow().first()
            val plan = ImportPlanner.build(
                parsed = parsed,
                fileName = "sanitized_wechat_bill.xlsx",
                fileHash = "fixture",
                ledgerId = ledger.id,
                existingKeys = emptySet(),
            )
            val before = balances(repo)
            val movements = count(db, "account_movement")

            val result = repo.commitImport(plan.batch, plan.rows)

            assertEquals(11, result.imported)
            assertEquals(1, result.pending)
            assertEquals(0, result.failed)
            assertEquals(11, db.ledgerDao().entryCount(ledger.id))
            assertEquals(movements, count(db, "account_movement"))
            assertEquals(before, balances(repo))
            assertEquals(0L, repo.netWorthNow())
        } finally {
            db.close()
        }
    }

    private suspend fun balances(repo: MochiRepository): Map<String, Long> =
        repo.accountsNow().mapNotNull { account ->
            repo.account(account.id)?.let { account.id to it.balanceMinor }
        }.toMap()

    private fun count(db: MochiDatabase, table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getInt(0)
        }
}
