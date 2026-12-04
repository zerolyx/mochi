package com.mochi.ledger.feature.manage

import kotlinx.coroutines.CancellationException

internal inline fun <T> suspendRunCatching(block: () -> T): Result<T> =
    runCatching(block).onFailure { if (it is CancellationException) throw it }
