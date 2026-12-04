package com.mochi.ledger.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId

/**
 * 账本、分类、标签与首启初始化仓储。
 */
class LedgerRepository(
    private val db: MochiDatabase,
    private val core: AccountingCore = AccountingCore(db),
) {
    private val ledgerDao = db.ledgerDao()
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val entryDao = db.entryDao()
    private val tagDao = db.tagDao()
    private val budgetDao = db.budgetDao()
    private val recurringDao = db.recurringDao()
    private val entryExtraDao = db.entryExtraDao()
    private val installmentDao = db.installmentDao()

    suspend fun ensureSeed(now: Long = System.currentTimeMillis()) {
        db.withTransaction {
            val hasLedger = ledgerDao.activeCount() > 0
            val hasCategories = categoryDao.allNow().isNotEmpty()
            if (hasLedger && hasCategories) {
                upgradeDefaultCategoryIcons()
                healOpeningDates(accountDao, now)
                return@withTransaction
            }
            val zone = ZoneId.systemDefault()
            val todayStart = LocalDate.now(zone).withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
            if (!hasLedger) {
                ledgerDao.insert(LedgerEntity(AccountingCore.newId("ledger"), "日常账本", 0, createdAt = now))
            }
            if (categoryDao.allNow().isEmpty()) {
                categoryDao.insertAll(defaultCategories(now))
            }
            if (accountDao.allNow().isEmpty()) {
                seedDefaultAccounts(todayStart, now).forEach { accountDao.insert(it) }
            }
            upgradeDefaultCategoryIcons()
            healOpeningDates(accountDao, now)
        }
    }

    fun observeLedgers(): Flow<List<LedgerEntity>> = ledgerDao.observeActive()
    fun observeAllLedgers(): Flow<List<LedgerEntity>> = ledgerDao.observeAll()
    suspend fun ledger(id: String): LedgerEntity? = ledgerDao.byId(id)
    suspend fun ledgersNow(): List<LedgerEntity> = ledgerDao.activeNow()

    suspend fun createLedger(name: String, now: Long = System.currentTimeMillis()): LedgerEntity {
        val trimmed = validLedgerName(name, exceptId = null)
        val entity = LedgerEntity(AccountingCore.newId("ledger"), trimmed, 0, createdAt = now)
        ledgerDao.insert(entity)
        return entity
    }

    suspend fun renameLedger(id: String, name: String) {
        ledgerDao.rename(id, validLedgerName(name, exceptId = id))
    }

    suspend fun archiveLedger(id: String) {
        require(ledgerDao.activeCount() > 1) { "至少保留一个活跃账本" }
        ledgerDao.setArchived(id, true)
    }

    suspend fun restoreLedger(id: String) = ledgerDao.setArchived(id, false)

    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAll()
    suspend fun categoriesNow(): List<CategoryEntity> = categoryDao.allNow()
    suspend fun category(id: String): CategoryEntity? = categoryDao.byId(id)

    suspend fun createCategory(
        parentId: String?,
        entryType: String,
        name: String,
        iconKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ): CategoryEntity {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "分类名称不能为空" }
        require(entryType == "expense" || entryType == "income") { "分类类型不合法" }
        val siblings = categoryDao.allNow().filter {
            it.parentId == parentId && it.entryType == entryType && !it.archived
        }
        require(siblings.none { it.name == trimmed }) { "同一级里已经有「$trimmed」" }
        val parent = parentId?.let { categoryDao.byId(it) ?: error("上级分类不存在") }
        if (parent != null) {
            require(parent.parentId == null) { "只支持一级、二级两层分类" }
            require(parent.entryType == entryType) { "二级分类的收支类型要和一级一致" }
        }
        val entity = CategoryEntity(
            id = AccountingCore.newId("cat"),
            parentId = parentId,
            entryType = entryType,
            name = trimmed,
            iconKey = iconKey ?: parent?.iconKey,
            sortOrder = siblings.size,
            createdAt = now,
        )
        categoryDao.insert(entity)
        return entity
    }

    suspend fun renameCategory(id: String, name: String) {
        updateCategory(id = id, name = name, iconKey = null)
    }

    suspend fun updateCategory(id: String, name: String, iconKey: String?) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "分类名称不能为空" }
        val category = categoryDao.byId(id) ?: error("分类不存在")
        val siblings = categoryDao.allNow().filter {
            it.parentId == category.parentId && it.entryType == category.entryType && !it.archived && it.id != id
        }
        require(siblings.none { it.name == trimmed }) { "同一级里已经有「$trimmed」" }
        categoryDao.update(category.copy(name = trimmed, iconKey = iconKey ?: category.iconKey))
    }

    suspend fun archiveCategory(id: String) {
        val category = categoryDao.byId(id) ?: error("分类不存在")
        if (category.parentId == null) {
            require(categoryDao.childCount(id) == 0) { "先停用或移走二级分类" }
        }
        categoryDao.setArchived(id, true)
    }

    suspend fun restoreCategory(id: String) {
        categoryDao.setArchived(id, false)
    }

    suspend fun moveCategory(id: String, direction: Int) {
        require(direction == -1 || direction == 1) { "只支持上移或下移" }
        val category = categoryDao.byId(id) ?: error("分类不存在")
        val siblings = categoryDao.allNow()
            .filter { it.parentId == category.parentId && it.entryType == category.entryType && !it.archived }
            .sortedBy { it.sortOrder }
        val index = siblings.indexOfFirst { it.id == id }
        val target = index + direction
        if (index < 0 || target !in siblings.indices) return
        val other = siblings[target]
        categoryDao.updateSortOrder(category.id, other.sortOrder)
        categoryDao.updateSortOrder(other.id, category.sortOrder)
    }

    suspend fun mergeCategory(
        sourceId: String,
        targetId: String,
        now: Long = System.currentTimeMillis(),
    ): Pair<Int, Int> = db.withTransaction {
        require(sourceId != targetId) { "不能合并到自身" }
        val source = categoryDao.byId(sourceId) ?: error("源分类不存在")
        val target = categoryDao.byId(targetId) ?: error("目标分类不存在")
        require(source.entryType == target.entryType) { "只能合并同方向分类" }
        require(source.parentId == target.parentId) { "请先合并到同一级分类" }
        val affected = entryExtraDao.countByCategory(sourceId)
        entryExtraDao.reassignCategory(sourceId, targetId, now)
        reassignSplitEntries(sourceId, targetId, now)
        mergeCategoryBudgets(sourceId, targetId, now)
        recurringDao.reassignCategory(sourceId, targetId)
        installmentDao.reassignCategory(sourceId, targetId)
        categoryDao.reassignChildren(sourceId, targetId)
        categoryDao.update(source.copy(archived = true))
        core.logOperation("category", "合并分类「${source.name}」到「${target.name}」", null)
        affected to categoryDao.allNow().count { it.parentId == targetId }
    }

    fun observeTags(ledgerId: String): Flow<List<TagEntity>> = tagDao.observe(ledgerId)
    suspend fun tagsNow(ledgerId: String): List<TagEntity> = tagDao.allNow(ledgerId)

    suspend fun entryTagNames(): Map<String, List<String>> =
        tagDao.allEntryTagNames().groupBy({ it.entryId }, { it.name })

    suspend fun entryTagNames(ledgerIds: List<String>, start: Long, end: Long): Map<String, List<String>> =
        tagDao.entryTagNamesBetween(ledgerIds, start, end).groupBy({ it.entryId }, { it.name })

    suspend fun createTag(ledgerId: String, name: String, now: Long = System.currentTimeMillis()): TagEntity {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "标签名称不能为空" }
        require(tagDao.byName(ledgerId, trimmed) == null) { "这个标签已经存在" }
        val entity = TagEntity(AccountingCore.newId("tag"), ledgerId, trimmed, now)
        tagDao.insert(entity)
        return entity
    }

    suspend fun tagUsage(tagId: String): Int = tagDao.usageCount(tagId)

    suspend fun deleteTag(id: String) {
        tagDao.unlinkAll(id)
        tagDao.delete(id)
    }

    suspend fun renameTag(tagId: String, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "标签名称不能为空" }
        val tag = tagDao.byId(tagId) ?: error("标签不存在")
        require(tagDao.byName(tag.ledgerId, trimmed) == null) { "已有同名标签" }
        tagDao.update(tag.copy(name = trimmed))
    }

    suspend fun reorderTag(tagId: String, delta: Int) = db.withTransaction {
        val tag = tagDao.byId(tagId) ?: return@withTransaction
        val tags = tagDao.allNow(tag.ledgerId)
        val index = tags.indexOfFirst { it.id == tagId }
        if (index < 0) return@withTransaction
        val target = (index + delta).coerceIn(0, tags.lastIndex)
        if (target == index) return@withTransaction
        val reordered = tags.toMutableList().apply {
            removeAt(index)
            add(target, tags[index])
        }
        reordered.forEachIndexed { i, item -> tagDao.update(item.copy(sortOrder = i)) }
    }

    suspend fun mergeTag(sourceId: String, targetId: String): Int = db.withTransaction {
        require(sourceId != targetId) { "不能合并到自身" }
        val source = tagDao.byId(sourceId) ?: error("标签不存在")
        val target = tagDao.byId(targetId) ?: error("标签不存在")
        require(source.ledgerId == target.ledgerId) { "只能合并同一账本标签" }
        val entryIds = tagDao.entryIdsWithTag(sourceId)
        entryIds.forEach { entryId ->
            tagDao.unlink(entryId, sourceId)
            tagDao.link(EntryTagCrossRef(entryId, targetId))
        }
        tagDao.delete(sourceId)
        core.logOperation("tag", "合并标签「${source.name}」到「${target.name}」", null)
        entryIds.size
    }

    suspend fun changeTagsForEntries(
        entryIds: Collection<String>,
        tagIds: Collection<String>,
        add: Boolean,
    ) = db.withTransaction {
        val tags = tagIds.mapNotNull { tagDao.byId(it) }
        entryIds.forEach { entryId ->
            val entry = entryDao.byId(entryId) ?: return@forEach
            tags.forEach { tag ->
                require(tag.ledgerId == entry.ledgerId) { "标签不属于当前账本" }
                if (add) {
                    tagDao.link(EntryTagCrossRef(entry.id, tag.id))
                } else {
                    tagDao.unlink(entry.id, tag.id)
                }
            }
        }
    }

    suspend fun entryTagIds(entryId: String): List<String> = tagDao.tagIdsOf(entryId)
    suspend fun entriesWithTag(tagId: String): Set<String> = tagDao.entryIdsWithTag(tagId).toSet()

    private suspend fun reassignSplitEntries(sourceId: String, targetId: String, now: Long) {
        val affected = entryDao.withSplitCategory(sourceId)
        db.entrySplitDao().reassignCategory(sourceId, targetId)
        affected.forEach { entry ->
            val splits = EntryMeta.splits(entry.splitsJson).map {
                if (it.categoryId == sourceId) it.copy(categoryId = targetId) else it
            }
            entryDao.update(entry.copy(splitsJson = EntryMeta.encodeSplits(splits), updatedAt = now))
        }
    }

    private suspend fun mergeCategoryBudgets(sourceId: String, targetId: String, now: Long) {
        budgetDao.byCategory(sourceId).forEach { sourceBudget ->
            val existing = budgetDao.categories(sourceBudget.ledgerId, sourceBudget.yearMonth)
                .firstOrNull { it.categoryId == targetId }
            if (existing != null) {
                budgetDao.upsertCategory(
                    existing.copy(limitMinor = existing.limitMinor + sourceBudget.limitMinor, updatedAt = now),
                )
            } else {
                budgetDao.upsertCategory(sourceBudget.copy(categoryId = targetId, updatedAt = now))
            }
            budgetDao.deleteCategory(sourceBudget.ledgerId, sourceBudget.yearMonth, sourceId)
        }
    }

    private suspend fun validLedgerName(name: String, exceptId: String?): String {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "账本名称不能为空" }
        require(trimmed.codePointCount(0, trimmed.length) <= 20) { "账本名称不能超过 20 个字" }
        require(ledgerDao.activeNow().none { it.name == trimmed && it.id != exceptId }) {
            "已有同名账本「$trimmed」"
        }
        return trimmed
    }

    private suspend fun upgradeDefaultCategoryIcons() {
        val current = categoryDao.allNow().associateBy { it.id }
        DEFAULT_CATEGORY_ICONS.forEach { (id, iconKey) ->
            if (current[id]?.iconKey != iconKey) categoryDao.updateIconKey(id, iconKey)
        }
        val defaults = defaultCategories(System.currentTimeMillis())
        val missingParents = defaults.filter { it.parentId == null && current[it.id] == null }
        val addedParentIds = missingParents.map { it.id }.toSet()
        val missingChildren = defaults.filter {
            it.parentId != null &&
                current[it.id] == null &&
                (current[it.parentId] != null || it.parentId in addedParentIds)
        }
        val additions = missingParents + missingChildren
        if (additions.isNotEmpty()) categoryDao.insertAll(additions)
    }

    private fun seedDefaultAccounts(todayStart: Long, now: Long): List<AccountEntity> {
        fun seed(name: String, type: String, subtype: String, order: Int) = AccountEntity(
            id = AccountingCore.newId("acc"),
            name = name,
            type = type,
            subtype = subtype,
            openingBalanceMinor = 0L,
            openingDate = todayStart,
            sortOrder = order,
            createdAt = now,
        )
        return listOf(
            seed("现金", AccountType.ASSET, AccountType.CASH, 0),
            seed("微信零钱", AccountType.ASSET, AccountType.WALLET, 1),
            seed("支付宝", AccountType.ASSET, AccountType.WALLET, 2),
            seed("银行卡", AccountType.ASSET, AccountType.BANK, 3),
            seed("信用卡", AccountType.LIABILITY, AccountType.CREDIT, 4),
        )
    }

    private fun defaultCategories(now: Long): List<CategoryEntity> {
        fun parent(id: String, type: String, name: String, icon: String, order: Int) =
            CategoryEntity(id, null, type, name, icon, order, false, now)
        fun child(id: String, parentId: String, type: String, name: String, order: Int, icon: String) =
            CategoryEntity(id, parentId, type, name, icon, order, false, now)

        val parents = listOf(
            parent("cat-food", "expense", "餐饮美食", "bowl", 0),
            parent("cat-shop", "expense", "日常购物", "tote", 1),
            parent("cat-transport", "expense", "出行交通", "bus", 2),
            parent("cat-home", "expense", "居住生活", "house", 3),
            parent("cat-fun", "expense", "娱乐休闲", "ticket", 4),
            parent("cat-sub", "expense", "数码订阅", "subscription", 5),
            parent("cat-social", "expense", "人情社交", "red-envelope", 6),
            parent("cat-health", "expense", "医疗健康", "medical-kit", 7),
            parent("cat-edu", "expense", "学习教育", "grad-cap", 8),
            parent("cat-other-expense", "expense", "其他支出", "tag", 9),
            parent("cat-salary", "income", "工资收入", "banknote", 0),
            parent("cat-other-income", "income", "其他收入", "coin-sprout", 1),
        )
        val children = listOf(
            child("cat-food-breakfast", "cat-food", "expense", "早餐", 0, "breakfast"),
            child("cat-food-lunch", "cat-food", "expense", "午餐", 1, "bento"),
            child("cat-food-dinner", "cat-food", "expense", "晚餐", 2, "dinner"),
            child("cat-food-drink", "cat-food", "expense", "饮品", 3, "drink"),
            child("cat-food-night", "cat-food", "expense", "夜宵", 4, "skewer"),
            child("cat-food-coffee", "cat-food", "expense", "咖啡", 5, "coffee"),
            child("cat-food-fruit", "cat-food", "expense", "水果", 6, "fruit"),
            child("cat-food-snack", "cat-food", "expense", "甜点", 7, "cake"),
            child("cat-food-cooking", "cat-food", "expense", "买菜做饭", 8, "cooking"),
            child("cat-food-grocery", "cat-food", "expense", "零食杂货", 9, "tote"),
            child("cat-shop-supplies", "cat-shop", "expense", "生活用品", 0, "bottle"),
            child("cat-shop-digital", "cat-shop", "expense", "数码", 1, "phone"),
            child("cat-shop-clothes", "cat-shop", "expense", "服饰", 2, "shirt"),
            child("cat-shop-beauty", "cat-shop", "expense", "美妆护肤", 3, "lipstick"),
            child("cat-shop-book", "cat-shop", "expense", "图书文具", 4, "book-open"),
            child("cat-shop-pet", "cat-shop", "expense", "宠物", 5, "paw"),
            child("cat-shop-grooming", "cat-shop", "expense", "理发护理", 6, "scissors"),
            child("cat-transport-bus", "cat-transport", "expense", "公交", 0, "bus"),
            child("cat-transport-subway", "cat-transport", "expense", "地铁", 1, "train"),
            child("cat-transport-taxi", "cat-transport", "expense", "打车", 2, "taxi"),
            child("cat-transport-bike", "cat-transport", "expense", "骑行", 3, "bike"),
            child("cat-transport-fuel", "cat-transport", "expense", "加油充电", 4, "fuel"),
            child("cat-transport-parking", "cat-transport", "expense", "停车过路", 5, "parking"),
            child("cat-transport-flight", "cat-transport", "expense", "高铁机票", 6, "plane-jet"),
            child("cat-home-rent", "cat-home", "expense", "房租", 0, "key"),
            child("cat-home-utility", "cat-home", "expense", "水电", 1, "bolt"),
            child("cat-home-goods", "cat-home", "expense", "家居", 2, "lamp"),
            child("cat-home-telecom", "cat-home", "expense", "话费宽带", 3, "wifi"),
            child("cat-home-repair", "cat-home", "expense", "维修家政", 4, "wrench"),
            child("cat-home-laundry", "cat-home", "expense", "洗衣保洁", 5, "washer"),
            child("cat-home-express", "cat-home", "expense", "快递跑腿", 6, "truck"),
            child("cat-fun-movie", "cat-fun", "expense", "电影", 0, "movie"),
            child("cat-fun-game", "cat-fun", "expense", "游戏", 1, "gamepad-2"),
            child("cat-fun-travel", "cat-fun", "expense", "旅行", 2, "suitcase"),
            child("cat-fun-sport", "cat-fun", "expense", "运动健身", 3, "dumbbell"),
            child("cat-fun-music", "cat-fun", "expense", "演出音乐", 4, "music"),
            child("cat-fun-hotel", "cat-fun", "expense", "酒店住宿", 5, "bed"),
            child("cat-sub-software", "cat-sub", "expense", "软件", 0, "window"),
            child("cat-sub-cloud", "cat-sub", "expense", "云服务", 1, "cloud"),
            child("cat-sub-ai", "cat-sub", "expense", "AI 工具", 2, "cpu"),
            child("cat-sub-media", "cat-sub", "expense", "影音会员", 3, "play-box"),
            child("cat-social-gift", "cat-social", "expense", "礼物", 0, "gift"),
            child("cat-social-party", "cat-social", "expense", "聚会", 1, "clink"),
            child("cat-social-family", "cat-social", "expense", "家庭长辈", 2, "heart-hand"),
            child("cat-health-medicine", "cat-health", "expense", "药品", 0, "pill"),
            child("cat-health-clinic", "cat-health", "expense", "门诊", 1, "stethoscope"),
            child("cat-health-insurance", "cat-health", "expense", "体检保险", 2, "shield-plus"),
            child("cat-edu-tuition", "cat-edu", "expense", "学费培训", 0, "grad-cap"),
            child("cat-edu-exam", "cat-edu", "expense", "考试资料", 1, "file"),
            child("cat-edu-print", "cat-edu", "expense", "打印文印", 2, "receipt"),
            child("cat-other-expense-other", "cat-other-expense", "expense", "其他", 0, "tag"),
            child("cat-salary-base", "cat-salary", "income", "工资", 0, "banknote"),
            child("cat-salary-part", "cat-salary", "income", "兼职", 1, "briefcase"),
            child("cat-salary-bonus", "cat-salary", "income", "奖金", 2, "trophy"),
            child("cat-other-income-subsidy", "cat-other-income", "income", "补贴", 0, "coin-sprout"),
            child("cat-other-income-gift", "cat-other-income", "income", "礼金", 1, "gift"),
            child("cat-other-income-interest", "cat-other-income", "income", "利息", 2, "percent-coin"),
            child("cat-other-income-invest", "cat-other-income", "income", "理财收益", 3, "investment"),
            child("cat-other-income-allowance", "cat-other-income", "income", "生活费", 4, "heart-hand"),
            child("cat-other-income-aa", "cat-other-income", "income", "AA回款", 5, "swap"),
            child("cat-other-income-other", "cat-other-income", "income", "其他", 6, "tag"),
        )
        return parents + children + BuiltInCategoryCatalog.additionalCategories(now)
    }

    private companion object {
        val DEFAULT_CATEGORY_ICONS: Map<String, String> = mapOf(
            "cat-food" to "bowl",
            "cat-shop" to "tote",
            "cat-transport" to "bus",
            "cat-home" to "house",
            "cat-fun" to "ticket",
            "cat-sub" to "subscription",
            "cat-social" to "red-envelope",
            "cat-health" to "medical-kit",
            "cat-edu" to "grad-cap",
            "cat-other-expense" to "tag",
            "cat-food-breakfast" to "breakfast",
            "cat-food-lunch" to "bento",
            "cat-food-dinner" to "dinner",
            "cat-food-drink" to "drink",
            "cat-food-night" to "skewer",
            "cat-food-coffee" to "coffee",
            "cat-food-fruit" to "fruit",
            "cat-food-snack" to "cake",
            "cat-food-cooking" to "cooking",
            "cat-food-grocery" to "tote",
            "cat-shop-supplies" to "bottle",
            "cat-shop-digital" to "phone",
            "cat-shop-clothes" to "shirt",
            "cat-shop-beauty" to "lipstick",
            "cat-shop-book" to "book-open",
            "cat-shop-pet" to "paw",
            "cat-shop-grooming" to "scissors",
            "cat-transport-bus" to "bus",
            "cat-transport-subway" to "train",
            "cat-transport-taxi" to "taxi",
            "cat-transport-bike" to "bike",
            "cat-transport-fuel" to "fuel",
            "cat-transport-parking" to "parking",
            "cat-transport-flight" to "plane-jet",
            "cat-home-rent" to "key",
            "cat-home-utility" to "bolt",
            "cat-home-goods" to "lamp",
            "cat-home-telecom" to "wifi",
            "cat-home-repair" to "wrench",
            "cat-home-laundry" to "washer",
            "cat-home-express" to "truck",
            "cat-fun-movie" to "movie",
            "cat-fun-game" to "gamepad-2",
            "cat-fun-travel" to "suitcase",
            "cat-fun-sport" to "dumbbell",
            "cat-fun-music" to "music",
            "cat-fun-hotel" to "bed",
            "cat-sub-software" to "window",
            "cat-sub-cloud" to "cloud",
            "cat-sub-ai" to "cpu",
            "cat-sub-media" to "play-box",
            "cat-social-gift" to "gift",
            "cat-social-party" to "clink",
            "cat-social-family" to "heart-hand",
            "cat-health-medicine" to "pill",
            "cat-health-clinic" to "stethoscope",
            "cat-health-insurance" to "shield-plus",
            "cat-edu-tuition" to "grad-cap",
            "cat-edu-exam" to "file",
            "cat-edu-print" to "receipt",
            "cat-other-expense-other" to "tag",
            "cat-salary" to "banknote",
            "cat-other-income" to "coin-sprout",
            "cat-salary-base" to "banknote",
            "cat-salary-part" to "briefcase",
            "cat-salary-bonus" to "trophy",
            "cat-other-income-subsidy" to "coin-sprout",
            "cat-other-income-gift" to "gift",
            "cat-other-income-interest" to "percent-coin",
            "cat-other-income-invest" to "investment",
            "cat-other-income-allowance" to "heart-hand",
            "cat-other-income-aa" to "swap",
            "cat-other-income-other" to "tag",
        ) + BuiltInCategoryCatalog.iconByCategoryId
    }
}
