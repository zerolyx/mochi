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
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * 真实账单审计（默认跳过，避免 CI 依赖个人数据）。
 * 运行：MOCHI_REAL_BILL="...xlsx" ./gradlew :app:testDebugUnitTest --tests "*RealBillAuditTest"
 * 只输出聚合统计，不输出商户、金额或交易号。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealBillAuditTest {
    @Test
    fun auditRealWechatFile() {
        val rawPath = System.getenv("MOCHI_REAL_BILL") ?: System.getProperty("mochi.realBill")
        assumeTrue("未设置 MOCHI_REAL_BILL，跳过真实账单审计", !rawPath.isNullOrBlank())
        val file = File(rawPath!!)
        assumeTrue("文件不存在：$rawPath", file.isFile)

        val table = TableReader.read(file.readBytes(), file.name)
        val parsed = BillParser.parse(RawTable(table.rows, file.name), emptyList(), "real-audit")
        val plan = ImportPlanner.build(
            parsed = parsed,
            fileName = file.name,
            fileHash = "real-audit",
            ledgerId = "l1",
            existingKeys = emptySet(),
        )

        val types = parsed.rows.groupingBy { it.type }.eachCount()
        val statuses = plan.rows.groupingBy { it.status }.eachCount()
        val messages = plan.rows.filter { it.message.isNotBlank() }
            .groupingBy { it.message }.eachCount()
        val amountMissing = parsed.rows.count { it.amountMinor == null }
        val timeMissing = parsed.rows.count { it.occurredAt == null }
        val timeUnknown = parsed.rows.count { !it.timeKnown }
        val duplicates = parsed.rows.count { it.duplicateInFile }
        fun rawType(row: ParsedBillRow): String = row.rawCells.split("\u001F").getOrNull(1).orEmpty()
        val unknownTypes = parsed.rows.filter { it.type == "unknown" }
            .groupingBy { rawType(it) }.eachCount()
        val transferTypes = parsed.rows.filter { it.type == EntryType.TRANSFER }
            .groupingBy { rawType(it) }.eachCount()

        println(
            "REAL_BILL_AUDIT " +
                "fileName=${file.name} " +
                "platform=${parsed.sourcePlatform} " +
                "headerRow=${parsed.headerRowIndex} " +
                "totalRows=${parsed.totalRows} " +
                "parsedRows=${parsed.rows.size} " +
                "planRows=${plan.rows.size} " +
                "types=$types " +
                "statuses=$statuses " +
                "amountMissing=$amountMissing " +
                "timeMissing=$timeMissing " +
                "timeUnknown=$timeUnknown " +
                "duplicateInFile=$duplicates " +
                "messages=$messages " +
                "unknownTypes=$unknownTypes " +
                "transferTypes=$transferTypes",
        )

        assertEquals(parsed.rows.size, plan.rows.size)
        assertTrue("解析行数应与表格数据行一致", parsed.rows.size == parsed.totalRows)
        assertEquals(0, amountMissing)
        assertEquals(0, timeMissing)
        assertEquals(0, duplicates)
        assertTrue("real file should be recognized as wechat", parsed.sourcePlatform == "wechat")
        assertTrue("special rows must be preserved", types.keys.any { it in EntryType.special })
        assertTrue(
            "normal rows should be ready",
            statuses[ImportStatus.READY].orZero() > 0,
        )
        // 真实账单回归基线：状态“已转账”的扫码付款必须仍是支出；零钱通转入/转出是转账。
        assertEquals(1458, types[EntryType.EXPENSE].orZero())
        assertEquals(477, types[EntryType.TRANSFER].orZero())
        assertEquals(138, types[EntryType.INCOME].orZero())
        assertEquals(105, types[EntryType.REFUND].orZero())
        assertEquals(1, types["unknown"].orZero())
        assertEquals(1, statuses[ImportStatus.PENDING].orZero())
        assertEquals(477, statuses[ImportStatus.CANDIDATE].orZero())
    }

    private fun Int?.orZero(): Int = this ?: 0

    @Test
    fun commitRealFileImportsOnlyBillsAndLeavesBalancesUntouched() = runBlocking {
        val file = realFile()
        val table = TableReader.read(file.readBytes(), file.name)
        val parsed = BillParser.parse(RawTable(table.rows, file.name), emptyList(), "real-commit")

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
                fileName = file.name,
                fileHash = "real-commit",
                ledgerId = ledger.id,
                existingKeys = emptySet(),
            )
            val balancesBefore = balances(repo)
            val movementsBefore = count(db, "account_movement")
            val netWorthBefore = repo.netWorthNow()

            val result = repo.commitImport(plan.batch, plan.rows)

            assertEquals("1701 条普通账单应导入", 1701, result.imported)
            assertEquals("普通账单导入不得失败", 0, result.failed)
            assertEquals("477 条特殊候选 + 1 条待确认", 478, result.pending)
            assertEquals(1701, db.ledgerDao().entryCount(ledger.id))
            assertEquals("导入不得写 account_movement", movementsBefore, count(db, "account_movement"))
            assertEquals("导入不得改变任何账户余额", balancesBefore, balances(repo))
            assertEquals("导入不得改变净资产", netWorthBefore, repo.netWorthNow())
        } finally {
            db.close()
        }
    }

    private suspend fun balances(repo: MochiRepository): Map<String, Long> =
        repo.accountsNow().mapNotNull { account ->
            repo.account(account.id)?.let { account.id to it.balanceMinor }
        }.toMap()

    private fun realFile(): File {
        val rawPath = System.getenv("MOCHI_REAL_BILL") ?: System.getProperty("mochi.realBill")
        assumeTrue("未设置 MOCHI_REAL_BILL，跳过真实账单审计", !rawPath.isNullOrBlank())
        val file = File(rawPath!!)
        assumeTrue("文件不存在：$rawPath", file.isFile)
        return file
    }

    private fun count(db: MochiDatabase, table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getInt(0)
        }
}
