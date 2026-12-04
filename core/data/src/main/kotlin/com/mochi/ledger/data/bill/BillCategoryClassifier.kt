package com.mochi.ledger.data.bill

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportCategoryRule
import com.mochi.ledger.domain.CategoryLanguageMatcher
import java.time.Instant
import java.time.ZoneId

data class BillCategoryInput(
    val merchant: String,
    val item: String,
    val noteRaw: String,
    val rawType: String,
    val type: String,
    val amountMinor: Long?,
    val occurredAt: Long?,
    val timeKnown: Boolean,
    val zone: ZoneId,
    val categories: List<CategoryEntity>,
    val historyHints: Map<String, String> = emptyMap(),
    val customRules: List<ImportCategoryRule> = emptyList(),
    val rawCategory: String = "",
    val rawSubCategory: String = "",
    val explicitLedgerCategory: Boolean = false,
)

/**
 * 账单自动分类引擎（纯函数）：
 * 1. 用户自定义规则与账本历史记忆优先；
 * 2. 聚合商户（美团/饿了么/高校等）先拆商品列再归类，避免全进「餐饮」或「其他」；
 * 3. 高精度场景/品牌词库（禁用单字高误伤词，处理酒店地址含“地铁”等冲突）；
 * 4. 大小写无关的分类名匹配（修复 “AI 工具” 等含英文分类）；
 * 5. 兜底归入「其他」。
 */
object BillCategoryClassifier {
    private data class KeywordRule(
        val id: String,
        val fb1: String? = null,
        val fb2: String? = null,
        val keywords: List<String>,
    )

    private data class MatchContext(
        val input: BillCategoryInput,
        val cleanMerchant: String,
        val cleanItem: String,
        val cleanNote: String,
        val mLower: String,
        val iLower: String,
        val itemOrNote: String,
        val fullLower: String,
        val pool: List<CategoryEntity>,
        val byId: Map<String, CategoryEntity>,
    ) {
        fun resolve(id: String, fallbackId: String? = null, secondFallbackId: String? = null): CategoryEntity? {
            byId[id]?.let { return it }
            if (fallbackId != null) byId[fallbackId]?.let { return it }
            if (secondFallbackId != null) byId[secondFallbackId]?.let { return it }
            val prefix = id.substringBeforeLast("-", "")
            if (prefix.isNotBlank() && prefix != "cat") {
                byId[prefix]?.let { return it }
            }
            return null
        }

        fun mealSlot(): CategoryEntity? {
            val occurredAt = input.occurredAt
            val slotId = if (occurredAt != null && input.timeKnown) {
                when (Instant.ofEpochMilli(occurredAt).atZone(input.zone).hour) {
                    in 5..10 -> "cat-food-breakfast"
                    in 11..14 -> "cat-food-lunch"
                    in 17..20 -> "cat-food-dinner"
                    in 21..23, in 0..4 -> "cat-food-night"
                    else -> "cat-food"
                }
            } else {
                "cat-food"
            }
            return resolve(slotId, "cat-food")
        }
    }

    private val nonClassifiableTypes = setOf(
        EntryType.TRANSFER,
        EntryType.REFUND,
        EntryType.REIMBURSEMENT,
        EntryType.LOAN_IN,
        EntryType.LOAN_OUT,
        EntryType.LOAN_REPAY,
        "unknown",
    )

    private val aggregatorMerchants = setOf(
        "美团",
        "美团平台商户",
        "饿了么",
        "抖音生活服务",
        "抖音生活服务商家",
        "淘宝平台商户",
        "拼多多",
        "拼多多平台商户",
        "京东",
        "微信小店",
        "抖音电商商家",
    )

    private val localPlatformMerchants = setOf("美团", "美团平台商户", "饿了么")
    private val platformCatchAllCategories = setOf("其他", "其它", "未分类", "默认")
    private val familyKeywords = listOf(
        "爸爸", "妈妈", "爷爷", "奶奶", "外公", "外婆", "姑姑", "叔叔", "阿姨", "舅舅", "表姐", "爸", "妈",
    )
    private val restaurantMerchantHints = listOf(
        "餐饮", "饭店", "美食", "小吃", "私房菜", "食堂", "膳食", "拉面", "小面", "烧烤", "火锅", "奶茶", "咖啡",
    )
    private val paymentChannelPrefixes = listOf(
        "财付通-", "财付通—", "财付通:", "微信支付-", "微信支付—",
        "支付宝-", "支付宝—", "银联-", "银联—", "网联-", "网联—",
        "快捷支付-", "网上支付-", "美团支付-", "POS消费-", "特约商户-", "消费-",
    )

