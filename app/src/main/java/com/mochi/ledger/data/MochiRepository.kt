package com.mochi.ledger.data

import androidx.room.withTransaction
import com.mochi.ledger.domain.AccountMath
import com.mochi.ledger.domain.AccountingRules
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.domain.RecurringSchedule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

data class UpcomingBill(
    val rule: RecurringRuleEntity,
    val dueDate: LocalDate,
    val periodKey: String,
    val daysAway: Long,
)

data class AutoPayFailure(
    val planId: String,
    val itemId: String,
    val planTitle: String,
    val reason: String,
)

data class AutoPayResult(
    val paid: Int,
    val failures: List<AutoPayFailure>,
)

/**
 * 账务仓储：所有写操作都在一个 Room 事务里完成。
 * 页面不能直接写 DAO，更不能自己算余额。
 */
class MochiRepository(private val db: MochiDatabase) {
    private val ledgerDao = db.ledgerDao()
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val entryDao = db.entryDao()
    private val tagDao = db.tagDao()
    private val budgetDao = db.budgetDao()
    private val recurringDao = db.recurringDao()
    private val savingsDao = db.savingsDao()
    private val loanDao = db.loanDao()
    private val reimbursementDao = db.reimbursementDao()
    private val importDao = db.importDao()
    private val entryExtraDao = db.entryExtraDao()
    private val attachmentDao = db.attachmentDao()
    private val trashDao = db.trashDao()
    private val operationLogDao = db.operationLogDao()
    private val installmentDao = db.installmentDao()

    // ---------------------------------------------------------------- 初始化

