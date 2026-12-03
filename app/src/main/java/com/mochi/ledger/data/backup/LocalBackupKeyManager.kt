package com.mochi.ledger.data.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 为本地自动备份提供设备绑定的默认加密口令。
 *
 * 在真实设备上使用 AndroidKeyStore 主密钥包裹随机口令并保存在私有偏好中；
 * 当测试环境（如 Robolectric JVM）没有 AndroidKeyStore 提供者时，退回私有 noBackupFilesDir 密钥文件。
 */
object LocalBackupKeyManager {
    private const val PREFS = "mochi_prefs"
    private const val KEY_WRAPPED = "auto_backup_wrapped_key"
    private const val KEY_IV = "auto_backup_wrapped_iv"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "mochi_auto_backup_master_v1"
    private const val FALLBACK_FILE = "mochi_auto_backup.key"
    private const val SECRET_BYTES = 32
    private const val GCM_TAG_BITS = 128

    @Synchronized
    fun getOrCreatePassphrase(context: Context): CharArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existingWrapped = prefs.getString(KEY_WRAPPED, null)
        val existingIv = prefs.getString(KEY_IV, null)
        if (existingWrapped != null && existingIv != null) {
            unwrapWithKeyStore(existingWrapped, existingIv)?.let { return it }
        }
        val keyStoreReady = runCatching { getOrCreateMasterKey() }.getOrNull()
        if (keyStoreReady != null) {
            val rawPassphrase = generatePassphrase()
            wrapAndStoreWithKeyStore(prefs, keyStoreReady, rawPassphrase)
            return rawPassphrase.toCharArray()
        }
        return getOrCreateFallbackPassphrase(context)
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun wrapAndStoreWithKeyStore(
        prefs: android.content.SharedPreferences,
        masterKey: SecretKey,
        passphrase: String,
    ) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val encrypted = cipher.doFinal(passphrase.toByteArray(StandardCharsets.UTF_8))
        prefs.edit()
            .putString(KEY_WRAPPED, Base64.getEncoder().encodeToString(encrypted))
            .putString(KEY_IV, Base64.getEncoder().encodeToString(cipher.iv))
            .commit()
    }

    private fun unwrapWithKeyStore(wrappedB64: String, ivB64: String): CharArray? = runCatching {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val masterKey = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey ?: return null
        val wrapped = Base64.getDecoder().decode(wrappedB64)
        val iv = Base64.getDecoder().decode(ivB64)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(wrapped)
        val chars = String(plain, StandardCharsets.UTF_8).toCharArray()
        plain.fill(0)
        chars
    }.getOrNull()

    private fun getOrCreateFallbackPassphrase(context: Context): CharArray {
        val file = File(context.noBackupFilesDir, FALLBACK_FILE)
        if (file.isFile) {
            val existing = file.readText(StandardCharsets.UTF_8).trim()
            if (existing.isNotEmpty()) return existing.toCharArray()
        }
        val created = generatePassphrase()
        file.parentFile?.mkdirs()
        file.writeText(created, StandardCharsets.UTF_8)
        return created.toCharArray()
    }

    private fun generatePassphrase(): String {
        val bytes = ByteArray(SECRET_BYTES).also { SecureRandom().nextBytes(it) }
        return Base64.getEncoder().encodeToString(bytes)
    }
}
