package com.mochi.ledger.feature.manage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.WidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class CatalogManageViewModelTest {
    private lateinit var db: MochiDatabase
    private lateinit var sessionState: MochiSessionState
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var viewModel: CatalogManageViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java).allowMainThreadQueries().build()
        sessionState = MochiSessionState(context, WidgetRefresher {})
        ledgerRepo = LedgerRepository(db)
        viewModel = CatalogManageViewModel(
            ledgerRepo = ledgerRepo,
            accountRepo = AccountRepository(db),
            entryRepo = EntryRepository(db),
            sessionState = sessionState,
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun ledgerCategoryAndTagCrudOperationsSucceed() = runBlocking {
        ledgerRepo.ensureSeed()
        val initialLedger = ledgerRepo.ledgersNow().first()
        sessionState.markReady(initialLedger.id)

        val category = viewModel.createCategory(parentId = null, entryType = "expense", name = "宠物", iconKey = "paw").getOrThrow()
        viewModel.updateCategory(category.id, "萌宠", "paw").getOrThrow()
        assertEquals("萌宠", ledgerRepo.category(category.id)?.name)
        viewModel.archiveCategory(category.id).getOrThrow()
        assertTrue(ledgerRepo.category(category.id)?.archived == true)
        viewModel.restoreCategory(category.id).getOrThrow()
        assertTrue(ledgerRepo.category(category.id)?.archived == false)

        val tag = viewModel.createTag("出差").getOrThrow()
        viewModel.renameTag(tag.id, "差旅").getOrThrow()
        assertEquals(0, viewModel.tagUsage(tag.id))
        viewModel.deleteTag(tag.id).getOrThrow()
        assertTrue(ledgerRepo.tagsNow(initialLedger.id).none { it.id == tag.id })
    }
}
