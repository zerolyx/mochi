package com.mochi.ledger.domain

import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@Serializable
data class QuickDraft(
    val raw: String,
    val type: String,
    val amountMinor: Long?,
    val amountText: String,
    val categoryId: String?,
    val accountId: String?,
    val occurredAt: Long,
    val merchant: String,
    val note: String = "",
    val hints: List<String> = emptyList(),
    val timeKnown: Boolean = true,
    val currencyCode: String = "CNY",
    val rateText: String = "1",
    val counterAccountId: String? = null,
    val counterAmountText: String = "",
    val counterRateText: String = "1",
    val feeText: String = "",
    val splitsJson: String = "",
    val paymentsJson: String = "",
    val linkedOriginalId: String? = null,
    val tagIds: List<String> = emptyList(),
    val expressionMode: Boolean = false,
    val expressionText: String = "",
    val accountTouched: Boolean = false,
    val counterTouched: Boolean = false,
)

/**
 * 一句话记账：先给一个可编辑的草稿，绝不直接落库。
 * 金额、日期、账户、分类都来自真实输入；识别不到就留空并说明，不猜。
 */
object QuickEntryParser {
    private val datePattern = Regex("""\d{4}[-/.]\d{1,2}[-/.]\d{1,2}|\d{1,2}月\d{1,2}[日号]|\d{1,2}月\d{1,2}|\d{1,2}[日号]""")
    private val timePattern = Regex("""\d{1,2}[:：]\d{2}""")
    private val periodTimes = listOf(
        "凌晨" to LocalTime.of(1, 0),
        "早上" to LocalTime.of(8, 0),
        "早晨" to LocalTime.of(8, 0),
        "上午" to LocalTime.of(9, 0),
        "中午" to LocalTime.of(12, 0),
        "下午" to LocalTime.of(15, 0),
        "傍晚" to LocalTime.of(18, 0),
        "晚上" to LocalTime.of(20, 0),
        "深夜" to LocalTime.of(23, 0),
    )
    private val amountPattern = Regex("""(?<![\d.])(\d{1,9}(?:\.\d{1,2})?)(?![\d.])""")
    private val currencyPattern = Regex("""[¥￥]|元|块钱|块|人民币""")

    private val incomeWords = listOf("收入", "工资", "奖金", "兼职", "收到", "红包", "补贴", "利息", "分红", "退款到账")
    private val expenseWords = listOf("买", "吃", "花", "付", "消费", "支出", "充", "交")
    private val outgoingGift = Regex("""(?:发|送|给|包)(?:了|出)?[^，。；,;]{0,8}红包|买[^，。；,;]{0,8}红包封面""")
    private val explicitCategory = Regex("""分类\s*[:：]\s*([^，。；,;]+)""")

    private val accountAliases = listOf(
        "微信" to "微信",
        "支付宝" to "支付宝",
        "银行卡" to "银行卡",
        "储蓄卡" to "银行卡",
        "信用卡" to "信用卡",
        "现金" to "现金",
        "钱包" to "零钱",
    )

    private val categoryAliases = mapOf(
        "早饭" to "早餐",
        "午饭" to "午餐",
        "中饭" to "午餐",
        "晚饭" to "晚餐",
        "夜宵" to "夜宵",
        "宵夜" to "夜宵",
        "咖啡" to "咖啡",
        "奶茶" to "饮品",
        "饮料" to "饮品",
        "买菜" to "买菜做饭",
        "理发" to "理发护理",
        "快递" to "快递跑腿",
        "地铁" to "地铁",
        "公交" to "公交",
        "打车" to "打车",
        "滴滴" to "打车",
        "单车" to "骑行",
        "房租" to "房租",
        "水费" to "水电",
        "电费" to "水电",
        "电影" to "电影",
        "游戏" to "游戏",
        "工资" to "工资",
        "兼职" to "兼职",
        "奖金" to "奖金",
        "补贴" to "补贴",
        "红包" to "礼金",
        "利息" to "利息",
    )

