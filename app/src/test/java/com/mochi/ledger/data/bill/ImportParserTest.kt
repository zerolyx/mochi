package com.mochi.ledger.data.bill

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportRuleStore
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImportParserTest {
    private val categories = listOf(
        CategoryEntity("cat-food", null, "expense", "餐饮美食", "food", 0, false, 0),
        CategoryEntity("cat-food-lunch", "cat-food", "expense", "午餐", null, 0, false, 0),
        CategoryEntity("cat-food-coffee", "cat-food", "expense", "咖啡", "coffee", 5, false, 0),
        CategoryEntity("cat-shop", null, "expense", "日常购物", "shop", 1, false, 0),
        CategoryEntity("cat-transport", null, "expense", "出行交通", "transport", 2, false, 0),
        CategoryEntity("cat-transport-subway", "cat-transport", "expense", "地铁", null, 0, false, 0),
        CategoryEntity("cat-other-expense", null, "expense", "其他支出", "other", 9, false, 0),
        CategoryEntity("cat-other-expense-other", "cat-other-expense", "expense", "其他", null, 0, false, 0),
    )

    private val wechatCsv = """
        微信支付账单明细
        交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
        2026-10-05 12:30:00,商户消费,食堂,午餐,支出,18.00,微信支付,支付成功,wx1
        2026-10-06 08:00:00,转账,朋友,转账,不计收支,500.00,零钱,已转账,wx2
        2026-10-07 09:00:00,退款,店铺,退款,收入,30.00,支付宝,退款成功,wx3
        2026-10-08 10:00:00,商户消费,超市,购物,支出,未识别,银行卡,支付成功,wx4
    """.trimIndent()

    @Test
    fun csvQuotesAndChineseDirectionAreParsed() {
        val table = TableReader.parseCsv(wechatCsv)
        assertTrue(table.first().any { it.contains("微信支付") })
        val parsed = BillParser.parse(RawTable(table, "微信账单.csv"), categories, "hash")
        assertEquals("wechat", parsed.sourcePlatform)
        assertEquals(4, parsed.rows.size)
        assertEquals(EntryType.EXPENSE, parsed.rows[0].type)
        assertEquals(1800L, parsed.rows[0].amountMinor)
        assertEquals("cat-food-lunch", parsed.rows[0].categoryId)
        assertEquals(EntryType.TRANSFER, parsed.rows[1].type)
        assertEquals(EntryType.REFUND, parsed.rows[2].type)
        assertEquals(null, parsed.rows[3].amountMinor)
        assertTrue(parsed.rows[3].message.contains("金额"))
    }

    @Test
    fun repaymentAndDateOnlyKeepTheirSemantics() {
        val csv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
            2026-10-09,商户消费,超市,购物,支出,20.00,零钱,支付成功,wx-date
            2026-10-10 08:00:00,还款,信用卡,还款,支出,200.00,银行卡,还款成功,wx-repay
        """.trimIndent()
        val parsed = BillParser.parse(RawTable(TableReader.parseCsv(csv), "微信账单.csv"), categories, "hash-semantics")
        assertEquals(2, parsed.rows.size)
        assertEquals(false, parsed.rows[0].timeKnown)
        assertEquals(EntryType.LOAN_REPAY, parsed.rows[1].type)
    }

    @Test
    fun originalPurchaseWithRefundStatusKeepsExpenseNature() {
        val csv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
            2026-10-05 12:30:00,商户消费,食堂,午餐,支出,100.00,微信支付,已退款,wx-original
            2026-10-06 12:30:00,退款,食堂,午餐,收入,20.00,微信支付,退款成功,wx-refund
        """.trimIndent()
        val parsed = BillParser.parse(RawTable(TableReader.parseCsv(csv), "微信账单.csv"), categories, "hash-refund")
        assertEquals(EntryType.EXPENSE, parsed.rows[0].type)
        assertEquals(EntryType.REFUND, parsed.rows[1].type)
    }

    @Test
    fun personTransferUsesExplicitDirectionWhileTopupStaysInternal() {
        val csv = """
            支付宝账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
            2026-10-05 12:30:00,转账,小王,还款,支出,50.00,余额,交易成功,ali-out
            2026-10-06 12:30:00,转账,小李,收款,收入,80.00,余额,交易成功,ali-in
            2026-10-07 12:30:00,充值,余额宝,转入,不计收支,100.00,银行卡,充值成功,ali-topup
        """.trimIndent()
        val parsed = BillParser.parse(RawTable(TableReader.parseCsv(csv), "支付宝账单.csv"), categories, "hash-transfer")
        assertEquals(EntryType.EXPENSE, parsed.rows[0].type)
        assertEquals(EntryType.INCOME, parsed.rows[1].type)
        assertEquals(EntryType.TRANSFER, parsed.rows[2].type)
    }

    @Test
    fun largeFileKeepsEveryRow() {
        val header = "交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号"
        val body = buildString {
            append("微信支付账单明细\n")
            append(header).append("\n")
            repeat(2179) { index ->
                append("2026-10-05 12:30:00,商户消费,商户$index,午餐,支出,1.00,微信支付,支付成功,wx-large-$index\n")
            }
        }
        val parsed = BillParser.parse(RawTable(TableReader.parseCsv(body), "large.csv"), categories, "hash-large")
        assertEquals(2179, parsed.rows.size)
        assertEquals(2179, parsed.rows.count { it.type == EntryType.EXPENSE && it.amountMinor == 100L })
        assertEquals("wx-large-2178", parsed.rows.last().rawTransactionId)
    }

    @Test
    fun plannerKeepsUnknownAndDuplicateRowsVisible() {
        val table = TableReader.parseCsv(wechatCsv)
        val parsed = BillParser.parse(RawTable(table, "微信账单.csv"), categories, "hash")
        val plan = ImportPlanner.build(
            parsed = parsed,
            fileName = "微信账单.csv",
            fileHash = "hash",
            ledgerId = "l1",
            existingKeys = setOf("wechat:wx1"),
        )
        assertEquals(4, plan.rows.size)
        assertEquals(ImportStatus.DUPLICATE, plan.rows[0].status)
        assertEquals(ImportStatus.CANDIDATE, plan.rows[1].status)
        assertEquals(ImportStatus.PENDING, plan.rows[3].status)
        assertFalse("疑似重复默认不勾选，由用户明确决定", plan.rows[0].selected)
        assertTrue(plan.rows.drop(1).all { it.selected })
    }

    @Test
    fun sameFileDuplicateTransactionIdBecomesDuplicate() {
        val csv = "交易时间,交易对方,商品,收/支,金额(元),交易单号\n" +
            "2026-10-05,食堂,午饭,支出,18.00,dup-1\n" +
            "2026-10-06,超市,零食,支出,20.00,dup-1\n"
        val table = TableReader.parseCsv(csv)
        val parsed = BillParser.parse(RawTable(table, "dup.csv"), categories, "hash")
        val plan = ImportPlanner.build(
            parsed = parsed,
            fileName = "dup.csv",
            fileHash = "hash",
            ledgerId = "l1",
            existingKeys = emptySet(),
        )
        assertEquals(2, plan.rows.size)
        assertEquals(ImportStatus.READY, plan.rows[0].status)
        assertEquals(ImportStatus.DUPLICATE, plan.rows[1].status)
    }

    @Test
    fun excelSerialDatesAndQuotedCommasWork() {
        val csv = "交易时间,交易对方,商品,收/支,金额(元),交易单号\n" +
            "46296.5,食堂,\"午饭,套餐\",支出,\"1,234.50\",t1\n"
        val table = TableReader.parseCsv(csv)
        val parsed = BillParser.parse(RawTable(table, "x.csv"), categories, "h")
        assertEquals(1, parsed.rows.size)
        assertEquals(123450L, parsed.rows.first().amountMinor)
        assertEquals("午饭,套餐", parsed.rows.first().note)
        assertNotNull(parsed.rows.first().occurredAt)
    }

    @Test
    fun xlsxSharedStringsAndNumericCellsAreRead() {
        val bytes = buildXlsx()
        val table = TableReader.read(bytes, "微信账单.xlsx")
        val parsed = BillParser.parse(table, categories, "hash")
        assertEquals(1, parsed.rows.size)
        assertEquals(EntryType.EXPENSE, parsed.rows.first().type)
        assertEquals(1800L, parsed.rows.first().amountMinor)
    }

    @Test
    fun noHeaderReturnsClearErrorInsteadOfEmptySilence() {
        val table = RawTable(listOf(listOf("a", "b"), listOf("1", "2")), "unknown.csv")
        val parsed = BillParser.parse(table, categories, "h")
        assertNotNull(parsed.fatalError)
        assertTrue(parsed.rows.isEmpty())
    }

    private fun buildXlsx(): ByteArray {
        val shared = """
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>交易时间</t></si><si><t>交易对方</t></si><si><t>收/支</t></si>
              <si><t>金额(元)</t></si><si><t>食堂</t></si>
            </sst>
        """.trimIndent()
        val sheet = """
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="inlineStr"><is><t>2026-10-05 12:30:00</t></is></c>
                  <c r="B2" t="s"><v>4</v></c>
                  <c r="C2" t="inlineStr"><is><t>支出</t></is></c>
                  <c r="D2"><v>18</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(shared.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(sheet.toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }
    @Test
    fun invalidDatesArePendingAndNeverSilentlyShifted() {
        val csv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
            2026-02-30 12:30:00,商户消费,食堂,午餐,支出,18.00,微信支付,支付成功,wx-invalid-1
            20260230,商户消费,超市,购物,支出,20.00,微信支付,支付成功,wx-invalid-2
        """.trimIndent()
        val parsed = BillParser.parse(RawTable(TableReader.parseCsv(csv), "微信账单.csv"), categories, "hash-invalid")
        assertTrue(parsed.rows[0].occurredAt == null)
        assertTrue(parsed.rows[1].occurredAt == null)
        val plan = ImportPlanner.build(parsed, "微信账单.csv", "hash-invalid", "l1", emptySet())
        assertEquals(ImportStatus.PENDING, plan.rows[0].status)
        assertEquals(ImportStatus.PENDING, plan.rows[1].status)
    }

    @Test
    fun tsvAndSemicolonVariantsNormalizeTheSameWay() {
        val header = "交易时间\u0009交易类型\u0009交易对方\u0009商品\u0009收/支\u0009金额(元)\u0009支付方式\u0009当前状态\u0009交易单号"
        val row = "2026-10-05 12:30:00\u0009商户消费\u0009食堂\u0009午餐\u0009支出\u000918.00\u0009微信支付\u0009支付成功\u0009wx-tab"
        val tabCsv = header + "\u000A" + row
        val semiCsv = tabCsv.replace("\u0009", ";")
        val tab = BillParser.parse(RawTable(TableReader.parseCsv(tabCsv), "微信账单.tsv"), categories, "hash-tab")
        val semicolon = BillParser.parse(
            RawTable(TableReader.parseCsv(semiCsv), "微信账单.csv"),
            categories,
            "hash-semi",
        )
        assertEquals(tab.rows[0].type, semicolon.rows[0].type)
        assertEquals(tab.rows[0].amountMinor, semicolon.rows[0].amountMinor)
        assertEquals("支付成功", tab.rows[0].rawStatus)
    }

    @Test
    fun platformNamespaceKeepsSameTransactionIdDistinct() {
        val csv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
            2026-10-05 12:30:00,商户消费,食堂,午餐,支出,18.00,微信支付,支付成功,SAME-ID
        """.trimIndent()
        val wechat = BillParser.parse(RawTable(TableReader.parseCsv(csv), "微信账单.csv"), categories, "hash")
        val alipay = BillParser.parse(RawTable(TableReader.parseCsv(csv.replace("微信支付账单明细", "支付宝账单明细")), "支付宝账单.csv"), categories, "hash")
        assertTrue(wechat.rows[0].externalKey!!.startsWith("wechat:"))
        assertTrue(alipay.rows[0].externalKey!!.startsWith("alipay:"))
        assertTrue(wechat.rows[0].externalKey != alipay.rows[0].externalKey)
    }

    @Test
    fun realWorldWechatTrapsFeesSelfTransfersRefundsAndAccountsAreHandled() {
        val fullCategories = listOf(
            CategoryEntity("cat-food", null, "expense", "餐饮美食", "bowl", 0, false, 0),
            CategoryEntity("cat-food-lunch", "cat-food", "expense", "午餐", "bento", 0, false, 0),
            CategoryEntity("cat-food-dinner", "cat-food", "expense", "晚餐", "dinner", 1, false, 0),
            CategoryEntity("cat-food-drink", "cat-food", "expense", "饮品", "drink", 2, false, 0),
            CategoryEntity("cat-food-coffee", "cat-food", "expense", "咖啡", "coffee", 3, false, 0),
            CategoryEntity("cat-shop", null, "expense", "日常购物", "tote", 1, false, 0),
            CategoryEntity("cat-shop-supplies", "cat-shop", "expense", "生活用品", "bottle", 0, false, 0),
            CategoryEntity("cat-shop-grooming", "cat-shop", "expense", "理发护理", "lipstick", 1, false, 0),
            CategoryEntity("cat-transport", null, "expense", "出行交通", "bus", 2, false, 0),
            CategoryEntity("cat-transport-flight", "cat-transport", "expense", "高铁机票", "plane-jet", 0, false, 0),
            CategoryEntity("cat-transport-taxi", "cat-transport", "expense", "打车", "taxi", 1, false, 0),
            CategoryEntity("cat-home", null, "expense", "居住生活", "house", 3, false, 0),
            CategoryEntity("cat-home-utility", "cat-home", "expense", "水电", "bolt", 0, false, 0),
            CategoryEntity("cat-fun", null, "expense", "娱乐休闲", "ticket", 4, false, 0),
            CategoryEntity("cat-fun-hotel", "cat-fun", "expense", "酒店住宿", "house", 0, false, 0),
            CategoryEntity("cat-sub", null, "expense", "数码订阅", "subscription", 5, false, 0),
            CategoryEntity("cat-sub-cloud", "cat-sub", "expense", "云服务", "cloud", 0, false, 0),
            CategoryEntity("cat-sub-ai", "cat-sub", "expense", "AI 工具", "cpu", 1, false, 0),
            CategoryEntity("cat-health", null, "expense", "医疗健康", "medical-kit", 6, false, 0),
            CategoryEntity("cat-health-medicine", "cat-health", "expense", "药品", "pill", 0, false, 0),
            CategoryEntity("cat-edu", null, "expense", "学习教育", "book-open", 7, false, 0),
            CategoryEntity("cat-edu-tuition", "cat-edu", "expense", "学费培训", "book-open", 0, false, 0),
            CategoryEntity("cat-other-expense", null, "expense", "其他支出", "tag", 8, false, 0),
            CategoryEntity("cat-other-expense-other", "cat-other-expense", "expense", "其他", "tag", 0, false, 0),
            CategoryEntity("cat-other-income", null, "income", "其他收入", "coin-sprout", 0, false, 0),
            CategoryEntity("cat-other-income-gift", "cat-other-income", "income", "礼金", "gift", 0, false, 0),
            CategoryEntity("cat-other-income-allowance", "cat-other-income", "income", "生活费", "heart-hand", 1, false, 0),
            CategoryEntity("cat-other-income-aa", "cat-other-income", "income", "AA回款", "swap", 2, false, 0),
            CategoryEntity("cat-other-income-other", "cat-other-income", "income", "其他", "tag", 3, false, 0),
        )
        val accounts = listOf(
            AccountEntity("acc-wx", "微信零钱", AccountType.ASSET, AccountType.WALLET, 0, 0, createdAt = 0),
            AccountEntity("acc-bank", "工商银行(6630)", AccountType.ASSET, AccountType.BANK, 0, 0, createdAt = 0),
        )
        val csv = """
            微信支付账单明细
            微信昵称：[眰恦]
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-08-24 18:00:00,商户消费,美团,兰朵·尚品酒店（武胜路地铁站店）,支出,534.00,零钱通,支付成功,tx-hotel,m1,/
            2026-08-23 12:00:00,商户消费,岭南师范学院,202416904117-平台缴费,支出,7310.00,零钱通,支付成功,tx-tuition,m2,/
            2026-08-20 12:15:00,商户消费,岭南师范学院,粤西私房菜,支出,14.00,零钱通,支付成功,tx-canteen,m3,/
            2026-08-20 19:00:00,商户消费,美团,益丰大药房,支出,51.20,零钱通,支付成功,tx-med,m4,/
            2026-08-20 20:00:00,商户消费,深圳市凯路创新科技有限公司,/,支出,10.00,零钱通,支付成功,tx-water,m5,/
            2026-08-20 21:00:00,商户消费,24机制5班 黄志荣 (趁云霄),AI 工具充值,支出,20.00,零钱通,支付成功,tx-ai,m6,/
            2026-08-20 21:30:00,商户消费,中铁网络,12306消费,支出,420.00,零钱通,支付成功,tx-rail,m7,/
            2026-08-21 10:00:00,转账,眰恦,转账备注:微信转账,支出,125.00,零钱,对方已收钱,tx-self,m8,/
            2026-08-21 11:00:00,零钱提现,银行卡,/,/,100.00,零钱,提现已到账,tx-wd,m9,服务费¥0.87
            2026-08-21 12:00:00,其他,从1*******63的QQ钱包转到零钱,/,/,9.85,零钱,已存入零钱,tx-qq,m10,/
            2026-08-21 13:00:00,转账,爸爸,/,收入,2000.00,/,已转入零钱通,tx-fam,m11,/
            2026-08-21 14:00:00,其他,九江双蒸红包,九江双蒸红包,收入,0.50,/,已存入零钱,tx-spam,m12,/
            2026-08-21 15:00:00,转账,好友小张,转账备注:微信转账,支出,200.00,零钱,对方已退还,tx-p2p-out,m13,/
            2026-08-22 15:00:00,转账-退款,/,/,收入,200.00,/,已存入零钱,tx-p2p-ref,m14,/
            2026-08-22 16:00:00,美团平台商户-退款,美团平台商户,/,收入,51.20,/,已存入零钱,tx-mt-ref,m15,/
        """.trimIndent()

        val parsed = BillParser.parse(RawTable(TableReader.parseCsv(csv), "微信支付账单.csv"), fullCategories, "real-traps")
        assertEquals(15, parsed.rows.size)
        // Classification fixes
        assertEquals("cat-fun-hotel", parsed.rows[0].categoryId) // Hotel must beat "地铁"
        assertEquals("cat-edu-tuition", parsed.rows[1].categoryId) // Tuition
        assertEquals("cat-food-lunch", parsed.rows[2].categoryId) // Canteen at 12:15
        assertEquals("cat-health-medicine", parsed.rows[3].categoryId) // Meituan pharmacy
        assertEquals("cat-home-utility", parsed.rows[4].categoryId) // Campus hot water
        assertEquals("cat-sub-ai", parsed.rows[5].categoryId) // AI 工具 case-insensitive + no "云" false positive
        assertEquals("cat-transport-flight", parsed.rows[6].categoryId) // 中铁网络
        // Self-transfer, withdrawal fee, QQ wallet
        assertEquals(EntryType.TRANSFER, parsed.rows[7].type)
        assertEquals(EntryType.TRANSFER, parsed.rows[8].type)
        assertEquals(87L, parsed.rows[8].feeMinor)
        assertTrue(parsed.rows[8].note.contains("服务费¥0.87"))
        assertEquals(EntryType.TRANSFER, parsed.rows[9].type)
        // Income classification
        assertEquals("cat-other-income-allowance", parsed.rows[10].categoryId)
        assertEquals("cat-other-income-other", parsed.rows[11].categoryId)

        val plan = ImportPlanner.build(parsed, "微信支付账单.csv", "real-traps", "l1", emptySet(), accounts = accounts)
        assertEquals(87L, plan.totalWithdrawalFeeMinor)
        // Account auto-mapping
        assertEquals("acc-wx", plan.rows[0].primaryAccountId)
        assertEquals("acc-wx", plan.rows[10].primaryAccountId)
        assertEquals("acc-wx", plan.rows[8].primaryAccountId)
        assertEquals("acc-bank", plan.rows[8].counterAccountId)
        // Multi-tier refund linking (blank counterparty 转账-退款 + 美团平台商户-退款 -> 美团)
        assertEquals(plan.rows[12].id, plan.rows[13].linkedEntryId)
        assertEquals(plan.rows[3].id, plan.rows[14].linkedEntryId)
    }

    @Test
    fun refundNeverLinksToFutureExpenseAndCustomRulesOverride() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ImportRuleStore.clear(context)
        val rules = ImportRuleStore.upsert(context, EntryType.EXPENSE, "神秘小店", "", "cat-food-lunch")
        assertEquals(1, rules.size)

        val csv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号
            2026-08-02 12:29:00,肯德基-退款,肯德基,/,收入,67.10,零钱,已存入零钱,rf-future
            2026-08-02 12:34:00,商户消费,肯德基,午餐,支出,67.10,零钱,支付成功,exp-after
            2026-08-02 12:40:00,商户消费,神秘小店,/,支出,18.00,零钱,支付成功,exp-custom
        """.trimIndent()

        val parsed = BillParser.parse(RawTable(TableReader.parseCsv(csv), "wx.csv"), categories, "h-future", customRules = rules)
        assertEquals("cat-food-lunch", parsed.rows[2].categoryId)

        val plan = ImportPlanner.build(parsed, "wx.csv", "h-future", "l1", emptySet())
        assertEquals(null, plan.rows[0].linkedEntryId)
        ImportRuleStore.clear(context)
    }

    @Test
    fun auditExternalWechatXlsxIfProvided() = runBlocking {
        val rawPath = System.getenv("MOCHI_AUDIT_XLSX") ?: System.getProperty("mochi.auditXlsx")
        assumeTrue("未提供 MOCHI_AUDIT_XLSX，跳过外部账单聚合核验", !rawPath.isNullOrBlank())
        val file = File(rawPath!!)
        assumeTrue("文件不存在", file.isFile)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = MochiRepository(db)
            val now = LocalDate.of(2026, 11, 30).atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
            repo.ensureSeed(now)
            val ledger = repo.ledgersNow().first()
            val allCats = repo.categoriesNow()
            val allAccounts = repo.accountsNow()
            val table = TableReader.read(file.readBytes(), file.name)
            val parsed = BillParser.parse(table, allCats, "audit-hash", zone = ZoneId.of("Asia/Shanghai"))
            val existingKeys = repo.existingExternalKeys(ledger.id, parsed.rows.mapNotNull { it.externalKey })
            val plan = ImportPlanner.build(
                parsed = parsed,
                fileName = file.name,
                fileHash = "audit-hash",
                ledgerId = ledger.id,
                existingKeys = existingKeys,
                now = now,
                accounts = allAccounts,
            )
            verifyExternalWechatAudit(db, repo, ledger.id, allCats, parsed.sourcePlatform, plan, now)
        } finally {
            db.close()
        }
    }

    private suspend fun verifyExternalWechatAudit(
        db: MochiDatabase,
        repo: MochiRepository,
        ledgerId: String,
        allCats: List<CategoryEntity>,
        platform: String,
        plan: ImportPlan,
        now: Long,
    ) {
        val expenses = plan.rows.filter {
            it.normalizedType == EntryType.EXPENSE &&
                it.status != ImportStatus.PENDING &&
                it.normalizedAmountMinor > 0L
        }
        val incomes = plan.rows.filter {
            it.normalizedType == EntryType.INCOME &&
                it.status != ImportStatus.PENDING &&
                it.normalizedAmountMinor > 0L
        }
        val refunds = plan.rows.filter { it.normalizedType == EntryType.REFUND && it.status != ImportStatus.PENDING }
        val catById = allCats.associateBy { it.id }

        val expTotalAmt = expenses.sumOf { it.normalizedAmountMinor }.coerceAtLeast(1L)
        val expOtherRows = expenses.count { it.categoryId == "cat-other-expense-other" || it.categoryId == null }
        val expOtherAmt = expenses
            .filter { it.categoryId == "cat-other-expense-other" || it.categoryId == null }
            .sumOf { it.normalizedAmountMinor }
        val (expSubRows, expSubAmt) = summarizeSubcategoryExpenses(expenses, catById)

        val rowById = plan.rows.associateBy { it.id }
        val linkedRefunds = refunds.filter { it.linkedEntryId != null }
        val futureRefundLinks = countFutureRefundLinks(linkedRefunds, rowById)

        val expMapped = expenses.count { it.primaryAccountId != null }
        val incMapped = incomes.count { it.primaryAccountId != null }
        val commitResult = repo.commitImport(plan.batch, plan.rows, now)
        val allImported = repo.entriesBetween(listOf(ledgerId), 0L, Long.MAX_VALUE)
        val importedCredit = com.mochi.ledger.domain.StatsEngine.linkedRefundCreditFor(
            allImported,
            allImported.filter { it.type == EntryType.REFUND },
        )
        val aaSummary = com.mochi.ledger.domain.FinancialAnalytics.detectPotentialAaOffsets(allImported, importedCredit)
        val recurringCount = com.mochi.ledger.domain.FinancialAnalytics.detectRecurringPatterns(allImported, allCats).size
        val movementCount = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM account_movement").use {
            it.moveToFirst()
            it.getInt(0)
        }
        val netWorthAfter = repo.netWorthNow()

        logExternalWechatAudit(
            platform = platform,
            plan = plan,
            expenses = expenses,
            incomes = incomes,
            refunds = refunds,
            expOtherRows = expOtherRows,
            expOtherAmt = expOtherAmt,
            expTotalAmt = expTotalAmt,
            expSubRows = expSubRows,
            expSubAmt = expSubAmt,
            linkedRefunds = linkedRefunds,
            futureRefundLinks = futureRefundLinks,
            expMapped = expMapped,
            incMapped = incMapped,
            aaMatched = aaSummary.matchedExpenseCount,
            aaOffsetMinor = aaSummary.estimatedOffsetMinor,
            recurringCount = recurringCount,
            commitResult = commitResult,
            movementCount = movementCount,
            netWorthAfter = netWorthAfter,
        )

        assertExternalAuditAssertions(
            futureRefundLinks = futureRefundLinks,
            commitFailed = commitResult.failed,
            movementCount = movementCount,
            netWorthAfter = netWorthAfter,
            expenseCount = expenses.size,
            expMapped = expMapped,
            incomeCount = incomes.size,
            incMapped = incMapped,
            refundCount = refunds.size,
            linkedRefundCount = linkedRefunds.size,
            expOtherAmt = expOtherAmt,
            expTotalAmt = expTotalAmt,
        )
    }

    private fun summarizeSubcategoryExpenses(
        expenses: List<ImportRowEntity>,
        catById: Map<String, CategoryEntity>,
    ): Pair<Int, Long> {
        val subs = expenses.filter { row ->
            val cat = row.categoryId?.let { catById[it] }
            cat != null && cat.parentId != null && cat.id != "cat-other-expense-other"
        }
        return subs.size to subs.sumOf { it.normalizedAmountMinor }
    }

    private fun countFutureRefundLinks(
        linkedRefunds: List<ImportRowEntity>,
        rowById: Map<String, ImportRowEntity>,
    ): Int = linkedRefunds.count { rf ->
        val origOccurredAt = rowById[rf.linkedEntryId]?.occurredAt
        val rfOccurredAt = rf.occurredAt
        origOccurredAt != null && rfOccurredAt != null && origOccurredAt > rfOccurredAt + 60_000L
    }

    @Suppress("LongParameterList")
    private fun assertExternalAuditAssertions(
        futureRefundLinks: Int,
        commitFailed: Int,
        movementCount: Int,
        netWorthAfter: Long,
        expenseCount: Int,
        expMapped: Int,
        incomeCount: Int,
        incMapped: Int,
        refundCount: Int,
        linkedRefundCount: Int,
        expOtherAmt: Long,
        expTotalAmt: Long,
    ) {
        assertEquals(0, futureRefundLinks)
        assertEquals(0, commitFailed)
        assertEquals(0, movementCount)
        assertEquals(0L, netWorthAfter)
        assertEquals(expenseCount, expMapped)
        assertEquals(incomeCount, incMapped)
        val refundRate = if (refundCount > 0) linkedRefundCount * 100.0 / refundCount else 100.0
        assertTrue("Refund link rate should be high", refundRate >= 85.0)
        assertTrue("Expense Other share should drop drastically", expOtherAmt * 100.0 / expTotalAmt <= 30.0)
    }

    private fun formatPercent(numerator: Number, denominator: Number): String {
        val den = denominator.toDouble()
        return if (den > 0.0) "%.1f".format(numerator.toDouble() * 100.0 / den) else "0.0"
    }

    @Suppress("LongParameterList")
    private fun logExternalWechatAudit(
        platform: String,
        plan: ImportPlan,
        expenses: List<ImportRowEntity>,
        incomes: List<ImportRowEntity>,
        refunds: List<ImportRowEntity>,
        expOtherRows: Int,
        expOtherAmt: Long,
        expTotalAmt: Long,
        expSubRows: Int,
        expSubAmt: Long,
        linkedRefunds: List<ImportRowEntity>,
        futureRefundLinks: Int,
        expMapped: Int,
        incMapped: Int,
        aaMatched: Int,
        aaOffsetMinor: Long,
        recurringCount: Int,
        commitResult: MochiRepository.ImportCommitResult,
        movementCount: Int,
        netWorthAfter: Long,
    ) {
        val transfers = plan.rows.filter { it.normalizedType == EntryType.TRANSFER && it.status != ImportStatus.PENDING }
        val transferPaired = transfers.count { it.primaryAccountId != null && it.counterAccountId != null }
        val unknownCount = plan.rows.count { it.normalizedType == "unknown" }
        val pendingCount = plan.rows.count { it.status == ImportStatus.PENDING }
        val linkedRefundAmt = linkedRefunds.sumOf { it.normalizedAmountMinor }
        val refundTotalAmt = refunds.sumOf { it.normalizedAmountMinor }.coerceAtLeast(1L)
        val expOtherPct = formatPercent(expOtherRows, expenses.size)
        val expSubPct = formatPercent(expSubRows, expenses.size)
        val refundAmtPct = if (refunds.isNotEmpty()) formatPercent(linkedRefundAmt, refundTotalAmt) else "100.0"
        println(
            "AUDIT_SUMMARY platform=$platform total=${plan.rows.size} pending=$pendingCount " +
                "types=${plan.rows.groupingBy { it.normalizedType }.eachCount()} " +
                "unknown=$unknownCount expOtherRows=$expOtherRows/${expenses.size} ($expOtherPct%) " +
                "expOtherAmt=${formatPercent(expOtherAmt, expTotalAmt)}% " +
                "expSubRows=$expSubRows/${expenses.size} ($expSubPct%) " +
                "expSubAmt=${formatPercent(expSubAmt, expTotalAmt)}% " +
                "refundLinked=${linkedRefunds.size}/${refunds.size} ($refundAmtPct% amt) " +
                "futureRefundLinks=$futureRefundLinks expMapped=$expMapped/${expenses.size} " +
                "incMapped=$incMapped/${incomes.size} transferPaired=$transferPaired/${transfers.size} " +
                "feeMinor=${plan.totalWithdrawalFeeMinor} aaMatched=$aaMatched " +
                "aaOffsetMinor=$aaOffsetMinor recurringCount=$recurringCount " +
                "commitImported=${commitResult.imported} failed=${commitResult.failed} " +
                "movements=$movementCount netWorth=$netWorthAfter",
        )
    }

    @Test
    fun bankAndThirdPartyCsvExportsParseCleanlyWithPrefixStrippingAndDeduplication() {
        val bankCsv = """
            招商银行交易流水明细
            记账日期,记账时间,交易摘要,对方户名,借方发生额,贷方发生额,账户余额,附言
            2026-08-10,08:30:12,快捷支付,财付通-瑞幸咖啡,(29.50),,12050.50,生椰拿铁
            2026-08-11,19:05:00,代发工资,某科技有限公司,,USD 8500.00,20550.50,8月工资
            2026-08-12,10:00:00,信用卡还款,招商银行信用卡,2000.00,,18550.50,自动还款
        """.trimIndent()
        val parsedBank = BillParser.parse(RawTable(TableReader.parseCsv(bankCsv), "招行卡流水.csv"), categories, "bank-h1")
        assertEquals("bank", parsedBank.sourcePlatform)
        assertEquals(3, parsedBank.rows.size)
        assertEquals(EntryType.EXPENSE, parsedBank.rows[0].type)
        assertEquals(2950L, parsedBank.rows[0].amountMinor)
        assertTrue(parsedBank.rows[0].timeKnown)
        assertEquals("cat-food-coffee", parsedBank.rows[0].categoryId)
        assertEquals(EntryType.INCOME, parsedBank.rows[1].type)
        assertEquals(850_000L, parsedBank.rows[1].amountMinor)
        assertEquals(EntryType.LOAN_REPAY, parsedBank.rows[2].type)

        // 相同无交易单号银行文件再导出重叠区间时应通过指纹检出重复
        val parsedAgain = BillParser.parse(RawTable(TableReader.parseCsv(bankCsv), "招行卡流水_2.csv"), categories, "bank-h2")
        val existingKeys = parsedBank.rows.mapNotNull { it.externalKey }.toSet()
        val replan = ImportPlanner.build(parsedAgain, "招行卡流水_2.csv", "bank-h2", "l1", existingKeys)
        assertTrue(replan.rows.all { it.status == ImportStatus.DUPLICATE })

        val ledgerCsv = """
            时间,收支类型,一级分类,二级分类,金额,账户,转入账户,手续费,备注
            2026-09-01 12:00:00,支出,餐饮美食,午餐,28.00,微信零钱,,,楼下快餐
            2026-09-02 09:00:00,转账,,,500.00,微信零钱,银行卡,0.50,提现
        """.trimIndent()
        val parsedLedger = BillParser.parse(RawTable(TableReader.parseCsv(ledgerCsv), "钱迹导出.csv"), categories, "qj-h1")
        assertEquals("ledger", parsedLedger.sourcePlatform)
        assertEquals("cat-food-lunch", parsedLedger.rows[0].categoryId)
        assertEquals(EntryType.TRANSFER, parsedLedger.rows[1].type)
        assertEquals(50L, parsedLedger.rows[1].feeMinor)
        val accounts = listOf(
            AccountEntity("acc-wx", "微信零钱", AccountType.ASSET, AccountType.WALLET, 0, 0, sortOrder = 0, createdAt = 0),
            AccountEntity("acc-bank", "银行卡", AccountType.ASSET, AccountType.BANK, 0, 0, sortOrder = 1, createdAt = 0),
        )
        val ledgerPlan = ImportPlanner.build(parsedLedger, "钱迹导出.csv", "qj-h1", "l1", emptySet(), accounts = accounts)
        assertEquals("acc-wx", ledgerPlan.rows[1].primaryAccountId)
        assertEquals("acc-bank", ledgerPlan.rows[1].counterAccountId)
    }

    @Test
    fun splitRefundsSimultaneousTiesQuickAccountRemapAndFeeEntriesWorkEndToEnd() = runBlocking {
        val csv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-08-13 12:10:00,商户消费,美团平台商户,外卖订单,支出,22.40,零钱通,已退款(¥22.40),tx-mt-orig,m1,/
            2026-08-13 16:41:00,美团平台商户-退款,美团平台商户,/,收入,20.80,零钱通,已存入零钱,tx-mt-r1,m1,/
            2026-08-13 16:41:05,美团平台商户-退款,美团平台商户,/,收入,1.60,零钱通,已存入零钱,tx-mt-r2,m1,/
            2026-05-21 00:01:00,微信红包（单发）,好友A,/,支出,5.20,零钱,已全额退款,tx-hb-1,m2,/
            2026-05-21 00:02:00,微信红包（单发）,好友B,/,支出,5.20,零钱,已全额退款,tx-hb-2,m3,/
            2026-05-21 00:07:00,微信红包-退款,/,/,收入,5.20,/,已存入零钱,tx-hb-r1,m2,/
            2026-05-21 00:12:00,微信红包-退款,/,/,收入,5.20,/,已存入零钱,tx-hb-r2,m3,/
            2026-08-14 09:00:00,转入零钱通-来自零钱,/,/,/,100.00,/,已转入零钱通,tx-lqt-in,m4,/
            2026-08-15 10:00:00,零钱提现,银行卡,/,/,500.00,零钱,提现已到账,tx-wd-1,m5,服务费¥0.50
        """.trimIndent()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = MochiRepository(db)
            val now = LocalDate.of(2026, 9, 1).atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
            repo.ensureSeed(now)
            val ledger = repo.ledgersNow().first()
            val allCats = repo.categoriesNow()
            val initialAccounts = repo.accountsNow()

            val parsed = BillParser.parse(RawTable(TableReader.parseCsv(csv), "微信账单.csv"), allCats, "edge-h1")
            val plan = ImportPlanner.build(parsed, "微信账单.csv", "edge-h1", ledger.id, emptySet(), now, initialAccounts)

            // 拆分退款 20.80 + 1.60 合并关联到 22.40 原消费
            assertEquals(plan.rows[0].id, plan.rows[1].linkedEntryId)
            assertEquals(plan.rows[0].id, plan.rows[2].linkedEntryId)
            // 同日同额红包退款 1:1 确定性消解，不互相冲突丢弃
            assertNotEquals(null, plan.rows[5].linkedEntryId)
            assertNotEquals(null, plan.rows[6].linkedEntryId)
            assertNotEquals(plan.rows[5].linkedEntryId, plan.rows[6].linkedEntryId)

            // 未建零钱通账户前，检测到「零钱通」高频未匹配，转入零钱通暂未完整成对
            val suggestions = ImportPlanner.detectUnmatchedChannels(plan.rows, initialAccounts)
            assertTrue(suggestions.any { it.accountName == "零钱通" })
            assertEquals(null, plan.rows[7].counterAccountId)

            // 新建「零钱通」后重映射，零钱通消费与零钱↔零钱通互转全部准确绑定
            val lqt = repo.createAccount("零钱通", AccountType.ASSET, AccountType.WALLET, 0L, now, now)
            val remapped = ImportPlanner.remapAccounts(plan.rows, repo.accountsNow(), setOf("零钱通"))
            assertEquals(lqt.id, remapped[0].primaryAccountId)
            assertNotEquals(null, remapped[7].primaryAccountId)
            assertEquals(lqt.id, remapped[7].counterAccountId)

            // 开启单独记入提现服务费并提交
            val commit = repo.commitImport(plan.batch, remapped, now, recordWithdrawalFees = true)
            assertEquals(9, commit.imported)
            val entries = repo.entriesBetween(listOf(ledger.id), 0L, Long.MAX_VALUE)
            assertEquals(10, entries.size)
            val feeEntry = entries.single { it.source == EntrySource.TRANSFER_FEE }
            assertEquals(50L, feeEntry.amountMinor)
            assertEquals("cat-finance-cost-fee", feeEntry.categoryId)

            // 一键撤销导入后连同手续费支出一起清除
            val undone = repo.undoImport(plan.batch.id)
            assertEquals(10, undone)
            assertEquals(0, db.ledgerDao().entryCount(ledger.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun alipayRealPatternsLinkRefundsStripPromosAndMapBalance() {
        val bannerPrefix = "------------------------\n支付宝（中国）网络技术有限公司 电子客户回单\n"
        val csv = bannerPrefix + """
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,
            ${"2026-07-07 23:42:26,日用百货,某网店,ali***@example.com,退款-商品A,不计收支,15.80,"}工商银行储蓄卡(6630),退款成功,2026062522001400001000000001_refund_1,MORD1001,,
            2026-06-25 13:37:44,日用百货,某网店,ali***@example.com,商品A,支出,15.80,工商银行储蓄卡(6630)&支付宝立减,交易关闭,2026062522001400001000000001,MORD1001,,
            2026-06-26 10:00:00,日用百货,未支付订单,shop***@example.com,商品B,不计收支,35.00,,交易关闭,2026062622001400001000000002,MORD1002,,
            2026-06-27 11:00:00,服饰装扮,户外店,cloth***@example.com,防晒衣,不计收支,79.00,他人代付账户,交易成功,2026062722001400001000000003,MORD1003,,
            2026-06-28 08:30:00,餐饮美食,瑞幸咖啡,luckin@example.com,生椰拿铁,支出,9.90,工商银行储蓄卡(6630)&支付宝立减,交易成功,2026062822001400001000000004,MORD1004,,
            2026-06-28 12:10:00,其他,美团,mt@example.com,午餐外卖套餐,支出,22.50,中国工商银行储蓄卡(6630)&工商银行立减金,交易成功,2026062822001400001000000005,MORD1005,,
            2026-06-28 15:00:00,日用百货,线下小店,local@example.com,生活百货商品,支出,18.00,工商银行储蓄卡(6630),交易成功,2026062822001400001000000006,MORD1006,,
            2026-06-29 09:00:00,转账红包,个人好友,friend@example.com,收款,收入,45.00,账户余额,交易成功,2026062922001400001000000007,MORD1007,,
            2026-06-29 10:00:00,收入,收钱码商家,qr@example.com,收钱码收款,收入,59.00,,交易成功,2026062922001400001000000008,MORD1008,,
            2026-06-29 11:00:00,账户存取,中国工商银行,bank@example.com,提现-实时提现,不计收支,59.00,余额,交易成功,2026062922001400001000000009,MORD1009,,
        """.trimIndent()

        val table = TableReader.read(csv.toByteArray(), "支付宝交易明细(20260101-20261129).csv")
        val testCategories = categories + CategoryEntity("cat-shop-supplies", "cat-shop", "expense", "生活用品", "bottle", 0, false, 0)
        val parsed = BillParser.parse(table, testCategories, "ali-h1")
        assertEquals("alipay", parsed.sourcePlatform)
        // 对方账号不再被误当成转账目标账户名
        assertTrue(parsed.rows.all { it.counterAccountName.isBlank() })

        val accounts = listOf(
            AccountEntity("acc-cash", "现金", AccountType.ASSET, AccountType.CASH, 0, 0, sortOrder = 0, createdAt = 0),
            AccountEntity("acc-ali", "支付宝", AccountType.ASSET, AccountType.WALLET, 0, 0, sortOrder = 1, createdAt = 0),
            AccountEntity("acc-bank", "银行卡", AccountType.ASSET, AccountType.BANK, 0, 0, sortOrder = 2, createdAt = 0),
        )
        val plan = ImportPlanner.build(parsed, "支付宝交易明细.csv", "ali-h1", "l1", emptySet(), accounts = accounts)

        // 0=退款成功, 1=原支出(交易关闭但有对应退款，解锁勾选并精确 1:1 关联)
        assertEquals(ImportStatus.READY, plan.rows[0].status)
        assertEquals(ImportStatus.READY, plan.rows[1].status)
        assertTrue(plan.rows[0].selected && plan.rows[1].selected)
        assertEquals(plan.rows[1].id, plan.rows[0].linkedEntryId)
        assertEquals("acc-bank", plan.rows[1].primaryAccountId)

        // 2=未支付交易关闭 & 3=他人代付账户：保持 PENDING 且默认不勾选
        assertEquals(ImportStatus.PENDING, plan.rows[2].status)
        assertEquals(false, plan.rows[2].selected)
        assertEquals(ImportStatus.PENDING, plan.rows[3].status)
        assertEquals(false, plan.rows[3].selected)

        // 4=瑞幸咖啡不被 餐饮美食 截停；5=美团外卖不被 其他 截停；6=通用日用百货走 Stage 3.5；复合支付剥离 &支付宝立减 映射到 银行卡
        assertEquals("cat-food-coffee", plan.rows[4].categoryId)
        assertEquals("acc-bank", plan.rows[4].primaryAccountId)
        assertEquals("cat-food-lunch", plan.rows[5].categoryId)
        assertEquals("acc-bank", plan.rows[5].primaryAccountId)
        assertEquals("cat-shop-supplies", plan.rows[6].categoryId)

        // 7/8=支付宝收入（账户余额 & 空白通道）归入 支付宝账户
        assertEquals("acc-ali", plan.rows[7].primaryAccountId)
        assertEquals("acc-ali", plan.rows[8].primaryAccountId)

        // 9=余额提现成对识别：支付宝 -> 银行卡
        assertEquals(EntryType.TRANSFER, plan.rows[9].normalizedType)
        assertEquals("acc-ali", plan.rows[9].primaryAccountId)
        assertEquals("acc-bank", plan.rows[9].counterAccountId)

        // 高频未匹配银行卡识别（不被 &支付宝立减 干扰）
        val suggestions = ImportPlanner.detectUnmatchedChannels(plan.rows, accounts)
        assertTrue(suggestions.any { it.accountName == "工商银行(6630)" && it.channelKey == "6630" })
    }

    @Test
    fun pairedClosedRefundRowUnlocksCommitAndManualDuplicateIsUnselected() {
        val csv = """
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注
            2026-06-25 14:10:00,日用百货,某网店,ali***@example.com,退款-商品A,不计收支,15.80,工商银行储蓄卡(6630),退款成功,2026062522001400001000000001_1001,MORD1001,
            2026-06-25 13:37:44,日用百货,某网店,ali***@example.com,商品A,支出,15.80,工商银行储蓄卡(6630),交易关闭,2026062522001400001000000001,MORD1001,
            2026-06-28 08:30:00,餐饮美食,瑞幸咖啡,luckin@example.com,生椰拿铁,支出,9.90,工商银行储蓄卡(6630),交易成功,2026062822001400001000000004,MORD1004,
            2026-06-28 15:00:00,餐饮美食,星巴克,sbux@example.com,美式咖啡,支出,28.00,工商银行储蓄卡(6630),交易成功,2026062822001400001000000099,MORD1099,
        """.trimIndent()
        val parsed = BillParser.parse(TableReader.read(csv.toByteArray(), "alipay.csv"), categories, "ali-dedup")
        val luckinTime = LocalDate.of(2026, 6, 28).atTime(9, 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val manualLuckin = EntryEntity(
            id = "manual-1",
            ledgerId = "l1",
            type = EntryType.EXPENSE,
            amountMinor = 990L,
            categoryId = "cat-food-coffee",
            primaryAccountId = "acc-wx",
            counterAccountId = null,
            occurredAt = luckinTime,
            timeKnown = true,
            merchant = "瑞幸",
            note = "",
            source = EntrySource.MANUAL,
            createdAt = luckinTime,
            updatedAt = luckinTime,
        )
        val plan = ImportPlanner.build(
            parsed = parsed,
            fileName = "alipay.csv",
            fileHash = "ali-dedup",
            ledgerId = "l1",
            existingKeys = emptySet(),
            existingManualEntries = listOf(manualLuckin),
        )
        assertNull(importRowSettlementIssue(plan.rows[1], plan.rows, System.currentTimeMillis()))
        assertNotNull(importRowSettlementIssue(plan.rows[1], listOf(plan.rows[1]), System.currentTimeMillis()))

        val luckinRow = plan.rows[2]
        assertEquals(ImportStatus.READY, luckinRow.status)
        assertFalse(luckinRow.selected)
        assertTrue(luckinRow.message.startsWith("疑似与手记重复"))

        val sbuxRow = plan.rows[3]
        assertEquals(ImportStatus.READY, sbuxRow.status)
        assertTrue(sbuxRow.selected)
        assertEquals("", sbuxRow.message)
    }
}