    private val expenseCoreRules = listOf(
        // 2.1 Hotel / Lodging (must run BEFORE "地铁" to avoid "武胜路地铁站酒店" misclassifying as subway)
        KeywordRule(
            "cat-fun-hotel",
            "cat-fun-travel",
            "cat-fun",
            listOf("酒店", "宾馆", "民宿", "青旅", "旅馆", "如家", "汉庭", "全季", "亚朵", "维也纳", "客栈"),
        ),
        // 2.2 Education
        KeywordRule("cat-edu-tuition", "cat-edu", keywords = listOf("教育考试院", "考试费", "四六级", "cet考试", "学费", "报名费", "学费培训")),
        KeywordRule(
            "cat-edu-exam",
            "cat-shop-book",
            "cat-edu",
            listOf("出版社", "单词", "立创商城", "立创", "学习资料", "智能小车资料", "教材", "教务", "考研", "考试资料"),
        ),
        KeywordRule("cat-edu-print", "cat-shop-book", "cat-edu", listOf("飞登科技", "打印", "复印", "文印")),
        // 2.3 Medical
        KeywordRule("cat-health-clinic", "cat-health", keywords = listOf("医院", "门诊", "挂号", "诊所", "医保", "口腔", "齿科", "牙科", "处方")),
        KeywordRule("cat-health-medicine", "cat-health", keywords = listOf("药房", "药店", "大药房", "参林", "药品")),
        KeywordRule("cat-health-insurance", "cat-health", keywords = listOf("体检", "保险")),
        // 2.4 Transport
        KeywordRule("cat-transport-flight", "cat-transport", keywords = listOf("中铁网络", "12306", "铁路", "高铁", "动车", "火车票", "机票", "航空", "机场")),
        KeywordRule(
            "cat-transport-taxi",
            "cat-transport",
            keywords = listOf("打车", "滴滴", "高德顺风车", "高德打车", "花小猪", "曹操出行", "t3出行", "嘀嗒", "鸿易博", "先乘后付", "顺风车", "网约车"),
        ),
        KeywordRule("cat-transport-bus", "cat-transport", keywords = listOf("公交")),
        KeywordRule(
            "cat-transport-subway",
            "cat-transport-bus",
            "cat-transport",
            listOf("地铁", "雪球数智", "互联互通卡", "羊城通", "岭南通", "深圳通", "交通卡", "乘车码", "一卡通充值"),
        ),
        KeywordRule("cat-transport-bike", "cat-transport", keywords = listOf("骑行", "哈啰", "青桔", "单车")),
        KeywordRule("cat-transport-fuel", "cat-transport", keywords = listOf("加油", "中石化", "中石油", "充电桩", "特来电")),
        KeywordRule("cat-transport-parking", "cat-transport", keywords = listOf("停车", "高速费", "过路费")),
        // 2.5 Home
        KeywordRule("cat-home-telecom", "cat-home", keywords = listOf("中国移动", "中国联通", "中国电信", "话费", "宽带", "上网套餐", "新舍网络", "流量充值")),
        KeywordRule(
            "cat-home-utility",
            "cat-home",
            keywords = listOf("南方电网", "国家电网", "供电", "电费", "水费", "水厂", "燃气", "煤气", "水务", "凯路创新", "云来客", "热水"),
        ),
    )

    private val expenseHomePostLaundryRules = listOf(
        KeywordRule(
            "cat-home-express",
            "cat-home",
            keywords = listOf("顺丰", "邮政速递", "ems", "中通", "圆通", "申通", "韵达", "极兔", "菜鸟", "丰巢", "快递", "跑腿", "闪送"),
        ),
        KeywordRule("cat-home-rent", "cat-home", keywords = listOf("房租", "租金", "自如", "物业")),
        KeywordRule("cat-home-repair", "cat-home", keywords = listOf("维修", "家政", "保洁")),
    )

