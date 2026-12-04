package com.mochi.ledger.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.data.MochiDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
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
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LegacyBackupImporterTest {
    private lateinit var db: MochiDatabase
    private val zone = ZoneId.of("Asia/Shanghai")
    private val at: Long = LocalDateTime.of(2026, 1, 5, 10, 30).atZone(zone).toInstant().toEpochMilli()
    private val opening: Long = LocalDate.of(2026, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, MochiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun schema6BackupMapsBalancesBudgetsAndRelations() = runBlocking {
        val json = backup(schema = 6, tables = schema6Tables(), passphrase = null)
        val report = LegacyBackupImporter.import(db, json)

        assertEquals(6, report.sourceSchemaVersion)
        assertEquals(3, report.tableCounts["entry"])
        assertEquals(4, report.tableCounts["account_movement"])
        assertEquals(1, count("reimbursement_receipt"))
        assertEquals(1, count("budget_month"))
        assertEquals(1, count("budget_category"))
        assertEquals(0, count("tag"))

        // A1: 10000 - 1800 - 1000 + 500(adjustment) = 7700；A2: 5000 + 1000 = 6000
        assertEquals(7700L, db.accountDao().assetTotalNow())
        // A2 includeInNetWorth=false，不应进入负债合计与净资产
        assertEquals(0L, db.accountDao().liabilityTotalNow())
        val a1 = db.accountDao().allNow().first { it.id == "acc-asset" }
        val a2 = db.accountDao().allNow().first { it.id == "acc-liability" }
        assertTrue(a1.includeInNetWorth)
        assertFalse(a2.includeInNetWorth)

        val dateOnly = db.entryDao().byId("e-date")!!
        assertTrue("旧版没有 timeKnown，导入后按 true 保留并给出警告", dateOnly.timeKnown)
        assertTrue(report.warnings.any { it.contains("timeKnown") })

        val transfer = db.entryDao().byId("e-transfer")!!
        assertTrue(transfer.affectsAssets)
        assertEquals("transfer", transfer.type)
    }

    @Test
    fun schema12EncryptedBackupImportsTagsAndImportAudit() = runBlocking {
        val json = backup(schema = 12, tables = schema12Tables(), passphrase = "old-pass-123")
        assertTrue(json.contains("\"encrypted\":true"))
        assertFalse("密文不能包含商户明文", json.contains("食堂"))

        val wrong = runCatching { LegacyBackupImporter.import(db, json, "wrong".toCharArray()) }
        assertTrue(wrong.isFailure)
        assertEquals(0, count("ledger"))

        val report = LegacyBackupImporter.import(db, json, "old-pass-123".toCharArray())
        assertEquals(12, report.sourceSchemaVersion)
        assertEquals(1, count("ledger"))
        assertEquals(3, count("entry"))
        assertEquals(1, count("tag"))
        assertEquals(1, count("entry_tag"))
        assertEquals(1, count("import_batch"))
        assertEquals(1, count("import_row"))
        assertEquals(1, count("reimbursement_receipt"))

        val tag = db.openHelper.readableDatabase.query("SELECT name FROM tag").use {
            it.moveToFirst(); it.getString(0)
        }
        assertEquals("出差", tag)
    }

    private fun count(table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst(); it.getInt(0)
        }

    // ------------------------------------------------------------ fixtures

    private fun schema6Tables(): Map<String, JSONObject> {
        val e1 = at
        val e2 = at + 60_000
        val e3 = at + 120_000
        return mapOf(
            "ledger" to t(
                listOf("id", "name", "description", "createdAt", "archived"),
                listOf(listOf("l1", "日常", "旧账本", at, 0)),
            ),
            "account" to t(
                listOf(
                    "id", "displayName", "accountType", "subtype", "openingBalanceMinor",
                    "openingDate", "includeInNetWorth", "createdAt", "archived", "sortOrder",
                ),
                listOf(
                    listOf("acc-asset", "银行卡", "asset", "bank", 10000, opening, 1, at, 0, 0),
                    listOf("acc-liability", "信用卡", "liability", "credit_card", 5000, opening, 0, at, 0, 1),
                ),
            ),
            "category" to t(
                listOf("id", "ledgerId", "parentId", "entryType", "name", "iconKey", "sortOrder", "isSystem", "isArchived", "createdAt"),
                listOf(listOf("cat-food", "l1", null, "expense", "餐饮", "food", 0, 0, 0, at)),
            ),
            "ledger_entry" to t(
                listOf(
                    "id", "ledgerId", "entryType", "amountMinor", "categoryId",
                    "primaryAccountId", "counterAccountId", "occurredAt", "merchant",
                    "note", "source", "externalKey", "importBatchId", "createdAt", "updatedAt",
                ),
                listOf(
                    listOf("e-expense", "l1", "expense", 1800, "cat-food", "acc-asset", null, e1, "食堂", "", "manual", null, null, at, at),
                    listOf(
                        "e-transfer", "l1", "transfer", 1000, null, "acc-asset",
                        "acc-liability", e2, "还款", "", "manual", null, null, at, at,
                    ),
                    listOf(
                        "e-date", "l1", "expense", 500, "cat-food", "acc-asset",
                        null, e3, "只有日期", "", "import", "ext-1", "batch-old", at, at,
                    ),
                ),
            ),
            "account_movement" to t(
                listOf("id", "accountId", "entryId", "occurredAt", "deltaMinor", "movementRole", "note"),
                listOf(
                    listOf("m1", "acc-asset", "e-expense", e1, -1800, "primary", "支出"),
                    listOf("m2", "acc-asset", "e-transfer", e2, -1000, "primary", "转账"),
                    listOf("m3", "acc-liability", "e-transfer", e2, 1000, "counter", "转入"),
                ),
            ),
            "budget" to t(
                listOf("id", "ledgerId", "periodMonth", "scope", "categoryId", "amountMinor", "createdAt"),
                listOf(
                    listOf("b1", "l1", "2026-01", "total", null, 50000, at),
                    listOf("b2", "l1", "2026-01", "category", "cat-food", 10000, at),
                ),
            ),
            "recurring_rule" to t(
                listOf(
                    "id", "ledgerId", "name", "entryType", "amountMinor", "categoryId",
                    "primaryAccountId", "counterAccountId", "merchant", "note",
                    "frequency", "intervalCount", "startAt", "endAt", "nextDueAt", "paused", "createdAt",
                ),
                listOf(
                    listOf(
                        "r1", "l1", "房租", "expense", 30000, "cat-food",
                        "acc-asset", null, "", "", "monthly", 1, opening, null, opening, 0, at,
                    ),
                ),
            ),
            "recurring_occurrence" to t(
                listOf("id", "ruleId", "dueAt", "status", "entryId", "createdAt"),
                listOf(listOf("o1", "r1", opening, "confirmed", null, at)),
            ),
            "savings_goal" to t(
                listOf("id", "ledgerId", "name", "targetMinor", "accountId", "targetDate", "note", "isArchived", "createdAt"),
                listOf(listOf("g1", "l1", "旅行", 100000, "acc-asset", null, "", 0, at)),
            ),
            "savings_contribution" to t(
                listOf("id", "goalId", "entryId", "amountMinor", "createdAt"),
                listOf(listOf("s1", "g1", "e-transfer", 1000, at)),
            ),
            "reimbursement" to t(
                listOf(
                    "id", "ledgerId", "entryId", "accountId", "amountMinor",
                    "title", "note", "status", "settledEntryId", "settledAt", "createdAt",
                ),
                listOf(listOf("rm1", "l1", "e-expense", "acc-asset", 1800, "垫付", "", "settled", "e-transfer", at, at)),
            ),
            "balance_adjustment" to t(
                listOf("id", "accountId", "deltaMinor", "targetMinor", "note", "createdAt"),
                listOf(listOf("a1", "acc-asset", 500, 7700, "校准", at)),
            ),
        )
    }

    private fun schema12Tables(): Map<String, JSONObject> {
        val base = schema6Tables().toMutableMap()
        base["reimbursement_settlement"] = t(
            listOf("id", "reimbursementId", "entryId", "accountId", "amountMinor", "occurredAt", "createdAt"),
            listOf(listOf("rs1", "rm1", "e-transfer", "acc-asset", 1800, at, at)),
        )
        base["import_batch"] = t(
            listOf(
                "id", "ledgerId", "source", "fileName", "fileSha256", "status",
                "createdAt", "totalRows", "parsedRows", "importedCount",
                "excludedCount", "duplicateCount", "errorCount", "undoneAt", "undoneCount",
            ),
            listOf(listOf("ib1", "l1", "wechat", "账单.csv", "sha", "committed", at, 3, 3, 2, 0, 1, 0, 0, 0)),
        )
        base["import_row"] = t(
            listOf(
                "id", "batchId", "rowIndex", "rawLine", "occurredAt", "amountMinor",
                "direction", "counterparty", "product", "rawCategory", "paymentMethod",
                "kind", "entryType", "accountId", "counterAccountId", "categoryId",
                "finalMerchant", "finalNote", "finalCategoryName", "finalAccountName",
                "finalCounterAccountName", "linkedEntryId", "status", "issue",
                "detail", "entryId", "undoStatus",
            ),
            listOf(
                listOf(
                    "ir1", "ib1", 1, "2026-01-05,食堂", at, 500, "支出", "食堂",
                    "午饭", "餐饮", "银行卡", "expense", "expense", "acc-asset", null,
                    "cat-food", "食堂", "午饭", "餐饮", "银行卡", null, null,
                    "imported", "", "", "e-date", "none",
                ),
            ),
        )
        base["tag"] = t(
            listOf("id", "ledgerId", "name", "colorKey", "sortOrder", "createdAt"),
            listOf(listOf("tag-1", "l1", "出差", "blue", 0, at)),
        )
        base["entry_tag"] = t(
            listOf("entryId", "tagId"),
            listOf(listOf("e-expense", "tag-1")),
        )
        return base
    }

    private fun t(columns: List<String>, rows: List<List<Any?>>): JSONObject {
        val cols = JSONArray().apply { columns.forEach { put(it) } }
        val data = JSONArray().apply {
            rows.forEach { row ->
                put(JSONArray().apply { row.forEach { put(it ?: JSONObject.NULL) } })
            }
        }
        return JSONObject().put("columns", cols).put("rows", data)
    }

    private fun backup(schema: Int, tables: Map<String, JSONObject>, passphrase: String?): String {
        val tablesObject = JSONObject().apply { tables.forEach { (name, node) -> put(name, node) } }
        val root = JSONObject()
            .put("format", "mochi-backup")
            .put("version", 2)
            .put("schemaVersion", schema)
            .put("createdAt", at)
        if (passphrase == null) {
            return root.put("encrypted", false).put("tables", tablesObject).toString()
        }
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, 120_000, 256))
            .let { SecretKeySpec(it.encoded, "AES") }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val payload = cipher.doFinal(tablesObject.toString().toByteArray(StandardCharsets.UTF_8))
        return root
            .put("encrypted", true)
            .put(
                "kdf",
                JSONObject()
                    .put("algorithm", "PBKDF2WithHmacSHA256")
                    .put("iterations", 120_000)
                    .put("salt", Base64.getEncoder().encodeToString(salt)),
            )
            .put(
                "cipher",
                JSONObject()
                    .put("algorithm", "AES/GCM/NoPadding")
                    .put("iv", Base64.getEncoder().encodeToString(iv)),
            )
            .put("payload", Base64.getEncoder().encodeToString(payload))
            .toString()
    }
}
