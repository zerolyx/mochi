package com.mochi.ledger.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 本地应用锁：只保存 PIN 的加盐摘要，不保存明文。
 *
 * 新 PIN 使用 PBKDF2-HMAC-SHA256 + 每条 PIN 随机盐；旧版静态盐 SHA-256 摘要
 * 仍可验证，验证成功后原地升级，避免用户重设 PIN。
 */
object AppLockStore {
    private const val PREFS = "mochi_prefs"
    private const val KEY_PIN = "app_lock_pin_hash"
    private const val PREFIX = "pbkdf2"
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private val legacyDigest = Regex("^[0-9a-f]{64}$")

    fun hasPin(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PIN, null) != null

    fun setPin(context: Context, pin: String) {
        require(pin.length in 4..8 && pin.all { it.isDigit() }) { "PIN 需要 4-8 位数字" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt, ITERATIONS)
        val stored = listOf(
            PREFIX,
            ITERATIONS.toString(),
            Base64.getEncoder().encodeToString(salt),
            Base64.getEncoder().encodeToString(hash),
        ).joinToString("\$")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PIN, stored)
            .commit()
    }

    fun verify(context: Context, pin: String): Boolean {
        val expected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PIN, null) ?: return true
        if (expected.startsWith(PREFIX + "\$")) {
            // PBKDF2（Android 上的 BouncyCastle 实现）不接受空密码，会抛
            // IllegalArgumentException("password empty")；空输入只是错 PIN，
            // 必须在进入派生函数前返回，避免解锁按钮把整个进程打崩。
            if (pin.isEmpty()) return false
            val parts = expected.split('$')
            if (parts.size != 4) return false
            val iterations = parts[1].toIntOrNull() ?: return false
            val salt = decode(parts[2]) ?: return false
            val hash = decode(parts[3]) ?: return false
            return MessageDigest.isEqual(hash, derive(pin, salt, iterations))
        }
        // 旧版摘要没有随机盐；验证通过立即升级，失败也按普通错 PIN 处理。
        if (!legacyDigest.matches(expected)) return false
        val ok = MessageDigest.isEqual(expected.toByteArray(), legacyHash(pin).toByteArray())
        if (ok) setPin(context, pin)
        return ok
    }

    fun clearPin(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PIN).commit()
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun decode(value: String): ByteArray? =
        runCatching { Base64.getDecoder().decode(value) }.getOrNull()

    private fun legacyHash(pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(("mochi-lock|$pin").toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
