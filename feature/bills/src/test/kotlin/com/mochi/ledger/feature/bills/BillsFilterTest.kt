package com.mochi.ledger.feature.bills

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BillsFilterTest {
    @Test
    fun hasNarrowingFiltersDetectsDefaultVsActiveState() {
        val empty = BillsFilter()
        assertFalse(empty.hasNarrowingFilters(selectedBatchId = null))
        assertTrue(empty.hasNarrowingFilters(selectedBatchId = "batch-1"))
        assertTrue(empty.copy(type = EntryType.EXPENSE).hasNarrowingFilters(null))
        assertTrue(empty.copy(query = "咖啡").hasNarrowingFilters(null))
        assertTrue(empty.copy(allTime = true).hasNarrowingFilters(null))
        assertTrue(empty.copy(startDate = LocalDate.of(2026, 5, 1)).hasNarrowingFilters(null))
    }

    @Test
    fun expandSelectedCategoryIdsIncludesChildren() {
        val categories = listOf(
            CategoryEntity("cat-food", null, EntryType.EXPENSE, "餐饮", "bowl", 0, createdAt = 0L),
            CategoryEntity("cat-food-lunch", "cat-food", EntryType.EXPENSE, "午餐", "bento", 1, createdAt = 0L),
            CategoryEntity("cat-shop", null, EntryType.EXPENSE, "购物", "tote", 2, createdAt = 0L),
        )
        assertEquals(setOf("cat-food", "cat-food-lunch"), expandSelectedCategoryIds("cat-food", categories))
        assertEquals(setOf("cat-food-lunch"), expandSelectedCategoryIds("cat-food-lunch", categories))
    }
}