    private val softwareSubscriptionRules = listOf(
        KeywordRule(
            "cat-sub-ai",
            "cat-sub-software",
            "cat-sub",
            listOf(
                "deepseek", "深度求索", "硅基流动", "siliconcloud", "openai", "chatgpt",
                "claude", "anthropic", "gemini", "mimo", "kimi", "cursor", "copilot", "ai 工具",
            ),
        ),
        KeywordRule(
            "cat-sub-cloud",
            "cat-sub",
            keywords = listOf("华为云", "阿里云", "腾讯云", "aws", "cloudflare", "icloud", "百度网盘", "夸克网盘", "云服务器", "云存储", "云服务"),
        ),
        KeywordRule(
            "cat-sub-media",
            "cat-sub-software",
            "cat-sub",
            listOf("qq音乐", "网易云音乐", "酷狗", "酷我", "腾讯视频", "爱奇艺", "优酷", "芒果tv", "b站大会员", "spotify", "netflix", "影音会员"),
        ),
        KeywordRule(
            "cat-sub-software",
            "cat-sub",
            keywords = listOf("喵喵记账", "番茄todo", "迅游", "加速器", "超级会员", "svip", "vip会员", "终身会员", "永久会员", "会员", "订阅", "软件"),
        ),
    )

    private val foodExpenseRules = listOf(
        KeywordRule(
            "cat-food-coffee",
            "cat-food-drink",
            "cat-food",
            listOf("咖啡", "coffee", "luckin", "瑞幸", "库迪", "星巴克", "starbucks", "manner", "tims"),
        ),
        KeywordRule(
            "cat-food-drink",
            "cat-food",
            keywords = listOf(
                "奶茶", "饮品", "古茗", "茶百道", "益禾堂", "霸王茶姬", "喜茶", "蜜雪",
                "书亦", "茉莉奶白", "奈雪", "沪上阿姨", "一点点", "coco", "柠檬茶", "茶颜", "dq", "珍珠妹",
            ),
        ),
        KeywordRule("cat-food-grocery", "cat-food-snack", "cat-food", listOf("赵一鸣", "零食有鸣", "好想来", "良品铺子", "三只松鼠", "来伊份", "零食")),
        KeywordRule("cat-food-snack", "cat-food", keywords = listOf("西点", "烘焙", "面包", "蛋糕", "甜品", "甜点", "好利来", "鲍师傅", "葡挞")),
        KeywordRule("cat-food-fruit", "cat-food", keywords = listOf("水果", "百果园", "鲜丰")),
        KeywordRule("cat-food-breakfast", "cat-food", keywords = listOf("早餐", "早饭", "早点")),
        KeywordRule("cat-food-lunch", "cat-food", keywords = listOf("午餐", "午饭", "中饭")),
        KeywordRule("cat-food-dinner", "cat-food", keywords = listOf("晚餐", "晚饭")),
        KeywordRule("cat-food-night", "cat-food", keywords = listOf("夜宵", "宵夜")),
    )

    private val diningCatchAllWords = listOf(
        "沙县", "快餐", "螺蛳粉", "米线", "牛肉", "烤肉", "自助", "煲仔", "粥铺", "粥",
        "麦当劳", "肯德基", "kfc", "汉堡", "必胜客", "萨莉亚", "越南粉", "烧饼", "热狗",
        "炸鸡", "乐享美味", "筷一点", "寻味记", "外卖", "鸡排", "卤味", "粉面", "餐", "饭",
    )

    private val shoppingPreEcommerceRules = listOf(
        KeywordRule("cat-shop-grooming", "cat-shop-beauty", "cat-shop", listOf("发型", "美发", "理发", "造型", "烫染", "剪发", "沙龙")),
        KeywordRule("cat-shop-digital", "cat-shop", keywords = listOf("vivo", "apple", "小米之家", "华为授权", "数码", "绿联", "电子配件")),
        KeywordRule(
            "cat-shop-supplies",
            "cat-shop",
            keywords = listOf("超市", "便利店", "eleven", "7-11", "全家", "罗森", "美宜佳", "名创优品", "屈臣氏", "百货", "生活用品", "日用品"),
        ),
    )

