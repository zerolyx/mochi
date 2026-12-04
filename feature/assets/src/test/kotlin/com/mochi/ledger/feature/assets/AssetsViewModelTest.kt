package com.mochi.ledger.feature.assets

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiSessionState
import com.mochi.ledger.data.PlanningRepository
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
class AssetsViewModelTest {
    private lateinit var db: MochiDatabase
    private lateinit var viewModel: AssetsViewModel
    private lateinit var sessionState: MochiSessionState

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(MochiSessionState.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java).allowMainThreadQueries().build()
        sessionState = MochiSessionState(context, WidgetRefresher {})
        viewModel = AssetsViewModel(
            accountRepository = AccountRepository(db),
            entryRepository = EntryRepository(db),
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
    fun createTransferAndRecalibrateUpdateBalancesAndNetWorth() = runBlocking {
        val ledgerRepo = LedgerRepository(db)
        ledgerRepo.ensureSeed()
        val ledger = ledgerRepo.ledgersNow().first()
        sessionState.markReady(ledger.id)

        val wallet = viewModel.createAccount("钱包测试", AccountType.ASSET, AccountType.WALLET, 10_000L).getOrThrow()
        val bank = viewModel.createAccount("银行卡测试", AccountType.ASSET, AccountType.BANK, 20_000L).getOrThrow()

        val initialState = viewModel.uiState.first { it.accounts.any { acc -> acc.account.id == wallet.id } }
        assertTrue(initialState.assetTotalMinor >= 30_000L)

        val transferResult = viewModel.addTransfer(
            fromAccountId = wallet.id,
            toAccountId = bank.id,
            amountMinor = 2_500L,
            occurredAt = System.currentTimeMillis(),
            note = "调拨",
            feeMinor = 0L,
        )
        assertTrue(transferResult.isSuccess)

        val afterTransfer = viewModel.uiState.first { state ->
            state.accounts.firstOrNull { it.account.id == wallet.id }?.balanceMinor == 7_500L
        }
        assertEquals(22_500L, afterTransfer.accounts.first { it.account.id == bank.id }.balanceMinor)

        val recalResult = viewModel.recalibrate(wallet.id, 9_000L, "核对盘点")
        assertTrue(recalResult.isSuccess)
        val afterRecal = viewModel.uiState.first { state ->
            state.accounts.firstOrNull { it.account.id == wallet.id }?.balanceMinor == 9_000L
        }
        assertEquals(9_000L, afterRecal.accounts.first { it.account.id == wallet.id }.balanceMinor)
    }
}
