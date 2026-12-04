package com.mochi.ledger.feature.bills

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.listSaver
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.data.MonthEntriesSnapshot
import com.mochi.ledger.data.TagEntity
import java.time.LocalDate
import java.time.YearMonth

@Immutable
data class BillsUiState(
    val ledgers: List<LedgerEntity> = emptyList(),
    val selectedLedger: LedgerEntity? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val accounts: List<AccountWithBalance> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val importBatches: List<ImportBatchEntity> = emptyList(),
    val monthEntriesSnapshot: MonthEntriesSnapshot? = null,
    val month: YearMonth = YearMonth.now(),
    val monthStartDay: Int = 1,
    val weekStartMonday: Boolean = true,
    val ready: Boolean = false,
)

@Immutable
data class BillsFilter(
    val type: String = "all",
    val query: String = "",
    val categoryId: String? = null,
    val accountId: String? = null,
    val source: String? = null,
    val amountMinMinor: Long? = null,
    val amountMaxMinor: Long? = null,
    val tagId: String? = null,
    val allTime: Boolean = false,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
) {
    fun hasNarrowingFilters(selectedBatchId: String?): Boolean =
        type != "all" ||
            query.isNotBlank() ||
            categoryId != null ||
            accountId != null ||
            source != null ||
            amountMinMinor != null ||
            amountMaxMinor != null ||
            tagId != null ||
            allTime ||
            startDate != null ||
            endDate != null ||
            selectedBatchId != null
}

val BillsFilterSaver = listSaver<BillsFilter, String>(
    save = { filter ->
        listOf(
            filter.type,
            filter.query,
            filter.categoryId.orEmpty(),
            filter.accountId.orEmpty(),
            filter.source.orEmpty(),
            filter.amountMinMinor?.toString().orEmpty(),
            filter.amountMaxMinor?.toString().orEmpty(),
            filter.tagId.orEmpty(),
            filter.allTime.toString(),
            filter.startDate?.toString().orEmpty(),
            filter.endDate?.toString().orEmpty(),
        )
    },
    restore = { values ->
        fun nullable(index: Int): String? = values.getOrNull(index)?.takeIf(String::isNotEmpty)
        BillsFilter(
            type = nullable(0) ?: "all",
            query = values.getOrNull(1).orEmpty(),
            categoryId = nullable(2),
            accountId = nullable(3),
            source = nullable(4),
            amountMinMinor = nullable(5)?.toLongOrNull(),
            amountMaxMinor = nullable(6)?.toLongOrNull(),
            tagId = nullable(7),
            allTime = values.getOrNull(8) == "true",
            startDate = nullable(9)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            endDate = nullable(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
    },
)

@Immutable
data class BillsCallbacks(
    val onBack: () -> Unit,
    val onOpenDetail: (String) -> Unit,
    val onOpenEntry: () -> Unit,
    val onEditEntry: (String) -> Unit = {},
    val onDuplicateEntry: (EntryEntity) -> Unit = {},
)

internal fun billsCategoryPath(category: CategoryEntity, categories: Map<String, CategoryEntity>): String =
    listOfNotNull(category.parentId?.let(categories::get)?.name, category.name).joinToString(" / ")

internal fun expandSelectedCategoryIds(
    selectedCategoryId: String?,
    categories: List<CategoryEntity>,
): Set<String>? {
    selectedCategoryId ?: return null
    val childIds = categories.filter { it.parentId == selectedCategoryId }.map { it.id }.toSet()
    return childIds + selectedCategoryId
}
