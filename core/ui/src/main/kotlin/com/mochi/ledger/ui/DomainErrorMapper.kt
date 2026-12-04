package com.mochi.ledger.ui

import com.mochi.ledger.domain.DomainError

/**
 * 统一把领域错误转换为可读用户文案，后续国际化时可直接切换为 @StringRes 映射。
 */
fun DomainError.toUserMessage(): String = when (this) {
    is DomainError.Validation -> fallbackMessage
    is DomainError.NotFound -> "未找到对应的$entity"
    is DomainError.Conflict -> fallbackMessage
    is DomainError.Security -> fallbackMessage
    is DomainError.Storage -> fallbackMessage
    is DomainError.AccountingInvariant -> fallbackMessage
    is DomainError.Unknown -> fallbackMessage
}
