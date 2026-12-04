package com.mochi.ledger.domain

/**
 * 强类型领域错误：逐步取代 Repository 中直接抛出的裸中文字符串，
 * 以便 UI 层统一做本地化映射与友好提示。
 */
sealed interface DomainError {
    data class Validation(val key: String, val fallbackMessage: String) : DomainError
    data class NotFound(val entity: String) : DomainError
    data class Conflict(val key: String, val fallbackMessage: String) : DomainError
    data class Security(val key: String, val fallbackMessage: String) : DomainError
    data class Storage(val fallbackMessage: String) : DomainError
    data class AccountingInvariant(val fallbackMessage: String) : DomainError
    data class Unknown(val fallbackMessage: String) : DomainError
}
