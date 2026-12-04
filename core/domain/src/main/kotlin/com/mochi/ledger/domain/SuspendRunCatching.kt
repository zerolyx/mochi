package com.mochi.ledger.domain

import kotlin.coroutines.cancellation.CancellationException

/**
 * 协程安全包装：保留结构化并发取消语义，绝不吞掉 [CancellationException]。
 */
inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (@Suppress("TooGenericExceptionCaught") t: Throwable) {
    Result.failure(t)
}
