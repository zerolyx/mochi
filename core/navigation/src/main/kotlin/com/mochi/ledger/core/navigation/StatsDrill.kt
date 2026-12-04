package com.mochi.ledger.core.navigation

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Immutable
data class StatsDrill(
    val start: LocalDate,
    val endInclusive: LocalDate,
    val categoryId: String? = null,
    val merchant: String? = null,
    val accountId: String? = null,
    val source: String? = null,
    val type: String? = null,
    val contributionDimension: String? = null,
    val contributionKey: String? = null,
    val uncategorizedOnly: Boolean = false,
    val refundWindowStart: LocalDate? = null,
    val refundWindowEndInclusive: LocalDate? = null,
    val amountMinMinor: Long? = null,
    val amountMaxMinor: Long? = null,
    /** 分类下钻时是否包含子分类；父级汇总下钻默认包含。 */
    val includeChildren: Boolean = true,
    val excludeFixed: Boolean = false,
    val excludedOutlierExpenseIds: Set<String> = emptySet(),
    val categoryScopeIds: Set<String>? = null,
    val includeEntryIds: Set<String>? = null,
)

@Serializable
private data class StatsDrillPayload(
    val start: String,
    val endInclusive: String,
    val categoryId: String? = null,
    val merchant: String? = null,
    val accountId: String? = null,
    val source: String? = null,
    val type: String? = null,
    val contributionDimension: String? = null,
    val contributionKey: String? = null,
    val uncategorizedOnly: Boolean = false,
    val refundWindowStart: String? = null,
    val refundWindowEndInclusive: String? = null,
    val amountMinMinor: Long? = null,
    val amountMaxMinor: Long? = null,
    val includeChildren: Boolean = true,
    val excludeFixed: Boolean = false,
    val excludedOutlierExpenseIds: List<String> = emptyList(),
    val categoryScopeIds: List<String>? = null,
    val includeEntryIds: List<String>? = null,
)

object StatsDrillCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(drill: StatsDrill): String = json.encodeToString(
        StatsDrillPayload(
            start = drill.start.toString(),
            endInclusive = drill.endInclusive.toString(),
            categoryId = drill.categoryId,
            merchant = drill.merchant,
            accountId = drill.accountId,
            source = drill.source,
            type = drill.type,
            contributionDimension = drill.contributionDimension,
            contributionKey = drill.contributionKey,
            uncategorizedOnly = drill.uncategorizedOnly,
            refundWindowStart = drill.refundWindowStart?.toString(),
            refundWindowEndInclusive = drill.refundWindowEndInclusive?.toString(),
            amountMinMinor = drill.amountMinMinor,
            amountMaxMinor = drill.amountMaxMinor,
            includeChildren = drill.includeChildren,
            excludeFixed = drill.excludeFixed,
            excludedOutlierExpenseIds = drill.excludedOutlierExpenseIds.toList(),
            categoryScopeIds = drill.categoryScopeIds?.toList(),
            includeEntryIds = drill.includeEntryIds?.toList(),
        ),
    )

    fun decodeOrNull(raw: String?): StatsDrill? {
        val text = raw?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val dto = json.decodeFromString<StatsDrillPayload>(text)
            StatsDrill(
                start = LocalDate.parse(dto.start),
                endInclusive = LocalDate.parse(dto.endInclusive),
                categoryId = dto.categoryId,
                merchant = dto.merchant,
                accountId = dto.accountId,
                source = dto.source,
                type = dto.type,
                contributionDimension = dto.contributionDimension,
                contributionKey = dto.contributionKey,
                uncategorizedOnly = dto.uncategorizedOnly,
                refundWindowStart = dto.refundWindowStart?.let(LocalDate::parse),
                refundWindowEndInclusive = dto.refundWindowEndInclusive?.let(LocalDate::parse),
                amountMinMinor = dto.amountMinMinor,
                amountMaxMinor = dto.amountMaxMinor,
                includeChildren = dto.includeChildren,
                excludeFixed = dto.excludeFixed,
                excludedOutlierExpenseIds = dto.excludedOutlierExpenseIds.toSet(),
                categoryScopeIds = dto.categoryScopeIds?.toSet(),
                includeEntryIds = dto.includeEntryIds?.toSet(),
            )
        }.getOrNull()
    }
}
