package com.mochi.ledger.domain

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SuspendRunCatchingTest {
    @Test
    fun rethrowsCancellationException() {
        var threw = false
        try {
            suspendRunCatching<Unit> { throw CancellationException("cancelled") }
        } catch (_: CancellationException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun wrapsNonCancellationExceptionAsFailure() {
        val result = suspendRunCatching<Int> { error("boom") }
        assertTrue(result.isFailure)
        assertEquals("boom", result.exceptionOrNull()?.message)
    }
}