    fun parse(
        raw: String,
        accounts: List<AccountEntity>,
        categories: List<CategoryEntity>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): QuickDraft {
        val text = raw.trim()
        val hints = mutableListOf<String>()
        val incomeCategory = CategoryLanguageMatcher.find(categories.filter { it.entryType == "income" }, text)
        val expenseCategory = CategoryLanguageMatcher.find(categories.filter { it.entryType == "expense" }, text)
        val hasExpenseWording = expenseWords.any { text.contains(it) }

        val type = when {
            text.contains("退款") -> EntryType.REFUND
            text.contains("报销") -> EntryType.REIMBURSEMENT
            text.contains("转账") -> EntryType.TRANSFER
            outgoingGift.containsMatchIn(text) -> EntryType.EXPENSE
            expenseCategory != null && incomeCategory == null &&
                (hasExpenseWording || expenseCategory.id == "cat-finance-cost-interest") -> EntryType.EXPENSE
            incomeWords.any { text.contains(it) } -> EntryType.INCOME
            incomeCategory != null && !hasExpenseWording -> EntryType.INCOME
            else -> EntryType.EXPENSE
        }

        val parsedDate = parseDate(text, now, zone)
        val date = parsedDate ?: run {
            if (datePattern.containsMatchIn(text)) {
                hints += "日期没看懂，先按今天记；点日期可改"
            }
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        }
        val period = parsePeriod(text)
        val explicitTime = parseTime(text)
        val time = explicitTime ?: Instant.ofEpochMilli(now).atZone(zone).toLocalTime()
        val occurredAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()

        val amountSource = text
            .replace(datePattern, " ")
            .replace(timePattern, " ")
        val amounts = amountPattern.findAll(amountSource).mapNotNull { m ->
            val value = m.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null
            if (value <= 0) return@mapNotNull null
            Triple(value, m.value, currencyMarked(amountSource, m.range.first, m.range.last))
        }.toList()
        // 优先带货币符号/「元」「块」的数字，其次小数，最后取最大的数字：
        // 「2杯咖啡25元」应取 25 而不是 2。
        val picked = amounts.filter { it.third }.lastOrNull()
            ?: amounts.filter { it.second.contains('.') }.lastOrNull()
            ?: amounts.maxByOrNull { it.first }
        val amountText = picked?.second.orEmpty()
        val amountMinor = amountText.takeIf { it.isNotEmpty() }?.let { Money.parsePositiveMinor(it) }
        if (amountMinor == null) hints += "没找到金额，先手动填"
        else if (amounts.size > 1) hints += "识别到多个数字，已取 $amountText 当金额；不对可手动改"
        if (type == EntryType.REFUND) hints += "退款要在记账页选择原支出，保存后自动冲减这笔支出"

        val sharedSuggestion = if (type == EntryType.INCOME) incomeCategory else expenseCategory
        val category = matchCategory(text, categories, type, period, sharedSuggestion)
        if (category == null) hints += "分类待确认"

        val accountMatch = matchAccount(text, accounts, type)
        val account = accountMatch.account
        accountMatch.hint?.let { hints += it }
        if (account == null && type != EntryType.INCOME && accountMatch.hint == null) {
            hints += "未指定账户，默认只记账不影响资产"
        }
        if (type == EntryType.INCOME && account == null) hints += "收入请选择一个资产账户"

        val merchant = cleanMerchant(text, amountText, category?.name, account?.name)
            .ifBlank { category?.name ?: "" }
        val note = if (merchant.isBlank()) text else ""

        return QuickDraft(
            raw = text,
            type = type,
            amountMinor = amountMinor,
            amountText = amountText,
            categoryId = category?.id,
            accountId = account?.id,
            occurredAt = occurredAt,
            timeKnown = explicitTime != null,
            merchant = merchant,
            note = note,
            hints = hints,
        )
    }

