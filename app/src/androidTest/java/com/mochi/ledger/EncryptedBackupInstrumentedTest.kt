package com.mochi.ledger

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.backup.MochiBackup
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

private const val SEED_EXPENSE_MINOR = 4_200L
private const val UNIQUE_MERCHANT = "EncryptedBackupCheck"

@RunWith(AndroidJUnit4::class)
class EncryptedBackupInstrumentedTest {

    @Test
    fun encryptedExportRejectsWrongPassphraseAndRestoresLosslessly() = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val passphrase = "mochi-pass-2026".toCharArray()
        val wrongPassphrase = "wrong-pass".toCharArray()
        try {
            val repo = MochiRepository(db)
            repo.ensureSeed()
            val ledger = repo.ledgersNow().first()
            val wallet = repo.accountsNow().first { it.name == "微信零钱" }
            val openingBalance = repo.account(wallet.id)!!.balanceMinor
            repo.addEntry(
                NewEntry(
                    ledgerId = ledger.id,
                    type = EntryType.EXPENSE,
                    amountMinor = SEED_EXPENSE_MINOR,
                    categoryId = "cat-food-lunch",
                    primaryAccountId = wallet.id,
                    occurredAt = System.currentTimeMillis(),
                    merchant = UNIQUE_MERCHANT,
                ),
            )
            val expectedBalance = openingBalance - SEED_EXPENSE_MINOR

            val payload = MochiBackup.export(
                db = db,
                passphrase = passphrase,
                context = context,
            )
            assertTrue(payload.encrypted)
            assertFalse(payload.json.contains(UNIQUE_MERCHANT))

            try {
                MochiBackup.restore(
                    db = db,
                    json = payload.json,
                    passphrase = wrongPassphrase,
                    context = context,
                )
                fail("Expected decryption failure for wrong passphrase")
            } catch (_: IllegalArgumentException) {
                // Expected decryption / AAD verification rejection
            } catch (_: IllegalStateException) {
                // Expected decryption / AAD verification rejection
            }

            db.clearAllTables()
            val result = MochiBackup.restore(
                db = db,
                json = payload.json,
                passphrase = passphrase,
                context = context,
            )
            assertTrue(result.rowCount > 0)

            val restoredEntries = repo.entriesBetween(listOf(ledger.id), 0L, Long.MAX_VALUE)
            assertTrue(restoredEntries.any { it.merchant == UNIQUE_MERCHANT && it.amountMinor == SEED_EXPENSE_MINOR })
            assertEquals(expectedBalance, repo.account(wallet.id)!!.balanceMinor)
        } finally {
            passphrase.fill('\u0000')
            wrongPassphrase.fill('\u0000')
            db.close()
        }
    }
}