    private val funAndTravelRules = listOf(
        KeywordRule(
            "cat-fun-game",
            "cat-fun",
            keywords = listOf(
                "mihoyo", "米哈游", "腾讯天游", "网易雷火", "steam", "小黑盒", "sapphire",
                "王者", "金铲铲", "原神", "爱发电", "电竞", "网咖", "谷子", "手办", "游戏",
            ),
        ),
        KeywordRule("cat-fun-sport", "cat-fun", keywords = listOf("健身", "学期卡", "游泳", "羽毛球", "篮球", "台球", "球馆", "运动")),
        KeywordRule("cat-fun-movie", "cat-fun", keywords = listOf("电影", "影城", "影院", "imax", "猫眼", "淘票票")),
        KeywordRule("cat-fun-music", "cat-fun", keywords = listOf("演出", "演唱会", "音乐节", "大麦")),
        KeywordRule("cat-fun-travel", "cat-fun", keywords = listOf("景区", "门票", "旅游", "旅行")),
    )

    private val localPlatformRules = listOf(
        KeywordRule("cat-fun-hotel", "cat-fun-travel", "cat-fun", listOf("酒店", "宾馆", "民宿", "青旅", "旅馆")),
        KeywordRule("cat-health-medicine", "cat-health", keywords = listOf("药房", "药店", "大药房", "医药")),
        KeywordRule("cat-shop-grooming", "cat-shop-beauty", "cat-shop", listOf("造型", "美发", "理发", "烫染", "剪发", "美容", "美甲")),
        KeywordRule("cat-shop-supplies", "cat-shop", keywords = listOf("超市", "便利店", "快送", "百货", "屈臣氏", "万宁")),
        KeywordRule("cat-shop-digital", "cat-shop", keywords = listOf("数码", "绿联", "充电器", "数据线", "手机", "电脑")),
        KeywordRule("cat-fun-movie", "cat-fun", keywords = listOf("影院", "电影")),
        KeywordRule("cat-fun-game", "cat-fun", keywords = listOf("网咖", "电竞")),
        KeywordRule("cat-fun", keywords = listOf("台球", "ktv", "密室", "剧本杀", "足浴", "洗浴")),
        KeywordRule("cat-home-express", "cat-home", keywords = listOf("跑腿", "闪送", "快递")),
        KeywordRule("cat-transport-bike", "cat-transport", keywords = listOf("单车", "骑行")),
        KeywordRule("cat-shop-supplies", "cat-shop", keywords = listOf("充电宝")),
        KeywordRule("cat-food-coffee", "cat-food-drink", "cat-food", listOf("咖啡", "瑞幸", "库迪", "星巴克", "manner")),
        KeywordRule(
            "cat-food-drink",
            "cat-food",
            keywords = listOf("奶茶", "茶百道", "益禾堂", "古茗", "霸王茶姬", "喜茶", "蜜雪", "奈雪", "柠檬茶", "饮品", "书亦", "茉莉奶白"),
        ),
    )

    private val campusRules = listOf(
        KeywordRule("cat-home-utility", "cat-home", keywords = listOf("水厂", "水费", "电费", "热水", "饮水")),
        KeywordRule("cat-food-coffee", "cat-food-drink", "cat-food", listOf("咖啡", "瑞幸", "库迪")),
        KeywordRule("cat-food-drink", "cat-food", keywords = listOf("茶百道", "古茗", "益禾堂", "奶茶", "蜜雪", "霸王茶姬", "饮品")),
        KeywordRule("cat-shop-supplies", "cat-shop", keywords = listOf("超市", "便利", "商店", "文具")),
    )

    private val ecommerceRules = listOf(
        KeywordRule("cat-shop-clothes", "cat-shop", keywords = listOf("鞋", "衣", "裤", "袜", "帽", "服", "卫衣", "外套", "裙")),
        KeywordRule("cat-shop-book", "cat-shop", keywords = listOf("书", "教材", "钢笔", "文具", "本子")),
        KeywordRule("cat-shop-beauty", "cat-shop", keywords = listOf("护肤", "面膜", "洗面奶", "口红", "防晒", "洗发", "护发")),
        KeywordRule("cat-fun-game", "cat-fun", keywords = listOf("手办", "谷子", "gk", "游戏", "周边")),
        KeywordRule("cat-social-gift", "cat-social", keywords = listOf("玩偶", "公仔", "礼物", "生日")),
        KeywordRule("cat-shop-digital", "cat-shop", keywords = listOf("数据线", "耳机", "鼠标", "键盘", "手机壳", "数码", "充电")),
        KeywordRule("cat-food-grocery", "cat-food-snack", "cat-food", listOf("零食", "饼干", "巧克力", "糖", "薯片")),
    )