    private fun parseDate(text: String, now: Long, zone: ZoneId): LocalDate? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (text.contains("前天")) return today.minusDays(2)
        if (text.contains("昨天")) return today.minusDays(1)
        if (text.contains("今天")) return today
        val match = datePattern.find(text) ?: return null
        val value = match.value
        return runCatching {
            when {
                value.contains("月") -> {
                    val parts = value.replace("日", "").replace("号", "").split("月")
                    val month = parts[0].toInt()
                    val day = parts[1].toInt()
                    // 月份在未来时视为去年的这一天；日期无效（如 2 月 30 日）返回 null。
                    val year = if (month > today.monthValue) today.year - 1 else today.year
                    LocalDate.of(year, month, day)
                }
                value.contains("-") || value.contains("/") || value.contains(".") -> {
                    val parts = value.split("-", "/", ".")
                    LocalDate.of(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
                }
                else -> {
                    // 只有日号：先按本月理解，未来日期回退到上个月；该月没有这一天则视为无效。
                    val day = value.replace("日", "").replace("号", "").toInt()
                    var month = java.time.YearMonth.from(today)
                    if (day > today.dayOfMonth) month = month.minusMonths(1)
                    if (day > month.lengthOfMonth()) return null
                    month.atDay(day)
                }
            }
        }.getOrNull()
    }

    private fun parsePeriod(text: String): String? =
        periodTimes.firstOrNull { (word, _) -> text.contains(word) }?.first

    private val currencyMarks = charArrayOf('元', '块', '¥', '￥')

    /** 数字紧邻货币标记（允许空格），如「25元」「¥ 25」。 */
    private fun currencyMarked(source: String, start: Int, end: Int): Boolean {
        var i = end + 1
        while (i < source.length && source[i].isWhitespace()) i++
        if (i < source.length && source[i] in currencyMarks) return true
        var j = start - 1
        while (j >= 0 && source[j].isWhitespace()) j--
        return j >= 0 && source[j] in currencyMarks
    }

    private fun parseTime(text: String): LocalTime? {
        val match = timePattern.find(text)
        if (match != null) {
            val parts = match.value.replace("：", ":").split(":")
            runCatching { LocalTime.of(parts[0].toInt(), parts[1].toInt()) }.getOrNull()?.let { return it }
        }
        return periodTimes.firstOrNull { (word, _) -> text.contains(word) }?.second
    }

    private val categoryAliasFallbacks = mapOf(
        "咖啡" to "饮品",
        "买菜做饭" to "餐饮美食",
        "理发护理" to "美妆护肤",
        "快递跑腿" to "居住生活",
    )

    private fun matchCategory(
        text: String,
        categories: List<CategoryEntity>,
        type: String,
        period: String?,
        sharedSuggestion: CategoryEntity?,
    ): CategoryEntity? {
        val targetType = when (type) {
            EntryType.INCOME -> "income"
            EntryType.TRANSFER -> return null
            EntryType.REIMBURSEMENT -> "expense"
            else -> "expense"
        }
        val active = categories.filter { !it.archived && it.entryType == targetType }
        explicitCategory.find(text)?.groupValues?.get(1)?.trim()?.let { requested ->
            val exact = active.filter { it.name.equals(requested, ignoreCase = true) }
            if (exact.size == 1) return exact.single()
        }
        if (sharedSuggestion != null) return sharedSuggestion
        // 别名先映射到标准名，再找最长命中的分类，避免"早餐"命中"餐"这类短词。
        val aliasHit = categoryAliases.entries
            .filter { text.contains(it.key) }
            .maxByOrNull { it.key.length }
            ?.value
            ?.let { preferred ->
                if (active.any { it.name == preferred }) preferred else categoryAliasFallbacks[preferred] ?: preferred
            }
            ?: if (text.contains("吃饭")) mealCategoryFor(period) else null
        val candidates = active.mapNotNull { category ->
            val hitName = when {
                text.contains(category.name) -> category.name
                aliasHit != null && category.name == aliasHit -> aliasHit
                else -> null
            } ?: return@mapNotNull null
            Triple(category, hitName, hitName.length)
        }
        return candidates.maxByOrNull { it.third }?.first
    }

