package com.mochi.ledger.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.viewModelScope
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.bill.TableReader
import com.mochi.ledger.domain.NewEntry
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
        app.resetDatabaseForTests()
        val prefs = app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val repo = app.repository
        val cycle = YearMonth.now().minusMonths(2)
        val start = cycle.atDay(25)
        val end = start.plusMonths(1).minusDays(1)
        val zone = ZoneId.systemDefault()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        var vm: MochiViewModel? = null
        try {
            repo.ensureSeed()
            val ledger = repo.createLedger("账期导出验证")
            listOf(
                start.minusDays(1) to "账期之外前一日",
                start to "账期内第一日",
                end to "账期内最后日",
                end.plusDays(1) to "账期之外后一日",
            ).forEach { (day, merchant) ->
                repo.addEntry(NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = 1_000,
                    categoryId = "cat-food-lunch",
                    occurredAt = day.atStartOfDay(zone).toInstant().toEpochMilli(),
                    merchant = merchant,
                ))
            }
            val viewModel = MochiViewModel(app).also { vm = it }
            viewModel.ready.first { it }
            viewModel.selectLedger(ledger.id)
            viewModel.setMonthStartDay(25)
            viewModel.goToMonth(cycle)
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
            vm?.viewModelScope?.coroutineContext?.job?.cancelAndJoin()
            Dispatchers.resetMain()
            prefs.edit().clear().commit()
            app.resetDatabaseForTests()
        }
    }
}
