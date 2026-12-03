package com.mochi.ledger.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.data.bill.needsImportFollowUp
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.RecurringSchedule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MochiRepositoryTest {
    private lateinit var db: MochiDatabase
    private lateinit var repo: MochiRepository
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 10, 31)
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MochiRepository(db)
        repo.ensureSeed(now)
        // 种子账户默认今天开账；测试要覆盖本月更早的流水，把基准提前到年初。
        val opening = LocalDate.of(2026, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        db.accountDao().allNow().forEach { account ->
            db.accountDao().update(account.copy(openingDate = opening))
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun ledgerId(): String = runBlocking { repo.ledgersNow().first().id }
    private fun account(name: String): AccountEntity = runBlocking { repo.accountsNow().first { it.name == name } }
    private fun balance(name: String): Long = runBlocking { repo.account(account(name).id)!!.balanceMinor }
    private fun count(table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getInt(0)
        }
    private fun at(day: Int, hour: Int = 12): Long =
        today.withDayOfMonth(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun expense(amount: Long, accountName: String? = null, categoryId: String = "cat-food-lunch", day: Int = 5, note: String = "") =
        NewEntry(
            ledgerId = ledgerId(),
            type = EntryType.EXPENSE,
            amountMinor = amount,
            categoryId = categoryId,
            primaryAccountId = accountName?.let { account(it).id },
            occurredAt = at(day),
            merchant = "测试商户",
            note = note,
        )

    private fun importBatch(id: String) = ImportBatchEntity(
        id = id,
        ledgerId = ledgerId(),
        fileName = "m0.csv",
        fileHash = "hash-$id",
        sourcePlatform = "wechat",
        createdAt = now,
        status = ImportStatus.BATCH_PARTIAL,
        totalRows = 1,
        importedRows = 0,
        skippedRows = 0,
        pendingRows = 0,
        failedRows = 0,
    )

    private fun importRow(
        batchId: String,
        type: String,
        amount: Long = 1000,
        timeKnown: Boolean = true,
        primary: String? = null,
        counter: String? = null,
        rowIndex: Int = 1,
    ) = ImportRowEntity(
        id = "row-$batchId-$rowIndex",
        batchId = batchId,
        rowIndex = rowIndex,
        rawLine = "2026-10-05,测试,$type,$amount",
        rawCells = "",
        normalizedType = type,
        normalizedAmountMinor = amount,
        merchant = "测试商户",
        occurredAt = at(5),
        timeKnown = timeKnown,
        primaryAccountId = primary,
        counterAccountId = counter,
        status = ImportStatus.READY,
        selected = true,
        createdAt = now,
    )

    @Test
    fun historicalAssetTotalDoesNotCountOpeningBalanceBeforeOpeningDate() = runBlocking {
        val bank = account("银行卡")
        val opening = LocalDate.of(2027, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        db.accountDao().update(bank.copy(openingBalanceMinor = 123456, openingDate = opening))

        assertEquals("开账日前不能计入期初余额", 0L, db.accountDao().assetTotalAt(now))
        assertEquals(123456L, db.accountDao().assetTotalAt(opening + 1))
    }

    @Test
    fun seedCreatesEmptyLedgerAccountsAndCategories() = runBlocking {
        assertEquals(1, repo.ledgersNow().size)
        assertEquals(5, repo.accountsNow().size)
        assertTrue(repo.categoriesNow().size >= 30)
        assertEquals(0L, repo.netWorthNow())
        assertEquals(0L, balance("微信零钱"))
    }

    @Test
    fun expenseAndIncomeOnlyChangeSelectedAccount() = runBlocking {
        repo.addEntry(expense(1800, "微信零钱"))
        assertEquals(-1800L, balance("微信零钱"))
        assertEquals(0L, balance("银行卡"))

        repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.INCOME,
                amountMinor = 250000,
                categoryId = "cat-salary-base",
                primaryAccountId = account("银行卡").id,
                occurredAt = at(6),
                merchant = "工资",
            ),
        )
        assertEquals(250000L, balance("银行卡"))
        assertEquals(250000L - 1800L, repo.netWorthNow())
    }

    @Test
    fun billOnlyExpenseDoesNotTouchAssets() = runBlocking {
        repo.addEntry(expense(3000, null))
        assertEquals(0L, balance("微信零钱"))
        assertEquals(0L, repo.netWorthNow())
    }

    @Test
    fun creditCardExpenseIncreasesDebtAndRepaymentReducesBothSides() = runBlocking {
        repo.addEntry(expense(2000, "信用卡"))
        assertEquals(2000L, balance("信用卡"))
        assertEquals(-2000L, repo.netWorthNow())

        repo.addTransfer(
            ledgerId = ledgerId(),
            fromAccountId = account("银行卡").id,
            toAccountId = account("信用卡").id,
            amountMinor = 2000,
            occurredAt = at(6),
            note = "还款",
        )
        assertEquals(-2000L, balance("银行卡"))
        assertEquals(0L, balance("信用卡"))
        // 还款只是资产换负债，净资产仍是 -2000，不会凭空变 0。
        assertEquals(-2000L, repo.netWorthNow())
    }

    @Test
    fun transferFeeIsSeparateExpenseAndConservesAssets() = runBlocking {
        repo.addTransfer(
            ledgerId = ledgerId(),
            fromAccountId = account("微信零钱").id,
            toAccountId = account("银行卡").id,
            amountMinor = 5000,
            occurredAt = at(5),
            feeMinor = 100,
        )
        assertEquals(-5100L, balance("微信零钱"))
        assertEquals(5000L, balance("银行卡"))
        assertEquals(-100L, repo.netWorthNow())
        val entries = repo.entriesForMonth(ledgerId(), YearMonth.of(2026, 10))
        assertEquals(2, entries.size)
        assertEquals(1, entries.count { it.type == EntryType.EXPENSE })
        assertEquals(1, entries.count { it.type == EntryType.TRANSFER })
    }

    @Test
    fun refundCannotExceedOriginalAndReturnsMoney() = runBlocking {
        val originalId = repo.addEntry(expense(10000, "微信零钱"))
        val refundId = repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.REFUND,
                amountMinor = 3000,
                categoryId = "cat-food-lunch",
                primaryAccountId = account("微信零钱").id,
                occurredAt = at(7),
                linkedEntryId = originalId,
                merchant = "测试商户",
            ),
        )
        assertNotNull(refundId)
        assertEquals(-7000L, balance("微信零钱"))
        val second = runCatching {
            repo.addEntry(
                NewEntry(
                    ledgerId = ledgerId(),
                    type = EntryType.REFUND,
                    amountMinor = 8000,
                    categoryId = "cat-food-lunch",
                    primaryAccountId = account("微信零钱").id,
                    occurredAt = at(8),
                    linkedEntryId = originalId,
                ),
            )
        }
        assertTrue(second.isFailure)
        assertEquals(-7000L, balance("微信零钱"))
    }

    @Test
    fun recalibrationCreatesAdjustmentWithoutChangingOpening() = runBlocking {
        val wallet = account("微信零钱")
        repo.addEntry(expense(2000, "微信零钱"))
        repo.recalibrate(wallet.id, 5000, "盘点")
        assertEquals(5000L, balance("微信零钱"))
        assertEquals(0L, account("微信零钱").openingBalanceMinor)
        val adjustments = repo.accountAdjustments(wallet.id)
        assertEquals(1, adjustments.size)
        assertEquals(7000L, adjustments.first().deltaMinor)
    }

    @Test
    fun recalibrationAllowsOverdraftAndLiabilityOverpayment() = runBlocking {
        val wallet = account("微信零钱")
        repo.recalibrate(wallet.id, -1500, "透支盘点")
        assertEquals(-1500L, balance("微信零钱"))
        assertEquals(-1500L, repo.accountAdjustments(wallet.id).single().deltaMinor)

        val card = account("信用卡")
        repo.recalibrate(card.id, -3000, "溢缴款")
        assertEquals(-3000L, balance("信用卡"))
        assertEquals(-3000L, repo.accountAdjustments(card.id).single().deltaMinor)
    }

    @Test
    fun lastLedgerCannotBeArchived() = runBlocking {
        val result = runCatching { repo.archiveLedger(ledgerId()) }
        assertTrue(result.isFailure)
        assertTrue(repo.ledgersNow().isNotEmpty())
    }

    @Test
    fun accountWithBalanceCannotBeArchived() = runBlocking {
        repo.addEntry(expense(100, "微信零钱"))
        val result = runCatching { repo.archiveAccount(account("微信零钱").id) }
        assertTrue(result.isFailure)
    }

    @Test
    fun entrySearchFiltersInDatabaseAndMatchesNotes() = runBlocking {
        repo.addEntry(expense(1800, note = "火锅"), now)
        repo.addEntry(expense(2600, note = "打车"), now)
        val start = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val found = repo.observeEntrySearch(
            listOf(ledgerId()), start, end,
            type = "all", categoryId = null, accountId = null, source = null,
            minMinor = null, maxMinor = null, query = "火锅",
        ).first()
        assertEquals(1, found.size)
        assertEquals(1800, found.single().amountMinor)
    }

    @Test
    fun entrySearchMatchesFormattedAmount() = runBlocking {
        repo.addEntry(expense(1800, note = "火锅"), now)
        repo.addEntry(expense(2600, note = "打车"), now)
        repo.addEntry(expense(300000, note = "房租"), now)
        val start = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        suspend fun search(query: String) = repo.observeEntrySearch(
            listOf(ledgerId()), start, end,
            type = "all", categoryId = null, accountId = null, source = null,
            minMinor = null, maxMinor = null, query = query,
        ).first()
        assertEquals(listOf(1800L), search("18.00").map { it.amountMinor })
        assertEquals(listOf(1800L), search("18").map { it.amountMinor })
        assertEquals(listOf(300000L), search("3000").map { it.amountMinor })
        assertEquals(listOf(300000L), search("3,000").map { it.amountMinor })
    }

    @Test
    fun reimbursedExpenseCannotBeEditedBelowClaim() = runBlocking {
        val originalId = repo.addEntry(expense(1000, "微信零钱"))
        repo.createReimbursement(ledgerId(), originalId, "报销", 1000, null, now)
        val result = runCatching { repo.updateEntry(originalId, expense(500, "微信零钱"), now) }
        assertTrue(result.isFailure)
        assertEquals(1000, repo.entry(originalId)!!.amountMinor)
    }

    @Test
    fun reimbursedExpenseAllowsNoteAndIncrease() = runBlocking {
        val originalId = repo.addEntry(expense(1000, "微信零钱", note = "原备注"))
        repo.createReimbursement(ledgerId(), originalId, "报销", 1000, null, now)
        repo.updateEntry(originalId, expense(1000, "微信零钱", note = "改备注"), now)
        assertEquals("改备注", repo.entry(originalId)!!.note)
        repo.updateEntry(originalId, expense(1500, "微信零钱", note = "改备注"), now)
        assertEquals(1500, repo.entry(originalId)!!.amountMinor)
    }

    @Test
    fun cancelledReimbursementUnblocksEditAndDelete() = runBlocking {
        val originalId = repo.addEntry(expense(1000, "微信零钱"))
        val claim = repo.createReimbursement(ledgerId(), originalId, "报销", 1000, null, now)
        repo.cancelReimbursement(claim.id)
        repo.updateEntry(originalId, expense(500, "微信零钱"), now)
        assertEquals(500, repo.entry(originalId)!!.amountMinor)
        repo.deleteEntry(originalId)
        assertEquals(0, count("reimbursement"))
    }

    @Test
    fun importCommitWritesBillsOnlyAndUndoRemovesThem() = runBlocking {
        val batchId = "batch-test"
        val batch = ImportBatchEntity(
            id = batchId,
            ledgerId = ledgerId(),
            fileName = "微信账单.csv",
            fileHash = "hash",
            sourcePlatform = "wechat",
            createdAt = now,
            status = ImportStatus.BATCH_PARTIAL,
            totalRows = 1,
            importedRows = 0,
            skippedRows = 0,
            pendingRows = 0,
            failedRows = 0,
        )
        val row = ImportRowEntity(
            id = "row-test",
            batchId = batchId,
            rowIndex = 1,
            rawLine = "2026-10-05,测试,支出,18.00",
            rawCells = "",
            normalizedType = EntryType.EXPENSE,
            normalizedAmountMinor = 1800,
            merchant = "食堂",
            occurredAt = at(5),
            categoryId = "cat-food-lunch",
            status = ImportStatus.READY,
            selected = true,
            createdAt = now,
        )
        val result = repo.commitImport(batch, listOf(row))
        assertEquals(1, result.imported)
        assertEquals(0L, balance("微信零钱"))
        assertEquals(0L, repo.netWorthNow())
        assertEquals(1, repo.entriesForMonth(ledgerId(), YearMonth.of(2026, 10)).size)
        assertEquals(1, repo.undoImport(batchId))
        assertEquals(0, repo.entriesForMonth(ledgerId(), YearMonth.of(2026, 10)).size)
        assertEquals(0L, repo.netWorthNow())
    }

    @Test
    fun closedPurchaseWaitsForSelectedRefundAndCanBeRetried() = runBlocking {
        val batch = importBatch("closed-retry").copy(totalRows = 2)
        val purchase = importRow(batch.id, EntryType.EXPENSE, amount = 1600).copy(
            rawDirection = "支出",
            platformStatus = "交易关闭",
        )
        val refund = importRow(batch.id, EntryType.REFUND, amount = 1600, rowIndex = 2)
            .copy(linkedEntryId = purchase.id, selected = false, platformStatus = "退款成功")

        val first = repo.commitImport(batch, listOf(purchase, refund), now = now)
        assertEquals(0, first.imported)
        assertEquals(0, count("entry"))

        val retry = repo.importRows(batch.id).map { it.copy(selected = true) }
        val second = repo.commitImport(batch, retry, now = now)
        assertEquals(2, second.imported)
        val persisted = repo.importRows(batch.id)
        assertEquals(persisted[0].entryId, persisted[1].linkedEntryId)
        assertEquals(2, count("entry"))
    }

    @Test
    fun closedPurchaseIsRolledBackWhenItsRefundHitsADuplicateKey() = runBlocking {
        val existing = importBatch("existing-refund")
        repo.commitImport(existing, listOf(
            importRow(existing.id, EntryType.REFUND, amount = 1600).copy(rawTransactionId = "shared-refund-id"),
        ), now = now)

        val batch = importBatch("closed-duplicate").copy(totalRows = 2)
        val purchase = importRow(batch.id, EntryType.EXPENSE, amount = 1600).copy(
            rawDirection = "支出",
            platformStatus = "交易关闭",
        )
        val refund = importRow(batch.id, EntryType.REFUND, amount = 1600, rowIndex = 2)
            .copy(linkedEntryId = purchase.id, rawTransactionId = "shared-refund-id")
        val result = repo.commitImport(batch, listOf(purchase, refund), now = now)
        val persisted = repo.importRows(batch.id)
        assertEquals(0, result.imported)
        assertEquals(1, count("entry"))
        assertEquals(ImportStatus.FAILED, persisted[0].status)
        assertNull(persisted[0].entryId)
        assertTrue(needsImportFollowUp(persisted[0], persisted, now))
    }

    @Test
    fun resultKeepsRejectedRefundVisibleForFollowUp() = runBlocking {
        val original = repo.addEntry(expense(10_000L, day = 4))
        val batch = importBatch("refund-too-high").copy(totalRows = 2)
        val rows = (1..2).map { index ->
            importRow(batch.id, EntryType.REFUND, amount = 6000L, rowIndex = index)
                .copy(linkedEntryId = original, rawTransactionId = "refund-too-high-$index")
        }
        val result = repo.commitImport(batch, rows, now = now)
        val persisted = repo.importRows(batch.id)
        assertEquals(1, result.imported)
        assertEquals(ImportStatus.PENDING, persisted[1].status)
        assertTrue(needsImportFollowUp(persisted[1], persisted, now))
    }

    @Test
    fun skippedDuplicateRowsRemainVisibleInImportResultAndBatch() = runBlocking {
        val batch = importBatch("b-dup-report").copy(totalRows = 2)
        val ready = importRow("b-dup-report", EntryType.EXPENSE, amount = 1200, rowIndex = 1)
        val duplicate = importRow("b-dup-report", EntryType.EXPENSE, amount = 880, rowIndex = 2)
            .copy(
                status = ImportStatus.DUPLICATE,
                selected = false,
                rawTransactionId = "TX-DUP-1",
            )

        val result = repo.commitImport(batch, listOf(ready, duplicate))

        assertEquals(1, result.imported)
        assertEquals(1, result.skipped)
        assertEquals(1, result.duplicates)
        val savedBatch = repo.importBatch("b-dup-report")!!
        assertEquals(1, savedBatch.skippedRows)
        assertEquals(1, savedBatch.duplicateRows)
        assertEquals(
            ImportStatus.SKIPPED,
            repo.importRows("b-dup-report").single { it.rowIndex == 2 }.status,
        )
    }

    @Test
    fun commitRechecksPlatformIdentityAndSettlementEvenWhenSelected() = runBlocking {
        val first = importRow("b-settled", EntryType.EXPENSE).copy(rawTransactionId = "wx-synthetic-a")
        assertEquals(1, repo.commitImport(importBatch("b-settled"), listOf(first)).imported)

        val repeated = importRow("b-overlap", EntryType.EXPENSE).copy(rawTransactionId = first.rawTransactionId)
        val unsettled = importRow("b-overlap", EntryType.EXPENSE, rowIndex = 2)
            .copy(rawTransactionId = "wx-synthetic-b", platformStatus = "支付失败")
        val result = repo.commitImport(importBatch("b-overlap"), listOf(repeated, unsettled))
        assertEquals(0, result.imported)
        assertEquals(1, result.duplicates)
        assertEquals(1, result.pending)
        assertEquals(1, db.entryDao().byExternalKey(ledgerId(), "wechat:wx-synthetic-a").size)
        assertEquals(0, db.entryDao().byExternalKey(ledgerId(), "wechat:wx-synthetic-b").size)
    }

    @Test
    fun builtInExpansionBackfillsWithStableIdsAndKeepsExistingNames() = runBlocking {
        val before = repo.categoriesNow()
        val food = before.first { it.id == "cat-food" }
        db.categoryDao().update(food.copy(name = "我的餐饮"))
        db.openHelper.writableDatabase.execSQL("DELETE FROM category WHERE id = 'cat-food-canteen'")
        assertNull(db.categoryDao().byId("cat-food-canteen"))
        repo.ensureSeed()
        repo.ensureSeed()
        val after = repo.categoriesNow()
        assertEquals(152, after.size)
        assertEquals("我的餐饮", after.first { it.id == food.id }.name)
        assertEquals("cat-food", after.first { it.id == "cat-food-canteen" }.parentId)
        assertEquals(after.size, after.map { it.id }.distinct().size)
    }

    @Test
    fun commitImportIsIdempotentAndRejectsDoubleSubmit() = runBlocking {
        val batch = importBatch("b-idem")
        val row = importRow("b-idem", EntryType.EXPENSE)
        repo.commitImport(batch, listOf(row))

        val second = runCatching { repo.commitImport(batch, listOf(row)) }

        assertTrue(second.isFailure)
        assertEquals(1, repo.importRows("b-idem").size)
        assertEquals(1, db.entryDao().byImportBatch("b-idem").size)
        assertEquals(0L, repo.netWorthNow())
    }

    @Test
    fun ordinaryImportKeepsAccountReferenceWithoutTouchingAssets() = runBlocking {
        val wallet = account("微信零钱")
        val movementsBefore = count("account_movement")
        val batch = importBatch("b-account")
        val row = importRow("b-account", EntryType.EXPENSE, primary = wallet.id)
        repo.commitImport(batch, listOf(row))

        val entry = db.entryDao().byImportBatch("b-account").single()
        assertEquals(wallet.id, entry.primaryAccountId)
        assertFalse(entry.affectsAssets)
        assertEquals(0L, balance("微信零钱"))
        assertEquals(movementsBefore, count("account_movement"))
    }

    @Test
    fun unmatchedTransferStillImportsAsBillOnly() = runBlocking {
        val batch = importBatch("b-candidate")
        val row = importRow("b-candidate", EntryType.TRANSFER)
        val result = repo.commitImport(batch, listOf(row))

        assertEquals(0, result.failed)
        // 转账是交易类型，不是错误状态；没有匹配账户也应作为纯账单进入账本。
        assertEquals(1, result.imported)
        assertEquals(0, result.pending)
        val saved = repo.importRows("b-candidate").single()
        assertEquals(ImportStatus.IMPORTED, saved.status)
        val entry = db.entryDao().byImportBatch("b-candidate").single()
        assertEquals(EntryType.TRANSFER, entry.type)
        assertFalse(entry.affectsAssets)
        assertEquals(0L, repo.netWorthNow())
    }

    @Test
    fun matchedTransferNeverWritesMovementsOrChangesBalances() = runBlocking {
        val batch = importBatch("b-transfer")
        val row = importRow(
            "b-transfer",
            EntryType.TRANSFER,
            primary = account("微信零钱").id,
            counter = account("银行卡").id,
        )
        val result = repo.commitImport(batch, listOf(row))

        assertEquals(1, result.imported)
        assertEquals(0, result.failed)
        // 导入只写账本：账户余额与净资产必须保持原样。
        assertEquals(0L, balance("微信零钱"))
        assertEquals(0L, balance("银行卡"))
        assertEquals(0L, repo.netWorthNow())

        val entry = db.entryDao().byImportBatch("b-transfer").single()
        assertFalse(entry.affectsAssets)
        assertEquals(EntryType.TRANSFER, entry.type)
        assertEquals(0, count("account_movement"))
    }

    @Test
    fun importedSpecialTypesNeverTouchAssets() = runBlocking {
        val cases = listOf(
            EntryType.TRANSFER,
            EntryType.REFUND,
            EntryType.REIMBURSEMENT,
            EntryType.LOAN_OUT,
            EntryType.LOAN_IN,
            EntryType.LOAN_REPAY,
        )
        cases.forEachIndexed { index, type ->
            val batchId = "b-special-$index"
            val result = repo.commitImport(
                importBatch(batchId),
                listOf(importRow(batchId, type, rowIndex = 1)),
            )
            assertEquals("$type 应作为纯账单导入", 1, result.imported)
        }
        assertEquals(0, count("account_movement"))
        assertEquals(0L, repo.netWorthNow())
    }

    @Test
    fun undoImportOnlyRemovesLedgerRowsAndNeverAssets() = runBlocking {
        val batch = importBatch("b-undo")
        val row = importRow("b-undo", EntryType.TRANSFER)
        repo.commitImport(batch, listOf(row))
        val before = count("account_movement")

        assertEquals(1, repo.undoImport("b-undo"))
        assertEquals(before, count("account_movement"))
        assertEquals(0, repo.entriesForMonth(ledgerId(), YearMonth.of(2026, 10)).size)
    }

    @Test
    fun dateOnlyImportKeepsTimeKnownFalse() = runBlocking {
        val batch = importBatch("b-time")
        val row = importRow("b-time", EntryType.EXPENSE, timeKnown = false)
        val result = repo.commitImport(batch, listOf(row))

        assertEquals(1, result.imported)
        val entry = db.entryDao().byImportBatch("b-time").single()
        assertFalse(entry.timeKnown)
    }

    @Test
    fun loanWithoutAccountImportsAsBillOnly() = runBlocking {
        val batch = importBatch("b-loan")
        val row = importRow("b-loan", EntryType.LOAN_OUT)
        val result = repo.commitImport(batch, listOf(row))

        assertEquals(0, result.failed)
        assertEquals(1, result.imported)
        assertEquals(0, result.pending)
        val entry = db.entryDao().byImportBatch("b-loan").single()
        assertFalse(entry.affectsAssets)
        assertEquals(0L, repo.netWorthNow())
    }

    @Test
    fun bulkTagsAddAndRemoveOnSelectedEntries() = runBlocking {
        val entryId = repo.addEntry(expense(1000, "微信零钱"))
        val tag = repo.createTag(ledgerId(), "出差")

        repo.changeTagsForEntries(listOf(entryId), listOf(tag.id), add = true)
        assertEquals(listOf(tag.id), repo.entryTagIds(entryId))

        repo.changeTagsForEntries(listOf(entryId), listOf(tag.id), add = false)
        assertTrue(repo.entryTagIds(entryId).isEmpty())
    }

    @Test
    fun mergeTagMovesEntryLinksAndLeavesNoDanglingRows() = runBlocking {
        val first = repo.addEntry(expense(1000, "微信零钱"))
        val second = repo.addEntry(expense(2000, "现金"))
        val source = repo.createTag(ledgerId(), "临时标签")
        val target = repo.createTag(ledgerId(), "常用标签")

        repo.changeTagsForEntries(listOf(first, second), listOf(source.id), add = true)
        repo.changeTagsForEntries(listOf(second), listOf(target.id), add = true)

        val moved = repo.mergeTag(source.id, target.id)

        assertEquals(2, moved)
        assertEquals(listOf(target.id), repo.entryTagIds(first))
        assertEquals(listOf(target.id), repo.entryTagIds(second))
        assertNull(db.tagDao().byId(source.id))
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun mergeCategoryMigratesBudgetsRulesInstallmentsChildrenAndSplits() = runBlocking {
        val source = repo.createCategory(null, EntryType.EXPENSE, "合并源")
        val target = repo.createCategory(null, EntryType.EXPENSE, "合并目标")
        val child = repo.createCategory(source.id, EntryType.EXPENSE, "源子分类")
        val entryId = repo.addEntry(
            expense(1000, "微信零钱", source.id).copy(
                splitsJson = EntryMeta.encodeSplits(
                    listOf(
                        EntrySplit(source.id, 600),
                        EntrySplit(target.id, 400),
                    ),
                ),
            ),
        )
        db.recurringDao().insert(
            RecurringRuleEntity(
                id = "rule-merge",
                ledgerId = ledgerId(),
                name = "规则",
                type = EntryType.EXPENSE,
                amountMinor = 100,
                categoryId = source.id,
                accountId = null,
                frequency = "monthly",
                dayOfMonth = 1,
                startDate = at(1),
                endDate = null,
                reminderDaysBefore = 0,
                createdAt = now,
            ),
        )
        db.installmentDao().insertPlan(
            InstallmentPlanEntity(
                id = "plan-merge",
                ledgerId = ledgerId(),
                mode = "purchase",
                title = "分期",
                totalMinor = 1200,
                periods = 3,
                startDate = at(1),
                createdAt = now,
                categoryId = source.id,
            ),
        )
        repo.setCategoryBudget(ledgerId(), YearMonth.of(2026, 10), source.id, 1000)
        repo.setCategoryBudget(ledgerId(), YearMonth.of(2026, 10), target.id, 500)
        repo.setCategoryBudget(ledgerId(), YearMonth.of(2026, 11), source.id, 2000)

        val (affected, siblingCount) = repo.mergeCategory(source.id, target.id)

        assertEquals(1, affected)
        assertEquals(1, siblingCount)
        assertEquals(target.id, db.entryDao().byId(entryId)!!.categoryId)
        assertEquals(
            listOf(target.id, target.id),
            EntryMeta.splits(db.entryDao().byId(entryId)!!.splitsJson).map { it.categoryId },
        )
        assertEquals(target.id, db.categoryDao().byId(child.id)!!.parentId)
        assertEquals(target.id, repo.recurringRules(ledgerId()).single().categoryId)
        assertEquals(target.id, db.installmentDao().plan("plan-merge")!!.categoryId)
        assertEquals(1500L, repo.categoryBudgets(ledgerId(), YearMonth.of(2026, 10)).single().limitMinor)
        assertEquals(2000L, repo.categoryBudgets(ledgerId(), YearMonth.of(2026, 11)).single().limitMinor)
        assertTrue(db.categoryDao().byId(source.id)!!.archived)
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun batchCategorySkipsSplitEntriesAndPreservesTheirShares() = runBlocking {
        val source = "cat-food-lunch"
        val target = "cat-food-dinner"
        val splits = EntryMeta.encodeSplits(listOf(EntrySplit(source, 600), EntrySplit(target, 400)))
        val splitId = repo.addEntry(expense(1000, categoryId = source).copy(splitsJson = splits))
        val singleId = repo.addEntry(expense(2000, categoryId = source))
        val original = repo.entry(splitId)!!

        val result = repo.batchSetCategory(listOf(splitId, singleId), target)

        assertEquals(1, result.changed)
        assertEquals(1, result.skipped)
        assertTrue(result.message.contains("1 笔拆分流水"))
        val restored = repo.entry(splitId)!!
        assertEquals(original, restored)
        assertEquals(listOf(source to 600L, target to 400L), EntryMeta.categoryShares(restored))
        assertEquals(listOf(target to 2000L), EntryMeta.categoryShares(repo.entry(singleId)!!))
    }

    @Test
    fun budgetAndRecurringAreIdempotent() = runBlocking {
        repo.setMonthlyBudget(ledgerId(), YearMonth.of(2026, 10), 100000)
        assertEquals(100000L, repo.monthlyBudget(ledgerId(), YearMonth.of(2026, 10))!!.totalMinor)

        val rule = repo.createRecurring(
            ledgerId = ledgerId(),
            name = "房租",
            type = EntryType.EXPENSE,
            amountMinor = 50000,
            categoryId = "cat-home-rent",
            accountId = account("银行卡").id,
            frequency = "monthly",
            startDate = today.withDayOfMonth(1),
            dayOfMonth = 31,
            endDate = null,
            reminderDaysBefore = 3,
        )
        val key = RecurringSchedule.key(today, "monthly")
        val first = repo.confirmRecurring(rule.id, key, now = now)
        val second = repo.confirmRecurring(rule.id, key, now = now)
        assertEquals(first, second)
        assertEquals(-50000L, balance("银行卡"))
    }

    @Test
    fun savingsAllocationIsARealTransfer() = runBlocking {
        val bank = account("银行卡")
        val goal = repo.createSavingsGoal(ledgerId(), "新电脑", 600000, bank.id)
        repo.allocateSavings(goal.id, account("微信零钱").id, 20000, deposit = true)
        assertEquals(-20000L, balance("微信零钱"))
        assertEquals(20000L, balance("银行卡"))
        val goals = repo.observeSavings(ledgerId()).first()
        assertEquals(20000L, goals.first().savedMinor)
    }

    @Test
    fun loanPrincipalMovesAccountButNotIncome() = runBlocking {
        val loan = repo.createLoan(
            ledgerId = ledgerId(),
            counterparty = "朋友",
            direction = "lend",
            principalMinor = 30000,
            accountId = account("微信零钱").id,
            occurredAt = at(5),
        )
        assertEquals(-30000L, balance("微信零钱"))
        repo.payLoan(loan.id, 10000, 500, account("微信零钱").id, at(10))
        assertEquals(-19500L, balance("微信零钱"))
    }

    @Test
    fun borrowedInterestUsesFinanceCategoryAndRespectsArchivedCategory() = runBlocking {
        val wallet = account("微信零钱")
        val loan = repo.createLoan(
            ledgerId = ledgerId(),
            counterparty = "测试借款",
            direction = "borrow",
            principalMinor = 30000,
            accountId = wallet.id,
            occurredAt = at(5),
        )
        val financeCategoryId = "cat-finance-cost-interest"
        repo.payLoan(loan.id, 10000, 500, wallet.id, at(10))
        val firstPayment = repo.loanPayments(loan.id).single()
        val interest = repo.entry(firstPayment.interestEntryId!!)!!
        assertEquals(EntryType.EXPENSE, interest.type)
        assertEquals(financeCategoryId, interest.categoryId)
        assertEquals(19500L, balance("微信零钱"))

        val category = db.categoryDao().byId(financeCategoryId)!!
        db.categoryDao().update(category.copy(archived = true))
        repo.payLoan(loan.id, 10000, 300, wallet.id, at(11))
        val secondPayment = repo.loanPayments(loan.id).first { it.id != firstPayment.id }
        assertEquals("cat-other-expense-other", repo.entry(secondPayment.interestEntryId!!)!!.categoryId)
        assertEquals(9200L, balance("微信零钱"))
    }

    @Test
    fun linkedSpecialEntriesCannotBeDeletedByGenericPath() = runBlocking {
        val loan = repo.createLoan(
            ledgerId = ledgerId(),
            counterparty = "朋友",
            direction = "lend",
            principalMinor = 30000,
            accountId = account("微信零钱").id,
            occurredAt = at(5),
        )
        val loanEntry = loan.entryId!!
        assertTrue(runCatching { repo.deleteEntry(loanEntry) }.isFailure)

        val goal = repo.createSavingsGoal(ledgerId(), "新电脑", 600000, account("银行卡").id)
        val transferId = repo.allocateSavings(goal.id, account("微信零钱").id, 20000, deposit = true)
        assertTrue(runCatching { repo.deleteEntry(transferId) }.isFailure)
    }

    @Test
    fun defaultCategoriesUseSpecificIconKeys() = runBlocking {
        val byId = db.categoryDao().allNow().associateBy { it.id }
        assertEquals("bento", byId.getValue("cat-food-lunch").iconKey)
        assertEquals("dinner", byId.getValue("cat-food-dinner").iconKey)
        assertEquals("breakfast", byId.getValue("cat-food-breakfast").iconKey)
        assertEquals("skewer", byId.getValue("cat-food-night").iconKey)
        assertEquals(
            listOf("bus", "train", "taxi", "bike"),
            listOf("cat-transport-bus", "cat-transport-subway", "cat-transport-taxi", "cat-transport-bike")
                .map { byId.getValue(it).iconKey },
        )
        assertEquals(4, listOf("cat-transport-bus", "cat-transport-subway", "cat-transport-taxi", "cat-transport-bike")
            .map { byId.getValue(it).iconKey }.toSet().size)
        assertEquals(
            listOf("key", "bolt", "lamp"),
            listOf("cat-home-rent", "cat-home-utility", "cat-home-goods").map { byId.getValue(it).iconKey },
        )
        assertEquals(
            listOf("window", "cloud"),
            listOf("cat-sub-software", "cat-sub-cloud").map { byId.getValue(it).iconKey },
        )
        assertEquals(
            listOf("banknote", "briefcase", "coin-sprout", "percent-coin"),
            listOf("cat-salary-base", "cat-salary-part", "cat-other-income-subsidy", "cat-other-income-interest")
                .map { byId.getValue(it).iconKey },
        )
    }

    @Test
    fun ensureSeedUpgradesLegacyDefaultIconsWithoutTouchingCustomCategories() = runBlocking {
        db.categoryDao().updateIconKey("cat-food-breakfast", "coffee")
        db.categoryDao().updateIconKey("cat-transport-bus", "train")
        db.categoryDao().updateIconKey("cat-home-rent", "house")
        db.categoryDao().insert(
            CategoryEntity(
                id = "cat-custom",
                parentId = null,
                entryType = "expense",
                name = "自建分类",
                iconKey = "shopping-bag",
                sortOrder = 99,
                createdAt = now,
            ),
        )

        repo.ensureSeed(now)
        repo.ensureSeed(now)

        val byId = db.categoryDao().allNow().associateBy { it.id }
        assertEquals("breakfast", byId.getValue("cat-food-breakfast").iconKey)
        assertEquals("bus", byId.getValue("cat-transport-bus").iconKey)
        assertEquals("key", byId.getValue("cat-home-rent").iconKey)
        assertEquals("shopping-bag", byId.getValue("cat-custom").iconKey)
    }
    @Test
    fun crossCurrencyTransferWritesTwoLegsAndKeepsOriginalAmounts() = runBlocking {
        val bank = account("银行卡")
        val cash = account("现金")
        db.accountDao().update(bank.copy(currency = "USD"))
        val entryId = repo.addTransfer(
            ledgerId = ledgerId(),
            fromAccountId = bank.id,
            toAccountId = cash.id,
            amountMinor = 7000,
            occurredAt = at(5),
            note = "换汇",
            feeMinor = 0,
            counterAmountMinor = 7100,
            counterOriginalAmountMinor = 7100,
            counterRateMicros = 1_000_000,
        )
        val entry = repo.entry(entryId)!!
        assertEquals(7100L, entry.counterAmountMinor)
        assertEquals(7100L, entry.counterOriginalAmountMinor)
        val bankMovements = repo.accountMovements(bank.id).filter { it.sourceEntryId == entryId }
        val cashMovements = repo.accountMovements(cash.id).filter { it.sourceEntryId == entryId }
        assertEquals(-7000L, bankMovements.single().deltaMinor)
        assertEquals(7100L, cashMovements.single().deltaMinor)

        val fxEntry = repo.linkedEntries(entryId).single()
        assertEquals(EntryType.INCOME, fxEntry.type)
        assertEquals(100L, fxEntry.amountMinor)
        assertFalse(fxEntry.affectsAssets)
        assertEquals(EntrySource.TRANSFER_FEE, fxEntry.source)
        assertEquals(100L, repo.netWorthNow())
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun crossCurrencyTransferLossAndAtomicTrashRestore() = runBlocking {
        val bank = account("银行卡")
        val cash = account("现金")
        db.accountDao().update(bank.copy(currency = "USD"))
        val entryId = repo.addTransfer(
            ledgerId = ledgerId(),
            fromAccountId = bank.id,
            toAccountId = cash.id,
            amountMinor = 7100,
            occurredAt = at(5),
            note = "换汇亏损",
            feeMinor = 0,
            counterAmountMinor = 7000,
            counterOriginalAmountMinor = 7000,
            counterRateMicros = 1_000_000,
        )
        val fxEntry = repo.linkedEntries(entryId).single()
        assertEquals(EntryType.EXPENSE, fxEntry.type)
        assertEquals(100L, fxEntry.amountMinor)
        assertFalse(fxEntry.affectsAssets)
        assertEquals(-100L, repo.netWorthNow())

        val groupKey = repo.deleteEntry(entryId)!!
        assertNull(repo.entry(entryId))
        assertNull(repo.entry(fxEntry.id))
        assertEquals(0L, repo.netWorthNow())
        assertTrue(repo.invariantIssues().isEmpty())

        repo.restoreTrashGroup(groupKey)
        assertNotNull(repo.entry(entryId))
        assertNotNull(repo.entry(fxEntry.id))
        assertEquals(-100L, repo.netWorthNow())
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun installmentPaymentCreatesTransferAndFeeOnlyOnce() = runBlocking {
        val bank = account("银行卡")
        val card = account("信用卡")
        repo.createInstallmentPlan(
            ledgerId = ledgerId(),
            mode = "purchase",
            title = "电脑分期",
            totalMinor = 1200,
            periods = 3,
            feeMinor = 300,
            startDate = at(5),
            accountId = bank.id,
            creditAccountId = card.id,
            categoryId = "cat-other-expense-other",
        )
        val plan = repo.installmentPlans(ledgerId()).single()
        assertNotNull(plan.sourceEntryId)
        val first = repo.installmentItems(plan.id).first()
        repo.payInstallmentItem(plan.id, first.id)
        val secondCall = repo.payInstallmentItem(plan.id, first.id)
        assertEquals(first.id, repo.installmentItems(plan.id).first().id)
        val entries = db.entryDao().between(listOf(ledgerId()), 0, Long.MAX_VALUE)
            .filter { it.merchant == "电脑分期" }
        assertEquals(3, entries.size) // 1 purchase expense + 1 transfer + 1 fee
        assertEquals(800L, balance("信用卡"))
        assertEquals(-500L, balance("银行卡"))
        // 重复调用不重复生成
        assertEquals(3, db.entryDao().between(listOf(ledgerId()), 0, Long.MAX_VALUE).filter { it.merchant == "电脑分期" }.size)
        assertTrue(secondCall != null)
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun statementInstallmentSkipsPurchaseLegAndAutoPaySurfacesFailures() = runBlocking {
        val bank = account("银行卡")
        val card = account("信用卡")
        repo.createInstallmentPlan(
            ledgerId = ledgerId(),
            mode = "statement",
            title = "账单分期",
            totalMinor = 900,
            periods = 3,
            feeMinor = 0,
            startDate = at(20),
            accountId = bank.id,
            creditAccountId = card.id,
        )
        val stmtPlan = repo.installmentPlans(ledgerId()).single { it.title == "账单分期" }
        assertNull(stmtPlan.sourceEntryId)
        val first = repo.installmentItems(stmtPlan.id).first()
        repo.payInstallmentItem(stmtPlan.id, first.id)
        val stmtEntries = db.entryDao().between(listOf(ledgerId()), 0, Long.MAX_VALUE)
            .filter { it.merchant == "账单分期" }
        assertEquals(1, stmtEntries.size)

        val lateBank = repo.createAccount(
            name = "定期账户",
            type = AccountType.ASSET,
            subtype = AccountType.BANK,
            openingBalanceMinor = 5_000L,
            openingDate = at(15),
        )
        repo.createInstallmentPlan(
            ledgerId = ledgerId(),
            mode = "statement",
            title = "失败分期",
            totalMinor = 600,
            periods = 2,
            feeMinor = 0,
            startDate = at(2),
            accountId = lateBank.id,
            creditAccountId = card.id,
        )
        val autoResult = repo.autoPayDueInstallments(today)
        assertTrue(autoResult.failures.any { it.planTitle == "失败分期" && it.reason.contains("开账日") })
        assertTrue(repo.recentOperations().any { it.kind == "installment_error" && it.detail.contains("失败分期") })
    }


    @Test
    fun recentEntriesFlowIsBoundedToFiveAndNewestFirst() = runBlocking {
        repeat(7) { index ->
            repo.addEntry(expense(amount = 1_000L + index, day = index + 1, note = "n"+ (index + 1)))
        }
        val recent = repo.observeRecentEntries(listOf(ledgerId()), 5).first()
        assertEquals(5, recent.size)
        assertEquals(listOf("n7", "n6", "n5", "n4", "n3"), recent.map { it.note })
        assertTrue(recent.zipWithNext().all { (a, b) -> a.occurredAt >= b.occurredAt })
    }

    @Test
    fun invariantIssuesFindsOrphanCounterAccountCrossLedgerTagAndImportRowEntry() = runBlocking {
        val lid = ledgerId()
        val entryId = repo.addEntry(expense(1_200, day = 3))

        db.entryDao().insert(
            EntryEntity(
                id = "bad-counter",
                ledgerId = lid,
                type = EntryType.EXPENSE,
                amountMinor = 100,
                counterAccountId = "no-such-account",
                occurredAt = at(4),
                createdAt = now,
                updatedAt = now,
            ),
        )

        val otherLedger = repo.createLedger("第二本账")
        val foreignTag = repo.createTag(otherLedger.id, "跨本标签")
        db.tagDao().link(EntryTagCrossRef(entryId, foreignTag.id))

        db.importDao().insertBatch(importBatch("batch-orphan"))
        db.importDao().insertRows(
            listOf(
                ImportRowEntity(
                    id = "row-orphan",
                    batchId = "batch-orphan",
                    rowIndex = 0,
                    rawLine = "x",
                    rawCells = "[]",
                    entryId = "no-such-entry",
                    createdAt = now,
                ),
            ),
        )

        val issues = repo.invariantIssues().toMap()
        assertEquals(1, issues["流水缺对方账户"])
        assertEquals(1, issues["标签关联跨账本"])
        assertEquals(1, issues["导入行缺流水"])
    }

    @Test
    fun deletingOriginalWithRefundMovesGroupAndRestoresBoth() = runBlocking {
        val wallet = account("微信零钱")
        val originalId = repo.addEntry(expense(10000, "微信零钱"))
        repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.REFUND,
                amountMinor = 3000,
                categoryId = "cat-food-lunch",
                primaryAccountId = wallet.id,
                occurredAt = at(6),
                merchant = "测试商户",
                linkedEntryId = originalId,
            ),
        )
        repo.deleteEntry(originalId)
        val trash = repo.trashEntries()
        assertEquals(2, trash.size)
        assertTrue(trash.all { it.groupKey.isNotBlank() })
        assertTrue(trash.all { it.groupKey == trash.first().groupKey })
        repo.restoreTrash(trash.first().id)
        val restored = db.entryDao().byIds(listOf(originalId))
        assertEquals(1, restored.size)
        val refunds = db.entryDao().linkedTo(originalId).filter { it.type == EntryType.REFUND }
        assertEquals(1, refunds.size)
        assertTrue(repo.trashEntries().isEmpty())
    }

    @Test
    fun trashRestoreRejectsFundingAccountWithLaterNonzeroOpeningAndRollsBack() = runBlocking {
        val first = account("微信零钱")
        val second = account("银行卡")
        val payments = EntryMeta.encodePayments(listOf(EntryPayment(first.id, 600), EntryPayment(second.id, 400)))
        val entryId = repo.addEntry(expense(1000, first.name).copy(paymentsJson = payments))
        repo.deleteEntry(entryId)
        val trash = repo.trashEntries().single()
        val laterOpening = dayStartOf(at(20))
        db.accountDao().update(first.copy(openingDate = laterOpening))
        db.accountDao().update(second.copy(openingDate = laterOpening, openingBalanceMinor = 5000))

        val result = runCatching { repo.restoreTrash(trash.id) }

        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("开账日是"))
        assertNull(repo.entry(entryId))
        assertEquals(trash.id, repo.trashEntries().single().id)
        assertEquals(laterOpening, repo.account(first.id)!!.account.openingDate)
        assertEquals(0L, repo.account(first.id)!!.balanceMinor)
        assertEquals(5000L, repo.account(second.id)!!.balanceMinor)
        assertTrue(repo.accountMovements(first.id).isEmpty())
        assertTrue(repo.accountMovements(second.id).isEmpty())
    }

    @Test
    fun trashRestoreMovesZeroBalanceOpeningBackAndRestoresMovement() = runBlocking {
        val wallet = account("微信零钱")
        val draft = expense(1000, wallet.name)
        val entryId = repo.addEntry(draft)
        repo.deleteEntry(entryId)
        val trash = repo.trashEntries().single()
        db.accountDao().update(wallet.copy(openingDate = dayStartOf(at(20))))

        assertEquals(entryId, repo.restoreTrash(trash.id))

        val account = repo.account(wallet.id)!!
        assertEquals(dayStartOf(draft.occurredAt), account.account.openingDate)
        assertEquals(-1000L, account.balanceMinor)
        assertEquals(entryId, repo.accountMovements(wallet.id).single().sourceEntryId)
        assertTrue(repo.trashEntries().isEmpty())
    }

    @Test
    fun undoImportClearsRowReferenceAndKeepsHealthClean() = runBlocking {
        val batch = importBatch("b-undo-health")
        repo.commitImport(batch, listOf(importRow("b-undo-health", EntryType.EXPENSE)))

        assertEquals(1, repo.undoImport("b-undo-health"))

        val row = repo.importRows("b-undo-health").single()
        assertEquals(ImportStatus.UNDONE, row.status)
        assertEquals(null, row.entryId)
        assertTrue(repo.invariantIssues().none { it.first == "导入行缺流水" })
    }

    @Test
    fun trashAndPurgeKeepAttachmentsAndOperationLogsConsistent() = runBlocking {
        val entryId = repo.addEntry(expense(1_000, "微信零钱"))
        repo.addAttachment(entryId, "receipt.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        repo.deleteEntry(entryId)

        val trashed = repo.invariantIssues().toMap()
        assertFalse(trashed.containsKey("附件缺流水"))
        assertFalse(trashed.containsKey("操作日志缺流水"))
        assertEquals(1, repo.attachments(entryId).size)

        val trash = repo.trashEntries().single()
        repo.purgeTrash(trash.id)

        assertTrue(repo.attachments(entryId).isEmpty())
        assertFalse(repo.invariantIssues().toMap().containsKey("附件缺流水"))
    }

    @Test
    fun importedEntriesCannotBeDeletedIndividuallyOrInBatch() = runBlocking {
        val batch = importBatch("b-delete-import")
        repo.commitImport(batch, listOf(importRow("b-delete-import", EntryType.EXPENSE)))
        val entry = db.entryDao().byImportBatch("b-delete-import").single()

        assertTrue(runCatching { repo.deleteEntry(entry.id) }.isFailure)

        val outcome = repo.batchDelete(listOf(entry.id))
        assertEquals(0, outcome.changed)
        assertEquals(1, outcome.skipped)
        assertNotNull(db.entryDao().byId(entry.id))
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun recurringEntryCannotBeDeletedAndRuleDeletionRemovesOccurrences() = runBlocking {
        val rule = repo.createRecurring(
            ledgerId = ledgerId(),
            name = "房租",
            type = EntryType.EXPENSE,
            amountMinor = 100_000,
            categoryId = "cat-home-rent",
            accountId = account("银行卡").id,
            frequency = "monthly",
            startDate = today,
            dayOfMonth = 31,
            endDate = null,
            reminderDaysBefore = 0,
        )
        val entryId = repo.confirmRecurring(rule.id, RecurringSchedule.key(rule, today), at(31))

        assertTrue(runCatching { repo.deleteEntry(entryId) }.isFailure)

        repo.deleteRecurring(rule.id)
        assertEquals(0, count("recurring_occurrence"))
        assertNotNull(db.entryDao().byId(entryId))
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun installmentRepaymentCannotBeDeletedByGenericPath() = runBlocking {
        repo.createInstallmentPlan(
            ledgerId = ledgerId(),
            mode = "purchase",
            title = "电脑分期",
            totalMinor = 1200,
            periods = 3,
            feeMinor = 0,
            startDate = at(5),
            accountId = account("银行卡").id,
            creditAccountId = account("信用卡").id,
            categoryId = "cat-other-expense-other",
        )
        val plan = repo.installmentPlans(ledgerId()).single()
        val first = repo.installmentItems(plan.id).first()
        val entryId = repo.payInstallmentItem(plan.id, first.id)!!

        assertTrue(runCatching { repo.deleteEntry(entryId) }.isFailure)
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun batchDeleteMovesToTrashKeepsAttachmentsAndCanBeRestored() = runBlocking {
        val entryId = repo.addEntry(expense(1_000, "微信零钱"))
        repo.addAttachment(entryId, "receipt.jpg", "image/jpeg", byteArrayOf(1, 2, 3))
        val balanceBefore = balance("微信零钱")

        val outcome = repo.batchDelete(listOf(entryId))

        assertEquals(1, outcome.changed)
        assertEquals(0, outcome.skipped)
        assertEquals(listOf(repo.trashEntries().single().groupKey), outcome.groupKeys)
        // 批量删除与单笔删除口径一致：进回收站，附件一起保留，随时可以整组恢复。
        assertEquals(null, db.entryDao().byId(entryId))
        assertEquals(1, repo.trashEntries().size)
        assertEquals(1, repo.attachments(entryId).size)
        assertEquals(0L, balance("微信零钱"))
        assertFalse(repo.invariantIssues().toMap().containsKey("操作日志缺流水"))
        assertFalse(repo.invariantIssues().toMap().containsKey("附件缺流水"))

        repo.restoreTrash(repo.trashEntries().single().id)
        assertNotNull(db.entryDao().byId(entryId))
        assertEquals(balanceBefore, balance("微信零钱"))
        assertEquals(1, repo.attachments(entryId).size)
        assertTrue(repo.trashEntries().isEmpty())
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun deleteEntryReturnsGroupKeyAndRestoreTrashGroupRevivesWholeGroup() = runBlocking {
        val original = repo.addEntry(expense(5_000, "微信零钱"))
        val refund = repo.addEntry(
            expense(2_000, "微信零钱").copy(type = EntryType.REFUND, linkedEntryId = original),
        )
        val balanceBefore = balance("微信零钱")

        val groupKey = repo.deleteEntry(original)

        assertNotNull(groupKey)
        assertEquals(2, repo.trashEntries().size)
        assertTrue(repo.trashEntries().all { it.groupKey == groupKey })
        assertEquals(balanceBefore + 3_000, balance("微信零钱"))

        repo.restoreTrashGroup(groupKey!!)
        assertNotNull(db.entryDao().byId(original))
        assertNotNull(db.entryDao().byId(refund))
        assertEquals(balanceBefore, balance("微信零钱"))
        assertTrue(repo.trashEntries().isEmpty())
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun deleteEntryReturnsNullWhenEntryMissing() = runBlocking {
        assertNull(repo.deleteEntry("entry-does-not-exist"))
        assertTrue(repo.trashEntries().isEmpty())
    }

    @Test
    fun handledRecurringPeriodDisappearsFromUpcoming() = runBlocking {
        val rule = repo.createRecurring(
            ledgerId = ledgerId(),
            name = "房租",
            type = EntryType.EXPENSE,
            amountMinor = 50_000,
            categoryId = "cat-home-rent",
            accountId = account("银行卡").id,
            frequency = "monthly",
            startDate = today.withDayOfMonth(1),
            dayOfMonth = 31,
            endDate = null,
            reminderDaysBefore = 0,
        )
        assertEquals(listOf(rule.id), repo.upcomingRecurring(ledgerId(), today, 30).map { it.rule.id })

        val due = RecurringSchedule.nextDueDate(rule, today)!!
        repo.confirmRecurring(rule.id, RecurringSchedule.key(rule, due), now = now)

        assertTrue(repo.upcomingRecurring(ledgerId(), today, 30).isEmpty())
    }

    @Test
    fun intervalRecurringUsesDateKeyAndDisappearsAfterHandling() = runBlocking {
        val rule = repo.createRecurring(
            ledgerId = ledgerId(),
            name = "双月房租",
            type = EntryType.EXPENSE,
            amountMinor = 50_000,
            categoryId = "cat-home-rent",
            accountId = account("银行卡").id,
            frequency = "monthly",
            startDate = LocalDate.of(2026, 9, 1),
            dayOfMonth = 1,
            endDate = null,
            reminderDaysBefore = 0,
            intervalUnit = "month",
            intervalCount = 2,
        )
        val bill = repo.upcomingRecurring(ledgerId(), today, 30).single()
        assertEquals("I:2026-11-01", bill.periodKey)
        assertEquals(LocalDate.of(2026, 11, 1), bill.dueDate)

        repo.confirmRecurring(rule.id, bill.periodKey, now = now)
        assertTrue(repo.upcomingRecurring(ledgerId(), today, 30).isEmpty())
    }

    @Test
    fun savingsWithdrawCannotExceedSaved() = runBlocking {
        val goal = repo.createSavingsGoal(ledgerId(), "新电脑", 600_000, account("银行卡").id)
        repo.allocateSavings(goal.id, account("微信零钱").id, 20_000, deposit = true)
        val cashBefore = balance("微信零钱")

        assertTrue(runCatching {
            repo.allocateSavings(goal.id, account("微信零钱").id, 30_000, deposit = false)
        }.isFailure)
        assertEquals(cashBefore, balance("微信零钱"))
        assertEquals(20_000L, repo.observeSavings(ledgerId()).first().single().savedMinor)

        repo.allocateSavings(goal.id, account("微信零钱").id, 20_000, deposit = false)
        assertEquals(0L, repo.observeSavings(ledgerId()).first().single().savedMinor)
    }

    // ------------------------------------------------------------ 资金口径回归

    @Test
    fun manualRefundWithoutOriginalIsRejectedAndKeepsBalance() = runBlocking {
        val before = balance("微信零钱")
        val outcome = runCatching {
            repo.addEntry(
                NewEntry(
                    ledgerId = ledgerId(),
                    type = EntryType.REFUND,
                    amountMinor = 3000,
                    categoryId = "cat-food-lunch",
                    primaryAccountId = account("微信零钱").id,
                    occurredAt = at(7),
                ),
            )
        }
        assertTrue(outcome.isFailure)
        assertTrue(outcome.exceptionOrNull()!!.message!!.contains("退款必须关联原支出"))
        assertEquals(before, balance("微信零钱"))
    }

    @Test
    fun refundSplitsAcrossOriginalPaymentAccounts() = runBlocking {
        val wallet = account("微信零钱").id
        val bank = account("银行卡").id
        val original = repo.addEntry(
            expense(10000, "微信零钱").copy(
                paymentsJson = EntryMeta.encodePayments(
                    listOf(EntryPayment(wallet, 6000), EntryPayment(bank, 4000)),
                ),
            ),
        )
        assertEquals(-6000L, balance("微信零钱"))
        assertEquals(-4000L, balance("银行卡"))

        val refund = repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.REFUND,
                amountMinor = 10000,
                categoryId = "cat-food-lunch",
                primaryAccountId = wallet,
                occurredAt = at(8),
                linkedEntryId = original,
                paymentsJson = EntryMeta.encodePayments(
                    listOf(EntryPayment(wallet, 6000), EntryPayment(bank, 4000)),
                ),
            ),
        )
        assertNotNull(refund)
        assertEquals(0L, balance("微信零钱"))
        assertEquals(0L, balance("银行卡"))
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun backdatedEntryMovesZeroOpeningDateBackWithoutLosingMoney() = runBlocking {
        val fresh = repo.createAccount("旧账钱包", AccountType.ASSET, AccountType.WALLET, 0, at(20), now)
        repo.addEntry(expense(1000, "旧账钱包"))

        val stored = repo.account(fresh.id)!!
        assertEquals(-1000L, stored.balanceMinor)
        assertEquals(
            LocalDate.of(2026, 10, 5).atStartOfDay(zone).toInstant().toEpochMilli(),
            stored.account.openingDate,
        )
        assertEquals(-1000L, db.accountDao().balanceAt(fresh.id, now))
    }

    @Test
    fun backdatedEntryBeforeNonZeroOpeningIsRejected() = runBlocking {
        val fresh = repo.createAccount("老钱包", AccountType.ASSET, AccountType.WALLET, 50000, at(20), now)
        val outcome = runCatching { repo.addEntry(expense(1000, "老钱包")) }
        assertTrue(outcome.isFailure)
        assertTrue(outcome.exceptionOrNull()!!.message!!.contains("开账日是"))
        assertEquals(50000L, repo.account(fresh.id)!!.balanceMinor)
    }

    @Test
    fun accountBalanceAndAssetTotalAgreeBeforeOpeningDate() = runBlocking {
        val bank = account("银行卡")
        val opening = LocalDate.of(2026, 10, 20).atStartOfDay(zone).toInstant().toEpochMilli()
        db.accountDao().update(
            bank.copy(openingBalanceMinor = 123456, openingDate = opening, createdAt = opening - 86_400_000),
        )

        // 开账日之前：账户列表口径、单账户历史口径、净值历史口径都不应出现这笔期初。
        assertEquals(123456L, repo.account(bank.id)!!.balanceMinor)
        assertEquals(0L, db.accountDao().balanceAt(bank.id, opening - 1))
        assertEquals(0L, db.accountDao().assetTotalAt(opening - 1))
        assertEquals(0L, db.accountDao().liabilityTotalAt(opening - 1))
        // 开账日之后三处一致。
        assertEquals(123456L, db.accountDao().balanceAt(bank.id, now))
        assertEquals(123456L, db.accountDao().assetTotalAt(now))
        assertEquals(123456L, repo.assetTotalNow())
    }

    @Test
    fun futureOpeningDateIsRejectedAndHealed() = runBlocking {
        val future = LocalDate.of(2027, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rejected = runCatching {
            repo.createAccount("明年的卡", AccountType.ASSET, AccountType.BANK, 5000, future, now)
        }
        assertTrue(rejected.isFailure)
        assertTrue(rejected.exceptionOrNull()!!.message!!.contains("开账日不能晚于今天"))

        // 旧数据里已经存在的未来开账日由启动修复拉回今天，避免期初在净值里凭空消失。
        val bank = account("银行卡")
        db.accountDao().update(bank.copy(openingBalanceMinor = 5000, openingDate = future))
        healOpeningDates(db.accountDao(), now)
        val healed = db.accountDao().byId(bank.id)!!
        assertEquals(LocalDate.of(2026, 10, 31).atStartOfDay(zone).toInstant().toEpochMilli(), healed.account.openingDate)
        assertEquals(5000L, healed.balanceMinor)
        assertEquals(5000L, db.accountDao().assetTotalNow())
    }

    @Test
    fun healOpeningDatesPullsZeroOpeningAccountBackToEarliestMovement() = runBlocking {
        val wallet = account("微信零钱")
        val earliest = LocalDate.of(2025, 12, 20).atStartOfDay(zone).toInstant().toEpochMilli()
        db.accountDao().insertMovement(
            AccountMovementEntity(
                id = "mv-legacy",
                accountId = wallet.id,
                deltaMinor = -500,
                kind = "entry",
                reason = "历史流水",
                occurredAt = earliest,
                createdAt = now,
            ),
        )
        healOpeningDates(db.accountDao())

        val healed = repo.account(wallet.id)!!
        assertEquals(earliest, healed.account.openingDate)
        assertEquals(-500L, healed.balanceMinor)
    }

    @Test
    fun ledgerNamesAreTrimmedUniqueAndBounded() = runBlocking {
        repo.createLedger("  旅行  ")
        assertTrue(repo.ledgersNow().any { it.name == "旅行" })
        assertTrue(runCatching { repo.createLedger("旅行") }.isFailure)
        assertTrue(runCatching { repo.createLedger("   ") }.isFailure)
        assertTrue(runCatching { repo.createLedger("一二三四五六七八九十一二三四五六七八九十一") }.isFailure)

        val travel = repo.ledgersNow().first { it.name == "旅行" }
        assertTrue(runCatching { repo.renameLedger(travel.id, "日常账本") }.isFailure)
    }

    @Test
    fun undoImportRefusesBatchWhoseEntriesAlreadyHaveAttachments() = runBlocking {
        val batch = importBatch("b-undo-attach")
        repo.commitImport(batch, listOf(importRow("b-undo-attach", EntryType.EXPENSE)))
        val entry = db.entryDao().byImportBatch("b-undo-attach").single()
        repo.addAttachment(entry.id, "receipt.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        val outcome = runCatching { repo.undoImport("b-undo-attach") }
        assertTrue(outcome.isFailure)
        assertTrue(outcome.exceptionOrNull()!!.message!!.contains("附件"))
        assertNotNull(db.entryDao().byId(entry.id))
        assertEquals(1, repo.attachments(entry.id).size)
    }

    @Test
    fun payLoanRejectsArchivedAccount() = runBlocking {
        val spare = repo.createAccount("备用金", AccountType.ASSET, AccountType.CASH, 0, now, now)
        repo.archiveAccount(spare.id)
        val loan = repo.createLoan(
            ledgerId = ledgerId(),
            counterparty = "朋友",
            direction = "lend",
            principalMinor = 30000,
            accountId = account("微信零钱").id,
            occurredAt = at(5),
        )

        val outcome = runCatching { repo.payLoan(loan.id, 1000, 0, spare.id, at(10)) }
        assertTrue(outcome.isFailure)
        assertTrue(outcome.exceptionOrNull()!!.message!!.contains("已归档"))
    }

    @Test
    fun deleteLoanRemovesPrincipalAndRepaymentEntriesAndRestoresBalance() = runBlocking {
        val wallet = account("微信零钱")
        val loan = repo.createLoan(
            ledgerId = ledgerId(),
            counterparty = "朋友",
            direction = "lend",
            principalMinor = 30_000,
            accountId = wallet.id,
            occurredAt = at(5),
        )
        repo.payLoan(loan.id, 10_000, 500, wallet.id, at(10))
        assertEquals(-19_500L, balance("微信零钱"))
        val paymentEntries = db.loanDao().payments(loan.id).mapNotNull { it.entryId }
        assertEquals(1, paymentEntries.size)

        repo.deleteLoan(loan.id)

        assertEquals(0L, balance("微信零钱"))
        assertTrue(db.loanDao().observe(ledgerId()).first().none { it.loan.id == loan.id })
        assertTrue(db.loanDao().payments(loan.id).isEmpty())
        assertNull(db.entryDao().byId(loan.entryId!!))
        paymentEntries.forEach { assertNull(db.entryDao().byId(it)) }
        assertTrue(repo.invariantIssues().isEmpty())
    }

    @Test
    fun deleteLoanRefusesWhenPrincipalEntryHasAttachment() = runBlocking {
        val loan = repo.createLoan(
            ledgerId = ledgerId(),
            counterparty = "朋友",
            direction = "lend",
            principalMinor = 30_000,
            accountId = account("微信零钱").id,
            occurredAt = at(5),
        )
        repo.addAttachment(loan.entryId!!, "receipt.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        val outcome = runCatching { repo.deleteLoan(loan.id) }
        assertTrue(outcome.isFailure)
        assertTrue(outcome.exceptionOrNull()!!.message!!.contains("凭证"))
        assertNotNull(db.loanDao().byId(loan.id))
        assertNotNull(db.entryDao().byId(loan.entryId!!))
        assertEquals(-30_000L, balance("微信零钱"))
    }

    @Test
    fun existingExternalKeysChunksOverThousandWithoutSqliteBindOverflow() = runBlocking {
        val keys = (1..1500).map { "wechat:tx-$it" }
        val result = repo.existingExternalKeys(ledgerId(), keys)
        assertTrue(result.isEmpty())
    }

    @Test
    fun ensureSeedAddsExpandedCategoriesIdempotently() = runBlocking {
        repo.ensureSeed(now)
        val byId = db.categoryDao().allNow().associateBy { it.id }
        assertNotNull(byId["cat-edu"])
        assertNotNull(byId["cat-edu-tuition"])
        assertNotNull(byId["cat-food-grocery"])
        assertNotNull(byId["cat-shop-grooming"])
        assertNotNull(byId["cat-home-laundry"])
        assertNotNull(byId["cat-home-express"])
        assertNotNull(byId["cat-fun-hotel"])
        assertNotNull(byId["cat-other-income-allowance"])
        assertNotNull(byId["cat-other-income-aa"])
    }

    @Test
    fun accountShareForSplitPaymentReturnsExactPerAccountShare() = runBlocking {
        val wx = account("微信零钱")
        val bank = account("银行卡")
        val cash = account("现金")
        val splitJson = EntryMeta.encodePayments(
            listOf(EntryPayment(wx.id, 6_000L), EntryPayment(bank.id, 4_000L)),
        )
        val entry = EntryEntity(
            id = "e-split",
            ledgerId = ledgerId(),
            type = EntryType.EXPENSE,
            amountMinor = 10_000L,
            categoryId = "cat-food-lunch",
            primaryAccountId = wx.id,
            counterAccountId = null,
            occurredAt = now,
            timeKnown = true,
            merchant = "超市",
            note = "",
            source = EntrySource.MANUAL,
            affectsAssets = true,
            paymentsJson = splitJson,
            createdAt = now,
            updatedAt = now,
        )
        val wxShare = com.mochi.ledger.domain.AccountingRules.accountShareForEntry(entry, wx.id, wx.type)
        val bankShare = com.mochi.ledger.domain.AccountingRules.accountShareForEntry(entry, bank.id, bank.type)
        val cashShare = com.mochi.ledger.domain.AccountingRules.accountShareForEntry(entry, cash.id, cash.type)

        assertEquals(6_000L, wxShare?.shareMinor)
        assertEquals(10_000L, wxShare?.totalMinor)
        assertEquals(-6_000L, wxShare?.deltaMinor)
        assertTrue(wxShare?.isSplit == true)
        assertTrue(wxShare?.affectsBalance == true)

        assertEquals(4_000L, bankShare?.shareMinor)
        assertEquals(10_000L, bankShare?.totalMinor)
        assertEquals(-4_000L, bankShare?.deltaMinor)
        assertTrue(bankShare?.isSplit == true)

        assertNull(cashShare)

        val nonAssetImport = entry.copy(source = EntrySource.IMPORT, affectsAssets = false)
        val importShare = com.mochi.ledger.domain.AccountingRules.accountShareForEntry(nonAssetImport, bank.id, bank.type)
        assertEquals(4_000L, importShare?.shareMinor)
        assertEquals(0L, importShare?.deltaMinor)
        assertFalse(importShare?.affectsBalance ?: true)
    }

    @Test
    fun netWorthHistoryAggregatesAssetsMinusLiabilitiesByDay() = runBlocking {
        val wx = account("微信零钱")
        val card = account("信用卡")
        repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.INCOME,
                amountMinor = 50_000L,
                categoryId = "cat-salary-part",
                primaryAccountId = wx.id,
                occurredAt = today.minusDays(2).atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
            ),
        )
        repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.EXPENSE,
                amountMinor = 12_000L,
                categoryId = "cat-food-lunch",
                primaryAccountId = card.id,
                occurredAt = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            ),
        )
        val series = repo.netWorthHistory(days = 4, today = today)
        assertEquals(4, series.size)
        assertEquals(0L, series[0].second)
        assertEquals(50_000L, series[1].second)
        assertEquals(38_000L, series[2].second)
        assertEquals(38_000L, series[3].second)
    }

    @Test
    fun netWorthUsesBackdatedOpeningBalancesAndExcludesPreOpeningMovements() = runBlocking {
        val localZone = ZoneId.systemDefault()
        val opening = today.minusDays(2).atStartOfDay(localZone).toInstant().toEpochMilli()
        val created = today.atStartOfDay(localZone).toInstant().toEpochMilli()
        val cash = repo.createAccount("后建现金账户", AccountType.ASSET, AccountType.CASH, 50_000, opening, created)
        repo.createAccount("后建信用卡", AccountType.LIABILITY, AccountType.CREDIT, 12_000, opening, created)
        db.accountDao().insertMovement(AccountMovementEntity(
            id = "legacy-before-opening",
            accountId = cash.id,
            deltaMinor = 1000,
            kind = "adjustment",
            reason = "旧版调整",
            occurredAt = opening - 1,
            createdAt = created,
        ))

        assertEquals(0L, repo.netWorthAt(opening))
        assertEquals(38_000L, repo.netWorthAt(opening + 1))
        assertEquals(listOf(0L, 38_000L, 38_000L, 38_000L), repo.netWorthHistory(4, today).map { it.second })
        assertEquals(listOf(50_000L, 50_000L), repo.dailyBalances(cash.id, 2, today).map { it.second })
    }

    @Test
    fun excludeBudgetTagAndWidgetLinkedRefundCalcsWorkCleanly() = runBlocking {
        val wx = account("微信零钱")
        val prevMonth = YearMonth.from(today).minusMonths(1)
        val prevTime = prevMonth.atDay(10).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        repo.setMonthlyBudget(ledgerId(), prevMonth, 100_000L, now)

        val excludeTagId = repo.ensureExcludeBudgetTagId(ledgerId(), now)
        val normalExpId = repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.EXPENSE,
                amountMinor = 20_000L,
                categoryId = "cat-food-lunch",
                primaryAccountId = wx.id,
                occurredAt = prevTime,
            ),
        )
        repo.addEntry(
            NewEntry(
                ledgerId = ledgerId(),
                type = EntryType.EXPENSE,
                amountMinor = 30_000L,
                categoryId = "cat-food-lunch",
                primaryAccountId = wx.id,
                occurredAt = prevTime + 1_000L,
                tagIds = listOf(excludeTagId),
            ),
        )
        val carryover = repo.budgetCarryover(ledgerId(), YearMonth.from(today))
        assertEquals(80_000L, carryover)

        // Widget 净支出只扣减已关联到当期支出的退款，不扣减未关联退款
        val e1 = db.entryDao().byId(normalExpId)!!
        val linkedRefund = e1.copy(
            id = "ref-linked",
            type = EntryType.REFUND,
            amountMinor = 5_000L,
            linkedEntryId = normalExpId,
        )
        val unlinkedRefund = e1.copy(
            id = "ref-unlinked",
            type = EntryType.REFUND,
            amountMinor = 8_000L,
            linkedEntryId = "missing-old-exp",
        )
        val net = com.mochi.ledger.widget.computeWidgetNetExpenseMinor(listOf(e1, linkedRefund, unlinkedRefund))
        assertEquals(15_000L, net)
    }

    @Test
    fun creditLimitStorePersistsAndClearsOptionalLimit() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        CreditLimitStore.set(ctx, "acc-credit-test", 2_000_000L)
        assertEquals(2_000_000L, CreditLimitStore.get(ctx, "acc-credit-test"))
        assertEquals(2_000_000L, CreditLimitStore.all(ctx)["acc-credit-test"])
        CreditLimitStore.set(ctx, "acc-credit-test", null)
        assertNull(CreditLimitStore.get(ctx, "acc-credit-test"))
    }
}

