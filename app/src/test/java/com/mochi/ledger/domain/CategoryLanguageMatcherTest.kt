package com.mochi.ledger.domain

import com.mochi.ledger.data.BuiltInCategoryCatalog
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportCategoryRule
import com.mochi.ledger.data.bill.BillCategoryClassifier
import com.mochi.ledger.data.bill.BillCategoryInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.ZoneId

class CategoryLanguageMatcherTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val custom = CategoryEntity("custom-weekend", null, "expense", "周末采购", null, 0, false, 0)
    private val canonicalBuiltIns = listOf(
        CategoryEntity("cat-food", null, "expense", "餐饮美食", "bowl", 0, false, 0),
        CategoryEntity("cat-food-drink", "cat-food", "expense", "饮品", "drink", 3, false, 0),
        CategoryEntity("cat-food-snack", "cat-food", "expense", "甜点", "cake", 7, false, 0),
        CategoryEntity("cat-transport", null, "expense", "出行交通", "bus", 2, false, 0),
        CategoryEntity("cat-transport-flight", "cat-transport", "expense", "高铁机票", "plane-jet", 6, false, 0),
        CategoryEntity("cat-home", null, "expense", "居住生活", "house", 3, false, 0),
        CategoryEntity("cat-home-telecom", "cat-home", "expense", "话费宽带", "wifi", 3, false, 0),
        CategoryEntity("cat-other-income", null, "income", "其他收入", "coin-sprout", 1, false, 0),
        CategoryEntity("cat-other-income-allowance", "cat-other-income", "income", "生活费", "heart-hand", 4, false, 0),
    )
    private val catalog = BuiltInCategoryCatalog.additionalCategories(0) + canonicalBuiltIns + custom

    @Test
    fun itemCategoryAgreesAcrossQuickEntryAndMarketplaceImport() {
        val quick = QuickEntryParser.parse("微信买猫粮 38 元", emptyList(), catalog, 0, zone)
        assertEquals("cat-shop-pet-food", quick.categoryId)
        assertEquals("cat-shop-pet-food", imported("猫粮补货").id)
        assertEquals("cat-food-canteen", imported("校园食堂餐费", merchant = "美团").id)
    }

    @Test
    fun sharedVocabularyDistinguishesExpenseAndIncome() {
        val quick = QuickEntryParser.parse("外包报酬 120 元", emptyList(), catalog, 0, zone)
        assertEquals(EntryType.INCOME, quick.type)
        assertEquals("cat-side-income-freelance", quick.categoryId)
        assertEquals(quick.categoryId, imported("外包报酬", type = EntryType.INCOME).id)
        val interest = QuickEntryParser.parse("贷款利息 120 元", emptyList(), catalog, 0, zone)
        assertEquals(EntryType.EXPENSE, interest.type)
        assertEquals("cat-finance-cost-interest", interest.categoryId)
    }

    @Test
    fun explicitCategoryAndLearnedRulesTakePriority() {
        val quick = QuickEntryParser.parse("买猫粮38元，分类：周末采购", emptyList(), catalog, 0, zone)
        assertEquals(custom.id, quick.categoryId)
        val rule = ImportCategoryRule("local-rule", EntryType.EXPENSE, "某商城", "猫粮", custom.id)
        val history = mapOf(BillCategoryClassifier.historyKey(EntryType.EXPENSE, "某商城", "猫粮") to custom.id)
        assertEquals(custom.id, imported("猫粮", rules = listOf(rule)).id)
        assertEquals(custom.id, imported("猫粮", history = history).id)
    }

    @Test
    fun archivedCategoryAndEmbeddedAsciiAliasAreNotSuggested() {
        val archived = catalog.map { if (it.id == "cat-shop-pet-food") it.copy(archived = true) else it }
        assertNotEquals("cat-shop-pet-food", imported("猫粮", categories = archived).id)
        assertNotEquals("cat-sub-shopping-member", imported("x88VIPcode").id)
        assertEquals("cat-sub-productivity", imported("Ｏｆｆｉｃｅ　３６５").id)
    }

    @Test
    fun canonicalDeduplicationRoutesAliasesToCoreCategories() {
        assertEquals("cat-food-drink", imported("招牌奶茶").id)
        assertEquals("cat-transport-flight", imported("高铁票G102").id)
        assertEquals("cat-home-telecom", imported("话费充值100元").id)
        assertEquals("cat-other-income-allowance", imported("父母补贴", type = EntryType.INCOME).id)
    }

    private fun imported(
        item: String,
        merchant: String = "某商城",
        type: String = EntryType.EXPENSE,
        categories: List<CategoryEntity> = catalog,
        rules: List<ImportCategoryRule> = emptyList(),
        history: Map<String, String> = emptyMap(),
    ): CategoryEntity = requireNotNull(
        BillCategoryClassifier.classify(
            BillCategoryInput(
                merchant = merchant,
                item = item,
                noteRaw = "",
                rawType = if (type == EntryType.INCOME) "转账" else "商户消费",
                type = type,
                amountMinor = 3800,
                occurredAt = 0,
                timeKnown = false,
                zone = zone,
                categories = categories,
                historyHints = history,
                customRules = rules,
            ),
        ),
    )
}
