package com.mochi.ledger.ui

import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.AccountRepository
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.LedgerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 承接 PR #11（@chinokoyuki）`MochiViewModelTest.initSeedsLedgerAndRestoresPersistedSelection` 的行为契约：
 * 应用外壳初始化时补齐默认账本，并恢复上次持久化的账本选择。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "zh-rCN")
@OptIn(ExperimentalCoroutinesApi::class)
class AppShellViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<MochiApplication>()

    @get:Rule
    val resetRule = MochiTestResetRule({ app })

    private val ledgerRepository get() = LedgerRepository(app.database)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newShell() = AppShellViewModel(
        ledgerRepository = ledgerRepository,
        accountRepository = AccountRepository(app.database),
        entryRepository = EntryRepository(app.database),
        sessionState = app.sessionState,
    )

    private fun awaitReady(shell: AppShellViewModel) = runBlocking {
        withTimeout(TIMEOUT_MS) { shell.ready.first { it } }
    }

    @Test
    fun initSeedsLedgerAndSelectsIt() {
        val shell = newShell()
        try {
            awaitReady(shell)
            val ledgers = runBlocking { ledgerRepository.ledgersNow() }
            assertTrue("初始化后应至少有一个默认账本", ledgers.isNotEmpty())
            val selected = requireNotNull(app.sessionState.selectedLedgerId.value)
            assertEquals(ledgers.first().id, selected)
        } finally {
            shell.viewModelScope.cancel()
        }
    }

    @Test
    fun initRestoresPersistedLedgerSelection() {
        val first = newShell()
        val second = try {
            awaitReady(first)
            runBlocking { ledgerRepository.createLedger("旅行账本") }.also {
                app.sessionState.selectLedger(it.id)
            }
        } finally {
            first.viewModelScope.cancel()
        }

        // 模拟进程重启：清空内存状态，但保留已落盘的偏好。
        app.sessionState.resetForTests()
        val restored = newShell()
        try {
            awaitReady(restored)
            assertEquals(second.id, app.sessionState.selectedLedgerId.value)
        } finally {
            restored.viewModelScope.cancel()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
