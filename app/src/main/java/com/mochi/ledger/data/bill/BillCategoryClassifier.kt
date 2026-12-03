package com.mochi.ledger.data.bill

import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportCategoryRule
import com.mochi.ledger.domain.CategoryLanguageMatcher
import java.time.Instant
import java.time.ZoneId

/**
 * 账单自动分类引擎（纯函数）：
 * 1. 用户自定义规则与账本历史记忆优先；
 * 2. 聚合商户（美团/饿了么/高校等）先拆商品列再归类，避免全进「餐饮」或「其他」；
 * 3. 高精度场景/品牌词库（禁用单字高误伤词，处理酒店地址含“地铁”等冲突）；
 * 4. 大小写无关的分类名匹配（修复 “AI 工具” 等含英文分类）；
 * 5. 兜底归入「其他」。
 */
object BillCategoryClassifier {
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

    internal fun stripPaymentPrefixes(merchant: String): String {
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

    private val platformCatchAllCategories = setOf("其他", "其它", "未分类", "默认")

    fun classify(
        merchant: String,
        item: String,
        noteRaw: String,
        rawType: String,
        type: String,
        amountMinor: Long?,
        occurredAt: Long?,
        timeKnown: Boolean,
        zone: ZoneId,
        categories: List<CategoryEntity>,
        historyHints: Map<String, String> = emptyMap(),
        customRules: List<ImportCategoryRule> = emptyList(),
        rawCategory: String = "",
        rawSubCategory: String = "",
        explicitLedgerCategory: Boolean = false,
    ): CategoryEntity? {
        if (type in setOf(
                EntryType.TRANSFER,
                EntryType.REFUND,
                EntryType.REIMBURSEMENT,
                EntryType.LOAN_IN,
                EntryType.LOAN_OUT,
                EntryType.LOAN_REPAY,
                "unknown",
            )
        ) {
            return null
        }

        val income = type == EntryType.INCOME
        val pool = categories.filter { !it.archived && it.entryType == (if (income) "income" else "expense") }
        if (pool.isEmpty()) return null
        val byId = pool.associateBy { it.id }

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

        val cleanMerchant = stripPaymentPrefixes(merchant).ifBlank { merchant.trim() }
        val cleanItem = item.trim()
        val cleanNote = noteRaw.trim()
        val mLower = cleanMerchant.lowercase()
        val iLower = cleanItem.lowercase()
        val itemOrNote = "$cleanItem $cleanNote".lowercase()
        val fullLower = "$cleanMerchant $cleanItem $cleanNote $rawType".lowercase()

        // Stage 0: Custom user rules (item-specific first, then merchant-level)
        val matchingRules = customRules.filter { rule ->
            rule.entryType == type &&
                (mLower.contains(rule.merchantPattern.trim().lowercase()) ||
                    merchant.trim().lowercase().contains(rule.merchantPattern.trim().lowercase())) &&
                (rule.itemPattern.isBlank() || itemOrNote.contains(rule.itemPattern.trim().lowercase()))
        }.sortedByDescending { it.itemPattern.isNotBlank() }
        matchingRules.firstNotNullOfOrNull { byId[it.categoryId] }?.let { return it }

        // Stage 0b: Ledger historical hints
        if (cleanMerchant.isNotBlank()) {
            historyHints[historyKey(type, cleanMerchant, cleanItem)]
                ?.let { byId[it] }
                ?.let { return it }
            if (!isAggregatorMerchant(cleanMerchant)) {
                historyHints[historyKey(type, cleanMerchant)]
                    ?.let { byId[it] }
                    ?.let { return it }
            }
        }

        // Stage 0c: Explicit category columns exported by third-party bookkeeping apps (Qianji / Yimu / etc.)
        if (explicitLedgerCategory || rawSubCategory.isNotBlank()) {
            val explicitCols = listOf(rawSubCategory.trim(), rawCategory.trim())
                .filter { it.isNotBlank() && it !in platformCatchAllCategories }
            for (rawCat in explicitCols) {
                pool.firstOrNull { it.name.equals(rawCat, ignoreCase = true) }?.let { return it }
                CategoryLanguageMatcher.find(pool, rawCat)?.let { return it }
                pool.filter { rawCat.contains(it.name, ignoreCase = true) || it.name.contains(rawCat, ignoreCase = true) }
                    .sortedWith(compareBy<CategoryEntity> { it.parentId == null }.thenByDescending { it.name.length })
                    .firstOrNull()
                    ?.let { return it }
            }
        }

        // Item-specific evidence is stronger than a platform's broad merchant name.
        CategoryLanguageMatcher.find(pool, cleanItem, cleanMerchant, cleanNote)?.let { return it }

        if (income) {
            return classifyIncome(
                mLower = mLower,
                itemOrNote = itemOrNote,
                fullLower = fullLower,
                rawType = rawType,
                rawCategory = rawCategory.trim(),
                amountMinor = amountMinor,
                pool = pool,
                resolve = { id, fb1, fb2 -> resolve(id, fb1, fb2) },
            )
        }

        fun mealSlot(): CategoryEntity? {
            val slotId = if (occurredAt != null && timeKnown) {
                val hour = Instant.ofEpochMilli(occurredAt).atZone(zone).hour
                when (hour) {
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

        // Stage 1: Aggregator & campus merchant decomposition (inspect item BEFORE platform!)
        if (mLower == "美团" || mLower == "美团平台商户" || mLower == "饿了么" || mLower.startsWith("抖音生活服务")) {
            classifyLocalPlatformItem(iLower, resolve = { id, fb1, fb2 -> resolve(id, fb1, fb2) }, mealSlot = ::mealSlot)
                ?.let { return it }
        }

        if (cleanMerchant.endsWith("大学") || cleanMerchant.endsWith("学院") || mLower.contains("校园卡") || mLower.contains("一卡通")) {
            classifyCampusItem(iLower, amountMinor, resolve = { id, fb1, fb2 -> resolve(id, fb1, fb2) }, mealSlot = ::mealSlot)
                ?.let { return it }
        }

        // Stage 2: High-precision expense rules (carefully ordered against false positives)

        // 2.0 Withdrawal / platform service fees
        if (containsAny(fullLower, "提现服务费", "提现手续费") ||
            (containsAny(fullLower, "提现") && containsAny(fullLower, "服务费", "手续费"))
        ) {
            return resolve("cat-finance-cost-fee", "cat-finance-cost", null)
        }

        // 2.1 Hotel / Lodging (must run BEFORE "地铁" to avoid "武胜路地铁站酒店" misclassifying as subway)
        if (containsAny(fullLower, "酒店", "宾馆", "民宿", "青旅", "旅馆", "如家", "汉庭", "全季", "亚朵", "维也纳", "客栈")) {
            return resolve("cat-fun-hotel", "cat-fun-travel", "cat-fun")
        }

        // 2.2 Education, exams, academic supplies, campus printing
        if (containsAny(fullLower, "教育考试院", "考试费", "四六级", "cet考试", "学费", "报名费", "学费培训")) {
            return resolve("cat-edu-tuition", "cat-edu")
        }
        if (containsAny(fullLower, "出版社", "单词", "立创商城", "立创", "学习资料", "智能小车资料", "教材", "教务", "考研", "考试资料")) {
            return resolve("cat-edu-exam", "cat-shop-book", "cat-edu")
        }
        if (containsAny(fullLower, "飞登科技", "打印", "复印", "文印")) {
            return resolve("cat-edu-print", "cat-shop-book", "cat-edu")
        }

        // 2.3 Medical (clinic / medicine)
        if (containsAny(fullLower, "医院", "门诊", "挂号", "诊所", "医保", "口腔", "齿科", "牙科", "处方")) {
            return resolve("cat-health-clinic", "cat-health")
        }
        if (containsAny(fullLower, "药房", "药店", "大药房", "参林", "药品")) {
            return resolve("cat-health-medicine", "cat-health")
        }
        if (containsAny(fullLower, "体检", "保险")) {
            return resolve("cat-health-insurance", "cat-health")
        }

        // 2.4 Transport (intercity rail/flight -> ride-hailing -> transit -> bike -> fuel -> parking)
        if (containsAny(fullLower, "中铁网络", "12306", "铁路", "高铁", "动车", "火车票", "机票", "航空", "机场")) {
            return resolve("cat-transport-flight", "cat-transport")
        }
        if (containsAny(fullLower, "打车", "滴滴", "高德顺风车", "高德打车", "花小猪", "曹操出行", "t3出行", "嘀嗒", "鸿易博", "先乘后付", "顺风车", "网约车")) {
            return resolve("cat-transport-taxi", "cat-transport")
        }
        if (containsAny(fullLower, "公交")) {
            return resolve("cat-transport-bus", "cat-transport")
        }
        if (containsAny(fullLower, "地铁", "雪球数智", "互联互通卡", "羊城通", "岭南通", "深圳通", "交通卡", "乘车码", "一卡通充值")) {
            return resolve("cat-transport-subway", "cat-transport-bus", "cat-transport")
        }
        if (containsAny(fullLower, "骑行", "哈啰", "青桔", "单车")) {
            return resolve("cat-transport-bike", "cat-transport")
        }
        if (containsAny(fullLower, "加油", "中石化", "中石油", "充电桩", "特来电")) {
            return resolve("cat-transport-fuel", "cat-transport")
        }
        if (containsAny(fullLower, "停车", "高速费", "过路费")) {
            return resolve("cat-transport-parking", "cat-transport")
        }

        // 2.5 Home, campus utilities, shared laundry, express/postage
        if (containsAny(fullLower, "中国移动", "中国联通", "中国电信", "话费", "宽带", "上网套餐", "新舍网络", "流量充值")) {
            return resolve("cat-home-telecom", "cat-home")
        }
        if (containsAny(fullLower, "南方电网", "国家电网", "供电", "电费", "水费", "水厂", "燃气", "煤气", "水务", "凯路创新", "云来客", "热水")) {
            return resolve("cat-home-utility", "cat-home")
        }
        if (containsAny(fullLower, "企鹅共享", "优净", "自助洗衣", "干洗", "洗衣") ||
            (mLower.contains("智能自助服务") && iLower.contains("企鹅"))
        ) {
            return resolve("cat-home-laundry", "cat-home-repair", "cat-home")
        }
        if (containsAny(fullLower, "顺丰", "邮政速递", "ems", "中通", "圆通", "申通", "韵达", "极兔", "菜鸟", "丰巢", "快递", "跑腿", "闪送")) {
            return resolve("cat-home-express", "cat-home")
        }
        if (containsAny(fullLower, "房租", "租金", "自如", "物业")) {
            return resolve("cat-home-rent", "cat-home")
        }
        if (containsAny(fullLower, "维修", "家政", "保洁")) {
            return resolve("cat-home-repair", "cat-home")
        }

        // 2.6 Explicit dining/restaurant merchants BEFORE software keywords (prevents "玉澄餐饮店 + 软件技术服务费")
        val isFoodMerchant = restaurantMerchantHints.any { mLower.contains(it) }
        if (!isFoodMerchant) {
            if (containsAny(fullLower, "deepseek", "深度求索", "硅基流动", "siliconcloud", "openai", "chatgpt", "claude", "anthropic", "gemini", "mimo", "kimi", "cursor", "copilot", "ai 工具")) {
                return resolve("cat-sub-ai", "cat-sub-software", "cat-sub")
            }
            if (containsAny(fullLower, "华为云", "阿里云", "腾讯云", "aws", "cloudflare", "icloud", "百度网盘", "夸克网盘", "云服务器", "云存储", "云服务")) {
                return resolve("cat-sub-cloud", "cat-sub")
            }
            if (containsAny(fullLower, "qq音乐", "网易云音乐", "酷狗", "酷我", "腾讯视频", "爱奇艺", "优酷", "芒果tv", "b站大会员", "spotify", "netflix", "影音会员")) {
                return resolve("cat-sub-media", "cat-sub-software", "cat-sub")
            }
            if (containsAny(fullLower, "喵喵记账", "番茄todo", "迅游", "加速器", "超级会员", "svip", "vip会员", "终身会员", "永久会员", "会员", "订阅", "软件")) {
                return resolve("cat-sub-software", "cat-sub")
            }
        }

        // 2.7 Coffee, Milk tea, Snacks, Fruit, Dining
        if (containsAny(fullLower, "咖啡", "coffee", "luckin", "瑞幸", "库迪", "星巴克", "starbucks", "manner", "tims")) {
            return resolve("cat-food-coffee", "cat-food-drink", "cat-food")
        }
        if (containsAny(fullLower, "奶茶", "饮品", "古茗", "茶百道", "益禾堂", "霸王茶姬", "喜茶", "蜜雪", "书亦", "茉莉奶白", "奈雪", "沪上阿姨", "一点点", "coco", "柠檬茶", "茶颜", "dq", "珍珠妹")) {
            return resolve("cat-food-drink", "cat-food")
        }
        if (containsAny(fullLower, "赵一鸣", "零食有鸣", "好想来", "良品铺子", "三只松鼠", "来伊份", "零食")) {
            return resolve("cat-food-grocery", "cat-food-snack", "cat-food")
        }
        if (containsAny(fullLower, "西点", "烘焙", "面包", "蛋糕", "甜品", "甜点", "好利来", "鲍师傅", "葡挞")) {
            return resolve("cat-food-snack", "cat-food")
        }
        if (containsAny(fullLower, "水果", "百果园", "鲜丰")) {
            return resolve("cat-food-fruit", "cat-food")
        }
        if (containsAny(fullLower, "早餐", "早饭", "早点")) return resolve("cat-food-breakfast", "cat-food")
        if (containsAny(fullLower, "午餐", "午饭", "中饭")) return resolve("cat-food-lunch", "cat-food")
        if (containsAny(fullLower, "晚餐", "晚饭")) return resolve("cat-food-dinner", "cat-food")
        if (containsAny(fullLower, "夜宵", "宵夜")) return resolve("cat-food-night", "cat-food")
        if (isFoodMerchant || containsAny(
                fullLower,
                "沙县", "快餐", "螺蛳粉", "米线", "牛肉", "烤肉", "自助", "煲仔", "粥铺", "粥",
                "麦当劳", "肯德基", "kfc", "汉堡", "必胜客", "萨莉亚", "越南粉", "烧饼", "热狗",
                "炸鸡", "乐享美味", "筷一点", "寻味记", "外卖", "鸡排", "卤味", "粉面", "餐", "饭",
            )
        ) {
            return mealSlot()
        }

        // 2.8 Personal Grooming, Shopping, E-commerce
        if (containsAny(fullLower, "发型", "美发", "理发", "造型", "烫染", "剪发", "沙龙")) {
            return resolve("cat-shop-grooming", "cat-shop-beauty", "cat-shop")
        }
        if (containsAny(fullLower, "vivo", "apple", "小米之家", "华为授权", "数码", "绿联", "电子配件")) {
            return resolve("cat-shop-digital", "cat-shop")
        }
        if (containsAny(fullLower, "超市", "便利店", "eleven", "7-11", "全家", "罗森", "美宜佳", "名创优品", "屈臣氏", "百货", "生活用品", "日用品")) {
            return resolve("cat-shop-supplies", "cat-shop")
        }
        if (containsAny(mLower, "淘宝", "拼多多", "京东", "得物", "小红书", "抖音电商", "微信小店", "链动小铺", "唯品会")) {
            return classifyEcommerceItem(iLower) { id, fb1, fb2 -> resolve(id, fb1, fb2) }
        }

        // 2.9 Entertainment, Sports, Travel
        if (containsAny(fullLower, "mihoyo", "米哈游", "腾讯天游", "网易雷火", "steam", "小黑盒", "sapphire", "王者", "金铲铲", "原神", "爱发电", "电竞", "网咖", "谷子", "手办", "游戏")) {
            return resolve("cat-fun-game", "cat-fun")
        }
        if (containsAny(fullLower, "健身", "学期卡", "游泳", "羽毛球", "篮球", "台球", "球馆", "运动")) {
            return resolve("cat-fun-sport", "cat-fun")
        }
        if (containsAny(fullLower, "电影", "影城", "影院", "imax", "猫眼", "淘票票")) {
            return resolve("cat-fun-movie", "cat-fun")
        }
        if (containsAny(fullLower, "演出", "演唱会", "音乐节", "大麦")) {
            return resolve("cat-fun-music", "cat-fun")
        }
        if (containsAny(fullLower, "景区", "门票", "旅游", "旅行")) {
            return resolve("cat-fun-travel", "cat-fun")
        }

        // 2.10 Social: Red Packets & Group Splits
        if (rawType.contains("红包") || mLower.contains("红包")) {
            return resolve("cat-social-gift", "cat-social")
        }
        if (rawType == "群收款") {
            return resolve("cat-social-party", "cat-social")
        }

        // Stage 3: Case-insensitive category name match against custom or seeded categories
        pool.filter { it.parentId != null && fullLower.contains(it.name.lowercase()) }
            .maxByOrNull { it.name.length }
            ?.let { return it }
        pool.filter { it.parentId == null && fullLower.contains(it.name.lowercase()) }
            .maxByOrNull { it.name.length }
            ?.let { return it }

        // Stage 3.5: Broad platform category (e.g. Alipay 交易分类) as pre-fallback hint when Stage 1-3 did not match
        val trimmedPlatformCat = rawCategory.trim()
        if (trimmedPlatformCat.isNotBlank() && trimmedPlatformCat !in platformCatchAllCategories) {
            classifyFromPlatformCategory(
                rawCategory = trimmedPlatformCat,
                fullLower = fullLower,
                resolve = { id, fb1, fb2 -> resolve(id, fb1, fb2) },
                mealSlot = ::mealSlot,
            )?.let { return it }
        }

        // Stage 4: Fallback
        return resolve("cat-other-expense-other", "cat-other-expense") ?: pool.firstOrNull { it.parentId == null }
    }

    private fun classifyFromPlatformCategory(
        rawCategory: String,
        fullLower: String,
        resolve: (String, String?, String?) -> CategoryEntity?,
        mealSlot: () -> CategoryEntity?,
    ): CategoryEntity? = when (rawCategory) {
        "餐饮美食" -> mealSlot()
        "日用百货" -> resolve("cat-shop-supplies", "cat-shop", null)
        "数码电器" -> resolve("cat-shop-digital", "cat-shop", null)
        "服饰装扮" -> resolve("cat-shop-clothes", "cat-shop", null)
        "美容美发" -> if (containsAny(fullLower, "护肤", "化妆", "面膜", "口红", "防晒", "洗面奶")) {
            resolve("cat-shop-beauty", "cat-shop", null)
        } else {
            resolve("cat-shop-grooming", "cat-shop-beauty", "cat-shop")
        }
        "文化休闲", "运动户外" -> when {
            containsAny(fullLower, "游戏", "充值", "steam", "米哈游", "原神", "崩铁", "王者", "谷子", "手办") ->
                resolve("cat-fun-game", "cat-fun", null)
            containsAny(fullLower, "电影", "影城") -> resolve("cat-fun-movie", "cat-fun", null)
            containsAny(fullLower, "书", "教材", "考研", "小说", "阅读") ->
                resolve("cat-shop-book", "cat-edu-exam", "cat-sub-reading")
            containsAny(fullLower, "运动", "健身", "球") -> resolve("cat-fun-sport", "cat-fun", null)
            else -> resolve("cat-fun", null, null)
        }
        "教育培训" -> resolve("cat-edu-online", "cat-edu-exam", "cat-edu")
        "充值缴费" -> if (containsAny(fullLower, "话费", "流量", "移动", "联通", "电信", "宽带", "网费")) {
            resolve("cat-home-telecom", "cat-home", null)
        } else {
            resolve("cat-home-utility", "cat-home", null)
        }
        "生活服务" -> when {
            containsAny(fullLower, "快递", "菜鸟", "顺丰", "驿站") -> resolve("cat-home-express", "cat-home", null)
            containsAny(fullLower, "洗衣") -> resolve("cat-home-laundry", "cat-home", null)
            containsAny(fullLower, "维修") -> resolve("cat-home-repair", "cat-home", null)
            containsAny(fullLower, "打印", "复印") -> resolve("cat-edu-print", "cat-shop-supplies", "cat-home")
            else -> resolve("cat-home", null, null)
        }
        "家居家装" -> resolve("cat-home-goods", "cat-home-renovation", "cat-home")
        "医疗健康" -> resolve("cat-health-medicine", "cat-health-clinic", "cat-health")
        "交通出行" -> resolve("cat-transport-bus", "cat-transport", null)
        "爱车养车" -> resolve("cat-car", "cat-transport", null)
        "母婴亲子" -> resolve("cat-care-baby", "cat-care", "cat-shop")
        "宠物" -> resolve("cat-shop-pet", "cat-shop", null)
        "转账红包" -> resolve("cat-social-gift", "cat-social", null)
        "酒店旅游" -> resolve("cat-fun-travel", "cat-fun-hotel", "cat-fun")
        else -> null
    }

    private fun classifyLocalPlatformItem(
        iLower: String,
        resolve: (String, String?, String?) -> CategoryEntity?,
        mealSlot: () -> CategoryEntity?,
    ): CategoryEntity? = when {
        containsAny(iLower, "酒店", "宾馆", "民宿", "青旅", "旅馆") ->
            resolve("cat-fun-hotel", "cat-fun-travel", "cat-fun")
        containsAny(iLower, "药房", "药店", "大药房", "医药") ->
            resolve("cat-health-medicine", "cat-health", null)
        containsAny(iLower, "造型", "美发", "理发", "烫染", "剪发", "美容", "美甲") ->
            resolve("cat-shop-grooming", "cat-shop-beauty", "cat-shop")
        containsAny(iLower, "超市", "便利店", "快送", "百货", "屈臣氏", "万宁") ->
            resolve("cat-shop-supplies", "cat-shop", null)
        containsAny(iLower, "数码", "绿联", "充电器", "数据线", "手机", "电脑") ->
            resolve("cat-shop-digital", "cat-shop", null)
        containsAny(iLower, "影院", "电影") ->
            resolve("cat-fun-movie", "cat-fun", null)
        containsAny(iLower, "网咖", "电竞") ->
            resolve("cat-fun-game", "cat-fun", null)
        containsAny(iLower, "台球", "ktv", "密室", "剧本杀", "足浴", "洗浴") ->
            resolve("cat-fun", null, null)
        containsAny(iLower, "跑腿", "闪送", "快递") ->
            resolve("cat-home-express", "cat-home", null)
        containsAny(iLower, "单车", "骑行") ->
            resolve("cat-transport-bike", "cat-transport", null)
        containsAny(iLower, "充电宝") ->
            resolve("cat-shop-supplies", "cat-shop", null)
        containsAny(iLower, "咖啡", "瑞幸", "库迪", "星巴克", "manner") ->
            resolve("cat-food-coffee", "cat-food-drink", "cat-food")
        containsAny(iLower, "奶茶", "茶百道", "益禾堂", "古茗", "霸王茶姬", "喜茶", "蜜雪", "奈雪", "柠檬茶", "饮品", "书亦", "茉莉奶白") ->
            resolve("cat-food-drink", "cat-food", null)
        else -> mealSlot()
    }

    private fun classifyCampusItem(
        iLower: String,
        amountMinor: Long?,
        resolve: (String, String?, String?) -> CategoryEntity?,
        mealSlot: () -> CategoryEntity?,
    ): CategoryEntity? = when {
        containsAny(iLower, "学费", "缴费", "住宿费", "报名", "考试") ||
            ((amountMinor ?: 0L) >= 100_000L && containsAny(iLower, "平台", "财务", "收费")) ->
            resolve("cat-edu-tuition", "cat-edu", null)
        containsAny(iLower, "水厂", "水费", "电费", "热水", "饮水") ->
            resolve("cat-home-utility", "cat-home", null)
        containsAny(iLower, "咖啡", "瑞幸", "库迪") ->
            resolve("cat-food-coffee", "cat-food-drink", "cat-food")
        containsAny(iLower, "茶百道", "古茗", "益禾堂", "奶茶", "蜜雪", "霸王茶姬", "饮品") ->
            resolve("cat-food-drink", "cat-food", null)
        containsAny(iLower, "超市", "便利", "商店", "文具") ->
            resolve("cat-shop-supplies", "cat-shop", null)
        else -> mealSlot()
    }

    private fun classifyEcommerceItem(
        iLower: String,
        resolve: (String, String?, String?) -> CategoryEntity?,
    ): CategoryEntity? = when {
        containsAny(iLower, "鞋", "衣", "裤", "袜", "帽", "服", "卫衣", "外套", "裙") ->
            resolve("cat-shop-clothes", "cat-shop", null)
        containsAny(iLower, "书", "教材", "钢笔", "文具", "本子") ->
            resolve("cat-shop-book", "cat-shop", null)
        containsAny(iLower, "护肤", "面膜", "洗面奶", "口红", "防晒", "洗发", "护发") ->
            resolve("cat-shop-beauty", "cat-shop", null)
        containsAny(iLower, "手办", "谷子", "gk", "游戏", "周边") ->
            resolve("cat-fun-game", "cat-fun", null)
        containsAny(iLower, "玩偶", "公仔", "礼物", "生日") ->
            resolve("cat-social-gift", "cat-social", null)
        containsAny(iLower, "数据线", "耳机", "鼠标", "键盘", "手机壳", "数码", "充电") ->
            resolve("cat-shop-digital", "cat-shop", null)
        containsAny(iLower, "零食", "饼干", "巧克力", "糖", "薯片") ->
            resolve("cat-food-grocery", "cat-food-snack", "cat-food")
        else -> resolve("cat-shop-supplies", "cat-shop", null)
    }

    private fun classifyIncome(
        mLower: String,
        itemOrNote: String,
        fullLower: String,
        rawType: String,
        rawCategory: String,
        amountMinor: Long?,
        pool: List<CategoryEntity>,
        resolve: (String, String?, String?) -> CategoryEntity?,
    ): CategoryEntity? {
        if (containsAny(fullLower, "工资", "薪资", "月薪")) {
            return resolve("cat-salary-base", "cat-salary", null)
        }
        if (containsAny(fullLower, "兼职", "课时费", "稿费", "劳务", "家教")) {
            return resolve("cat-salary-part", "cat-salary", null)
        }
        if (containsAny(fullLower, "奖金", "奖励", "奖学金", "提成", "年终")) {
            return resolve("cat-salary-bonus", "cat-salary", null)
        }
        if (containsAny(fullLower, "补贴", "补助", "津贴", "车票费", "报销", "培训来回")) {
            return resolve("cat-other-income-subsidy", "cat-other-income", null)
        }
        if (containsAny(fullLower, "利息")) {
            return resolve("cat-other-income-interest", "cat-other-income", null)
        }
        if (containsAny(fullLower, "理财", "分红", "股息", "收益")) {
            return resolve("cat-other-income-invest", "cat-other-income", null)
        }
        if (containsAny(fullLower, "闲鱼", "转卖", "二手", "闲置") || itemOrNote.trim().startsWith("出 ")) {
            return resolve("cat-side-income-second-hand", "cat-side-income", "cat-other-income-other")
        }
        if (containsAny(itemOrNote, "收钱码")) {
            return resolve("cat-side-income-business", "cat-other-income-other", "cat-other-income")
        }
        // Micro marketing/rebate packets stay in 其他 rather than polluting 礼金
        if (rawType == "其他" && (amountMinor ?: 0L) <= 500L && containsAny(fullLower, "红包", "砍车费", "现金", "提现")) {
            return resolve("cat-other-income-other", "cat-other-income", null)
        }
        if (familyKeywords.any { mLower.contains(it) }) {
            return resolve("cat-other-income-allowance", "cat-other-income-gift", "cat-other-income")
        }
        if (rawType.contains("红包") || rawCategory == "转账红包" || rawType.contains("转账红包")) {
            if (containsAny(itemOrNote, "收款", "小额打款", "aa", "拼单")) {
                return resolve("cat-other-income-aa", "cat-other-income-gift", "cat-other-income")
            }
            return resolve("cat-other-income-gift", "cat-other-income", null)
        }
        if (rawType == "群收款" || (rawType == "转账" && mLower.isNotBlank() && mLower != "未填写商户" && !itemOrNote.contains("工资"))) {
            return resolve("cat-other-income-aa", "cat-other-income-other", "cat-other-income")
        }
        pool.filter { it.parentId != null && fullLower.contains(it.name.lowercase()) }
            .maxByOrNull { it.name.length }
            ?.let { return it }
        pool.filter { it.parentId == null && fullLower.contains(it.name.lowercase()) }
            .maxByOrNull { it.name.length }
            ?.let { return it }
        return resolve("cat-other-income-other", "cat-other-income", null) ?: pool.firstOrNull { it.parentId == null }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean =
        keywords.any { text.contains(it) }
}
