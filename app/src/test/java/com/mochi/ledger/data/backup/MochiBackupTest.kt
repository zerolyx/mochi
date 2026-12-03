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
class MochiBackupTest {
    private lateinit var db: MochiDatabase
    private lateinit var repo: MochiRepository
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = LocalDate.of(2026, 10, 31).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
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

    private fun addExpense(amount: Long = 1800) = runBlocking {
        val ledger = repo.ledgersNow().first()
        repo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = amount,
                categoryId = "cat-food-lunch",
                occurredAt = now,
                merchant = "食堂",
            ),
        )
    }

    @Test
    fun exportAndRestoreRoundTrip() = runBlocking {
        val ledger = repo.ledgersNow().first()
        addExpense(1800)
        val payload = MochiBackup.export(db, now)
        assertTrue(payload.rowCount > 0)
        assertEquals(29, payload.tableCount)

        addExpense(5000)
        assertEquals(2, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)

        val result = MochiBackup.restore(db, payload.json)
        assertEquals(29, result.tableCount)
        assertEquals(1, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)
        assertEquals(1, repo.ledgersNow().size)
    }

    @Test
    fun invalidBackupDoesNotClearCurrentData() = runBlocking {
        val ledger = repo.ledgersNow().first()
        addExpense()
        val before = repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size

        val bad = runCatching { MochiBackup.restore(db, "{not json") }
        assertTrue(bad.isFailure)
        assertEquals(before, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)

        val wrongSchema = runCatching {
            MochiBackup.restore(db, """{"schema":99,"app":"mochi","tables":{}}""")
        }
        assertTrue(wrongSchema.isFailure)
        assertEquals(before, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)
    }

    @Test
    fun emptyLedgerBackupIsRejected() = runBlocking {
        addExpense()
        val bad = runCatching {
            MochiBackup.restore(
                db,
                """{"schema":1,"app":"mochi","tables":{"ledger":[],"account":[],"category":[],"entry":[],"account_movement":[]}}""",
            )
        }
        assertTrue(bad.isFailure)
        assertEquals(1, repo.ledgersNow().size)
    }

    @Test
    fun missingAnyTableIsRejectedAndCurrentRowsSurvive() = runBlocking {
        val ledger = repo.ledgersNow().first()
        addExpense()
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO tag (id, ledgerId, name, createdAt) VALUES ('tag-1', '${ledger.id}', '出差', $now)",
        )
        val payload = MochiBackup.export(db, now)
        val root = JSONObject(payload.json)
        root.getJSONObject("tables").remove("tag")

        val attempt = runCatching { MochiBackup.restore(db, root.toString()) }

        assertTrue("缺任意一张表都必须拒绝", attempt.isFailure)
        assertEquals(1, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)
        val tags = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM tag").use {
            it.moveToFirst()
            it.getInt(0)
        }
        assertEquals(1, tags)
    }

    @Test
    fun plaintextChecksumRejectsTamperedAmount() = runBlocking {
        addExpense(1800)
        val payload = MochiBackup.export(db, now)
        val root = JSONObject(payload.json)
        root.getJSONObject("tables").getJSONArray("entry").getJSONObject(0).put("amountMinor", 1L)
        val attempt = runCatching { MochiBackup.restore(db, root.toString()) }
        assertTrue("校验和被修改后必须拒绝恢复", attempt.isFailure)
    }

    @Test
    fun encryptedBackupProtectsTemplatesAndPreferences() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("mochi_entry_templates", Context.MODE_PRIVATE).edit()
            .putString(
                "templates",
                """[{"id":"t1","name":"食堂午餐","type":"expense","amountMinor":1800,"merchant":"食堂","note":"秘密备注"}]""",
            )
            .commit()
        context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit()
            .putString("private_hint", "秘密偏好")
            .commit()
        addExpense(1800)

        val payload = MochiBackup.export(db, now, "correct-horse".toCharArray(), context)
        assertTrue(payload.encrypted)
        assertFalse("加密外层不能出现模板商户", payload.json.contains("食堂"))
        assertFalse("加密外层不能出现模板备注", payload.json.contains("秘密备注"))
        assertFalse("加密外层不能出现偏好明文", payload.json.contains("秘密偏好"))

        context.getSharedPreferences("mochi_entry_templates", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).edit().clear().commit()

        val result = MochiBackup.restore(db, payload.json, "correct-horse".toCharArray(), context)
        assertEquals(29, result.tableCount)
        val restoredTemplates = context.getSharedPreferences("mochi_entry_templates", Context.MODE_PRIVATE)
            .getString("templates", "").orEmpty()
        assertTrue(restoredTemplates.contains("食堂午餐"))
        assertTrue(restoredTemplates.contains("秘密备注"))
        assertEquals(
            "秘密偏好",
            context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE).getString("private_hint", null),
        )
    }

    @Test
    fun encryptedBackupRoundTripsAndWrongPasswordDoesNotTouchDatabase() = runBlocking {
        val ledger = repo.ledgersNow().first()
        addExpense(1800)
        val payload = MochiBackup.export(db, now, "correct-horse".toCharArray())
        assertTrue(payload.encrypted)
        assertFalse("加密备份不能包含商户明文", payload.json.contains("食堂"))
        val envelope = JSONObject(payload.json)
        assertEquals(1, MochiBackup.encryptedLedgerCount(envelope, "correct-horse".toCharArray()))
        assertTrue(runCatching { MochiBackup.encryptedLedgerCount(envelope, "wrong".toCharArray()) }.isFailure)
        assertTrue(MochiBackup.isEncrypted(payload.json))

        addExpense(5000)
        assertEquals(2, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)

        val wrong = runCatching { MochiBackup.restore(db, payload.json, "wrong".toCharArray()) }
        assertTrue(wrong.isFailure)
        assertEquals("错误密码不能改动当前库", 2, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)

        val noPassword = runCatching { MochiBackup.restore(db, payload.json) }
        assertTrue(noPassword.isFailure)
        assertEquals(2, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)

        val result = MochiBackup.restore(db, payload.json, "correct-horse".toCharArray())
        assertEquals(29, result.tableCount)
        assertEquals(1, repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).size)
    }

    @Test
    fun legacySchema1PlaintextAndEncryptedBackupsRestoreWithSplitAndFtsBackfill() = runBlocking {
        val ledger = repo.ledgersNow().first()
        val accounts = repo.accountsNow()
        repo.addEntry(
            NewEntry(
                ledgerId = ledger.id,
                type = EntryType.EXPENSE,
                amountMinor = 3000L,
                categoryId = "cat-food-lunch",
                primaryAccountId = accounts.first().id,
                occurredAt = now,
                merchant = "BlueBottle Coffee",
                splitsJson = """[{"categoryId":"cat-food-lunch","amountMinor":2000},{"categoryId":"cat-food-drink","amountMinor":1000}]""",
                paymentsJson = "[{\"accountId\":\"${accounts[0].id}\",\"amountMinor\":1800}," +
                    "{\"accountId\":\"${accounts[1].id}\",\"amountMinor\":1200}]",
            ),
        )
        val v2Root = JSONObject(MochiBackup.export(db, now).json)
        val v2Tables = v2Root.getJSONObject("tables")
        val v1Tables = JSONObject()
        val v2Only = setOf("entry_split", "entry_payment", "entry_template", "import_category_rule", "hidden_memory")
        v2Tables.keys().forEach { key -> if (key !in v2Only) v1Tables.put(key, v2Tables.get(key)) }

        val plaintextV1 = JSONObject()
            .put("schema", 1)
            .put("app", "mochi")
            .put("exportedAt", now)
            .put("encrypted", false)
            .put("tables", v1Tables)
            .toString()

        val plainResult = MochiBackup.restore(db, plaintextV1)
        assertEquals(24, plainResult.tableCount)
        val entryId = repo.entriesForMonth(ledger.id, YearMonth.of(2026, 10)).single().id
        assertEquals(2, db.entrySplitDao().forEntry(entryId).size)
        assertEquals(2, db.entryPaymentDao().forEntry(entryId).size)
        assertEquals(listOf(entryId), db.entryDao().searchFtsIds("BlueBottle"))

        // Also test encrypted schema v1 payload with AAD="mochi-backup|schema=1"
        val salt = ByteArray(16) { 0x11 }
        val iv = ByteArray(12) { 0x22 }
        val key = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(javax.crypto.spec.PBEKeySpec("v1-pass".toCharArray(), salt, 10_000, 256))
            .let { javax.crypto.spec.SecretKeySpec(it.encoded, "AES") }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv))
        cipher.updateAAD("mochi-backup|schema=1".toByteArray(Charsets.UTF_8))
        val innerPayload = JSONObject().put("tables", v1Tables).toString().toByteArray(Charsets.UTF_8)
        val encV1 = JSONObject()
            .put("schema", 1)
            .put("app", "mochi")
            .put("exportedAt", now)
            .put("encrypted", true)
            .put("kdf", JSONObject().put("algorithm", "PBKDF2WithHmacSHA256").put("iterations", 10_000)
                .put("salt", java.util.Base64.getEncoder().encodeToString(salt)))
            .put("cipher", JSONObject().put("algorithm", "AES/GCM/NoPadding")
                .put("iv", java.util.Base64.getEncoder().encodeToString(iv)))
            .put("payload", java.util.Base64.getEncoder().encodeToString(cipher.doFinal(innerPayload)))
            .toString()

        val encResult = MochiBackup.restore(db, encV1, "v1-pass".toCharArray())
        assertEquals(24, encResult.tableCount)
        assertEquals(2, db.entrySplitDao().forEntry(entryId).size)
        assertEquals(2, db.entryPaymentDao().forEntry(entryId).size)
        assertEquals(listOf(entryId), db.entryDao().searchFtsIds("BlueBottle"))
    }
}