    private val incomeKeywordRules = listOf(
        KeywordRule("cat-salary-base", "cat-salary", keywords = listOf("工资", "薪资", "月薪")),
        KeywordRule("cat-salary-part", "cat-salary", keywords = listOf("兼职", "课时费", "稿费", "劳务", "家教")),
        KeywordRule("cat-salary-bonus", "cat-salary", keywords = listOf("奖金", "奖励", "奖学金", "提成", "年终")),
        KeywordRule("cat-other-income-subsidy", "cat-other-income", keywords = listOf("补贴", "补助", "津贴", "车票费", "报销", "培训来回")),
        KeywordRule("cat-other-income-interest", "cat-other-income", keywords = listOf("利息")),
        KeywordRule("cat-other-income-invest", "cat-other-income", keywords = listOf("理财", "分红", "股息", "收益")),
    )

    private val simplePlatformCategories = mapOf(
        "日用百货" to Triple("cat-shop-supplies", "cat-shop", null),
        "数码电器" to Triple("cat-shop-digital", "cat-shop", null),
        "服饰装扮" to Triple("cat-shop-clothes", "cat-shop", null),
        "教育培训" to Triple("cat-edu-online", "cat-edu-exam", "cat-edu"),
        "家居家装" to Triple("cat-home-goods", "cat-home-renovation", "cat-home"),
        "医疗健康" to Triple("cat-health-medicine", "cat-health-clinic", "cat-health"),
        "交通出行" to Triple("cat-transport-bus", "cat-transport", null),
        "爱车养车" to Triple("cat-car", "cat-transport", null),
        "母婴亲子" to Triple("cat-care-baby", "cat-care", "cat-shop"),
        "宠物" to Triple("cat-shop-pet", "cat-shop", null),
        "转账红包" to Triple("cat-social-gift", "cat-social", null),
        "酒店旅游" to Triple("cat-fun-travel", "cat-fun-hotel", "cat-fun"),
    )

    fun stripPaymentPrefixes(merchant: String): String {
        var result = merchant.trim()
        while (true) {
            val matched = paymentChannelPrefixes.firstOrNull { result.startsWith(it, ignoreCase = true) } ?: break
            result = result.substring(matched.length).trim()
        }
        return result
    }

    fun isAggregatorMerchant(merchant: String): Boolean {
        val m = stripPaymentPrefixes(merchant)
        return m in aggregatorMerchants || m.endsWith("大学") || m.endsWith("学院")
    }

    fun historyKey(entryType: String, merchant: String, item: String = ""): String {
        val m = stripPaymentPrefixes(merchant).lowercase()
        val i = item.trim().take(24).lowercase()
        return if (i.isNotBlank()) "$entryType|$m|$i" else "$entryType|$m"
    }

    fun classify(input: BillCategoryInput): CategoryEntity? {
        if (input.type in nonClassifiableTypes) return null
        val income = input.type == EntryType.INCOME
        val pool = input.categories.filter { !it.archived && it.entryType == (if (income) "income" else "expense") }
        if (pool.isEmpty()) return null
        val ctx = buildContext(input, pool)
        matchEarlyStages(ctx)?.let { return it }
        if (income) return classifyIncome(ctx)
        return classifyExpense(ctx)
    }

    private fun buildContext(input: BillCategoryInput, pool: List<CategoryEntity>): MatchContext {
        val cleanMerchant = stripPaymentPrefixes(input.merchant).ifBlank { input.merchant.trim() }
        val cleanItem = input.item.trim()
        val cleanNote = input.noteRaw.trim()
        return MatchContext(
            input = input,
            cleanMerchant = cleanMerchant,
            cleanItem = cleanItem,
            cleanNote = cleanNote,
            mLower = cleanMerchant.lowercase(),
            iLower = cleanItem.lowercase(),
            itemOrNote = "$cleanItem $cleanNote".lowercase(),
            fullLower = "$cleanMerchant $cleanItem $cleanNote ${input.rawType}".lowercase(),
            pool = pool,
            byId = pool.associateBy { it.id },
        )
    }

    private fun matchEarlyStages(ctx: MatchContext): CategoryEntity? {
        matchCustomRule(ctx)?.let { return it }
        matchHistoryHint(ctx)?.let { return it }
        matchExplicitLedgerCategory(ctx)?.let { return it }
        return CategoryLanguageMatcher.find(ctx.pool, ctx.cleanItem, ctx.cleanMerchant, ctx.cleanNote)
    }

