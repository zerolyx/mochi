package com.mochi.ledger.ui

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.NewEntry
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

    @Test
    fun singleDeleteUndoRestoresOriginalIdAndBalance() = runTest {
        app.resetDatabaseForTests()
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var vm: MochiViewModel? = null
        try {
            val repo = app.repository
            repo.ensureSeed()
            val ledger = repo.ledgersNow().first()
            val wallet = repo.accountsNow().first { it.name == "微信零钱" }
            val opening = repo.account(wallet.id)!!.balanceMinor
            val id = repo.addEntry(expense(ledger.id, 1_800, wallet.id, "撤销验证"))
            val afterAdd = repo.account(wallet.id)!!.balanceMinor
            assertEquals(opening - 1_800, afterAdd)

            val viewModel = MochiViewModel(app).also { vm = it }
            viewModel.ready.first { it }
            val prompt = async(UnconfinedTestDispatcher(testScheduler)) { viewModel.trashUndoPrompts.first() }
            assertTrue(viewModel.deleteEntry(id).isSuccess)
            val emitted = prompt.await()
            assertEquals(listOf(repo.trashEntries().single().groupKey), emitted.groupKeys)
            assertEquals("已移入回收站 1 笔", emitted.message)
            assertNull(repo.entry(id))
            assertEquals(opening, repo.account(wallet.id)!!.balanceMinor)

            assertTrue(viewModel.undoTrash(emitted).isSuccess)
            assertNotNull(repo.entry(id))
            assertEquals(afterAdd, repo.account(wallet.id)!!.balanceMinor)
            assertTrue(repo.trashEntries().isEmpty())
        } finally {
            vm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            app.resetDatabaseForTests()
        }
    }

    @Test
    fun batchDeleteUndoRestoresDeletedOnlyAndKeepsImported() = runTest {
        app.resetDatabaseForTests()
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var vm: MochiViewModel? = null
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

            val viewModel = MochiViewModel(app).also { vm = it }
            viewModel.ready.first { it }
            val prompt = async(UnconfinedTestDispatcher(testScheduler)) { viewModel.trashUndoPrompts.first() }
            val outcome = viewModel.batchDelete(listOf(first, second, imported)).getOrThrow()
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

            assertTrue(viewModel.undoTrash(emitted).isSuccess)
            assertNotNull(repo.entry(first))
            assertNotNull(repo.entry(second))
            assertNotNull(repo.entry(imported))
            assertEquals(before, repo.account(wallet.id)!!.balanceMinor)
            assertTrue(repo.trashEntries().isEmpty())
        } finally {
            vm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            app.resetDatabaseForTests()
        }
    }

    @Test
    fun linkedRefundIsTrashedAndRestoredWithOriginalAsOneGroup() = runTest {
        app.resetDatabaseForTests()
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var vm: MochiViewModel? = null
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

            val viewModel = MochiViewModel(app).also { vm = it }
            viewModel.ready.first { it }
            val prompt = async(UnconfinedTestDispatcher(testScheduler)) { viewModel.trashUndoPrompts.first() }
            assertTrue(viewModel.deleteEntry(original).isSuccess)
            val emitted = prompt.await()
            assertEquals(1, emitted.groupKeys.size)
            val trashed = repo.trashEntries()
            assertEquals(2, trashed.size)
            assertTrue(trashed.all { it.groupKey == emitted.groupKeys.single() })
            assertNull(repo.entry(original))
            assertNull(repo.entry(refund))
            assertEquals(before + 3_000, repo.account(wallet.id)!!.balanceMinor)

            assertTrue(viewModel.undoTrash(emitted).isSuccess)
            assertNotNull(repo.entry(original))
            assertNotNull(repo.entry(refund))
            assertEquals(original, repo.entry(refund)!!.linkedEntryId)
            assertEquals(before, repo.account(wallet.id)!!.balanceMinor)
            assertTrue(repo.trashEntries().isEmpty())
        } finally {
            vm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            app.resetDatabaseForTests()
        }
    }
}