package com.mochi.ledger.feature.manage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.core.datastore.MochiPreferencesDataSource
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.HealthRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabaseHolder
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.WidgetRefresher
import com.mochi.ledger.domain.NewEntry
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
class DataAndSettingsViewModelTest {
    private lateinit var context: Context
    private lateinit var databaseHolder: MochiDatabaseHolder
    private lateinit var sessionState: MochiSessionState
    private lateinit var ledgerRepo: LedgerRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var entryRepo: EntryRepository
    private lateinit var viewModel: DataAndSettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        databaseHolder = MochiDatabaseHolder(context)
        databaseHolder.resetForTests()
        sessionState = MochiSessionState(context, WidgetRefresher {})
        ledgerRepo = LedgerRepository(databaseHolder.database)
        accountRepo = AccountRepository(databaseHolder.database)
        entryRepo = EntryRepository(databaseHolder.database)
        viewModel = DataAndSettingsViewModel(
            appContext = context,
            databaseHolder = databaseHolder,
            preferencesDataSource = MochiPreferencesDataSource(context),
            ledgerRepo = ledgerRepo,
            accountRepo = accountRepo,
            entryRepo = entryRepo,
            healthRepo = HealthRepository(databaseHolder.database),
            sessionState = sessionState,
        )
    }

    @After
    fun tearDown() {
        databaseHolder.resetForTests()
        Dispatchers.resetMain()
    }

    @Test
    fun settingsAndTrashRestoreWork() = runBlocking {
        ledgerRepo.ensureSeed()
        val ledger = ledgerRepo.ledgersNow().first()
        val wallet = accountRepo.accountsNow().first { it.name == "微信零钱" }
        sessionState.markReady(ledger.id)

        viewModel.setThemeMode(MochiSessionState.THEME_DARK)
        assertEquals(MochiSessionState.THEME_DARK, viewModel.themeMode.value)
        viewModel.setMonthStartDay(15)
        assertEquals(15, viewModel.monthStartDay.value)

        val entryId = entryRepo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 3200L,
                categoryId = "cat-food-lunch",
                primaryAccountId = wallet.id,
                occurredAt = System.currentTimeMillis(),
                merchant = "测试删除恢复",
            ),
        )
        entryRepo.deleteEntry(entryId)
        val trash = viewModel.trashEntries()
        assertEquals(1, trash.size)

        viewModel.restoreTrash(trash.first().id).getOrThrow()
        assertTrue(viewModel.trashEntries().isEmpty())
    }
}
