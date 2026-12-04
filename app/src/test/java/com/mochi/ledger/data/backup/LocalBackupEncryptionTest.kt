package com.mochi.ledger.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.NewEntry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalBackupEncryptionTest {
    private lateinit var context: Context
    private lateinit var db: MochiDatabase
    private lateinit var repo: MochiRepository
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = LocalDate.of(2026, 10, 31).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = MochiRepository(db)
        repo.ensureSeed(now)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun autoBackupKeyIsStableAndEncryptsPayloadWithoutExposingSecrets() = runBlocking {
        val ledger = repo.ledgersNow().first()
        repo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 2500L,
                categoryId = "cat-food-lunch",
                occurredAt = now,
                merchant = "保密餐厅",
                note = "保密自动备份备注",
            ),
        )
        context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit()
            .putInt("app_lock_failed_attempts", 3)
            .putLong("app_lock_lockout_until_ms", 999_999L)
            .putString("auto_backup_wrapped_key", "wrapped-secret")
            .putString("auto_backup_wrapped_iv", "wrapped-iv")
            .commit()

        val key1 = LocalBackupKeyManager.getOrCreatePassphrase(context)
        val key2 = LocalBackupKeyManager.getOrCreatePassphrase(context)
        assertTrue(key1.isNotEmpty())
        assertTrue(key1.contentEquals(key2))

        val payload = MochiBackup.export(db, now, passphrase = key1, context = context)
        assertTrue(payload.encrypted)
        assertTrue(MochiBackup.isEncrypted(payload.json))
        assertFalse(payload.json.contains("保密餐厅"))
        assertFalse(payload.json.contains("保密自动备份备注"))
        assertFalse(payload.json.contains("wrapped-secret"))

        // 覆盖现有数据后再用设备密钥恢复，且本机防爆破状态不会被备份覆盖。
        repo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 9900L,
                categoryId = "cat-food-lunch",
                occurredAt = now,
            ),
        )
        assertEquals(2, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)

        val result = MochiBackup.restore(db, payload.json, passphrase = key2, context = context)
        assertEquals(29, result.tableCount)
        assertEquals(1, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)
        val prefs = context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        assertEquals(3, prefs.getInt("app_lock_failed_attempts", 0))
        assertEquals("wrapped-secret", prefs.getString("auto_backup_wrapped_key", null))

        // 解密出明文结构检查偏好快照也不包含 4 个新本机键
        val plainExport = MochiBackup.export(db, now, passphrase = null, context = context)
        val prefsJson = JSONObject(plainExport.json).getJSONObject("preferences").getJSONObject("mochi_prefs")
        assertFalse(prefsJson.has("app_lock_failed_attempts"))
        assertFalse(prefsJson.has("app_lock_lockout_until_ms"))
        assertFalse(prefsJson.has("auto_backup_wrapped_key"))
        assertFalse(prefsJson.has("auto_backup_wrapped_iv"))
    }
}
