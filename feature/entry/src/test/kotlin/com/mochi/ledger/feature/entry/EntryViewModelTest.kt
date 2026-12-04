package com.mochi.ledger.feature.entry

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
import com.mochi.ledger.data.WidgetRefresher
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 承接 PR #11（@chinokoyuki）`MochiViewModelTest.entryFormSaveReportsStatusAndCommitsEntry`：
 * 记账表单提交后回写保存状态，并且流水确实落库。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class EntryViewModelTest {
    private lateinit var context: Context
    private lateinit var db: MochiDatabase
    private lateinit var ledgerRepository: LedgerRepository
    private lateinit var entryRepository: EntryRepository
    private lateinit var sessionState: MochiSessionState
    private lateinit var viewModel: EntryViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ledgerRepository = LedgerRepository(db)
        entryRepository = EntryRepository(db)
        sessionState = MochiSessionState(context, WidgetRefresher {})
        viewModel = EntryViewModel(
            ledgerRepository = ledgerRepository,
            accountRepository = AccountRepository(db),
            entryRepository = entryRepository,
            planningRepository = PlanningRepository(db),
            sessionState = sessionState,
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun entryFormSaveReportsStatusAndCommitsEntry() = runBlocking {
        ledgerRepository.ensureSeed()
        val ledger = ledgerRepository.ledgersNow().first()
        sessionState.markReady(ledger.id)
        val operationId = "op-test"

        val collector = launch(Dispatchers.Default) { viewModel.uiState.collect {} }
        try {
            viewModel.submitEntryFormSave(
                operationId = operationId,
                draft = NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = 990,
                    occurredAt = System.currentTimeMillis(),
                ),
            )

            val state = withTimeout(TIMEOUT_MS) {
                viewModel.uiState.first { it.saveStatuses[operationId]?.inProgress == false }
            }
            val status = requireNotNull(state.saveStatuses[operationId])
            assertEquals(true, status.succeeded)

            val saved = entryRepository.entriesBetween(listOf(ledger.id), 0L, Long.MAX_VALUE)
            assertEquals(1, saved.size)
            assertEquals(990L, saved.single().amountMinor)
            assertEquals(EntryType.EXPENSE, saved.single().type)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun duplicateOperationIdIsIgnored() = runBlocking {
        ledgerRepository.ensureSeed()
        val ledger = ledgerRepository.ledgersNow().first()
        sessionState.markReady(ledger.id)
        val draft = NewEntry(
            ledgerId = ledger.id,
            type = EntryType.EXPENSE,
            amountMinor = 500,
            occurredAt = System.currentTimeMillis(),
        )

        val collector = launch(Dispatchers.Default) { viewModel.uiState.collect {} }
        try {
            viewModel.submitEntryFormSave(operationId = "op-dup", draft = draft)
            viewModel.submitEntryFormSave(operationId = "op-dup", draft = draft)
            withTimeout(TIMEOUT_MS) {
                viewModel.uiState.first { it.saveStatuses["op-dup"]?.inProgress == false }
            }
            val saved = entryRepository.entriesBetween(listOf(ledger.id), 0L, Long.MAX_VALUE)
            assertTrue("同一 operationId 只能落库一次", saved.size == 1)
        } finally {
            collector.cancel()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
