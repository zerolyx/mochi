package com.mochi.ledger.data.backup

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.MochiDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class BackupPayload(
    val json: String,
    val tableCount: Int,
    val rowCount: Int,
    val createdAt: Long,
    val encrypted: Boolean = false,
)

data class RestoreResult(
    val tableCount: Int,
    val rowCount: Int,
)

/**
 * 整库 JSON 备份。恢复前完整解析并校验**全部**表，再在一个事务里替换；
 * 任何一步失败都回滚，旧账本保持不变。
 *
 * 文件格式：
 *   {schema, app, exportedAt, encrypted, tables?}              // 明文
 *   {schema, app, exportedAt, encrypted, kdf, cipher, payload} // AES-GCM 加密
 */
object MochiBackup {
    private const val SCHEMA = 2
    private const val SCHEMA_V1 = 1
    private const val MAX_BACKUP_BYTES = 32 * 1024 * 1024
    private const val KDF_ITERATIONS = 120_000
    private const val KDF_MIN_ITERATIONS = 10_000
    private const val KDF_MAX_ITERATIONS = 1_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private fun aadForSchema(schema: Int): String = "mochi-backup|schema=$schema"

    private val tablesV1 = listOf(
        "ledger",
        "account",
        "category",
        "tag",
        "entry",
        "entry_tag",
        "account_movement",
        "budget_month",
        "budget_category",
        "recurring_rule",
        "recurring_occurrence",
        "savings_goal",
        "savings_allocation",
        "loan",
        "loan_payment",
        "reimbursement",
        "reimbursement_receipt",
        "import_batch",
        "import_row",
        "entry_attachment",
        "trash_entry",
        "operation_log",
        "installment_plan",
        "installment_item",
    )

    private val tablesV2 = tablesV1 + listOf(
        "entry_split",
        "entry_payment",
        "entry_template",
        "import_category_rule",
        "hidden_memory",
    )

    private val tables = tablesV2