    private fun matchCustomRule(ctx: MatchContext): CategoryEntity? {
        val merchantLower = ctx.input.merchant.trim().lowercase()
        return ctx.input.customRules.filter { rule ->
            val pattern = rule.merchantPattern.trim().lowercase()
            val itemPattern = rule.itemPattern.trim().lowercase()
            rule.entryType == ctx.input.type &&
                (ctx.mLower.contains(pattern) || merchantLower.contains(pattern)) &&
                (itemPattern.isBlank() || ctx.itemOrNote.contains(itemPattern))
        }.sortedByDescending { it.itemPattern.isNotBlank() }
            .firstNotNullOfOrNull { ctx.byId[it.categoryId] }
    }

    private fun matchHistoryHint(ctx: MatchContext): CategoryEntity? {
        if (ctx.cleanMerchant.isBlank()) return null
        ctx.input.historyHints[historyKey(ctx.input.type, ctx.cleanMerchant, ctx.cleanItem)]
            ?.let { ctx.byId[it] }
            ?.let { return it }
        if (!isAggregatorMerchant(ctx.cleanMerchant)) {
            ctx.input.historyHints[historyKey(ctx.input.type, ctx.cleanMerchant)]
                ?.let { ctx.byId[it] }
                ?.let { return it }
        }
        return null
    }

    private fun matchExplicitLedgerCategory(ctx: MatchContext): CategoryEntity? {
        if (!ctx.input.explicitLedgerCategory && ctx.input.rawSubCategory.isBlank()) return null
        val explicitCols = listOf(ctx.input.rawSubCategory.trim(), ctx.input.rawCategory.trim())
            .filter { it.isNotBlank() && it !in platformCatchAllCategories }
        for (rawCat in explicitCols) {
            ctx.pool.firstOrNull { it.name.equals(rawCat, ignoreCase = true) }?.let { return it }
            CategoryLanguageMatcher.find(ctx.pool, rawCat)?.let { return it }
            ctx.pool.filter { rawCat.contains(it.name, ignoreCase = true) || it.name.contains(rawCat, ignoreCase = true) }
                .sortedWith(compareBy<CategoryEntity> { it.parentId == null }.thenByDescending { it.name.length })
                .firstOrNull()
                ?.let { return it }
        }
        return null
    }

    private fun classifyExpense(ctx: MatchContext): CategoryEntity? {
        classifyAggregatorOrCampus(ctx)?.let { return it }
        matchExpenseKeywords(ctx)?.let { return it }
        matchCategoryName(ctx.pool, ctx.fullLower)?.let { return it }
        val trimmedPlatformCat = ctx.input.rawCategory.trim()
        if (trimmedPlatformCat.isNotBlank() && trimmedPlatformCat !in platformCatchAllCategories) {
            classifyFromPlatformCategory(trimmedPlatformCat, ctx)?.let { return it }
        }
        return ctx.resolve("cat-other-expense-other", "cat-other-expense") ?: ctx.pool.firstOrNull { it.parentId == null }
    }

    private fun classifyAggregatorOrCampus(ctx: MatchContext): CategoryEntity? {
        if (isLocalPlatformMerchant(ctx.mLower)) {
            return firstMatchingRule(ctx.iLower, localPlatformRules, ctx) ?: ctx.mealSlot()
        }
        if (isCampusMerchant(ctx.cleanMerchant, ctx.mLower)) {
            return classifyCampusItem(ctx)
        }
        return null
    }

    private fun isLocalPlatformMerchant(mLower: String): Boolean =
        mLower in localPlatformMerchants || mLower.startsWith("抖音生活服务")

    private fun isCampusMerchant(cleanMerchant: String, mLower: String): Boolean =
        cleanMerchant.endsWith("大学") || cleanMerchant.endsWith("学院") || mLower.contains("校园卡") || mLower.contains("一卡通")

    private fun matchExpenseKeywords(ctx: MatchContext): CategoryEntity? {
        val full = ctx.fullLower
        if (isWithdrawalFee(full)) return ctx.resolve("cat-finance-cost-fee", "cat-finance-cost", null)
        firstMatchingRule(full, expenseCoreRules, ctx)?.let { return it }
        if (isLaundryExpense(ctx)) return ctx.resolve("cat-home-laundry", "cat-home-repair", "cat-home")
        firstMatchingRule(full, expenseHomePostLaundryRules, ctx)?.let { return it }
        val isFoodMerchant = restaurantMerchantHints.any { ctx.mLower.contains(it) }
        if (!isFoodMerchant) {
            firstMatchingRule(full, softwareSubscriptionRules, ctx)?.let { return it }
        }
        matchFoodAndShopRules(ctx, isFoodMerchant)?.let { return it }
        firstMatchingRule(full, funAndTravelRules, ctx)?.let { return it }
        return matchSocialExpense(ctx)
    }

