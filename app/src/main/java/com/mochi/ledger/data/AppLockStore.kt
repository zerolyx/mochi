package com.mochi.ledger.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 本地应用锁：只保存 PIN 的加盐摘要，不保存明文，并持久化防爆破失败计数与退避锁定。
 *
 * 新 PIN 强制 6–8 位数字，使用 PBKDF2-HMAC-SHA256 + 每条 PIN 随机盐；
 * 旧版 4–5 位或静态盐 SHA-256 摘要仍可验证，验证成功后原地升级摘要。
 */
object AppLockStore {
    sealed interface PinVerifyResult {
        data object Success : PinVerifyResult
        data class Invalid(
            val failedAttempts: Int,
            val remainingAttemptsBeforeLockout: Int,
        ) : PinVerifyResult
        data class LockedOut(val remainingSeconds: Long) : PinVerifyResult
    }

    private const val PREFS = "mochi_prefs"
    private const val KEY_PIN = "app_lock_pin_hash"
    private const val KEY_FAILED_ATTEMPTS = "app_lock_failed_attempts"
    private const val KEY_LOCKOUT_UNTIL_MS = "app_lock_lockout_until_ms"
    private const val PREFIX = "pbkdf2"
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val MIN_PIN_LENGTH = 6
    private const val MAX_PIN_LENGTH = 8
    private const val LOCKOUT_THRESHOLD = 5
    private const val MAX_LOCKOUT_MS = 300_000L
    private val legacyDigest = Regex("^[0-9a-f]{64}$")

    fun hasPin(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PIN, null) != null

    fun setPin(context: Context, pin: String) {
        require(pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }) {
            "PIN 需要 6-8 位数字"
        }
        storeHash(context, pin)
        resetLockout(context)
    }

    fun lockoutRemainingSeconds(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ): Long {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val until = prefs.getLong(KEY_LOCKOUT_UNTIL_MS, 0L)
        if (until <= nowMs) return 0L
        val rawRemaining = until - nowMs
        val clamped = rawRemaining.coerceAtMost(MAX_LOCKOUT_MS)
        if (rawRemaining > MAX_LOCKOUT_MS) {
            prefs.edit().putLong(KEY_LOCKOUT_UNTIL_MS, nowMs + MAX_LOCKOUT_MS).commit()
        }
        return (clamped + 999L) / 1000L
    }

    fun verify(context: Context, pin: String): Boolean =
        verifyWithLockout(context, pin) is PinVerifyResult.Success

    fun verifyWithLockout(
        context: Context,
        pin: String,
        nowMs: Long = System.currentTimeMillis(),
    ): PinVerifyResult {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val expected = prefs.getString(KEY_PIN, null) ?: return PinVerifyResult.Success
        val remainingSeconds = lockoutRemainingSeconds(context, nowMs)
        if (remainingSeconds > 0L) {
            return PinVerifyResult.LockedOut(remainingSeconds)
        }
        val matched = verifyStoredSecret(context, expected, pin)
        if (matched) {
            resetLockout(context)
            return PinVerifyResult.Success
        }
        val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val lockoutMs = lockoutDurationMs(attempts)
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, attempts)
        if (lockoutMs > 0L) {
            editor.putLong(KEY_LOCKOUT_UNTIL_MS, nowMs + lockoutMs)
        } else {
            editor.remove(KEY_LOCKOUT_UNTIL_MS)
        }
        editor.commit()
        return if (lockoutMs > 0L) {
            PinVerifyResult.LockedOut((lockoutMs + 999L) / 1000L)
        } else {
            PinVerifyResult.Invalid(
                failedAttempts = attempts,
                remainingAttemptsBeforeLockout = (LOCKOUT_THRESHOLD - attempts).coerceAtLeast(0),
            )
        }
    }

    fun clearPin(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_PIN)
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_UNTIL_MS)
            .commit()
    }

    private fun verifyStoredSecret(context: Context, expected: String, pin: String): Boolean {
        if (expected.startsWith("$PREFIX$")) {
            // PBKDF2（Android 上的 BouncyCastle 实现）不接受空密码，空输入直接返回 false。
            if (pin.isEmpty()) return false
            val parts = expected.split('$')
            if (parts.size != 4) return false
            val iterations = parts[1].toIntOrNull() ?: return false
            val salt = decode(parts[2]) ?: return false
            val hash = decode(parts[3]) ?: return false
            return MessageDigest.isEqual(hash, derive(pin, salt, iterations))
        }
        // 旧版静态盐摘要：验证通过立即原地升级为随机盐 PBKDF2，兼容旧 4–5 位 PIN。
        if (!legacyDigest.matches(expected)) return false
        val ok = MessageDigest.isEqual(expected.toByteArray(), legacyHash(pin).toByteArray())
        if (ok) storeHash(context, pin)
        return ok
    }

    private fun storeHash(context: Context, pin: String) {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt, ITERATIONS)
        val stored = listOf(
            PREFIX,
            ITERATIONS.toString(),
            Base64.getEncoder().encodeToString(salt),
            Base64.getEncoder().encodeToString(hash),
        ).joinToString("$")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PIN, stored)
            .commit()
    }

    private fun resetLockout(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_UNTIL_MS)
            .commit()
    }

    private fun lockoutDurationMs(attempts: Int): Long = when {
        attempts < LOCKOUT_THRESHOLD -> 0L
        attempts <= 7 -> 30_000L
        attempts <= 9 -> 120_000L
        else -> MAX_LOCKOUT_MS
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
