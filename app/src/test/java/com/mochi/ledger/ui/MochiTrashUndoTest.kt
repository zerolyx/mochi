package com.mochi.ledger.ui

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountingCore
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.feature.bills.BillsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 删除撤销安全网：单删/批删发出回收分组句柄，撤销后原 id、余额与关联退款整组还原。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "zh-rCN")
@OptIn(ExperimentalCoroutinesApi::class)
class MochiTrashUndoTest {
    private val app = ApplicationProvider.getApplicationContext<MochiApplication>()

    private fun expense(
        ledgerId: String,
        amount: Long,
        accountId: String?,
        merchant: String,
        source: String = EntrySource.MANUAL,
        linkedEntryId: String? = null,
        type: String = EntryType.EXPENSE,
    ) = NewEntry(
        ledgerId = ledgerId,
        type = type,
        amountMinor = amount,
        categoryId = "cat-food-lunch",
        primaryAccountId = accountId,
        occurredAt = System.currentTimeMillis() - 3_600_000,
        merchant = merchant,
        source = source,
        linkedEntryId = linkedEntryId,
    )

    private fun createViewModels(): Pair<AppShellViewModel, BillsViewModel> {
        val db = app.database
        val core = AccountingCore(db)
        val ledgerRepo = LedgerRepository(db, core)
        val accountRepo = AccountRepository(db, core)
        val entryRepo = EntryRepository(db, core)
        val shell = AppShellViewModel(ledgerRepo, accountRepo, entryRepo, app.sessionState)
        val bills = BillsViewModel(ledgerRepo, accountRepo, entryRepo, app.sessionState)
        return shell to bills
    }

    @Test
    fun singleDeleteUndoRestoresOriginalIdAndBalance() = runTest {
        resetMochiForTest(app, clearPrefs = true)
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var shellVm: AppShellViewModel? = null
        var billsVm: BillsViewModel? = null
        try {
            val repo = app.repository
            repo.ensureSeed()
            val ledger = repo.ledgersNow().first()
            val wallet = repo.accountsNow().first { it.name == "微信零钱" }
            val opening = repo.account(wallet.id)!!.balanceMinor
            val id = repo.addEntry(expense(ledger.id, 1_800, wallet.id, "撤销验证"))
            val afterAdd = repo.account(wallet.id)!!.balanceMinor
            assertEquals(opening - 1_800, afterAdd)

            val (shell, bills) = createViewModels().also { (s, b) -> shellVm = s; billsVm = b }
            shell.ready.first { it }
            val prompt = async(UnconfinedTestDispatcher(testScheduler)) { shell.trashUndoPrompts.first() }
            assertTrue(bills.deleteEntry(id).isSuccess)
            val emitted = prompt.await()
            assertEquals(listOf(repo.trashEntries().single().groupKey), emitted.groupKeys)
            assertEquals("已移入回收站 1 笔", emitted.message)
            assertNull(repo.entry(id))
            assertEquals(opening, repo.account(wallet.id)!!.balanceMinor)

            assertTrue(shell.undoTrash(emitted).isSuccess)
            assertNotNull(repo.entry(id))
            assertEquals(afterAdd, repo.account(wallet.id)!!.balanceMinor)
            assertTrue(repo.trashEntries().isEmpty())
        } finally {
            billsVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            shellVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            resetMochiForTest(app)
        }
    }

    @Test
    fun batchDeleteUndoRestoresDeletedOnlyAndKeepsImported() = runTest {
        resetMochiForTest(app, clearPrefs = true)
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var shellVm: AppShellViewModel? = null
        var billsVm: BillsViewModel? = null
        try {
            val repo = app.repository
            repo.ensureSeed()
            val ledger = repo.ledgersNow().first()
            val wallet = repo.accountsNow().first { it.name == "微信零钱" }
            val first = repo.addEntry(expense(ledger.id, 1_000, wallet.id, "批量一"))
            val second = repo.addEntry(expense(ledger.id, 2_000, wallet.id, "批量二"))
            val imported = repo.addEntry(
                expense(ledger.id, 3_000, wallet.id, "导入笔", source = EntrySource.IMPORT),
            )
            val before = repo.account(wallet.id)!!.balanceMinor

            val (shell, bills) = createViewModels().also { (s, b) -> shellVm = s; billsVm = b }
            shell.ready.first { it }
            val prompt = async(UnconfinedTestDispatcher(testScheduler)) { shell.trashUndoPrompts.first() }
            val outcome = bills.batchDelete(listOf(first, second, imported)).getOrThrow()
            assertEquals(2, outcome.changed)
            assertEquals(1, outcome.skipped)
            assertEquals(2, outcome.groupKeys.size)
            val emitted = prompt.await()
            assertEquals(outcome.groupKeys, emitted.groupKeys)
            assertEquals("已移入回收站 2 笔 · 保留 1 笔", emitted.message)
            assertNull(repo.entry(first))
            assertNull(repo.entry(second))
            assertNotNull(repo.entry(imported))
            assertEquals(before + 3_000, repo.account(wallet.id)!!.balanceMinor)

            assertTrue(shell.undoTrash(emitted).isSuccess)
            assertNotNull(repo.entry(first))
            assertNotNull(repo.entry(second))
            assertNotNull(repo.entry(imported))
            assertEquals(before, repo.account(wallet.id)!!.balanceMinor)
            assertTrue(repo.trashEntries().isEmpty())
        } finally {
            billsVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            shellVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            resetMochiForTest(app)
        }
    }

    @Test
    fun linkedRefundIsTrashedAndRestoredWithOriginalAsOneGroup() = runTest {
        resetMochiForTest(app, clearPrefs = true)
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var shellVm: AppShellViewModel? = null
        var billsVm: BillsViewModel? = null
        try {
            val repo = app.repository
            repo.ensureSeed()
            val ledger = repo.ledgersNow().first()
            val wallet = repo.accountsNow().first { it.name == "微信零钱" }
            val original = repo.addEntry(expense(ledger.id, 5_000, wallet.id, "原消费"))
            val refund = repo.addEntry(
                expense(
                    ledger.id,
                    2_000,
                    wallet.id,
                    "关联退款",
                    linkedEntryId = original,
                    type = EntryType.REFUND,
                ),
            )
            val before = repo.account(wallet.id)!!.balanceMinor

            val (shell, bills) = createViewModels().also { (s, b) -> shellVm = s; billsVm = b }
            shell.ready.first { it }
            val prompt = async(UnconfinedTestDispatcher(testScheduler)) { shell.trashUndoPrompts.first() }
            assertTrue(bills.deleteEntry(original).isSuccess)
            val emitted = prompt.await()
            assertEquals(1, emitted.groupKeys.size)
            val trashed = repo.trashEntries()
            assertEquals(2, trashed.size)
            assertTrue(trashed.all { it.groupKey == emitted.groupKeys.single() })
            assertNull(repo.entry(original))
            assertNull(repo.entry(refund))
            assertEquals(before + 3_000, repo.account(wallet.id)!!.balanceMinor)

            assertTrue(shell.undoTrash(emitted).isSuccess)
            assertNotNull(repo.entry(original))
            assertNotNull(repo.entry(refund))
            assertEquals(original, repo.entry(refund)!!.linkedEntryId)
            assertEquals(before, repo.account(wallet.id)!!.balanceMinor)
            assertTrue(repo.trashEntries().isEmpty())
        } finally {
            billsVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            shellVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            resetMochiForTest(app)
        }
    }
}