    private fun isWithdrawalFee(fullLower: String): Boolean =
        containsAny(fullLower, "提现服务费", "提现手续费") ||
            (fullLower.contains("提现") && containsAny(fullLower, "服务费", "手续费"))

    private fun isLaundryExpense(ctx: MatchContext): Boolean =
        containsAny(ctx.fullLower, "企鹅共享", "优净", "自助洗衣", "干洗", "洗衣") ||
            (ctx.mLower.contains("智能自助服务") && ctx.iLower.contains("企鹅"))

    private fun matchSocialExpense(ctx: MatchContext): CategoryEntity? = when {
        ctx.input.rawType.contains("红包") || ctx.mLower.contains("红包") -> ctx.resolve("cat-social-gift", "cat-social")
        ctx.input.rawType == "群收款" -> ctx.resolve("cat-social-party", "cat-social")
        else -> null
    }

    private fun matchFoodAndShopRules(ctx: MatchContext, isFoodMerchant: Boolean): CategoryEntity? {
        firstMatchingRule(ctx.fullLower, foodExpenseRules, ctx)?.let { return it }
        if (isFoodMerchant || containsAny(ctx.fullLower, diningCatchAllWords)) {
            return ctx.mealSlot()
        }
        firstMatchingRule(ctx.fullLower, shoppingPreEcommerceRules, ctx)?.let { return it }
        if (containsAny(ctx.mLower, "淘宝", "拼多多", "京东", "得物", "小红书", "抖音电商", "微信小店", "链动小铺", "唯品会")) {
            return firstMatchingRule(ctx.iLower, ecommerceRules, ctx) ?: ctx.resolve("cat-shop-supplies", "cat-shop", null)
        }
        return null
    }

    private fun classifyFromPlatformCategory(rawCategory: String, ctx: MatchContext): CategoryEntity? {
        simplePlatformCategories[rawCategory]?.let { (id, fb1, fb2) -> return ctx.resolve(id, fb1, fb2) }
        val full = ctx.fullLower
        return when (rawCategory) {
            "餐饮美食" -> ctx.mealSlot()
            "美容美发" -> if (containsAny(full, "护肤", "化妆", "面膜", "口红", "防晒", "洗面奶")) {
                ctx.resolve("cat-shop-beauty", "cat-shop", null)
            } else {
                ctx.resolve("cat-shop-grooming", "cat-shop-beauty", "cat-shop")
            }
            "文化休闲", "运动户外" -> classifyCulturePlatform(full, ctx)
            "充值缴费" -> if (containsAny(full, "话费", "流量", "移动", "联通", "电信", "宽带", "网费")) {
                ctx.resolve("cat-home-telecom", "cat-home", null)
            } else {
                ctx.resolve("cat-home-utility", "cat-home", null)
            }
            "生活服务" -> classifyLifeServicePlatform(full, ctx)
            else -> null
        }
    }

    private fun classifyCulturePlatform(fullLower: String, ctx: MatchContext): CategoryEntity? = when {
        containsAny(fullLower, "游戏", "充值", "steam", "米哈游", "原神", "崩铁", "王者", "谷子", "手办") ->
            ctx.resolve("cat-fun-game", "cat-fun", null)
        containsAny(fullLower, "电影", "影城") -> ctx.resolve("cat-fun-movie", "cat-fun", null)
        containsAny(fullLower, "书", "教材", "考研", "小说", "阅读") ->
            ctx.resolve("cat-shop-book", "cat-edu-exam", "cat-sub-reading")
        containsAny(fullLower, "运动", "健身", "球") -> ctx.resolve("cat-fun-sport", "cat-fun", null)
        else -> ctx.resolve("cat-fun", null, null)
    }

