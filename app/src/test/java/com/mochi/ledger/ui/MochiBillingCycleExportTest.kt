package com.mochi.ledger.ui

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.AccountingCore
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.LedgerRepository
import com.mochi.ledger.data.bill.TableReader
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.feature.bills.BillsViewModel
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class MochiBillingCycleExportTest {
    @Test
    fun defaultCsvUsesConfiguredBillingCycleAcrossMonths() = runTest {
        val app = ApplicationProvider.getApplicationContext<MochiApplication>()
        resetMochiForTest(app, clearPrefs = true)
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        val repo = app.repository
        val cycle = YearMonth.now().minusMonths(2)
        val start = cycle.atDay(25)
        val end = start.plusMonths(1).minusDays(1)
        val zone = ZoneId.systemDefault()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var shellVm: AppShellViewModel? = null
        var billsVm: BillsViewModel? = null
        try {
            repo.ensureSeed()
            val ledger = repo.createLedger("账期导出验证")
            listOf(
                start.minusDays(1) to "账期之外前一日",
                start to "账期内第一日",
                end to "账期内最后日",
                end.plusDays(1) to "账期之外后一日",
            ).forEach { (day, merchant) ->
                repo.addEntry(
                    NewEntry(
                        ledgerId = ledger.id,
                        type = EntryType.EXPENSE,
                        amountMinor = 1_000,
                        categoryId = "cat-food-lunch",
                        occurredAt = day.atStartOfDay(zone).toInstant().toEpochMilli(),
                        merchant = merchant,
                    ),
                )
            }
            val db = app.database
            val core = AccountingCore(db)
            val ledgerRepo = LedgerRepository(db, core)
            val accountRepo = AccountRepository(db, core)
            val entryRepo = EntryRepository(db, core)
            shellVm = AppShellViewModel(ledgerRepo, accountRepo, entryRepo, app.sessionState)
            shellVm.ready.first { it }
            app.sessionState.selectLedger(ledger.id)
            app.sessionState.setMonthStartDay(25)
            app.sessionState.goToMonth(cycle)
            val viewModel = BillsViewModel(ledgerRepo, accountRepo, entryRepo, app.sessionState).also { billsVm = it }
            val csv = requireNotNull(viewModel.exportCurrentMonthCsv())
            val rows = TableReader.read(csv.toByteArray(Charsets.UTF_8), "billing-cycle.csv").rows
            assertEquals(
                listOf(
                    listOf("$start 00:00", "10.00", "账期内第一日"),
                    listOf("$end 00:00", "10.00", "账期内最后日"),
                ),
                rows.drop(1).map { listOf(it[0], it[2], it[4]) },
            )
        } finally {
            billsVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            shellVm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            resetMochiForTest(app)
        }
    }
}
