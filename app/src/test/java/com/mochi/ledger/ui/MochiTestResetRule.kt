package com.mochi.ledger.ui

import android.content.Context
import com.mochi.ledger.MochiApplication
import org.junit.rules.TestWatcher
import org.junit.runner.Description

fun resetMochiForTest(app: MochiApplication, clearPrefs: Boolean = false) {
    app.databaseHolder.resetForTests()
    if (clearPrefs) {
        app.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }
    app.sessionState.resetForTests()
}

class MochiTestResetRule(
    private val appProvider: () -> MochiApplication,
    private val clearPrefs: Boolean = true,
) : TestWatcher() {
    override fun starting(description: Description) {
        resetMochiForTest(appProvider(), clearPrefs = clearPrefs)
    }

    override fun finished(description: Description) {
        resetMochiForTest(appProvider(), clearPrefs = clearPrefs)
    }
}