    private fun classifyLifeServicePlatform(fullLower: String, ctx: MatchContext): CategoryEntity? = when {
        containsAny(fullLower, "快递", "菜鸟", "顺丰", "驿站") -> ctx.resolve("cat-home-express", "cat-home", null)
        containsAny(fullLower, "洗衣") -> ctx.resolve("cat-home-laundry", "cat-home", null)
        containsAny(fullLower, "维修") -> ctx.resolve("cat-home-repair", "cat-home", null)
        containsAny(fullLower, "打印", "复印") -> ctx.resolve("cat-edu-print", "cat-shop-supplies", "cat-home")
        else -> ctx.resolve("cat-home", null, null)
    }

    private fun classifyCampusItem(ctx: MatchContext): CategoryEntity? {
        val tuitionFee = (ctx.input.amountMinor ?: 0L) >= 100_000L && containsAny(ctx.iLower, "平台", "财务", "收费")
        if (containsAny(ctx.iLower, "学费", "缴费", "住宿费", "报名", "考试") || tuitionFee) {
            return ctx.resolve("cat-edu-tuition", "cat-edu", null)
        }
        return firstMatchingRule(ctx.iLower, campusRules, ctx) ?: ctx.mealSlot()
    }

    private fun classifyIncome(ctx: MatchContext): CategoryEntity? {
        firstMatchingRule(ctx.fullLower, incomeKeywordRules, ctx)?.let { return it }
        if (containsAny(ctx.fullLower, "闲鱼", "转卖", "二手", "闲置") || ctx.itemOrNote.trim().startsWith("出 ")) {
            return ctx.resolve("cat-side-income-second-hand", "cat-side-income", "cat-other-income-other")
        }
        if (containsAny(ctx.itemOrNote, "收钱码")) {
            return ctx.resolve("cat-side-income-business", "cat-other-income-other", "cat-other-income")
        }
        classifyIncomeSocialOrTransfer(ctx)?.let { return it }
        matchCategoryName(ctx.pool, ctx.fullLower)?.let { return it }
        return ctx.resolve("cat-other-income-other", "cat-other-income", null) ?: ctx.pool.firstOrNull { it.parentId == null }
    }

    private fun classifyIncomeSocialOrTransfer(ctx: MatchContext): CategoryEntity? {
        val rawType = ctx.input.rawType
        // Micro marketing/rebate packets stay in 其他 rather than polluting 礼金
        val microPacket = rawType == "其他" && (ctx.input.amountMinor ?: 0L) <= 500L && containsAny(ctx.fullLower, "红包", "砍车费", "现金", "提现")
        if (microPacket) return ctx.resolve("cat-other-income-other", "cat-other-income", null)
        if (familyKeywords.any { ctx.mLower.contains(it) }) {
            return ctx.resolve("cat-other-income-allowance", "cat-other-income-gift", "cat-other-income")
        }
        if (rawType.contains("红包") || ctx.input.rawCategory.trim() == "转账红包") {
            return if (containsAny(ctx.itemOrNote, "收款", "小额打款", "aa", "拼单")) {
                ctx.resolve("cat-other-income-aa", "cat-other-income-gift", "cat-other-income")
            } else {
                ctx.resolve("cat-other-income-gift", "cat-other-income", null)
            }
        }
        val personalTransfer = rawType == "转账" && ctx.mLower.isNotBlank() && ctx.mLower != "未填写商户" && !ctx.itemOrNote.contains("工资")
        return if (rawType == "群收款" || personalTransfer) {
            ctx.resolve("cat-other-income-aa", "cat-other-income-other", "cat-other-income")
        } else {
            null
        }
    }

    private fun firstMatchingRule(
        text: String,
        rules: List<KeywordRule>,
        ctx: MatchContext,
    ): CategoryEntity? {
        val rule = rules.firstOrNull { candidate -> candidate.keywords.any { text.contains(it) } } ?: return null
        return ctx.resolve(rule.id, rule.fb1, rule.fb2)
    }

    private fun matchCategoryName(pool: List<CategoryEntity>, fullLower: String): CategoryEntity? =
        pool.filter { it.parentId != null && fullLower.contains(it.name.lowercase()) }.maxByOrNull { it.name.length }
            ?: pool.filter { it.parentId == null && fullLower.contains(it.name.lowercase()) }.maxByOrNull { it.name.length }

    private fun containsAny(text: String, keywords: List<String>): Boolean = keywords.any { text.contains(it) }

    private fun containsAny(text: String, vararg keywords: String): Boolean = keywords.any { text.contains(it) }
}