    /**
     * 首次启动只建一个空账本、几个零余额账户和完整的分类树。
     * 不写示例账单，避免用户把演示数据当成自己的账。
     */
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
            // 默认账户从今年 1 月 1 日起算：用户补记昨天/上月的账也能正确进入余额。
            val todayStart = LocalDate.now(zone).withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
            if (!hasLedger) {
                ledgerDao.insert(
                    LedgerEntity(
                        id = newId("ledger"),
                        name = "日常账本",
                        sortOrder = 0,
                        createdAt = now,
                    ),
                )
            }
            if (categoryDao.allNow().isEmpty()) {
                categoryDao.insertAll(defaultCategories(now))
            }
            if (accountDao.allNow().isEmpty()) {
                val accounts = listOf(
                    AccountEntity(newId("acc"), "现金", AccountType.ASSET, AccountType.CASH, 0, todayStart, sortOrder = 0, createdAt = now),
                    AccountEntity(newId("acc"), "微信零钱", AccountType.ASSET, AccountType.WALLET, 0, todayStart, sortOrder = 1, createdAt = now),
                    AccountEntity(newId("acc"), "支付宝", AccountType.ASSET, AccountType.WALLET, 0, todayStart, sortOrder = 2, createdAt = now),
                    AccountEntity(newId("acc"), "银行卡", AccountType.ASSET, AccountType.BANK, 0, todayStart, sortOrder = 3, createdAt = now),
                    AccountEntity(newId("acc"), "信用卡", AccountType.LIABILITY, AccountType.CREDIT, 0, todayStart, sortOrder = 4, createdAt = now),
                )
                accounts.forEach { accountDao.insert(it) }
            }
            upgradeDefaultCategoryIcons()
            healOpeningDates(accountDao, now)
        }
    }

    /**
     * 资金流水不得早于账户开账日：否则余额口径会静默排除这笔钱（数据丢失）。
     * 期初为 0：开账日前移到流水当天，余额不变。期初非 0：期初是录入时点的余额，不能悄悄改含义，直接拒绝并提示改日期。
     */
    private suspend fun coverOpeningDate(accountId: String, occurredAt: Long) {
        val account = accountDao.byId(accountId)?.account ?: error("请选择有效账户")
        if (occurredAt >= account.openingDate) return
        if (account.openingBalanceMinor != 0L) {
            val openedOn = Instant.ofEpochMilli(account.openingDate).atZone(ZoneId.systemDefault()).toLocalDate()
            error("「${account.name}」的开账日是 $openedOn，不能记录更早的资金流水；请把日期改到开账日之后")
        }
        accountDao.update(account.copy(openingDate = dayStartOf(occurredAt)))
    }

    /**
     * 默认分类的图标语义在 3.0 版重做：旧库里的 key 仍然能显示，
     * 但早餐/地铁/房租等会退化成大类图标。按固定 ID 做一次幂等升级，
     * 只在值不同的时候写库，用户自建分类不受影响。
     */
    private suspend fun upgradeDefaultCategoryIcons() {
        val currentList = categoryDao.allNow()
        val current = currentList.associateBy { it.id }
        defaultCategoryIcons.forEach { (id, iconKey) ->
            if (current[id]?.iconKey != iconKey) categoryDao.updateIconKey(id, iconKey)
        }
        val defaults = defaultCategories(System.currentTimeMillis())
        val missingParents = defaults.filter { candidate ->
            candidate.parentId == null && current[candidate.id] == null
        }
        val addedParentIds = missingParents.map { it.id }.toSet()
        val missingChildren = defaults.filter { candidate ->
            candidate.parentId != null &&
                current[candidate.id] == null &&
                (current[candidate.parentId] != null || candidate.parentId in addedParentIds)
        }
        val missingAdditions = missingParents + missingChildren
        if (missingAdditions.isNotEmpty()) {
            categoryDao.insertAll(missingAdditions)
        }
    }

    private val defaultCategoryIcons = mapOf(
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

    private fun defaultCategories(now: Long): List<CategoryEntity> {
        fun parent(id: String, type: String, name: String, icon: String, order: Int) =
            CategoryEntity(id, null, type, name, icon, order, false, now)
        fun child(id: String, parent: String, type: String, name: String, order: Int, icon: String? = null) =
            CategoryEntity(id, parent, type, name, icon, order, false, now)

        val expenseParents = listOf(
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
        )
        val expenseChildren = listOf(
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
        )
        val incomeParents = listOf(
            parent("cat-salary", "income", "工资收入", "banknote", 0),
            parent("cat-other-income", "income", "其他收入", "coin-sprout", 1),
        )
        val incomeChildren = listOf(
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
        val expenseWithIcons = expenseChildren.map { child ->
            if (child.iconKey == null) child.copy(iconKey = expenseParents.firstOrNull { it.id == child.parentId }?.iconKey) else child
        }
        val incomeWithIcons = incomeChildren.map { child ->
            if (child.iconKey == null) child.copy(iconKey = incomeParents.firstOrNull { it.id == child.parentId }?.iconKey) else child
        }
        return expenseParents + expenseWithIcons + incomeParents + incomeWithIcons +
            BuiltInCategoryCatalog.additionalCategories(now)
    }

    // ---------------------------------------------------------------- 账本

    fun observeLedgers(): Flow<List<LedgerEntity>> = ledgerDao.observeActive()
    fun observeAllLedgers(): Flow<List<LedgerEntity>> = ledgerDao.observeAll()
    suspend fun ledger(id: String): LedgerEntity? = ledgerDao.byId(id)
    suspend fun ledgersNow(): List<LedgerEntity> = ledgerDao.activeNow()

    suspend fun createLedger(name: String, now: Long = System.currentTimeMillis()): LedgerEntity {
        val trimmed = validLedgerName(name, exceptId = null)
        val id = newId("ledger")
        val entity = LedgerEntity(id = id, name = trimmed, sortOrder = 0, createdAt = now)
        ledgerDao.insert(entity)
        return entity
    }

    suspend fun renameLedger(id: String, name: String) {
        val trimmed = validLedgerName(name, exceptId = id)
        ledgerDao.rename(id, trimmed)
    }

    /** 账本名：去首尾空白、非空、不超过 20 字，活跃账本之间不重名（否则账本选择器无法区分）。 */
    private suspend fun validLedgerName(name: String, exceptId: String?): String {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "账本名称不能为空" }
        require(trimmed.codePointCount(0, trimmed.length) <= 20) { "账本名称不能超过 20 个字" }
        require(ledgerDao.activeNow().none { it.name == trimmed && it.id != exceptId }) {
            "已有同名账本「$trimmed」"
        }
        return trimmed
    }

    suspend fun archiveLedger(id: String) {
        require(ledgerDao.activeCount() > 1) { "至少保留一个活跃账本" }
        ledgerDao.setArchived(id, true)
    }

    suspend fun restoreLedger(id: String) = ledgerDao.setArchived(id, false)

    // ---------------------------------------------------------------- 账户与资产

    fun observeAccounts(): Flow<List<AccountWithBalance>> = accountDao.observeActive()
    fun observeArchivedAccounts(): Flow<List<AccountWithBalance>> = accountDao.observeArchived()
    suspend fun account(id: String): AccountWithBalance? = accountDao.byId(id)
    suspend fun accountsNow(): List<AccountEntity> = accountDao.allNow()

    suspend fun netWorthNow(): Long = AccountMath.netWorth(accountDao.assetTotalNow(), accountDao.liabilityTotalNow())

    suspend fun netWorthAt(millis: Long): Long =
        AccountMath.netWorth(accountDao.assetTotalAt(millis), accountDao.liabilityTotalAt(millis))

    suspend fun assetTotalNow(): Long = accountDao.assetTotalNow()
    suspend fun liabilityTotalNow(): Long = accountDao.liabilityTotalNow()

    suspend fun createAccount(
        name: String,
        type: String,
        subtype: String,
        openingBalanceMinor: Long = 0,
        openingDate: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): AccountEntity {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "账户名称不能为空" }
        require(type == AccountType.ASSET || type == AccountType.LIABILITY) { "账户类型不合法" }
        require(openingBalanceMinor >= 0) { "期初余额不能为负数" }
        val zone = ZoneId.systemDefault()
        val openingDay = Instant.ofEpochMilli(openingDate).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()
        // 开账日不能在未来：账户列表按「期初 + 开账日后流水」显示，而历史口径按 CASE WHEN 排除未开账的期初，
        // 未来开账日会让两处数字对不上，也会让期初余额凭空消失。
        require(openingDay <= now) { "开账日不能晚于今天" }
        val entity = AccountEntity(
            id = newId("acc"),
            name = trimmed,
            type = type,
            subtype = subtype,
            openingBalanceMinor = openingBalanceMinor,
            openingDate = openingDay,
            sortOrder = accountDao.allNow().size,
            createdAt = now,
        )
        accountDao.insert(entity)
        return entity
    }

    suspend fun renameAccount(id: String, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "账户名称不能为空" }
        val account = accountDao.byId(id) ?: error("账户不存在")
        accountDao.update(account.account.copy(name = trimmed))
    }

    suspend fun archiveAccount(id: String) {
        val account = accountDao.byId(id) ?: error("账户不存在")
        require(account.balanceMinor == 0L) { "余额不为 0 的账户不能归档；先盘点或转出余额" }
        accountDao.update(account.account.copy(archived = true))
    }

    suspend fun restoreAccount(id: String) {
        val account = accountDao.byId(id) ?: error("账户不存在")
        accountDao.update(account.account.copy(archived = false))
    }

    suspend fun recalibrate(
        accountId: String,
        actualMinor: Long,
        note: String,
        now: Long = System.currentTimeMillis(),
    ): Long {
        // 资产账户可以盘点为负数（透支），负债账户负数表示溢缴款；差额按实际方向生成。
        return db.withTransaction {
            val account = accountDao.byId(accountId) ?: error("账户不存在")
            val delta = actualMinor - account.balanceMinor
            require(delta != 0L) { "账面余额与录入金额一致，无需盘点" }
            accountDao.insertMovement(
                AccountMovementEntity(
                    id = newId("mv"),
                    accountId = accountId,
                    deltaMinor = delta,
                    kind = "adjustment",
                    reason = note.ifBlank { "余额盘点" },
                    sourceEntryId = null,
                    occurredAt = now,
                    createdAt = now,
                ),
            )
            delta
        }
    }

    suspend fun accountMovements(accountId: String, limit: Int = 100, offset: Int = 0): List<AccountMovementEntity> =
        accountDao.movements(accountId, limit, offset)

    suspend fun accountIdsWithMovements(accountIds: List<String>): Set<String> =
        accountIds.distinct().chunked(500).flatMap { accountDao.accountIdsWithMovements(it) }.toSet()

    suspend fun accountAdjustments(accountId: String): List<AccountMovementEntity> = accountDao.adjustments(accountId)

    suspend fun dailyBalances(
        accountId: String,
        days: Int = 30,
        today: java.time.LocalDate = java.time.LocalDate.now(),
    ): List<Pair<java.time.LocalDate, Long>> =
        dailyBalances(accountDao.byId(accountId)?.account, days, today)

    private suspend fun dailyBalances(
        account: AccountEntity?,
        days: Int,
        today: java.time.LocalDate,
    ): List<Pair<java.time.LocalDate, Long>> {
        if (days <= 0) return emptyList()
        val zone = java.time.ZoneId.systemDefault()
        val first = today.minusDays((days - 1).toLong())
        if (account == null) return (0 until days).map { first.plusDays(it.toLong()) to 0L }
        val firstMillis = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val openingDayInRange = if (account.openingDate >= firstMillis) {
            java.time.Instant.ofEpochMilli(account.openingDate).atZone(zone).toLocalDate()
        } else null
        var cursor = if (openingDayInRange == null) accountDao.balanceAt(account.id, firstMillis) ?: 0L else 0L
        val movements = accountDao.movementsBetween(
            account.id,
            maxOf(firstMillis, account.openingDate),
            today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        ).groupBy { java.time.Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
        return (0 until days).map { offset ->
            val date = first.plusDays(offset.toLong())
            if (date == openingDayInRange) cursor += account.openingBalanceMinor
            movements[date].orEmpty().forEach { cursor += it.deltaMinor }
            date to cursor
        }
    }

    suspend fun netWorthHistory(
        days: Int = 30,
        today: java.time.LocalDate = java.time.LocalDate.now(),
    ): List<Pair<java.time.LocalDate, Long>> {
        if (days <= 0) return emptyList()
        val first = today.minusDays((days - 1).toLong())
        val active = accountDao.allNow().filter { !it.archived && it.includeInNetWorth }
        val totals = LongArray(days)
        active.forEach { account ->
            val sign = if (account.type == AccountType.LIABILITY) -1L else 1L
            val series = dailyBalances(account, days, today)
            series.forEachIndexed { idx, (_, bal) ->
                totals[idx] += sign * bal
            }
        }
        return (0 until days).map { offset -> first.plusDays(offset.toLong()) to totals[offset] }
    }

    data class AccountReconciliation(
        val asOf: java.time.LocalDate,
        val openingMinor: Long,
        val movementMinor: Long,
        val adjustmentMinor: Long,
        val closingMinor: Long,
    )

    suspend fun reconcileAccount(accountId: String, asOf: java.time.LocalDate): AccountReconciliation? {
        val account = accountDao.byId(accountId)?.account ?: return null
        val zone = java.time.ZoneId.systemDefault()
        val end = asOf.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val movements = accountDao.movementSumBefore(accountId, end)
        val adjustments = accountDao.adjustmentSumBefore(accountId, end)
        val closing = accountDao.balanceAt(accountId, end) ?: return null
        return AccountReconciliation(asOf, account.openingBalanceMinor, movements - adjustments, adjustments, closing)
    }

    suspend fun updateAccountPreferences(
        accountId: String,
        hidden: Boolean,
        includeInNetWorth: Boolean,
        statementDay: Int,
        dueDay: Int,
    ) {
        val account = accountDao.byId(accountId) ?: error("账户不存在")
        require(statementDay in 0..28) { "账单日需在 1-28 日之间" }
        require(dueDay in 0..28) { "还款日需在 1-28 日之间" }
        accountDao.update(
            account.account.copy(
                hidden = hidden,
                includeInNetWorth = includeInNetWorth,
                statementDay = statementDay,
                dueDay = dueDay,
            ),
        )
    }

    suspend fun moveAccount(accountId: String, delta: Int) = db.withTransaction {
        val account = accountDao.byId(accountId) ?: error("账户不存在")
        val accounts: List<AccountEntity> = accountDao.allNow()
        val index = accounts.indexOfFirst { it.id == accountId }
        if (index < 0) return@withTransaction
        val target = (index + delta).coerceIn(0, accounts.lastIndex)
        if (target == index) return@withTransaction
        val reordered: MutableList<AccountEntity> = accounts.toMutableList()
        reordered.removeAt(index)
        reordered.add(target, account.account)
        var i = 0
        while (i < reordered.size) {
            val item = reordered[i]
            accountDao.update(item.copy(sortOrder = i))
            i++
        }
    }

    data class CreditCardCycle(
        val startDate: java.time.LocalDate,
        val endDate: java.time.LocalDate,
        val dueDate: java.time.LocalDate,
        val spentMinor: Long,
        val previousStatementMinor: Long,
        val balanceMinor: Long,
    )

    suspend fun creditCardCycle(accountId: String, today: java.time.LocalDate = java.time.LocalDate.now()): CreditCardCycle? {
        val account = accountDao.byId(accountId) ?: return null
        if (account.account.subtype != AccountType.CREDIT || account.account.statementDay <= 0) return null
        val statementDay = account.account.statementDay.coerceIn(1, 28)
        val dueDay = account.account.dueDay.coerceIn(1, 28)
        val thisMonthStatement = today.withDayOfMonth(statementDay)
        val end = if (today.isAfter(thisMonthStatement)) thisMonthStatement.plusMonths(1) else thisMonthStatement
        val start = end.minusMonths(1).plusDays(1)
        val previousStart = start.minusMonths(1)
        suspend fun spend(from: java.time.LocalDate, to: java.time.LocalDate): Long {
            val zone = java.time.ZoneId.systemDefault()
            // 按本卡自己的流水统计账期消费：合付只算本卡分摊份额，退款按落到本卡的金额冲减；
            // 还款（transfer_*）和盘点（adjustment）不是消费，不计入。
            return accountDao.movementSumInWindow(
                account.account.id,
                "entry",
                from.atStartOfDay(zone).toInstant().toEpochMilli(),
                to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            ).coerceAtLeast(0)
        }
        return CreditCardCycle(
            startDate = start,
            endDate = end,
            dueDate = end.plusMonths(1).withDayOfMonth(dueDay),
            spentMinor = spend(start, end).coerceAtLeast(0),
            previousStatementMinor = spend(previousStart, start.minusDays(1)).coerceAtLeast(0),
            balanceMinor = account.balanceMinor,
        )
    }

    // ---------------------------------------------------------------- 分期计划

    suspend fun createInstallmentPlan(
        ledgerId: String,
        mode: String,
        title: String,
        totalMinor: Long,
        periods: Int,
        feeMinor: Long,
        startDate: Long,
        accountId: String? = null,
        creditAccountId: String? = null,
        categoryId: String? = null,
    ) = db.withTransaction {
        require(title.isNotBlank()) { "请填写分期名称" }
        require(mode == "purchase" || mode == "statement") { "不支持的分期模式" }
        require(totalMinor > 0) { "分期总额必须大于 0" }
        require(periods in 1..120) { "期数需在 1-120 之间" }
        require(feeMinor >= 0) { "手续费不能为负" }
        if (accountId != null || creditAccountId != null) {
            require(accountId != null && creditAccountId != null) { "分期还款需要同时选择转出账户和信用卡账户" }
            require(accountId != creditAccountId) { "还款两端不能是同一账户" }
            require(accountDao.byId(accountId)?.account?.archived == false) { "还款账户不可用" }
            require(accountDao.byId(creditAccountId)?.account?.archived == false) { "信用卡账户不可用" }
        }
        val now = System.currentTimeMillis()
        val purchaseEntryId = if (mode == "purchase" && creditAccountId != null) {
            insertEntryLocked(
                NewEntry(
                    ledgerId = ledgerId,
                    type = EntryType.EXPENSE,
                    amountMinor = totalMinor,
                    categoryId = categoryId ?: resolveActiveCategory("cat-other-expense-other", "cat-other-expense-other"),
                    primaryAccountId = creditAccountId,
                    occurredAt = startDate,
                    merchant = title.trim(),
                    note = "分期购买 · 共 ${periods} 期",
                    source = EntrySource.MANUAL,
                ),
                now,
            )
        } else {
            null
        }
        val planId = newId("inst")
        installmentDao.insertPlan(
            InstallmentPlanEntity(
                id = planId,
                ledgerId = ledgerId,
                mode = mode,
                title = title.trim(),
                totalMinor = totalMinor,
                periods = periods,
                feeMinor = feeMinor,
                startDate = startDate,
                sourceEntryId = purchaseEntryId,
                createdAt = now,
                accountId = accountId,
                creditAccountId = creditAccountId,
                categoryId = categoryId,
            ),
        )
        val base = totalMinor / periods
        val remainder = totalMinor % periods
        val feeBase = feeMinor / periods
        val feeRemainder = feeMinor % periods
        val startLocal = java.time.Instant.ofEpochMilli(startDate)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val items = (0 until periods).map { index ->
            InstallmentItemEntity(
                id = newId("inst_item"),
                planId = planId,
                periodIndex = index,
                amountMinor = base + if (index == 0) remainder else 0,
                feeMinor = feeBase + if (index == 0) feeRemainder else 0,
                occurredAt = startLocal.plusMonths(index.toLong())
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                createdAt = now,
            )
        }
        installmentDao.insertItems(items)
        logOperation("installment", "创建分期「${title.trim()}」${periods} 期", null)
    }

    suspend fun installmentPlans(ledgerId: String): List<InstallmentPlanEntity> = installmentDao.plans(ledgerId)

    suspend fun installmentItems(planId: String): List<InstallmentItemEntity> = installmentDao.items(planId)

    suspend fun setInstallmentStatus(planId: String, status: String) {
        require(status in setOf("active", "completed", "cancelled")) { "分期状态不合法" }
        installmentDao.setStatus(planId, status)
    }

    /** 生成某一期还款：本金走转账（不计收支），手续费单独记支出。幂等。 */
    suspend fun payInstallmentItem(planId: String, itemId: String, now: Long = System.currentTimeMillis()): String? =
        db.withTransaction {
            val plan = installmentDao.plan(planId) ?: error("分期计划不存在")
            if (plan.status == "cancelled") error("分期计划已取消")
            val item = installmentDao.items(planId).firstOrNull { it.id == itemId } ?: error("分期期数不存在")
            if (item.entryId != null) return@withTransaction item.entryId
            val fromId = plan.accountId ?: return@withTransaction null
            val creditId = plan.creditAccountId ?: return@withTransaction null
            require(accountDao.byId(fromId) != null) { "还款账户不存在" }
            require(accountDao.byId(creditId) != null) { "信用卡账户不存在" }
            val transferId = insertEntryLocked(
                NewEntry(
                    ledgerId = plan.ledgerId,
                    type = EntryType.TRANSFER,
                    amountMinor = item.amountMinor,
                    primaryAccountId = fromId,
                    counterAccountId = creditId,
                    occurredAt = item.occurredAt,
                    merchant = plan.title,
                    note = "分期第 ${item.periodIndex + 1} 期 · 本金",
                    source = EntrySource.MANUAL,
                ),
                now,
            )
            if (item.feeMinor > 0) {
                insertEntryLocked(
                    NewEntry(
                        ledgerId = plan.ledgerId,
                        type = EntryType.EXPENSE,
                        amountMinor = item.feeMinor,
                        categoryId = resolveActiveCategory("cat-finance-cost-fee", plan.categoryId ?: "cat-other-expense-other"),
                        primaryAccountId = fromId,
                        occurredAt = item.occurredAt,
                        merchant = plan.title,
                        note = "分期第 ${item.periodIndex + 1} 期 · 手续费",
                        source = EntrySource.MANUAL,
                    ),
                    now,
                )
            }
            installmentDao.updateItem(item.copy(entryId = transferId))
            val all = installmentDao.items(planId)
            if (all.all { it.entryId != null }) installmentDao.setStatus(planId, "completed")
            logOperation("installment", "分期还款：${plan.title} 第 ${item.periodIndex + 1} 期", transferId)
            transferId
        }

    /** 自动补齐所有已到期、已配置账户的分期，并将失败记入操作日志与返回值。 */
    suspend fun autoPayDueInstallments(today: java.time.LocalDate = java.time.LocalDate.now()): AutoPayResult {
        var paid = 0
        val failures = mutableListOf<AutoPayFailure>()
        val zone = java.time.ZoneId.systemDefault()
        installmentDao.unpaidItems().forEach { item ->
            val plan = installmentDao.plan(item.planId) ?: return@forEach
            val eligible = plan.status == "active" && plan.accountId != null && plan.creditAccountId != null
            val due = java.time.Instant.ofEpochMilli(item.occurredAt).atZone(zone).toLocalDate()
            if (!eligible || due.isAfter(today)) return@forEach
            val failure = tryAutoPayItem(plan, item)
            if (failure == null) paid++ else failures += failure
        }
        return AutoPayResult(paid, failures)
    }

    private suspend fun tryAutoPayItem(plan: InstallmentPlanEntity, item: InstallmentItemEntity): AutoPayFailure? {
        return try {
            payInstallmentItem(plan.id, item.id)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            recordAutoPayFailure(plan, item, e.message)
        } catch (e: IllegalStateException) {
            recordAutoPayFailure(plan, item, e.message)
        } catch (e: android.database.sqlite.SQLiteException) {
            recordAutoPayFailure(plan, item, e.message)
        }
    }

    private suspend fun recordAutoPayFailure(
        plan: InstallmentPlanEntity,
        item: InstallmentItemEntity,
        message: String?,
    ): AutoPayFailure {
        val reason = message ?: "自动扣款失败"
        logOperation("installment_error", "分期自动扣款失败「${plan.title}」第 ${item.periodIndex + 1} 期：$reason", null)
        return AutoPayFailure(plan.id, item.id, plan.title, reason)
    }

    suspend fun accountFlowTotals(accountId: String, from: Long, to: Long): Long =
        accountDao.movementSum(accountId, from, to)

    // ---------------------------------------------------------------- 分类与标签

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
            id = newId("cat"),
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
        val entity = TagEntity(newId("tag"), ledgerId, trimmed, now)
        tagDao.insert(entity)
        return entity
    }

    suspend fun tagUsage(tagId: String): Int = tagDao.usageCount(tagId)

    suspend fun deleteTag(id: String) {
        tagDao.unlinkAll(id)
        tagDao.delete(id)
    }

    /** 批量给流水加/减标签；只处理属于同一账本的标签。 */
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

    // ---------------------------------------------------------------- 交易

    suspend fun recentEntries(ledgerIds: List<String>, limit: Int = 5): List<EntryEntity> =
        if (ledgerIds.isEmpty()) emptyList() else entryDao.recent(ledgerIds, limit)

    /** 手记退款时要关联的原支出：当前账本最近的支出，按发生时间倒序。 */
    suspend fun refundableExpenses(ledgerId: String, limit: Int = 30): List<EntryEntity> =
        entryExtraDao.recentExpenses(ledgerId, limit)

    fun observeEntries(ledgerIds: List<String>, start: Long, endExclusive: Long): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeBetween(ledgerIds, start, endExclusive)

    fun observeEntriesPage(
        ledgerIds: List<String>,
        start: Long,
        endExclusive: Long,
        limit: Int,
        offset: Int = 0,
    ): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList())
        else entryDao.observePage(ledgerIds, start, endExclusive, limit, offset)

    fun observeAllEntries(ledgerIds: List<String>): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeAll(ledgerIds)

    /** 只观察最近 limit 条；首页摘要不应为整本账的每次变更重读全表。 */
    fun observeRecentEntries(ledgerIds: List<String>, limit: Int = 5): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeRecent(ledgerIds, limit)

    fun observeEntriesForImportBatch(ledgerIds: List<String>, batchId: String): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList()) else entryDao.observeByImportBatch(ledgerIds.first(), batchId)

    fun observeEntrySearch(
        ledgerIds: List<String>,
        start: Long,
        endExclusive: Long,
        type: String,
        categoryId: String?,
        accountId: String?,
        source: String?,
        minMinor: Long?,
        maxMinor: Long?,
        tagId: String? = null,
        query: String,
        importBatchId: String? = null,
    ): Flow<List<EntryEntity>> =
        if (ledgerIds.isEmpty()) flowOf(emptyList())
        else entryDao.observeSearchTagged(
            ledgerIds,
            start,
            endExclusive,
            type,
            categoryId,
            accountId,
            source,
            minMinor,
            maxMinor,
            tagId,
            query,
            importBatchId,
        )

    suspend fun entriesBetween(ledgerIds: List<String>, start: Long, endExclusive: Long): List<EntryEntity> =
        if (ledgerIds.isEmpty()) emptyList() else entryDao.between(ledgerIds, start, endExclusive)

    suspend fun searchEntriesNow(
        ledgerId: String,
        start: Long,
        endExclusive: Long,
        type: String,
        categoryId: String?,
        accountId: String?,
        source: String?,
        minMinor: Long?,
        maxMinor: Long?,
        tagId: String?,
        query: String,
        limit: Int = 10_000,
    ): List<EntryEntity> = entryExtraDao.search(
        ledgerId, start, endExclusive, type, categoryId, accountId, source,
        minMinor, maxMinor, tagId, query.trim(), limit, 0,
    )

    suspend fun entriesForMonth(
        ledgerId: String,
        month: YearMonth,
        zone: ZoneId = ZoneId.systemDefault(),
        startDay: Int = 1,
    ): List<EntryEntity> {
        val (start, endInclusive) = com.mochi.ledger.domain.BillingCycle.monthRange(month, startDay)
        return entryDao.month(
            ledgerId,
            start.atStartOfDay(zone).toInstant().toEpochMilli(),
            endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    suspend fun entry(id: String): EntryEntity? = entryDao.byId(id)
    suspend fun entriesByIds(ids: List<String>): List<EntryEntity> =
        if (ids.isEmpty()) emptyList() else entryDao.byIds(ids)

    suspend fun linkedEntries(entryId: String): List<EntryEntity> = entryDao.linkedTo(entryId)

    suspend fun addEntry(draft: NewEntry, now: Long = System.currentTimeMillis()): String =
        db.withTransaction { insertEntryLocked(draft, now) }

    suspend fun addTransfer(
        ledgerId: String,
        fromAccountId: String,
        toAccountId: String,
        amountMinor: Long,
        occurredAt: Long,
        note: String = "",
        feeMinor: Long = 0,
        counterAmountMinor: Long? = null,
        counterOriginalAmountMinor: Long? = null,
        counterRateMicros: Long = 1_000_000,
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val id = insertEntryLocked(
            NewEntry(
                ledgerId = ledgerId,
                type = EntryType.TRANSFER,
                amountMinor = amountMinor,
                primaryAccountId = fromAccountId,
                counterAccountId = toAccountId,
                occurredAt = occurredAt,
                note = note,
                source = EntrySource.MANUAL,
                counterAmountMinor = counterAmountMinor,
                counterOriginalAmountMinor = counterOriginalAmountMinor,
                counterRateMicros = counterRateMicros,
            ),
            now,
        )
        if (counterAmountMinor != null && counterAmountMinor != amountMinor) {
            val diff = counterAmountMinor - amountMinor
            val fxDraft = if (diff < 0L) {
                NewEntry(
                    ledgerId = ledgerId,
                    type = EntryType.EXPENSE,
                    amountMinor = -diff,
                    categoryId = resolveActiveCategory("cat-finance-cost-fee", "cat-other-expense-other"),
                    primaryAccountId = null,
                    occurredAt = occurredAt,
                    merchant = "汇兑差额",
                    note = "跨币种转账汇兑损益",
                    source = EntrySource.TRANSFER_FEE,
                    linkedEntryId = id,
                    affectsAssets = false,
                )
            } else {
                NewEntry(
                    ledgerId = ledgerId,
                    type = EntryType.INCOME,
                    amountMinor = diff,
                    categoryId = resolveActiveCategory("cat-other-income-other", "cat-other-income-other"),
                    primaryAccountId = null,
                    occurredAt = occurredAt,
                    merchant = "汇兑差额",
                    note = "跨币种转账汇兑收益",
                    source = EntrySource.TRANSFER_FEE,
                    linkedEntryId = id,
                    affectsAssets = false,
                )
            }
            insertEntryLocked(fxDraft, now)
        }
        if (feeMinor > 0) {
            insertEntryLocked(
                NewEntry(
                    ledgerId = ledgerId,
                    type = EntryType.EXPENSE,
                    amountMinor = feeMinor,
                    categoryId = "cat-other-expense-other",
                    primaryAccountId = fromAccountId,
                    occurredAt = occurredAt,
                    merchant = "转账手续费",
                    note = "转账手续费单独记一笔支出",
                    source = EntrySource.TRANSFER_FEE,
                ),
                now,
            )
        }
        id
    }

    suspend fun updateEntry(
        entryId: String,
        draft: NewEntry,
        now: Long = System.currentTimeMillis(),
    ) {
        db.withTransaction {
            val old = entryDao.byId(entryId) ?: error("这笔流水已经不在了")
            require(!hasSpecialReference(entryId)) { "这笔流水属于借贷/储蓄/报销关系，请到对应页面处理" }
            val merged = draft.copy(
                ledgerId = old.ledgerId,
                source = old.source,
                importBatchId = old.importBatchId,
                externalKey = old.externalKey,
                linkedEntryId = draft.linkedEntryId ?: old.linkedEntryId,
            )
            val primary = merged.primaryAccountId?.let {
                accountDao.byId(it)?.account ?: error("请选择有效账户")
            }
            val counter = merged.counterAccountId?.let {
                accountDao.byId(it)?.account ?: error("请选择有效账户")
            }
            AccountingRules.validate(merged, primary, counter)
            // 只拦“改到”已归档账户；编辑归档账户上的历史流水（不改账户）保持可用。
            if (primary != null && primary.id != old.primaryAccountId) {
                require(!primary.archived) { "账户「${primary.name}」已归档，请换一个账户" }
            }
            if (counter != null && counter.id != old.counterAccountId) {
                require(!counter.archived) { "账户「${counter.name}」已归档，请换一个账户" }
            }
            validateCategory(merged)
            val affects = when {
                // 导入流水永远是账本记录：编辑类型/账户也不能隐式生成资金流水。
                old.source == EntrySource.IMPORT || old.importBatchId != null -> false
                merged.type == EntryType.TRANSFER -> true
                merged.primaryAccountId == null -> false
                merged.affectsAssets != null -> merged.affectsAssets
                old.affectsAssets -> true
                else -> true
            }
            validateRefundGuard(merged, entryId, affects)
            validateEntryExtensions(merged, primary, counter)
            if (old.type == EntryType.EXPENSE) {
                val refunds = entryDao.linkedTo(entryId).filter { it.type == EntryType.REFUND }
                val refunded = refunds.sumOf { it.amountMinor }
                if (refunds.isNotEmpty()) {
                    require(merged.type == EntryType.EXPENSE) { "这笔支出已有退款，不能改成其他类型" }
                }
                require(refunded <= merged.amountMinor) { "已退款 ${Money.formatMinor(refunded)}，金额不能改得比退款还小" }
            }
            if (old.type == EntryType.REFUND) {
                require(merged.type == EntryType.REFUND) { "退款记录不能改成其他类型，请删除后重新登记" }
            }
            val claims = reimbursementDao.byOriginal(entryId).filter { it.status != ClaimStatus.CANCELLED }
            if (claims.isNotEmpty()) {
                require(merged.type == EntryType.EXPENSE) { "这笔支出已挂报销，不能改成其他类型" }
                val claimed = claims.sumOf { it.amountMinor }
                require(claimed <= merged.amountMinor) {
                    "已报销 ${Money.formatMinor(claimed)}，金额不能改得比报销还小"
                }
            }
            accountDao.deleteMovementsOfEntry(entryId)
            tagDao.clearEntry(entryId)
            val updated = old.copy(
                type = merged.type,
                amountMinor = merged.amountMinor,
                categoryId = merged.categoryId,
                primaryAccountId = merged.primaryAccountId,
                counterAccountId = merged.counterAccountId,
                occurredAt = merged.occurredAt,
                merchant = merged.merchant,
                note = merged.note,
                linkedEntryId = merged.linkedEntryId,
                affectsAssets = affects,
                updatedAt = now,
                currency = merged.currency,
                originalAmountMinor = merged.originalAmountMinor,
                rateMicros = merged.rateMicros,
                platformStatus = merged.platformStatus,
                splitsJson = merged.splitsJson,
                paymentsJson = merged.paymentsJson,
                counterAmountMinor = merged.counterAmountMinor,
                counterOriginalAmountMinor = merged.counterOriginalAmountMinor,
                counterRateMicros = merged.counterRateMicros,
            )
            entryDao.update(updated)
            writeMovements(updated, primary, counter, affects, now)
            writeTags(updated, merged.tagIds)
        }
    }

    /** 移入回收站并返回回收分组键，供调用方提供「撤销」；流水不存在时返回 null。 */
    suspend fun deleteEntry(entryId: String): String? = db.withTransaction {
        val entry = entryDao.byId(entryId) ?: return@withTransaction null
        val claims = reimbursementDao.byOriginal(entryId)
        require(claims.none { it.status != ClaimStatus.CANCELLED }) { "这笔支出已挂报销，先处理报销关系" }
        require(!hasSpecialReference(entryId)) { "这笔流水属于借贷/储蓄/报销关系，请到对应页面处理" }
        require(entry.source != EntrySource.IMPORT && entry.importBatchId == null) {
            "导入流水不能单独删除；请到「导入记录」撤销整批"
        }
        require(!hasDeletionReference(entryId)) {
            "这笔流水已用于固定开销或分期还款，请先到对应页面处理"
        }
        // 原消费/转账被删除时，关联退款或汇兑差额一起进同一回收分组；恢复时整组写回。
        val linkedChildren = entryDao.linkedTo(entryId)
            .filter { it.type == EntryType.REFUND || it.source == EntrySource.TRANSFER_FEE }
        linkedChildren.forEach { child ->
            require(!hasSpecialReference(child.id)) { "关联流水被其他关系引用，先处理关联" }
        }
        claims.filter { it.status == ClaimStatus.CANCELLED }.forEach { reimbursementDao.delete(it.id) }
        val groupKey = newId("tg")
        (listOf(entry) + linkedChildren).forEach { target -> trashOneLocked(target, groupKey) }
        logOperation(
            "delete",
            "移入回收站：${EntryType.label(entry.type)} ${Money.formatMinor(entry.amountMinor)}" +
                if (linkedChildren.isEmpty()) "" else " + ${linkedChildren.size} 笔关联流水",
            null,
        )
        groupKey
    }

    /**
     * 单笔流水进回收站：流水、标签、资金流水快照写入 trash_entry；附件不删（恢复后仍挂在原 entryId 上，只有彻底删除才清理）。
     */
    private suspend fun trashOneLocked(target: EntryEntity, groupKey: String) {
        val tags = tagDao.tagIdsOf(target.id)
        val movements = entryExtraDao.movementsOfEntry(target.id)
        trashDao.insert(
            TrashEntryEntity(
                id = newId("trash"),
                entryJson = TrashCodec.encodeEntry(target),
                tagsJson = TrashCodec.encodeTags(tags),
                movementsJson = TrashCodec.encodeMovements(movements),
                summary = "${EntryType.label(target.type)} ${Money.formatMinor(target.amountMinor)}${if (target.merchant.isBlank()) "" else " · ${target.merchant}"}",
                deletedAt = System.currentTimeMillis(),
                groupKey = groupKey,
            ),
        )
        operationLogDao.clearEntryRef(target.id)
        accountDao.deleteMovementsOfEntry(target.id)
        tagDao.clearEntry(target.id)
        entryDao.delete(target.id)
    }

    suspend fun trashEntries(): List<TrashEntryEntity> = trashDao.all()

    /** 从回收站恢复整组；原 id 与标签、资金流水一起写回。任何引用缺失都整组回滚，绝不写出孤儿流水。 */
    suspend fun restoreTrash(trashId: String): String = db.withTransaction {
        val trash = trashDao.byId(trashId) ?: error("回收站记录不存在")
        val group = if (trash.groupKey.isBlank()) listOf(trash) else trashDao.byGroup(trash.groupKey)
        val ordered = group.map { item -> item to TrashCodec.decodeEntry(item.entryJson) }
            .sortedBy { (_, entry) -> if (entry.linkedEntryId == null) 0 else 1 }
        var restoredId = ""
        ordered.forEach { (item, entry) ->
            // 同一 id 已存在说明数据已被恢复过或状态异常：报错回滚，不能静默丢弃回收站记录。
            require(entryDao.byId(entry.id) == null) { "这笔流水已经存在，无法重复恢复" }
            require(ledgerDao.byId(entry.ledgerId) != null) { "这笔流水所属账本已不存在，无法恢复" }
            entry.categoryId?.let { id -> require(categoryDao.byId(id) != null) { "这笔流水的分类已不存在，无法恢复" } }
            listOfNotNull(entry.primaryAccountId, entry.counterAccountId).forEach { id ->
                require(accountDao.byId(id) != null) { "这笔流水的账户已不存在，无法恢复" }
            }
            val movements = TrashCodec.decodeMovements(item.movementsJson)
            movements.forEach { movement ->
                require(accountDao.byId(movement.accountId) != null) { "这笔流水的资金账户已不存在，无法恢复" }
                coverOpeningDate(movement.accountId, movement.occurredAt)
            }
            entryDao.insert(entry)
            movements.forEach { movement -> accountDao.insertMovement(movement) }
            TrashCodec.decodeTags(item.tagsJson).forEach { tagId ->
                if (tagDao.byId(tagId) != null) tagDao.link(EntryTagCrossRef(entry.id, tagId))
            }
            restoredId = entry.id
            trashDao.delete(item.id)
        }
        logOperation("restore", "从回收站恢复 ${group.size} 笔", restoredId.ifBlank { null })
        restoredId
    }

    /** 按回收分组键整组恢复，供「撤销删除」使用；组内任一引用缺失都整组回滚。 */
    suspend fun restoreTrashGroup(groupKey: String): String {
        val first = trashDao.byGroup(groupKey).firstOrNull() ?: error("回收站记录不存在")
        return restoreTrash(first.id)
    }

    suspend fun purgeTrash(trashId: String) = db.withTransaction {
        val trash = trashDao.byId(trashId) ?: return@withTransaction
        val group = if (trash.groupKey.isBlank()) listOf(trash) else trashDao.byGroup(trash.groupKey)
        group.forEach { item ->
            val entry = TrashCodec.decodeEntry(item.entryJson)
            operationLogDao.clearEntryRef(entry.id)
            attachmentDao.deleteForEntry(entry.id)
            trashDao.delete(item.id)
        }
        logOperation("purge", "彻底删除 ${group.size} 笔", null)
    }

    suspend fun recentOperations(limit: Int = 50): List<OperationLogEntity> = operationLogDao.recent(limit)

    /** 只读孤儿检测：返回“表.关系 = 数量”，不自动删除任何数据。 */
    suspend fun invariantIssues(): List<Pair<String, Int>> {
        val sqlite = db.openHelper.readableDatabase
        // 表间没有数据库外键（历史库兼容），这里用只读 SQL 把可能的孤儿逐条列出来；
        // 只统计数量，不删除也不自动修复，避免误伤用户账本。
        val checks = listOf(
            "流水缺账本" to "SELECT COUNT(*) FROM entry e WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=e.ledgerId)",
            "流水缺分类" to "SELECT COUNT(*) FROM entry e WHERE e.categoryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM category c WHERE c.id=e.categoryId)",
            "流水缺账户" to "SELECT COUNT(*) FROM entry e WHERE e.primaryAccountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=e.primaryAccountId)",
            "流水缺对方账户" to "SELECT COUNT(*) FROM entry e WHERE e.counterAccountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=e.counterAccountId)",
            "流水缺导入批次" to "SELECT COUNT(*) FROM entry e WHERE e.importBatchId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM import_batch b WHERE b.id=e.importBatchId)",
            "流水与批次跨账本" to "SELECT COUNT(*) FROM entry e JOIN import_batch b ON b.id=e.importBatchId WHERE b.ledgerId<>e.ledgerId",
            "退款缺原单" to "SELECT COUNT(*) FROM entry e WHERE e.linkedEntryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry o WHERE o.id=e.linkedEntryId)",
            "退款与原单跨账本" to "SELECT COUNT(*) FROM entry e JOIN entry o ON o.id=e.linkedEntryId WHERE o.ledgerId<>e.ledgerId",
            "资金流水缺账户" to "SELECT COUNT(*) FROM account_movement m WHERE NOT EXISTS (SELECT 1 FROM account a WHERE a.id=m.accountId)",
            "资金流水缺来源" to "SELECT COUNT(*) FROM account_movement m WHERE m.sourceEntryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=m.sourceEntryId)",
            "标签关联缺流水" to "SELECT COUNT(*) FROM entry_tag et WHERE NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=et.entryId)",
            "标签关联缺标签" to "SELECT COUNT(*) FROM entry_tag et WHERE NOT EXISTS (SELECT 1 FROM tag t WHERE t.id=et.tagId)",
            "标签关联跨账本" to "SELECT COUNT(*) FROM entry_tag et JOIN entry e ON e.id=et.entryId JOIN tag t ON t.id=et.tagId WHERE e.ledgerId<>t.ledgerId",
            "导入行缺批次" to "SELECT COUNT(*) FROM import_row r WHERE NOT EXISTS (SELECT 1 FROM import_batch b WHERE b.id=r.batchId)",
            "导入行缺流水" to "SELECT COUNT(*) FROM import_row r WHERE r.entryId IS NOT NULL AND COALESCE(r.undoStatus,'') <> 'undone' AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=r.entryId)",
            "导入行与批次跨账本" to "SELECT COUNT(*) FROM import_row r JOIN import_batch b ON b.id=r.batchId JOIN entry e ON e.id=r.entryId WHERE e.ledgerId<>b.ledgerId",
            // 回收站只快照流水 JSON，附件仍挂在原 entryId 上；按 entryId 判断，避免把回收站里的附件误报成孤儿。
            "附件缺流水" to "SELECT COUNT(*) FROM entry_attachment a WHERE NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=a.entryId) AND NOT EXISTS (SELECT 1 FROM trash_entry t WHERE instr(t.entryJson, a.entryId) > 0)",
            "资金流水早于开账日（不计入余额）" to "SELECT COUNT(*) FROM account_movement m JOIN account a ON a.id=m.accountId WHERE m.occurredAt < a.openingDate",
            "预算月缺账本" to "SELECT COUNT(*) FROM budget_month b WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=b.ledgerId)",
            "预算分类缺账本" to "SELECT COUNT(*) FROM budget_category b WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=b.ledgerId)",
            "预算分类缺分类" to "SELECT COUNT(*) FROM budget_category b WHERE NOT EXISTS (SELECT 1 FROM category c WHERE c.id=b.categoryId)",
            "周期规则缺账本" to "SELECT COUNT(*) FROM recurring_rule r WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=r.ledgerId)",
            "周期规则缺分类" to "SELECT COUNT(*) FROM recurring_rule r WHERE r.categoryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM category c WHERE c.id=r.categoryId)",
            "周期规则缺账户" to "SELECT COUNT(*) FROM recurring_rule r WHERE r.accountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=r.accountId)",
            "周期发生缺规则" to "SELECT COUNT(*) FROM recurring_occurrence o WHERE NOT EXISTS (SELECT 1 FROM recurring_rule r WHERE r.id=o.ruleId)",
            "周期发生缺流水" to "SELECT COUNT(*) FROM recurring_occurrence o WHERE o.entryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=o.entryId)",
            "储蓄目标缺账本" to "SELECT COUNT(*) FROM savings_goal g WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=g.ledgerId)",
            "储蓄目标缺账户" to "SELECT COUNT(*) FROM savings_goal g WHERE g.accountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=g.accountId)",
            "储蓄划拨缺目标" to "SELECT COUNT(*) FROM savings_allocation a WHERE NOT EXISTS (SELECT 1 FROM savings_goal g WHERE g.id=a.goalId)",
            "储蓄划拨缺流水" to "SELECT COUNT(*) FROM savings_allocation a WHERE a.entryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=a.entryId)",
            "借贷缺账本" to "SELECT COUNT(*) FROM loan l WHERE NOT EXISTS (SELECT 1 FROM ledger x WHERE x.id=l.ledgerId)",
            "借贷缺流水" to "SELECT COUNT(*) FROM loan l WHERE l.entryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=l.entryId)",
            "借贷缺账户" to "SELECT COUNT(*) FROM loan l WHERE l.accountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=l.accountId)",
            "还款缺借贷" to "SELECT COUNT(*) FROM loan_payment p WHERE NOT EXISTS (SELECT 1 FROM loan l WHERE l.id=p.loanId)",
            "还款缺流水" to "SELECT COUNT(*) FROM loan_payment p WHERE p.entryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=p.entryId)",
            "还款缺账户" to "SELECT COUNT(*) FROM loan_payment p WHERE p.accountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=p.accountId)",
            "报销缺账本" to "SELECT COUNT(*) FROM reimbursement r WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=r.ledgerId)",
            "报销缺原单" to "SELECT COUNT(*) FROM reimbursement r WHERE r.originalEntryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=r.originalEntryId)",
            "报销缺到账账户" to "SELECT COUNT(*) FROM reimbursement r WHERE r.targetAccountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=r.targetAccountId)",
            "报销到账缺报销" to "SELECT COUNT(*) FROM reimbursement_receipt r WHERE NOT EXISTS (SELECT 1 FROM reimbursement c WHERE c.id=r.claimId)",
            "报销到账缺账户" to "SELECT COUNT(*) FROM reimbursement_receipt r WHERE r.accountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=r.accountId)",
            "报销到账缺流水" to "SELECT COUNT(*) FROM reimbursement_receipt r WHERE r.entryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=r.entryId)",
            "导入批次缺账本" to "SELECT COUNT(*) FROM import_batch b WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=b.ledgerId)",
            "分期计划缺账本" to "SELECT COUNT(*) FROM installment_plan p WHERE NOT EXISTS (SELECT 1 FROM ledger l WHERE l.id=p.ledgerId)",
            "分期计划缺原单" to "SELECT COUNT(*) FROM installment_plan p WHERE p.sourceEntryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=p.sourceEntryId)",
            "分期计划缺还款账户" to "SELECT COUNT(*) FROM installment_plan p WHERE p.accountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=p.accountId)",
            "分期计划缺信用卡" to "SELECT COUNT(*) FROM installment_plan p WHERE p.creditAccountId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM account a WHERE a.id=p.creditAccountId)",
            "分期计划缺分类" to "SELECT COUNT(*) FROM installment_plan p WHERE p.categoryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM category c WHERE c.id=p.categoryId)",
            "分期项缺计划" to "SELECT COUNT(*) FROM installment_item i WHERE NOT EXISTS (SELECT 1 FROM installment_plan p WHERE p.id=i.planId)",
            "分期项缺流水" to "SELECT COUNT(*) FROM installment_item i WHERE i.entryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=i.entryId)",
            "分类缺父分类" to "SELECT COUNT(*) FROM category c WHERE c.parentId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM category p WHERE p.id=c.parentId)",
            "操作日志缺流水" to "SELECT COUNT(*) FROM operation_log l WHERE l.entryId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM entry e WHERE e.id=l.entryId)",
        )
        return checks.mapNotNull { (label, query) ->
            val count = sqlite.query(query).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            if (count > 0) label to count else null
        }
    }

    private suspend fun logOperation(kind: String, detail: String, entryId: String? = null) {
        operationLogDao.insert(
            OperationLogEntity(
                id = newId("log"),
                kind = kind,
                detail = detail,
                entryId = entryId,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    // ---------------------------------------------------------------- 附件

    suspend fun addAttachment(entryId: String, fileName: String, mime: String, bytes: ByteArray): EntryAttachmentEntity =
        db.withTransaction {
            require(entryDao.byId(entryId) != null) { "流水不存在" }
            require(bytes.isNotEmpty()) { "附件为空" }
            require(bytes.size <= MAX_ATTACHMENT_BYTES) { "附件超过 8 MiB，请压缩后再试" }
            val attachment = EntryAttachmentEntity(
                id = newId("att"),
                entryId = entryId,
                fileName = fileName,
                mime = mime,
                bytes = bytes,
                createdAt = System.currentTimeMillis(),
            )
            attachmentDao.insert(attachment)
            val entry = entryDao.byId(entryId)!!
            val ids = (EntryMeta.attachmentIds(entry.attachmentsJson) + attachment.id).distinct()
            entryDao.update(entry.copy(attachmentsJson = EntryMeta.encodeAttachmentIds(ids), updatedAt = System.currentTimeMillis()))
            logOperation("attachment", "添加凭证 ${fileName}", entryId)
            attachment
        }

    suspend fun attachments(entryId: String): List<EntryAttachmentEntity> = attachmentDao.list(entryId)

    suspend fun deleteAttachment(entryId: String, attachmentId: String) = db.withTransaction {
        attachmentDao.delete(attachmentId)
        val entry = entryDao.byId(entryId) ?: return@withTransaction
        val ids = EntryMeta.attachmentIds(entry.attachmentsJson).filterNot { it == attachmentId }
        entryDao.update(entry.copy(attachmentsJson = EntryMeta.encodeAttachmentIds(ids), updatedAt = System.currentTimeMillis()))
        logOperation("attachment", "移除凭证", entryId)
    }

    // ---------------------------------------------------------------- 记账记忆与整理

    suspend fun merchantSuggestions(ledgerId: String): List<String> = entryExtraDao.recentMerchants(ledgerId)

    suspend fun noteSuggestions(ledgerId: String): List<String> = entryExtraDao.recentNotes(ledgerId)

    suspend fun lastEntryForMerchant(ledgerId: String, merchant: String): EntryEntity? =
        entryExtraDao.lastMerchantEntry(ledgerId, merchant)

    suspend fun refundCandidates(ledgerId: String, amountMinor: Long, occurredAt: Long): List<EntryEntity> {
        val day = 24L * 60 * 60 * 1000
        return entryExtraDao.forRange(ledgerId, occurredAt - 120 * day, occurredAt + 1)
            .filter { it.type == EntryType.EXPENSE && it.amountMinor >= amountMinor }
            .sortedByDescending { it.occurredAt }
            .filter { expense ->
                expense.amountMinor - entryDao.linkedTo(expense.id)
                    .filter { it.type == EntryType.REFUND }.sumOf { it.amountMinor } >= amountMinor
            }
            .take(20)
    }

    suspend fun countCategoryUsage(categoryId: String): Int = entryExtraDao.countByCategory(categoryId)

    suspend fun mergeCategory(sourceId: String, targetId: String, now: Long = System.currentTimeMillis()): Pair<Int, Int> =
        db.withTransaction {
            require(sourceId != targetId) { "不能合并到自身" }
            val source = categoryDao.byId(sourceId) ?: error("源分类不存在")
            val target = categoryDao.byId(targetId) ?: error("目标分类不存在")
            require(source.entryType == target.entryType) { "只能合并同方向分类" }
            require(source.parentId == target.parentId) { "请先合并到同一级分类" }
            val affected = entryExtraDao.countByCategory(sourceId)
            entryExtraDao.reassignCategory(sourceId, targetId, now)
            entryDao.withSplitCategory(sourceId).forEach { entry ->
                val splits = EntryMeta.splits(entry.splitsJson).map {
                    if (it.categoryId == sourceId) it.copy(categoryId = targetId) else it
                }
                entryDao.update(entry.copy(splitsJson = EntryMeta.encodeSplits(splits), updatedAt = now))
            }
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
            recurringDao.reassignCategory(sourceId, targetId)
            installmentDao.reassignCategory(sourceId, targetId)
            categoryDao.reassignChildren(sourceId, targetId)
            categoryDao.update(source.copy(archived = true))
            logOperation("category", "合并分类「${source.name}」到「${target.name}」", null)
            affected to categoryDao.allNow().count { it.parentId == targetId }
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
        val reordered = tags.toMutableList().also { it.removeAt(index); it.add(target, tags[index]) }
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
        logOperation("tag", "合并标签「${source.name}」到「${target.name}」", null)
        entryIds.size
    }


    suspend fun ledgerEntryCount(ledgerId: String): Int = entryDao.countForLedger(ledgerId)

    data class BatchOutcome(
        val changed: Int,
        val skipped: Int,
        val message: String,
        val groupKeys: List<String> = emptyList(),
    )

    suspend fun batchSetCategory(ids: Collection<String>, categoryId: String): BatchOutcome = db.withTransaction {
        val category = categoryDao.byId(categoryId) ?: error("分类不存在")
        var changed = 0
        var skipped = 0
        var splitSkipped = 0
        ids.forEach { id ->
            val entry = entryDao.byId(id) ?: return@forEach
            when {
                entry.type !in EntryType.normal || entry.type != category.entryType -> skipped++
                EntryMeta.splits(entry.splitsJson).isNotEmpty() -> splitSkipped++
                else -> {
                    entryDao.update(entry.copy(categoryId = categoryId, updatedAt = System.currentTimeMillis()))
                    changed++
                }
            }
        }
        val message = "已改 $changed 笔，跳过 $skipped 笔特殊或方向不符的流水" +
            if (splitSkipped > 0) "，$splitSkipped 笔拆分流水请逐笔修改" else ""
        BatchOutcome(changed, skipped + splitSkipped, message)
    }

    data class BatchCorrectionOutcome(
        val changed: Int,
        val skipped: Int,
        val failed: Int,
        val reasons: List<String>,
    )

    /**
     * 批量修正账户引用、日期、商户或备注。
     * 有真实资金流水的记录不批量改账户/日期，避免绕过 movement；关系记录按规则跳过。
     */
    suspend fun batchCorrect(
        ids: Collection<String>,
        accountId: String? = null,
        occurredAt: Long? = null,
        merchant: String? = null,
        note: String? = null,
        now: Long = System.currentTimeMillis(),
    ): BatchCorrectionOutcome = db.withTransaction {
        var changed = 0
        var skipped = 0
        var failed = 0
        val reasons = mutableListOf<String>()
        ids.forEach { id ->
            val entry = entryDao.byId(id) ?: run { skipped++; return@forEach }
            val hasRelations = entryDao.linkedTo(id).isNotEmpty() ||
                reimbursementDao.byOriginal(id).isNotEmpty() || hasSpecialReference(id)
            when {
                entry.type !in EntryType.normal -> {
                    skipped++
                    reasons += "特殊类型跳过"
                }
                hasRelations -> {
                    skipped++
                    reasons += "存在退款/报销/借贷关系，跳过"
                }
                entry.affectsAssets && (accountId != null || occurredAt != null) -> {
                    skipped++
                    reasons += "有资金流水，账户/日期请逐笔编辑"
                }
                else -> {
                    runCatching {
                        entryDao.update(
                            entry.copy(
                                primaryAccountId = accountId ?: entry.primaryAccountId,
                                occurredAt = occurredAt ?: entry.occurredAt,
                                merchant = merchant?.trim() ?: entry.merchant,
                                note = note?.trim() ?: entry.note,
                                updatedAt = now,
                            ),
                        )
                        changed++
                    }.onFailure {
                        failed++
                        reasons += it.message ?: "写入失败"
                    }
                }
            }
        }
        logOperation("batch", "批量修正 $changed 笔，跳过 $skipped 笔，失败 $failed 笔", null)
        BatchCorrectionOutcome(changed, skipped, failed, reasons.distinct())
    }

    suspend fun batchDelete(ids: Collection<String>): BatchOutcome = db.withTransaction {
        var changed = 0
        var skipped = 0
        val groupKeys = mutableListOf<String>()
        ids.forEach { id ->
            val entry = entryDao.byId(id) ?: return@forEach
            val imported = entry.source == EntrySource.IMPORT || entry.importBatchId != null
            val blocked = imported ||
                entryDao.linkedTo(id).isNotEmpty() ||
                reimbursementDao.byOriginal(id).isNotEmpty() ||
                hasSpecialReference(id) ||
                hasDeletionReference(id)
            if (blocked) {
                skipped++
            } else {
                // 与单笔删除一致：进回收站可恢复，不做不可逆的永久删除（误选即丢数据是不允许的）。
                val groupKey = newId("tg")
                trashOneLocked(entry, groupKey)
                groupKeys += groupKey
                changed++
            }
        }
        if (changed > 0) logOperation("delete", "批量移入回收站 $changed 笔，保留 $skipped 笔", null)
        BatchOutcome(
            changed,
            skipped,
            "已移入回收站 $changed 笔；有退款/报销/导入/固定开销或分期关联的 $skipped 笔保留",
            groupKeys,
        )
    }

    // ---------------------------------------------------------------- 预算

    suspend fun monthlyBudget(ledgerId: String, month: YearMonth): BudgetMonthEntity? =
        budgetDao.month(ledgerId, month.toString())

    suspend fun categoryBudgets(ledgerId: String, month: YearMonth): List<BudgetCategoryEntity> =
        budgetDao.categories(ledgerId, month.toString())

    suspend fun copyBudgetFromPrevious(ledgerId: String, month: YearMonth, now: Long = System.currentTimeMillis()) {
        val previous = month.minusMonths(1)
        val oldTotal = budgetDao.month(ledgerId, previous.toString()) ?: error("上月没有预算可沿用")
        val oldCategories = budgetDao.categories(ledgerId, previous.toString())
        budgetDao.upsertMonth(BudgetMonthEntity(ledgerId, month.toString(), oldTotal.totalMinor, now))
        oldCategories.forEach { category ->
            budgetDao.upsertCategory(
                BudgetCategoryEntity(ledgerId, month.toString(), category.categoryId, category.limitMinor, now),
            )
        }
        logOperation("budget", "沿用 ${previous} 预算到 ${month}", null)
    }

    /** 上月剩余预算：仅在上月有预算且有可计算结余时返回。 */
    suspend fun budgetCarryover(ledgerId: String, month: YearMonth, startDay: Int = 1): Long? {
        val previous = month.minusMonths(1)
        val total = budgetDao.month(ledgerId, previous.toString())?.totalMinor ?: return null
        val entries = entriesForMonth(ledgerId, previous, startDay = startDay)
        val excluded = budgetExcludedEntryIds(ledgerId)
        val expenseIds = entries.filter { it.type == EntryType.EXPENSE && it.id !in excluded }.map { it.id }.toSet()
        val refunds = entries.filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
            .groupBy { it.linkedEntryId }.mapValues { (_, list) -> list.sumOf { it.amountMinor } }
        val spent = entries.filter { it.id in expenseIds }.sumOf {
            (it.amountMinor - (refunds[it.id] ?: 0)).coerceAtLeast(0)
        }
        return (total - spent).coerceAtLeast(0)
    }

    suspend fun excludeBudgetTagIdOrNull(ledgerId: String): String? =
        tagDao.byName(ledgerId, EXCLUDE_BUDGET_TAG_NAME)?.id

    suspend fun ensureExcludeBudgetTagId(ledgerId: String, now: Long = System.currentTimeMillis()): String {
        tagDao.byName(ledgerId, EXCLUDE_BUDGET_TAG_NAME)?.let { return it.id }
        val id = newId("tag")
        tagDao.insert(TagEntity(id = id, ledgerId = ledgerId, name = EXCLUDE_BUDGET_TAG_NAME, createdAt = now))
        return id
    }

    suspend fun budgetExcludedEntryIds(ledgerId: String): Set<String> {
        val tagId = tagDao.byName(ledgerId, EXCLUDE_BUDGET_TAG_NAME)?.id ?: return emptySet()
        return tagDao.entryIdsWithTag(tagId).toSet()
    }

    suspend fun setMonthlyBudget(ledgerId: String, month: YearMonth, totalMinor: Long, now: Long = System.currentTimeMillis()) {
        require(totalMinor >= 0) { "预算不能为负数" }
        budgetDao.upsertMonth(BudgetMonthEntity(ledgerId, month.toString(), totalMinor, now))
    }

    suspend fun setCategoryBudget(
        ledgerId: String,
        month: YearMonth,
        categoryId: String,
        limitMinor: Long,
        now: Long = System.currentTimeMillis(),
    ) {
        require(limitMinor >= 0) { "分类预算不能为负数" }
        budgetDao.upsertCategory(BudgetCategoryEntity(ledgerId, month.toString(), categoryId, limitMinor, now))
    }

    suspend fun removeCategoryBudget(ledgerId: String, month: YearMonth, categoryId: String) =
        budgetDao.deleteCategory(ledgerId, month.toString(), categoryId)

    // ---------------------------------------------------------------- 固定开销

    fun observeRecurring(ledgerId: String): Flow<List<RecurringRuleEntity>> = recurringDao.observe(ledgerId)

    suspend fun recurringRules(ledgerId: String): List<RecurringRuleEntity> = recurringDao.allNow(ledgerId)

    suspend fun createRecurring(
        ledgerId: String,
        name: String,
        type: String,
        amountMinor: Long,
        categoryId: String?,
        accountId: String?,
        frequency: String,
        startDate: LocalDate,
        dayOfMonth: Int,
        endDate: LocalDate?,
        reminderDaysBefore: Int,
        intervalUnit: String = "month",
        intervalCount: Int = 1,
        autoPost: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ): RecurringRuleEntity {
        require(name.trim().isNotEmpty()) { "项目名称不能为空" }
        require(amountMinor > 0) { "金额必须大于 0" }
        require(type == EntryType.EXPENSE || type == EntryType.INCOME) { "固定开销只支持收入或支出" }
        require(frequency in setOf("monthly", "weekly", "yearly")) { "周期不合法" }
        require(dayOfMonth in 1..31) { "日期必须在 1–31 日之间" }
        require(reminderDaysBefore in setOf(0, 1, 3, 7, 14)) { "提醒天数不合法" }
        require(intervalUnit in setOf("day", "week", "month", "year")) { "间隔单位不合法" }
        require(intervalCount in 1..200) { "间隔次数需在 1-200 之间" }
        if (endDate != null) require(!endDate.isBefore(startDate)) { "结束日期不能早于开始日期" }
        val zone = ZoneId.systemDefault()
        val entity = RecurringRuleEntity(
            id = newId("rule"),
            ledgerId = ledgerId,
            name = name.trim(),
            type = type,
            amountMinor = amountMinor,
            categoryId = categoryId,
            accountId = accountId,
            frequency = frequency,
            dayOfMonth = dayOfMonth,
            startDate = startDate.atStartOfDay(zone).toInstant().toEpochMilli(),
            endDate = endDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            reminderDaysBefore = reminderDaysBefore,
            intervalUnit = intervalUnit,
            intervalCount = intervalCount,
            autoPost = autoPost,
            createdAt = now,
        )
        recurringDao.insert(entity)
        return entity
    }

    suspend fun setRecurringEnabled(ruleId: String, enabled: Boolean) {
        val rule = recurringDao.byId(ruleId) ?: error("规则不存在")
        recurringDao.update(rule.copy(enabled = enabled))
    }

    suspend fun deleteRecurring(ruleId: String) = db.withTransaction {
        // 发生记录是规则的从属数据；只删规则会留下“周期发生缺规则”的孤儿。
        recurringDao.deleteOccurrences(ruleId)
        recurringDao.delete(ruleId)
    }

    suspend fun upcomingRecurring(
        ledgerId: String,
        today: LocalDate = LocalDate.now(),
        withinDays: Int = 30,
    ): List<UpcomingBill> {
        val zone = ZoneId.systemDefault()
        return recurringDao.allNow(ledgerId)
            .filter { it.enabled }
            .mapNotNull { rule ->
                val due = RecurringSchedule.nextDueDate(rule, today) ?: return@mapNotNull null
                val days = java.time.temporal.ChronoUnit.DAYS.between(today, due)
                if (days > withinDays) return@mapNotNull null
                val key = RecurringSchedule.key(rule, due)
                // 本期已记入/已跳过的规则不再出现在首页待扣里，避免“已经付过还提示待扣”。
                val handled = recurringDao.occurrence(rule.id, key)?.status
                if (handled == "recorded" || handled == "skipped") return@mapNotNull null
                UpcomingBill(rule, due, key, days)
            }
            .sortedBy { it.dueDate }
    }

    suspend fun confirmRecurring(
        ruleId: String,
        periodKeyValue: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val rule = recurringDao.byId(ruleId) ?: error("规则不存在")
        require(rule.enabled) { "这条规则已暂停" }
        val existing = recurringDao.occurrence(ruleId, periodKeyValue)
        val existingEntryId = existing?.entryId
        if (existing?.status == "recorded" && existingEntryId != null) {
            return@withTransaction existingEntryId
        }
        val due = RecurringSchedule.dueDate(rule, periodKeyValue) ?: error("这一期不在规则范围内")
        val zone = ZoneId.systemDefault()
        val entryId = insertEntryLocked(
            NewEntry(
                ledgerId = rule.ledgerId,
                type = rule.type,
                amountMinor = rule.amountMinor,
                categoryId = rule.categoryId,
                primaryAccountId = rule.accountId,
                occurredAt = due.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                merchant = rule.name,
                note = "固定开销 · $periodKeyValue",
                source = EntrySource.RECURRING,
            ),
            now,
        )
        recurringDao.upsertOccurrence(
            RecurringOccurrenceEntity(ruleId, periodKeyValue, "recorded", entryId, now),
        )
        entryId
    }

    suspend fun skipRecurring(ruleId: String, periodKeyValue: String, now: Long = System.currentTimeMillis()) {
        recurringDao.upsertOccurrence(RecurringOccurrenceEntity(ruleId, periodKeyValue, "skipped", null, now))
    }

    suspend fun recurringOccurrences(ruleId: String): List<RecurringOccurrenceEntity> =
        recurringDao.occurrences(ruleId)

    // ---------------------------------------------------------------- 储蓄目标

    fun observeSavings(ledgerId: String): Flow<List<SavingsGoalWithSaved>> = savingsDao.observe(ledgerId)

    suspend fun createSavingsGoal(
        ledgerId: String,
        name: String,
        targetMinor: Long,
        accountId: String?,
        targetDate: LocalDate? = null,
        now: Long = System.currentTimeMillis(),
    ): SavingsGoalEntity {
        require(name.trim().isNotEmpty()) { "目标名称不能为空" }
        require(targetMinor > 0) { "目标金额必须大于 0" }
        require(accountId != null) { "储蓄目标需要一个真实存放账户" }
        val zone = ZoneId.systemDefault()
        val entity = SavingsGoalEntity(
            id = newId("goal"),
            ledgerId = ledgerId,
            name = name.trim(),
            targetMinor = targetMinor,
            targetDate = targetDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            accountId = accountId,
            createdAt = now,
        )
        savingsDao.insertGoal(entity)
        return entity
    }

    suspend fun updateSavingsGoal(goal: SavingsGoalEntity) = savingsDao.updateGoal(goal)

    /**
     * 存入/取出都写真实转账：钱从来源账户到目标账户（或反向），目标本身不产生第二份资产。
     */
    suspend fun allocateSavings(
        goalId: String,
        sourceAccountId: String,
        amountMinor: Long,
        deposit: Boolean,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val goal = savingsDao.byId(goalId) ?: error("储蓄目标不存在")
        require(goal.goal.status == GoalStatus.ACTIVE) { "目标已暂停、完成或归档，不能继续存取" }
        require(amountMinor > 0) { "金额必须大于 0" }
        if (!deposit) {
            val saved = savingsDao.saved(goalId)
            require(amountMinor <= saved) { "取出金额不能超过已预留的 " + Money.formatMinor(saved) }
        }
        val target = goal.goal.accountId ?: error("目标没有设置存放账户")
        require(sourceAccountId != target) { "来源账户不能和目标账户相同" }
        val entryId = if (deposit) {
            insertEntryLocked(
                NewEntry(
                    ledgerId = goal.goal.ledgerId,
                    type = EntryType.TRANSFER,
                    amountMinor = amountMinor,
                    primaryAccountId = sourceAccountId,
                    counterAccountId = target,
                    occurredAt = occurredAt,
                    merchant = goal.goal.name,
                    note = "存入储蓄目标",
                ),
                now,
            )
        } else {
            insertEntryLocked(
                NewEntry(
                    ledgerId = goal.goal.ledgerId,
                    type = EntryType.TRANSFER,
                    amountMinor = amountMinor,
                    primaryAccountId = target,
                    counterAccountId = sourceAccountId,
                    occurredAt = occurredAt,
                    merchant = goal.goal.name,
                    note = "从储蓄目标取出",
                ),
                now,
            )
        }
        savingsDao.insertAllocation(
            SavingsAllocationEntity(
                id = newId("alloc"),
                goalId = goalId,
                entryId = entryId,
                amountMinor = if (deposit) amountMinor else -amountMinor,
                createdAt = now,
            ),
        )
        entryId
    }

    // ---------------------------------------------------------------- 借贷

    fun observeLoans(ledgerId: String): Flow<List<LoanWithPaid>> = loanDao.observe(ledgerId)

    suspend fun createLoan(
        ledgerId: String,
        counterparty: String,
        direction: String,
        principalMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        dueDate: LocalDate? = null,
        note: String = "",
        now: Long = System.currentTimeMillis(),
    ): LoanEntity = db.withTransaction {
        require(counterparty.trim().isNotEmpty()) { "对方/用途不能为空" }
        require(principalMinor > 0) { "本金必须大于 0" }
        require(direction == "lend" || direction == "borrow") { "借贷方向不合法" }
        val fundingAccount = accountDao.byId(accountId)?.account ?: error("账户不存在")
        require(!fundingAccount.archived) { "账户「${fundingAccount.name}」已归档，请换一个账户" }
        require(fundingAccount.type == AccountType.ASSET) { "借出或借入请选择现金、钱包或银行卡等资金账户；信用卡负债不能直接作为本金账户" }
        val zone = ZoneId.systemDefault()
        val entryType = if (direction == "lend") EntryType.LOAN_OUT else EntryType.LOAN_IN
        val entryId = insertEntryLocked(
            NewEntry(
                ledgerId = ledgerId,
                type = entryType,
                amountMinor = principalMinor,
                primaryAccountId = accountId,
                occurredAt = occurredAt,
                merchant = counterparty.trim(),
                note = note,
                source = EntrySource.MANUAL,
            ),
            now,
        )
        val loan = LoanEntity(
            id = newId("loan"),
            ledgerId = ledgerId,
            counterparty = counterparty.trim(),
            direction = direction,
            principalMinor = principalMinor,
            accountId = accountId,
            occurredAt = occurredAt,
            dueDate = dueDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            note = note,
            status = LoanStatus.OPEN,
            entryId = entryId,
            createdAt = now,
        )
        loanDao.insert(loan)
        loan
    }

    suspend fun payLoan(
        loanId: String,
        principalMinor: Long,
        interestMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val loan = loanDao.byId(loanId) ?: error("借贷记录不存在")
        require(principalMinor >= 0 && interestMinor >= 0) { "金额不能为负数" }
        require(principalMinor > 0 || interestMinor > 0) { "还款金额必须大于 0" }
        val paid = loanDao.payments(loanId).sumOf { it.principalMinor }
        val remaining = (loan.principalMinor - paid).coerceAtLeast(0)
        require(principalMinor <= remaining) { "本金还款不能超过剩余 ${Money.formatMinor(remaining)}" }
        val primary = accountDao.byId(accountId)?.account ?: error("账户不存在")
        require(!primary.archived) { "账户「${primary.name}」已归档，请换一个账户" }
        require(primary.type == AccountType.ASSET) { "登记收回或还款请选择资金账户；信用卡负债不能直接作为收付账户" }
        var principalEntryId: String? = null
        if (principalMinor > 0) {
            // 本金分支绕过 insertEntryLocked，因此在这里同样保证开账日不晚于还款日期。
            coverOpeningDate(accountId, occurredAt)
            val direction = if (loan.direction == "lend") "in" else "out"
            val entryId = newId("e")
            val entry = EntryEntity(
                id = entryId,
                ledgerId = loan.ledgerId,
                type = EntryType.LOAN_REPAY,
                amountMinor = principalMinor,
                primaryAccountId = accountId,
                occurredAt = occurredAt,
                merchant = loan.counterparty,
                note = if (loan.direction == "lend") "收回借出本金" else "归还借入本金",
                source = EntrySource.MANUAL,
                affectsAssets = true,
                createdAt = now,
                updatedAt = now,
            )
            entryDao.insert(entry)
            accountDao.insertMovement(
                AccountMovementEntity(
                    id = newId("mv"),
                    accountId = accountId,
                    deltaMinor = AccountMath.delta(primary.type, direction, principalMinor),
                    kind = "entry",
                    reason = if (loan.direction == "lend") "收回借出本金" else "归还借入本金",
                    sourceEntryId = entryId,
                    occurredAt = occurredAt,
                    createdAt = now,
                ),
            )
            principalEntryId = entryId
        }
        var interestEntryId: String? = null
        if (interestMinor > 0) {
            val interestCategoryId = if (loan.direction == "lend") {
                "cat-other-income-interest"
            } else {
                categoryDao.byId("cat-finance-cost-interest")?.takeUnless { it.archived }?.id
                    ?: "cat-other-expense-other"
            }
            interestEntryId = insertEntryLocked(
                NewEntry(
                    ledgerId = loan.ledgerId,
                    type = if (loan.direction == "lend") EntryType.INCOME else EntryType.EXPENSE,
                    amountMinor = interestMinor,
                    categoryId = interestCategoryId,
                    primaryAccountId = accountId,
                    occurredAt = occurredAt,
                    merchant = loan.counterparty,
                    note = if (loan.direction == "lend") "借出利息收入" else "借款利息/手续费",
                ),
                now,
            )
        }
        loanDao.insertPayment(
            LoanPaymentEntity(
                id = newId("pay"),
                loanId = loanId,
                principalMinor = principalMinor,
                interestMinor = interestMinor,
                accountId = accountId,
                occurredAt = occurredAt,
                entryId = principalEntryId,
                interestEntryId = interestEntryId,
                createdAt = now,
            ),
        )
        val newPaid = paid + principalMinor
        if (newPaid >= loan.principalMinor) {
            loanDao.update(loan.copy(status = LoanStatus.CLOSED))
        }
        principalEntryId ?: ""
    }

    suspend fun loanPayments(loanId: String): List<LoanPaymentEntity> = loanDao.payments(loanId)

    /**
     * 删除一笔借贷记录，并把本金与已登记还款的流水一起撤销（余额自动回到记账前）。
     * 只删除本笔借贷自己的流水；任何一笔流水已有凭证、或已被移入回收站时拒绝，避免误删用户凭证或留下孤儿。
     */
    suspend fun deleteLoan(loanId: String): Unit = db.withTransaction {
        val loan = loanDao.byId(loanId) ?: error("借贷记录不存在")
        val payments = loanDao.payments(loanId)
        val entryIds = (listOfNotNull(loan.entryId) +
            payments.flatMap { listOfNotNull(it.entryId, it.interestEntryId) }).distinct()
        entryIds.forEach { entryId ->
            val entry = entryDao.byId(entryId)
                ?: error("这笔借贷的流水已不在账本里；先到回收站恢复，或彻底删除后再删除借贷")
            require(attachmentDao.countForEntry(entryId) == 0) {
                "这笔借贷的「${EntryType.label(entry.type)} ${Money.formatMinor(entry.amountMinor)}」已经上传了凭证；先删掉凭证，再删除借贷"
            }
            operationLogDao.clearEntryRef(entryId)
            accountDao.deleteMovementsOfEntry(entryId)
            tagDao.clearEntry(entryId)
            entryDao.delete(entryId)
        }
        loanDao.deletePayments(loanId)
        loanDao.delete(loanId)
        logOperation("delete", "删除借贷：${loan.counterparty} · ${Money.formatMinor(loan.principalMinor)}", null)
    }

    // ---------------------------------------------------------------- 报销

    fun observeReimbursements(ledgerId: String): Flow<List<ReimbursementEntity>> = reimbursementDao.observe(ledgerId)

    suspend fun createReimbursement(
        ledgerId: String,
        originalEntryId: String,
        title: String,
        amountMinor: Long,
        targetAccountId: String?,
        now: Long = System.currentTimeMillis(),
    ): ReimbursementEntity = db.withTransaction {
        val original = entryDao.byId(originalEntryId) ?: error("原支出不存在")
        require(original.type == EntryType.EXPENSE) { "报销只能关联一笔支出" }
        require(original.ledgerId == ledgerId) { "原支出不在当前账本" }
        require(amountMinor > 0) { "报销金额必须大于 0" }
        val already = reimbursementDao.byOriginal(originalEntryId)
            .filter { it.status != ClaimStatus.CANCELLED }
            .sumOf { it.amountMinor }
        require(already + amountMinor <= original.amountMinor) { "报销总额不能超过原支出" }
        val claim = ReimbursementEntity(
            id = newId("claim"),
            ledgerId = ledgerId,
            originalEntryId = originalEntryId,
            title = title.ifBlank { original.merchant.ifBlank { "报销" } },
            amountMinor = amountMinor,
            receivedMinor = 0,
            targetAccountId = targetAccountId,
            status = ClaimStatus.PENDING,
            createdAt = now,
        )
        reimbursementDao.insert(claim)
        claim
    }

    suspend fun receiveReimbursement(
        claimId: String,
        amountMinor: Long,
        accountId: String,
        occurredAt: Long = System.currentTimeMillis(),
        now: Long = System.currentTimeMillis(),
    ): String = db.withTransaction {
        val claim = reimbursementDao.byId(claimId) ?: error("报销记录不存在")
        require(claim.status != ClaimStatus.CANCELLED) { "这笔报销已取消" }
        require(amountMinor > 0) { "到账金额必须大于 0" }
        val remaining = (claim.amountMinor - claim.receivedMinor).coerceAtLeast(0)
        require(amountMinor <= remaining) { "到账金额不能超过剩余应收 ${Money.formatMinor(remaining)}" }
        val entryId = insertEntryLocked(
            NewEntry(
                ledgerId = claim.ledgerId,
                type = EntryType.REIMBURSEMENT,
                amountMinor = amountMinor,
                categoryId = claim.originalEntryId?.let { entryDao.byId(it)?.categoryId },
                primaryAccountId = accountId,
                occurredAt = occurredAt,
                merchant = claim.title,
                note = "报销到账，不计普通收入",
                linkedEntryId = claim.originalEntryId,
            ),
            now,
        )
        reimbursementDao.insertReceipt(
            ReimbursementReceiptEntity(
                id = newId("receipt"),
                claimId = claimId,
                amountMinor = amountMinor,
                accountId = accountId,
                entryId = entryId,
                occurredAt = occurredAt,
                createdAt = now,
            ),
        )
        val received = claim.receivedMinor + amountMinor
        reimbursementDao.update(
            claim.copy(
                receivedMinor = received,
                status = if (received >= claim.amountMinor) ClaimStatus.SETTLED else ClaimStatus.PARTIAL,
                targetAccountId = claim.targetAccountId ?: accountId,
            ),
        )
        entryId
    }

    suspend fun cancelReimbursement(claimId: String) {
        val claim = reimbursementDao.byId(claimId) ?: error("报销记录不存在")
        require(claim.receivedMinor == 0L) { "已有到账的报销不能直接取消" }
        reimbursementDao.update(claim.copy(status = ClaimStatus.CANCELLED))
    }

    suspend fun reimbursementReceipts(claimId: String): List<ReimbursementReceiptEntity> =
        reimbursementDao.receipts(claimId)

    // ---------------------------------------------------------------- 导入

    fun observeImportBatches(ledgerId: String): Flow<List<ImportBatchEntity>> = importDao.observeBatches(ledgerId)

    suspend fun importBatch(id: String): ImportBatchEntity? = importDao.batch(id)

    suspend fun importRows(batchId: String): List<ImportRowEntity> = importDao.rows(batchId)

    suspend fun existingExternalKeys(ledgerId: String, keys: Collection<String>): Set<String> {
        val unique = keys.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return emptySet()
        val found = LinkedHashSet<String>()
        unique.chunked(500).forEach { chunk ->
            found += entryDao.existingExternalKeys(ledgerId, chunk)
        }
        return found
    }

    data class ImportCommitResult(
        val batchId: String,
        val imported: Int,
        val skipped: Int,
        val pending: Int,
        val failed: Int,
        val duplicates: Int,
    )

    /**
     * 提交导入：只写 ledger_entry / import_batch / import_row。
     * 永远不写 account_movement，也不改账户余额；这是「导入与资产隔离」的最后一道门。
     */
    suspend fun commitImport(
        batch: ImportBatchEntity,
        rows: List<ImportRowEntity>,
        now: Long = System.currentTimeMillis(),
        recordWithdrawalFees: Boolean = false,
    ): ImportCommitResult = db.withTransaction {
        val stored = importDao.batch(batch.id)
        require(stored == null || stored.status != ImportStatus.BATCH_UNDONE) { "这批账单已经撤销，不能再提交" }
        val storedRows = if (stored == null) emptyList() else importDao.rows(batch.id)
        require(
            stored == null || stored.importedRows == 0 ||
                storedRows.any { it.status != ImportStatus.IMPORTED },
        ) { "这批账单已经全部写入，请勿重复提交" }
        require(rows.any { it.status != ImportStatus.IMPORTED }) { "这批账单已经全部写入，请勿重复提交" }
        var imported = 0
        var skipped = 0
        var pending = 0
        var failed = 0
        val fpCounts = mutableMapOf<String, Int>()
        val precomputedKeys = HashMap<String, String>(rows.size)
        rows.sortedBy { it.rowIndex }.forEach { row ->
            val rowOccurredAt = row.occurredAt
            precomputedKeys[row.id] = if (row.rawTransactionId.isNotBlank()) {
                "${batch.sourcePlatform}:${row.rawTransactionId}"
            } else if (rowOccurredAt != null && row.normalizedAmountMinor > 0L) {
                val base = com.mochi.ledger.data.bill.BillParser.fallbackBaseFingerprint(
                    batch.sourcePlatform,
                    rowOccurredAt,
                    row.normalizedType,
                    row.normalizedAmountMinor,
                    row.merchant,
                )
                val occ = (fpCounts[base] ?: 0) + 1
                fpCounts[base] = occ
                com.mochi.ledger.data.bill.BillParser.fallbackExternalKey(
                    batch.sourcePlatform,
                    rowOccurredAt,
                    row.normalizedType,
                    row.normalizedAmountMinor,
                    row.merchant,
                    occ,
                )
            } else {
                "${batch.sourcePlatform}:${batch.fileHash}:${row.rowIndex}"
            }
        }
        // 疑似重复可能在预览里默认未勾选，提交后会变成 SKIPPED；必须在改写状态前统计。
        fun keyFor(row: ImportRowEntity) = precomputedKeys[row.id]
            ?: "${batch.sourcePlatform}:${batch.fileHash}:${row.rowIndex}"
        val knownKeys = existingExternalKeys(batch.ledgerId, rows.map(::keyFor)).toMutableSet()
        val duplicateIds = rows.filter { it.status == ImportStatus.DUPLICATE }.mapTo(mutableSetOf()) { it.id }
        val rowEntryIds = mutableMapOf<String, String>()
        val finalById = mutableMapOf<String, ImportRowEntity>()
        rows.filter { it.status == ImportStatus.IMPORTED }.forEach { row ->
            row.entryId?.let { rowEntryIds[row.id] = it }
            finalById[row.id] = row
        }
        // 先写消费再写退款，使同文件退款能关联到刚写入的原消费。
        val ordered = rows.filter { it.status != ImportStatus.IMPORTED }
            .sortedBy { if (it.normalizedType == EntryType.REFUND) 1 else 0 }
        ordered.forEach { row ->
            val externalKey = keyFor(row)
            val knownDuplicate = externalKey in knownKeys
            if (knownDuplicate) {
                duplicateIds += row.id
                if (row.normalizedType == EntryType.EXPENSE) {
                    entryDao.byExternalKey(batch.ledgerId, externalKey).singleOrNull()?.let { rowEntryIds[row.id] = it.id }
                }
            }
            val selected = row.selected
            val settlementIssue = com.mochi.ledger.data.bill.importRowSettlementIssue(row, rows, now)
            val validType = row.normalizedType in EntryType.all
            val validAmount = row.normalizedAmountMinor > 0
            val validTime = row.occurredAt != null
            val needsAccount = row.normalizedType in EntryType.accountRequired
            val paired = row.normalizedType in setOf(EntryType.TRANSFER, EntryType.LOAN_REPAY)
            val accountsReady = when {
                !needsAccount -> true
                paired -> row.primaryAccountId != null && row.counterAccountId != null &&
                    row.primaryAccountId != row.counterAccountId
                else -> row.primaryAccountId != null
            }
            val linkedOriginal = row.linkedEntryId?.let { rowEntryIds[it] ?: it }
            val originalEntry = linkedOriginal?.let { entryDao.byId(it) }
            val rowOccurredAt = row.occurredAt
            val refundLinkOk = row.normalizedType != EntryType.REFUND || linkedOriginal == null ||
                (originalEntry != null && originalEntry.ledgerId == batch.ledgerId && originalEntry.type == EntryType.EXPENSE &&
                    rowOccurredAt != null && originalEntry.occurredAt <= rowOccurredAt)
            val refundAmountOk = row.normalizedType != EntryType.REFUND || originalEntry == null ||
                entryDao.linkedTo(originalEntry.id).filter { it.type == EntryType.REFUND }
                    .sumOf { it.amountMinor } + row.normalizedAmountMinor <= originalEntry.amountMinor
            finalById[row.id] = when {
                knownDuplicate -> {
                    skipped++
                    row.copy(status = ImportStatus.SKIPPED, selected = false, message = "账本已有同一笔平台流水")
                }
                settlementIssue != null -> {
                    pending++
                    row.copy(status = ImportStatus.PENDING, selected = false, message = settlementIssue)
                }
                !selected -> {
                    skipped++
                    row.copy(status = ImportStatus.SKIPPED, message = "本次未选中")
                }
                !validType || !validAmount || !validTime -> {
                    pending++
                    row.copy(
                        status = ImportStatus.PENDING,
                        message = row.message.ifBlank { "待确认金额、时间或方向" },
                    )
                }
                !refundLinkOk -> {
                    pending++
                    row.copy(status = ImportStatus.PENDING, message = "关联的原消费不存在或类型不符，请重新选择")
                }
                !refundAmountOk -> {
                    pending++
                    row.copy(status = ImportStatus.PENDING, message = "退款超过原消费剩余可退金额，请核对")
                }
                else -> {
                    val category = row.categoryId?.let { categoryDao.byId(it) }
                    val categoryId = category?.takeIf {
                        !it.archived && when (row.normalizedType) {
                            EntryType.INCOME -> it.entryType == "income"
                            EntryType.EXPENSE -> it.entryType == "expense"
                            EntryType.REFUND, EntryType.REIMBURSEMENT -> it.entryType == "expense"
                            else -> false
                        }
                    }?.id
                    // 账户归属与资产影响分离：普通收支也保留账户引用，但永不据此写资金流水。
                    // 转账/还款只有在两端账户都匹配时才保留参考账户，避免半对关系。
                    val primaryRef = row.primaryAccountId
                        ?.takeIf { id -> accountDao.byId(id) != null }
                        ?.takeIf { !paired || accountsReady }
                    val counterRef = row.counterAccountId
                        ?.takeIf { id -> accountDao.byId(id) != null }
                        ?.takeIf { paired && accountsReady }
                    val entryId = runCatching {
                        insertEntryLocked(
                            NewEntry(
                                ledgerId = batch.ledgerId,
                                type = row.normalizedType,
                                amountMinor = row.normalizedAmountMinor,
                                categoryId = categoryId,
                                primaryAccountId = primaryRef,
                                counterAccountId = counterRef,
                                occurredAt = row.occurredAt!!,
                                timeKnown = row.timeKnown,
                                merchant = row.merchant,
                                note = row.note,
                                source = EntrySource.IMPORT,
                                importBatchId = batch.id,
                                linkedEntryId = if (row.normalizedType == EntryType.REFUND) linkedOriginal else null,
                                platformStatus = row.platformStatus,
                                externalKey = externalKey,
                                affectsAssets = false,
                            ),
                            now,
                        )
                    }.getOrNull()
                    if (entryId == null) {
                        failed++
                        row.copy(status = ImportStatus.FAILED, message = "写入失败，未进入账本")
                    } else {
                        imported++
                        knownKeys += externalKey
                        rowEntryIds[row.id] = entryId
                        if (recordWithdrawalFees && row.normalizedType == EntryType.TRANSFER) {
                            val feeMinor = com.mochi.ledger.data.bill.BillParser.extractFeeMinor(row.note)
                            val feeKey = "$externalKey:fee"
                            if (feeMinor > 0L && feeKey !in knownKeys) {
                                val feeCatId = categoryDao.byId("cat-finance-cost-fee")?.takeIf { !it.archived }?.id
                                    ?: "cat-other-expense-other"
                                val feeCreated = runCatching {
                                    insertEntryLocked(
                                        NewEntry(
                                            ledgerId = batch.ledgerId,
                                            type = EntryType.EXPENSE,
                                            amountMinor = feeMinor,
                                            categoryId = feeCatId,
                                            primaryAccountId = primaryRef,
                                            occurredAt = row.occurredAt!!,
                                            timeKnown = row.timeKnown,
                                            merchant = row.merchant.ifBlank { "提现手续费" },
                                            note = "提现服务费",
                                            source = EntrySource.TRANSFER_FEE,
                                            importBatchId = batch.id,
                                            linkedEntryId = entryId,
                                            externalKey = feeKey,
                                            affectsAssets = false,
                                        ),
                                        now,
                                    )
                                }.getOrNull()
                                if (feeCreated != null) {
                                    knownKeys += feeKey
                                }
                            }
                        }
                        row.copy(
                            status = ImportStatus.IMPORTED,
                            entryId = entryId,
                            linkedEntryId = if (row.normalizedType == EntryType.REFUND) linkedOriginal else row.linkedEntryId,
                            message = "",
                        )
                    }
                }
            }
        }
        // A closed platform purchase is only valid here if at least one companion refund was
        // actually written and linked. Reject it in the same transaction if all companions failed.
        val writtenRefundOriginals = finalById.values.asSequence()
            .filter { it.status == ImportStatus.IMPORTED && it.normalizedType == EntryType.REFUND }
            .mapNotNull { it.linkedEntryId }
            .toHashSet()
        rows.asSequence()
            .filter { it.status != ImportStatus.IMPORTED && com.mochi.ledger.data.bill.isClosedImportExpense(it) }
            .forEach { draft ->
                val written = finalById[draft.id] ?: return@forEach
                val entryId = written.entryId ?: return@forEach
                if (written.status == ImportStatus.IMPORTED && entryId !in writtenRefundOriginals) {
                    entryDao.delete(entryId)
                    imported--
                    failed++
                    finalById[draft.id] = written.copy(
                        status = ImportStatus.FAILED,
                        entryId = null,
                        message = "关联退款未能入账，关闭的原支出未写入",
                    )
                }
            }
        val finalRows = rows.map { finalById[it.id] ?: it }.sortedBy { it.rowIndex }
        val importedTotal = finalRows.count { it.status == ImportStatus.IMPORTED }
        val skippedTotal = finalRows.count { it.status == ImportStatus.SKIPPED }
        val pendingTotal = finalRows.count { it.status == ImportStatus.PENDING || it.status == ImportStatus.CANDIDATE }
        val failedTotal = finalRows.count { it.status == ImportStatus.FAILED }
        val duplicateRows = maxOf(duplicateIds.size, stored?.duplicateRows ?: 0)
        importDao.insertBatch(
            batch.copy(
                status = if (pendingTotal > 0 || failedTotal > 0) ImportStatus.BATCH_PARTIAL else ImportStatus.BATCH_COMMITTED,
                importedRows = importedTotal,
                skippedRows = skippedTotal,
                pendingRows = pendingTotal,
                failedRows = failedTotal,
                duplicateRows = duplicateRows,
            ),
        )
        importDao.insertRows(finalRows)
        ImportCommitResult(batch.id, imported, skipped, pending, failed, duplicateRows)
    }

    suspend fun undoImport(batchId: String): Int = db.withTransaction {
        val batch = importDao.batch(batchId) ?: error("导入批次不存在")
        require(batch.status != ImportStatus.BATCH_UNDONE) { "这个批次已经撤销过" }
        val entries = entryDao.byImportBatch(batchId)
        val batchEntryIds = entries.map { it.id }.toSet()
        entries.forEach { entry ->
            // 批次外的退款、报销或借贷关系必须先处理，避免撤销后留下悬空关系。
            val outsideLinks = entryDao.linkedTo(entry.id).filter { it.id !in batchEntryIds }
            require(outsideLinks.isEmpty()) {
                "批次里有 ${outsideLinks.size} 笔退款/关联流水指向批次外记录，先解除关联再撤销"
            }
            require(reimbursementDao.byOriginal(entry.id).isEmpty()) {
                "批次里有支出已挂报销，先处理报销关系再撤销"
            }
            require(!hasSpecialReference(entry.id)) {
                "批次里有流水被借贷或储蓄引用，先到对应页面处理"
            }
            require(!hasDeletionReference(entry.id)) {
                "批次里有流水被固定开销或分期引用，先到对应页面处理"
            }
            // 用户给导入流水补充的附件属于用户数据：撤销不能静默删除，要求先显式删附件。
            require(attachmentDao.countForEntry(entry.id) == 0) {
                "批次里有流水已添加附件，先删除这些附件再撤销"
            }
        }
        entries.forEach { entry ->
            // 撤销导入只回滚账本行，绝不动账户流水；导入本来也不应产生流水。
            operationLogDao.clearEntryRef(entry.id)
            tagDao.clearEntry(entry.id)
            entryDao.delete(entry.id)
        }
        importDao.markUndoStatus(batchId, ImportStatus.UNDONE)
        importDao.updateBatch(batch.copy(status = ImportStatus.BATCH_UNDONE, importedRows = 0))
        entries.size
    }

    // ---------------------------------------------------------------- 内部

    private suspend fun insertEntryLocked(draft: NewEntry, now: Long): String {
        val primary = draft.primaryAccountId?.let { accountDao.byId(it)?.account ?: error("请选择有效账户") }
        val counter = draft.counterAccountId?.let { accountDao.byId(it)?.account ?: error("请选择有效账户") }
        AccountingRules.validate(draft, primary, counter)
        primary?.let { require(!it.archived) { "账户「${it.name}」已归档，请换一个账户" } }
        counter?.let { require(!it.archived) { "账户「${it.name}」已归档，请换一个账户" } }
        validateCategory(draft)
        val affects = when {
            // 无论什么类型，导入都只进入账本；资产余额只能由用户显式发起的资产操作改变。
            draft.source == EntrySource.IMPORT -> false
            draft.type == EntryType.TRANSFER -> true
            draft.affectsAssets != null -> draft.affectsAssets
            else -> primary != null
        }
        validateRefundGuard(draft, null, affects)
        validateEntryExtensions(draft, primary, counter)
        val id = newId("e")
        val entity = EntryEntity(
            id = id,
            ledgerId = draft.ledgerId,
            type = draft.type,
            amountMinor = draft.amountMinor,
            categoryId = draft.categoryId,
            primaryAccountId = draft.primaryAccountId,
            counterAccountId = draft.counterAccountId,
            occurredAt = draft.occurredAt,
            timeKnown = draft.timeKnown,
            merchant = draft.merchant.trim(),
            note = draft.note.trim(),
            source = draft.source,
            importBatchId = draft.importBatchId,
            linkedEntryId = draft.linkedEntryId,
            externalKey = draft.externalKey,
            affectsAssets = affects,
            createdAt = now,
            updatedAt = now,
            currency = draft.currency,
            originalAmountMinor = draft.originalAmountMinor,
            rateMicros = draft.rateMicros,
            platformStatus = draft.platformStatus,
            splitsJson = draft.splitsJson,
            paymentsJson = draft.paymentsJson,
            counterAmountMinor = draft.counterAmountMinor,
            counterOriginalAmountMinor = draft.counterOriginalAmountMinor,
            counterRateMicros = draft.counterRateMicros,
        )
        entryDao.insert(entity)
        writeMovements(entity, primary, counter, affects, now)
        writeTags(entity, draft.tagIds)
        return id
    }

    /** 拆分与多账户付款的金额/账户契约；导入只保留引用，不写流水。 */
    private suspend fun validateEntryExtensions(
        draft: NewEntry,
        primary: AccountEntity?,
        counter: AccountEntity?,
    ) {
        val splits = EntryMeta.splits(draft.splitsJson)
        EntryMeta.validateSplits(draft.amountMinor, splits)
        splits.forEach { split ->
            val id = split.categoryId ?: return@forEach
            val category = categoryDao.byId(id) ?: error("拆分类别不存在")
            require(!category.archived) { "拆分类别「${category.name}」已停用" }
        }
        val payments = EntryMeta.payments(draft.paymentsJson)
        EntryMeta.validatePayments(draft.amountMinor, payments)
        if (payments.isNotEmpty()) {
            // 退款要能原路对应原单的多账户付款（DetailScreen 按原单分配比例生成退款分配），因此允许 REFUND。
            require(draft.type in setOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.REFUND)) {
                "只有普通收支和退款支持多账户付款"
            }
            payments.forEach { payment ->
                val account = accountDao.byId(payment.accountId)?.account
                    ?: error("付款账户不存在")
                require(!account.archived) { "付款账户「${account.name}」已归档" }
                if (draft.type == EntryType.INCOME) {
                    require(account.type == AccountType.ASSET) { "收入需分配到资产账户" }
                }
            }
            if (primary != null) {
                require(payments.any { it.accountId == primary.id }) { "首个付款账户必须在分配中" }
            }
        }
        if (draft.currency != "CNY") {
            require(draft.rateMicros > 0) { "汇率必须大于 0" }
            require(draft.originalAmountMinor != null && draft.originalAmountMinor > 0) {
                "外币记录需要原币金额"
            }
            val converted = com.mochi.ledger.data.CurrencyUnits.baseMinor(
                draft.originalAmountMinor,
                draft.rateMicros,
            )
            require(converted == draft.amountMinor) { "原币按汇率折算后与本币金额不一致" }
        }
        if (draft.type == EntryType.TRANSFER && draft.counterAmountMinor != null) {
            require(draft.counterAmountMinor > 0) { "转入金额必须大于 0" }
            val counterOriginal = draft.counterOriginalAmountMinor
            if (counterOriginal != null) {
                require(draft.counterRateMicros > 0) { "转入汇率必须大于 0" }
                val converted = com.mochi.ledger.data.CurrencyUnits.baseMinor(counterOriginal, draft.counterRateMicros)
                require(converted == draft.counterAmountMinor) { "转入原币折算后与本币金额不一致" }
            }
        } else if (counter != null && counter.currency != "CNY") {
            require(draft.amountMinor > 0) { "跨币种转账金额无效" }
        }
    }

    private suspend fun writeMovements(
        entity: EntryEntity,
        primary: AccountEntity?,
        counter: AccountEntity?,
        affectsAssets: Boolean,
        now: Long,
    ) {
        if (!affectsAssets) return
        val payments = EntryMeta.payments(entity.paymentsJson)
        val multiAccount = payments.isNotEmpty() && entity.type in setOf(EntryType.EXPENSE, EntryType.INCOME, EntryType.REFUND)
        // 先保证每个将写流水的账户开账日不晚于本笔流水；任何一步失败都会回滚整笔事务。
        val touched = if (multiAccount) payments.map { it.accountId } else listOfNotNull(primary?.id, counter?.id)
        touched.distinct().forEach { coverOpeningDate(it, entity.occurredAt) }
        if (entity.type == EntryType.TRANSFER &&
            entity.counterAmountMinor != null &&
            entity.counterAmountMinor != entity.amountMinor &&
            primary != null && counter != null
        ) {
            // 跨币种转账：两端按各自原币折算的本币金额写流水，差额体现汇率/手续费。
            accountDao.insertMovement(
                AccountMovementEntity(
                    id = newId("mv"),
                    accountId = primary.id,
                    deltaMinor = com.mochi.ledger.domain.AccountMath.delta(primary.type, "out", entity.amountMinor),
                    kind = "transfer_out",
                    reason = "转账至 ${counter.name}",
                    sourceEntryId = entity.id,
                    occurredAt = entity.occurredAt,
                    createdAt = now,
                ),
            )
            accountDao.insertMovement(
                AccountMovementEntity(
                    id = newId("mv"),
                    accountId = counter.id,
                    deltaMinor = com.mochi.ledger.domain.AccountMath.delta(
                        counter.type,
                        "in",
                        entity.counterAmountMinor ?: entity.amountMinor,
                    ),
                    kind = "transfer_in",
                    reason = "来自 ${primary.name}",
                    sourceEntryId = entity.id,
                    occurredAt = entity.occurredAt,
                    createdAt = now,
                ),
            )
            return
        }
        if (multiAccount) {
            // 多账户付款：每个账户按自己的分配金额写一条流水，合计等于原单金额。
            payments.forEach { payment ->
                val account = accountDao.byId(payment.accountId)?.account ?: return@forEach
                AccountingRules.movements(
                    NewEntry(
                        ledgerId = entity.ledgerId,
                        type = entity.type,
                        amountMinor = payment.amountMinor,
                        primaryAccountId = payment.accountId,
                        occurredAt = entity.occurredAt,
                        affectsAssets = true,
                    ),
                    account,
                    null,
                    true,
                ).forEach { plan -> insertMovement(entity, plan, now) }
            }
            return
        }
        AccountingRules.movements(
            NewEntry(
                ledgerId = entity.ledgerId,
                type = entity.type,
                amountMinor = entity.amountMinor,
                primaryAccountId = entity.primaryAccountId,
                counterAccountId = entity.counterAccountId,
                occurredAt = entity.occurredAt,
                affectsAssets = true,
            ),
            primary,
            counter,
            true,
        ).forEach { plan -> insertMovement(entity, plan, now) }
    }

    private suspend fun insertMovement(
        entity: EntryEntity,
        plan: com.mochi.ledger.domain.MovementPlan,
        now: Long,
    ) {
        accountDao.insertMovement(
            AccountMovementEntity(
                id = newId("mv"),
                accountId = plan.account.id,
                deltaMinor = plan.deltaMinor,
                kind = plan.kind,
                reason = plan.reason,
                sourceEntryId = entity.id,
                occurredAt = entity.occurredAt,
                createdAt = now,
            ),
        )
    }

    private suspend fun writeTags(entity: EntryEntity, tagIds: List<String>) {
        tagIds.distinct().forEach { tagId ->
            val tag = tagDao.byId(tagId) ?: return@forEach
            require(tag.ledgerId == entity.ledgerId) { "标签不属于当前账本" }
            tagDao.link(EntryTagCrossRef(entity.id, tagId))
        }
    }

    private suspend fun hasSpecialReference(entryId: String): Boolean =
        loanDao.countEntryRefs(entryId) > 0 ||
            loanDao.countPaymentRefs(entryId) > 0 ||
            savingsDao.countEntryRefs(entryId) > 0 ||
            reimbursementDao.countEntryRefs(entryId) > 0

    /**
     * 只用于“删除流水”的守卫：固定开销发生记录、分期项和分期原单都保存了 entryId。
     * 不能并入 hasSpecialReference，否则会误伤这些流水的正常编辑。
     */
    private suspend fun hasDeletionReference(entryId: String): Boolean =
        recurringDao.countEntryRefs(entryId) > 0 ||
            installmentDao.countEntryRefs(entryId) > 0 ||
            installmentDao.countPlanSourceRefs(entryId) > 0

    private suspend fun resolveActiveCategory(preferredId: String, fallbackId: String): String =
        categoryDao.byId(preferredId)?.takeIf { !it.archived }?.id ?: fallbackId

    private suspend fun validateCategory(draft: NewEntry) {
        val categoryId = draft.categoryId ?: return
        val category = categoryDao.byId(categoryId) ?: error("分类不存在")
        require(!category.archived) { "这个分类已停用" }
        when (draft.type) {
            EntryType.EXPENSE, EntryType.REFUND, EntryType.REIMBURSEMENT ->
                require(category.entryType == "expense") { "支出类交易不能使用收入分类" }
            EntryType.INCOME ->
                require(category.entryType == "income") { "收入交易必须使用收入分类" }
            else -> Unit
        }
    }

    /**
     * 退款总额不能超过原支出；这是「不伪造退款」的硬边界。
     *
     * `affectsAssets == false` 的退款是账单导入产生的纯账本记录（微信/支付宝流水里本来就不带原单），
     * 它不写资金流水，也不会凭空增加资产，所以不强制关联；一旦这笔退款要动账户余额，
     * 就必须关联原支出，否则会出现「资产变多、支出不变」的假账。
     */
    private suspend fun validateRefundGuard(draft: NewEntry, editingId: String?, affectsAssets: Boolean) {
        if (draft.type != EntryType.REFUND) return
        if (!affectsAssets) return
        val originalId = draft.linkedEntryId ?: error("退款必须关联原支出，请从支出详情点「退款」")
        val original = entryDao.byId(originalId) ?: error("原支出不存在")
        require(original.type == EntryType.EXPENSE) { "退款必须关联一笔支出" }
        require(original.ledgerId == draft.ledgerId) { "原支出不在当前账本" }
        val existing = entryDao.linkedTo(originalId)
            .filter { it.type == EntryType.REFUND && it.id != editingId }
            .sumOf { it.amountMinor }
        require(existing + draft.amountMinor <= original.amountMinor) {
            "退款总额不能超过原支出 ${Money.formatMinor(original.amountMinor)}"
        }
    }

    companion object {
        const val MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024
        const val EXCLUDE_BUDGET_TAG_NAME = "不计预算"

        fun newId(prefix: String): String = "$prefix-${UUID.randomUUID()}"
    }
}

/**
 * 历史数据修复（ensureSeed 启动与旧备份导入共用）：
 * 1) 开账日不应晚于今天（旧数据/时钟漂移可能留下未来开账日，期初会被历史口径排除却仍在列表里）；
 * 2) 期初为 0 的账户若已有早于开账日的资金流水（旧版允许补记更早的账，而余额口径会静默排除它们），
 *    把开账日前移到最早一笔流水当天。期初为 0，余额不变，流水重新计入。
 * 非零期初无法自动判断，由 invariantIssues 报告。
 */
internal suspend fun healOpeningDates(accountDao: AccountDao, now: Long = System.currentTimeMillis()) {
    val todayStart = dayStartOf(now)
    accountDao.allNow().forEach { stored ->
        var account = stored
        if (account.openingDate > todayStart) {
            account = account.copy(openingDate = todayStart)
            accountDao.update(account)
        }
        if (account.openingBalanceMinor != 0L) return@forEach
        val earliest = accountDao.earliestMovementAt(account.id) ?: return@forEach
        if (earliest >= account.openingDate) return@forEach
        accountDao.update(account.copy(openingDate = dayStartOf(earliest)))
    }
}

/** 某一时刻所在本地日的 0 点（毫秒）。开账日统一按本地日起算。 */
internal fun dayStartOf(millis: Long): Long {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
}
