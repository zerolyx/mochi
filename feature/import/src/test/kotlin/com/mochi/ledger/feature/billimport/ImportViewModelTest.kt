package com.mochi.ledger.feature.billimport

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.WidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    private lateinit var db: MochiDatabase
    private lateinit var viewModel: ImportViewModel
    private lateinit var sessionState: MochiSessionState

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java).allowMainThreadQueries().build()
        sessionState = MochiSessionState(context, WidgetRefresher {})
        viewModel = ImportViewModel(
            appContext = context,
            ledgerRepository = LedgerRepository(db),
            accountRepository = AccountRepository(db),
            entryRepository = EntryRepository(db),
            importRepository = ImportRepository(db),
            sessionState = sessionState,
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun planCommitAndUndoGenericCsvImportWorksEndToEnd() = runBlocking {
        val ledgerRepo = LedgerRepository(db)
        ledgerRepo.ensureSeed()
        val ledger = ledgerRepo.ledgersNow().first()
        sessionState.markReady(ledger.id)

        val csv = """
            交易时间,交易类型,收/支,交易对方,商品,金额(元)
            2026-10-01 12:30:00,餐饮美食,支出,测试早餐铺,豆浆油条,12.50
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val plan = viewModel.planImport("generic.csv", csv).getOrThrow()
        assertEquals(1, plan.rows.size)
        assertEquals(EntryType.EXPENSE, plan.rows.first().normalizedType)
        assertEquals(1250L, plan.rows.first().normalizedAmountMinor)

        val readyRows = plan.rows.map { it.copy(selected = true) }
        val commit = viewModel.commitImport(plan.batch, readyRows).getOrThrow()
        assertEquals(1, commit.imported)

        val stateWithBatch = viewModel.uiState.first { it.batches.any { b -> b.id == plan.batch.id } }
        assertTrue(stateWithBatch.batches.isNotEmpty())

        val undone = viewModel.undoImport(plan.batch.id).getOrThrow()
        assertEquals(1, undone)
    }
}