    private fun mealCategoryFor(period: String?): String = when (period) {
        "早上", "早晨", "上午" -> "早餐"
        "晚上", "傍晚", "深夜" -> "晚餐"
        else -> "午餐"
    }

    private data class AccountMatch(val account: AccountEntity?, val hint: String? = null)

    private fun matchAccount(text: String, accounts: List<AccountEntity>, type: String): AccountMatch {
        if (type == EntryType.TRANSFER) return AccountMatch(null)
        val usable = accounts.filter { !it.archived && (type != EntryType.INCOME || it.type == AccountType.ASSET) }
        val direct = usable.filter { text.contains(it.name) }.maxByOrNull { it.name.length }
        if (direct != null) return AccountMatch(direct)
        val alias = accountAliases.firstOrNull { (word, _) -> text.contains(word) } ?: return AccountMatch(null)
        // 平台名只认名称/别名里的真实匹配，不按 wallet 子类型猜测；
        // 否则只设置了支付宝时，输入「微信」会被静默记到支付宝。
        val candidates = usable.filter { it.name.contains(alias.second) || it.name.contains(alias.first) }
        return when (candidates.size) {
            0 -> AccountMatch(null, "没找到「${alias.first}」账户，请手动选择或仅记账")
            1 -> AccountMatch(candidates.single())
            else -> AccountMatch(null, "有 ${candidates.size} 个账户可能匹配「${alias.first}」，请手动选择")
        }
    }

    private fun cleanMerchant(
        text: String,
        amountText: String,
        categoryName: String?,
        accountName: String?,
    ): String {
        var result = text.replace(explicitCategory, " ")
        if (amountText.isNotBlank()) result = result.replace(amountText, " ")
        result = result.replace(datePattern, " ")
            .replace(timePattern, " ")
            .replace(currencyPattern, " ")
        accountAliases.forEach { (word, _) -> result = result.replace(word, " ") }
        if (accountName != null) result = result.replace(accountName, " ")
        if (categoryName != null) result = result.replace(categoryName, " ")
        listOf(
            "花了", "花掉", "用了", "支付", "付款", "消费", "买了", "收到", "收入",
            "支出", "今天", "昨天", "前天", "一共", "总共", "大概", "左右", "在", "的",
            "用", "给", "充了", "交了", "记一笔",
            "凌晨", "早上", "早晨", "上午", "中午", "下午", "傍晚", "晚上", "深夜", "吃饭",
        ).forEach { result = result.replace(it, " ") }
        return result
            .replace(Regex("""[，,。.、；;：:！!？?（）()\[\]【】]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(40)
    }
}

object QuickDraftCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(draft: QuickDraft): String = json.encodeToString(draft)

    fun decodeOrNull(raw: String?): QuickDraft? {
        val text = raw?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { json.decodeFromString<QuickDraft>(text) }.getOrNull()
    }
}

fun EntryEntity.toDraft(): QuickDraft = QuickDraft(
    raw = "",
    type = type,
    amountMinor = amountMinor,
    amountText = Money.inputText(amountMinor),
    categoryId = categoryId,
    accountId = primaryAccountId,
    occurredAt = occurredAt,
    merchant = merchant,
    note = note,
    timeKnown = timeKnown,
    splitsJson = splitsJson,
    paymentsJson = paymentsJson,
)

fun EntryEntity.toDuplicateDraft(now: Long = System.currentTimeMillis()): QuickDraft = QuickDraft(
    raw = "",
    type = type,
    amountMinor = amountMinor,
    amountText = Money.inputText(amountMinor),
    categoryId = categoryId,
    accountId = primaryAccountId,
    counterAccountId = counterAccountId,
    occurredAt = now,
    merchant = merchant,
    note = note,
    timeKnown = true,
    splitsJson = splitsJson,
    paymentsJson = paymentsJson,
    accountTouched = primaryAccountId != null,
    counterTouched = counterAccountId != null,
)