    fun export(
        db: MochiDatabase,
        now: Long = System.currentTimeMillis(),
        passphrase: CharArray? = null,
        context: Context? = null,
    ): BackupPayload {
        val sqlite = db.openHelper.writableDatabase
        val (tableObject, rows) = exportAllTables(sqlite)
        val tablesJson = tableObject.toString()
        require(tablesJson.toByteArray(StandardCharsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "数据超过 32 MiB，无法导出；请先归档旧数据"
        }
        // 模板和偏好在加密备份里也必须进入同一个认证载荷，不能留在外层明文。
        val payloadObject = JSONObject().put("tables", tableObject)
        val preferencesObject = context?.let { snapshotPreferences(it) }
        preferencesObject?.let { payloadObject.put("preferences", it) }
        val payloadJson = payloadObject.toString()
        require(payloadJson.toByteArray(StandardCharsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "备份超过 32 MiB，无法导出；请先归档旧数据"
        }

        val encrypted = passphrase != null && passphrase.isNotEmpty()
        val root = JSONObject()
            .put("schema", SCHEMA)
            .put("app", "mochi")
            .put("exportedAt", now)
            .put("encrypted", encrypted)
        if (encrypted) {
            writeEncryptedEnvelope(root, payloadJson, passphrase!!)
        } else {
            root.put("tables", tableObject)
            preferencesObject?.let { root.put("preferences", it) }
            root.put("checksum", sha256(tablesJson))
        }

        val json = root.toString()
        require(json.toByteArray(StandardCharsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "备份超过 32 MiB，无法导出；请先归档旧数据"
        }
        return BackupPayload(json, tables.size, rows, now, encrypted)
    }

    private fun exportAllTables(sqlite: androidx.sqlite.db.SupportSQLiteDatabase): Pair<JSONObject, Int> {
        val tableObject = JSONObject()
        var rows = 0
        sqlite.beginTransaction()
        try {
            tables.forEach { table ->
                val (array, count) = readTableRows(sqlite, table)
                tableObject.put(table, array)
                rows += count
            }
            sqlite.setTransactionSuccessful()
        } finally {
            sqlite.endTransaction()
        }
        return tableObject to rows
    }

    private fun readTableRows(sqlite: androidx.sqlite.db.SupportSQLiteDatabase, table: String): Pair<JSONArray, Int> {
        val array = JSONArray()
        var count = 0
        sqlite.query("SELECT * FROM $table").use { cursor ->
            val columns = cursor.columnNames
            while (cursor.moveToNext()) {
                array.put(cursorRowToJson(cursor, columns))
                count++
            }
        }
        return array to count
    }

    private fun cursorRowToJson(cursor: android.database.Cursor, columns: Array<String>): JSONObject {
        val row = JSONObject()
        columns.forEachIndexed { index, column ->
            when (cursor.getType(index)) {
                android.database.Cursor.FIELD_TYPE_NULL -> row.put(column, JSONObject.NULL)
                android.database.Cursor.FIELD_TYPE_INTEGER -> row.put(column, cursor.getLong(index))
                android.database.Cursor.FIELD_TYPE_FLOAT -> row.put(column, cursor.getDouble(index))
                android.database.Cursor.FIELD_TYPE_BLOB -> {
                    val encoded = Base64.getEncoder().encodeToString(cursor.getBlob(index))
                    row.put(column, JSONObject().put("__blob__", encoded))
                }
                else -> row.put(column, cursor.getString(index))
            }
        }
        return row
    }

    private fun writeEncryptedEnvelope(root: JSONObject, payloadJson: String, passphrase: CharArray) {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(passphrase, salt, KDF_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aadForSchema(SCHEMA).toByteArray(StandardCharsets.UTF_8))
        val cipherText = cipher.doFinal(payloadJson.toByteArray(StandardCharsets.UTF_8))
        root.put("payloadFormat", 2)
        root.put(
            "kdf",
            JSONObject()
                .put("algorithm", "PBKDF2WithHmacSHA256")
                .put("iterations", KDF_ITERATIONS)
                .put("salt", Base64.getEncoder().encodeToString(salt)),
        )
        root.put(
            "cipher",
            JSONObject()
                .put("algorithm", "AES/GCM/NoPadding")
                .put("iv", Base64.getEncoder().encodeToString(iv)),
        )
        root.put("payload", Base64.getEncoder().encodeToString(cipherText))
    }

    suspend fun restore(
        db: MochiDatabase,
        json: String,
        passphrase: CharArray? = null,
        context: Context? = null,
    ): RestoreResult {
        require(json.toByteArray(StandardCharsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "备份文件超过 32 MiB，拒绝恢复"
        }
        val root = runCatching { JSONObject(json) }.getOrElse { error("备份文件不是有效 JSON") }
        val backupSchema = root.optInt("schema", 0)
        require(backupSchema == SCHEMA_V1 || backupSchema == SCHEMA) {
            "备份版本不匹配，当前版本只支持 schema $SCHEMA_V1 或 $SCHEMA"
        }
        require(root.optString("app") == "mochi") { "这不是 Mochi 的备份文件" }
        val expectedTables = if (backupSchema == SCHEMA_V1) tablesV1 else tablesV2
        val (tablesObject, preferencesObject) = extractTablesAndPrefs(root, backupSchema, passphrase)
        val data = parseBackupTables(tablesObject, expectedTables)
        require(data["ledger"].orEmpty().isNotEmpty()) { "备份里没有账本，拒绝用空文件覆盖当前数据" }
        val parsedRows = data.values.sumOf { it.size }

        db.withTransaction {
            restoreTablesInTransaction(db.openHelper.writableDatabase, expectedTables, data, backupSchema)
        }
        if (context != null) {
            preferencesObject?.let { restorePreferences(context, it) }
        }
        return RestoreResult(expectedTables.size, parsedRows)
    }

    private fun extractTablesAndPrefs(
        root: JSONObject,
        backupSchema: Int,
        passphrase: CharArray?,
    ): Pair<JSONObject, JSONObject?> {
        val encrypted = root.optBoolean("encrypted", false)
        if (encrypted) {
            val payload = decryptTables(root, passphrase, aadForSchema(backupSchema))
            val nestedTables = payload.optJSONObject("tables")
            return if (nestedTables != null) {
                nestedTables to payload.optJSONObject("preferences")
            } else {
                payload to root.optJSONObject("preferences")
            }
        }
        val tablesObject = root.optJSONObject("tables") ?: error("备份缺少 tables")
        root.optString("checksum").takeIf { it.isNotBlank() }?.let { expected ->
            require(sha256(tablesObject.toString()) == expected) {
                "备份校验和不一致，文件可能被修改，拒绝恢复"
            }
        }
        return tablesObject to root.optJSONObject("preferences")
    }

    private fun parseBackupTables(
        tablesObject: JSONObject,
        expectedTables: List<String>,
    ): Map<String, List<JSONObject>> {
        val data = mutableMapOf<String, List<JSONObject>>()
        expectedTables.forEach { table ->
            require(tablesObject.has(table)) { "备份缺少表：$table，拒绝恢复" }
            val array = tablesObject.optJSONArray(table) ?: error("备份表格式错误：$table")
            data[table] = (0 until array.length()).map { index ->
                array.optJSONObject(index) ?: error("备份表 $table 第 ${index + 1} 行不是对象")
            }
        }
        return data
    }

    private fun restoreTablesInTransaction(
        sqlite: androidx.sqlite.db.SupportSQLiteDatabase,
        expectedTables: List<String>,
        data: Map<String, List<JSONObject>>,
        backupSchema: Int,
    ) {
        tablesV2.reversed().forEach { table -> sqlite.delete(table, null, null) }
        expectedTables.forEach { table ->
            data[table].orEmpty().forEach { row ->
                val values = rowToContentValues(row)
                require(sqlite.insert(table, SQLiteDatabase.CONFLICT_ABORT, values) != -1L) {
                    "恢复 $table 时写入失败，已回滚"
                }
            }
            val actual = sqlite.query("SELECT COUNT(*) FROM $table").use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
            require(actual == data[table].orEmpty().size) {
                "恢复 $table 后行数不一致，已回滚"
            }
        }
        if (backupSchema == SCHEMA_V1) {
            backfillSplitsAndPaymentsAfterRestore(sqlite)
        }
        sqlite.execSQL("INSERT INTO `entry_fts`(`entry_fts`) VALUES('rebuild')")
    }

    private fun rowToContentValues(row: JSONObject): ContentValues {
        val values = ContentValues()
        row.keys().forEach { key ->
            when (val value = row.get(key)) {
                null, JSONObject.NULL -> values.putNull(key)
                is Int -> values.put(key, value)
                is Long -> values.put(key, value)
                is Double -> values.put(key, value)
                is Boolean -> values.put(key, if (value) 1 else 0)
                is JSONObject -> {
                    val blob = value.optString("__blob__")
                    values.put(key, Base64.getDecoder().decode(blob))
                }
                else -> values.put(key, value.toString())
            }
        }
        return values
    }

    private fun backfillSplitsAndPaymentsAfterRestore(sqlite: androidx.sqlite.db.SupportSQLiteDatabase) {
        sqlite.query("SELECT id, splitsJson, paymentsJson FROM entry WHERE splitsJson != '' OR paymentsJson != ''").use { cursor ->
            while (cursor.moveToNext()) {
                val entryId = cursor.getString(0)
                val splitsJson = cursor.getString(1).orEmpty()
                val paymentsJson = cursor.getString(2).orEmpty()
                EntryMeta.splits(splitsJson).forEachIndexed { index, split ->
                    sqlite.execSQL(
                        "INSERT INTO entry_split(id, entryId, categoryId, amountMinor, sortOrder) VALUES(?, ?, ?, ?, ?)",
                        arrayOf<Any?>("$entryId:s:$index", entryId, split.categoryId, split.amountMinor, index),
                    )
                }
                EntryMeta.payments(paymentsJson).forEachIndexed { index, payment ->
                    sqlite.execSQL(
                        "INSERT INTO entry_payment(id, entryId, accountId, amountMinor, sortOrder) VALUES(?, ?, ?, ?, ?)",
                        arrayOf<Any?>("$entryId:p:$index", entryId, payment.accountId, payment.amountMinor, index),
                    )
                }
            }
        }
    }

    fun exportBytes(db: MochiDatabase, now: Long = System.currentTimeMillis()): ByteArray =
        export(db, now).json.toByteArray(StandardCharsets.UTF_8)

    fun isEncrypted(json: String): Boolean = runCatching {
        JSONObject(json).optBoolean("encrypted", false)
    }.getOrDefault(false)

    /**
     * 设备本机偏好：应用锁 PIN 摘要与开关、外部备份位置、当前账本与上次账户，只属于这台设备。
     * 导出时不带出（PIN 摘要可被离线爆破）；恢复时不覆盖（否则恢复会清掉本机 PIN，锁悄悄失效，或带入别人的 PIN 把自己锁死）。
     */
    private val DEVICE_LOCAL_PREF_KEYS = setOf(
        "app_lock_pin_hash",
        "app_lock_failed_attempts",
        "app_lock_lockout_until_ms",
        "app_lock",
        "auto_backup_wrapped_key",
        "auto_backup_wrapped_iv",
        "external_backup_tree",
        "external_backup_status",
        "selected_ledger",
        "last_account",
    )

    private fun isDeviceLocal(prefsName: String, key: String): Boolean =
        prefsName == "mochi_prefs" && key in DEVICE_LOCAL_PREF_KEYS

    private fun snapshotPreferences(context: Context): JSONObject {
        val root = JSONObject()
        listOf("mochi_prefs", "mochi_entry_templates").forEach { name ->
            val node = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                if (isDeviceLocal(name, key)) return@forEach
                when (value) {
                    is Set<*> -> node.put(key, JSONArray(value.toList()))
                    else -> node.put(key, value)
                }
            }
            root.put(name, node)
        }
        return root
    }

    /** 只替换备份覆盖的非本机键：先删除本机的非本机键，再回填备份；本机偏好保持不变。 */
    private fun restorePreferences(context: Context, root: JSONObject) {
        listOf("mochi_prefs", "mochi_entry_templates").forEach { name ->
            val node = root.optJSONObject(name) ?: return@forEach
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            prefs.all.keys.forEach { key -> if (!isDeviceLocal(name, key)) editor.remove(key) }
            node.keys().forEach { key ->
                if (isDeviceLocal(name, key)) return@forEach
                when (val value = node.get(key)) {
                    is JSONArray -> editor.putStringSet(
                        key,
                        (0 until value.length()).map { value.optString(it) }.toSet(),
                    )
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Double -> editor.putFloat(key, value.toFloat())
                    else -> editor.putString(key, value.toString())
                }
            }
            // 同步提交：恢复完成前不能让界面读到半截偏好（尤其是锁相关状态）。
            editor.commit()
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun encryptedLedgerCount(root: JSONObject, passphrase: CharArray): Int? {
        val schema = root.optInt("schema", SCHEMA)
        val payload = decryptTables(root, passphrase, aadForSchema(schema))
        return (payload.optJSONObject("tables") ?: payload).optJSONArray("ledger")?.length()
    }

    private fun decryptTables(root: JSONObject, passphrase: CharArray?, aad: String): JSONObject {
        val pwd = passphrase ?: error("这是加密备份，请输入密码")
        require(pwd.isNotEmpty()) { "这是加密备份，请输入密码" }
        val kdf = root.optJSONObject("kdf") ?: error("备份缺少密钥信息")
        require(kdf.optString("algorithm") == "PBKDF2WithHmacSHA256") { "不支持的密钥算法" }
        val iterations = kdf.optInt("iterations", 0)
        require(iterations in KDF_MIN_ITERATIONS..KDF_MAX_ITERATIONS) { "备份迭代次数不合法" }
        val salt = runCatching { Base64.getDecoder().decode(kdf.optString("salt")) }
            .getOrElse { error("备份盐值损坏") }
        val cipherInfo = root.optJSONObject("cipher") ?: error("备份缺少加密信息")
        require(cipherInfo.optString("algorithm") == "AES/GCM/NoPadding") { "不支持的加密算法" }
        val iv = runCatching { Base64.getDecoder().decode(cipherInfo.optString("iv")) }
            .getOrElse { error("备份 IV 损坏") }
        val payload = runCatching { Base64.getDecoder().decode(root.optString("payload")) }
            .getOrElse { error("备份密文损坏") }

        val key = deriveKey(pwd, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
        val bytes = runCatching { cipher.doFinal(payload) }
            .getOrElse { error("密码错误或备份文件已损坏") }
        require(bytes.size <= MAX_BACKUP_BYTES) { "备份解密后超过 32 MiB，拒绝恢复" }
        return runCatching { JSONObject(String(bytes, StandardCharsets.UTF_8)) }
            .getOrElse { error("备份内容不是有效 JSON") }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int) =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(passphrase, salt, iterations, 256))
            .let { SecretKeySpec(it.encoded, "AES") }
}
