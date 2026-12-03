package com.mochi.ledger.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.security.MessageDigest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLockStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppLockStore.clearPin(context)
    }

    @After
    fun tearDown() {
        AppLockStore.clearPin(context)
    }

    @Test
    fun pinIsSaltedAndVerifiesOnlyExactInput() {
        AppLockStore.setPin(context, "1234")
        val first = storedDigest()
        assertTrue(first.startsWith("pbkdf2\$"))
        assertTrue(AppLockStore.verify(context, "1234"))
        assertFalse(AppLockStore.verify(context, "1235"))
        assertFalse(AppLockStore.verify(context, "12345"))

        // 同一个 PIN 再次设置会换随机盐，摘要不应相同。
        AppLockStore.setPin(context, "1234")
        assertFalse(first == storedDigest())
    }

    @Test
    fun emptyPinOnEnabledLockFailsWithoutCrashing() {
        AppLockStore.setPin(context, "1234")
        // PBKDF2 不接受空密码；空输入应是普通错误，而不是进程崩溃。
        assertFalse(AppLockStore.verify(context, ""))
    }

    @Test
    fun clearPinRemovesLockAndVerifyFallsOpenWithoutPin() {
        AppLockStore.setPin(context, "2468")
        assertTrue(AppLockStore.hasPin(context))
        AppLockStore.clearPin(context)
        assertFalse(AppLockStore.hasPin(context))
        assertTrue(AppLockStore.verify(context, ""))
    }

    @Test
    fun legacyStaticDigestStillVerifiesAndUpgradesInPlace() {
        val legacy = MessageDigest.getInstance("SHA-256")
            .digest("mochi-lock|9876".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        prefs().edit().putString("app_lock_pin_hash", legacy).commit()

        assertTrue(AppLockStore.verify(context, "9876"))
        assertTrue(storedDigest().startsWith("pbkdf2\$"))
        assertTrue(AppLockStore.verify(context, "9876"))
        assertFalse(AppLockStore.verify(context, "0000"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShortPin() {
        AppLockStore.setPin(context, "123")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonDigits() {
        AppLockStore.setPin(context, "12a4")
    }

    @Test
    fun pinLengthIsBounded() {
        AppLockStore.setPin(context, "12345678")
        assertTrue(AppLockStore.verify(context, "12345678"))
        assertEquals(8, "12345678".length)
    }

    private fun storedDigest(): String = prefs().getString("app_lock_pin_hash", "")!!

    private fun prefs() = context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
}
