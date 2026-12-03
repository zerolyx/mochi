package com.mochi.ledger.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DomainResultTest {
    @Test
    fun mapsSuccessAndPreservesFailure() {
        val ok: DomainResult<Int> = DomainResult.Success(21)
        assertEquals(42, ok.map { it * 2 }.getOrNull())

        var captured: DomainError? = null
        val err: DomainResult<Int> = DomainResult.Failure(DomainError.NotFound("entry"))
        err.map { it * 2 }.onFailure { captured = it }
        assertNull(err.getOrNull())
        assertEquals(DomainError.NotFound("entry"), captured)
    }
}
