package com.mochi.ledger.data

/** Additional defaults. IDs are stable so rules and existing bill references survive upgrades. */
internal object BuiltInCategoryCatalog {
    private data class Child(val key: String, val name: String, val icon: String, val aliases: List<String>)

    private data class Group(
        val id: String,
        val icon: String,
        val firstChildOrder: Int,
        val children: List<Child>,
        val entryType: String = "expense",
        val newParentName: String? = null,
        val newParentOrder: Int = 0,
    )

    private fun child(key: String, name: String, icon: String, vararg aliases: String) =
        Child(key, name, icon, aliases.toList())

    /**
     * 与默认基础分类同义的词库直接合并到规范 ID，避免双轨分裂：
     * 例如「奶茶」归入饮品，「高铁票/飞机票」归入高铁机票，「父母补贴」归入生活费。
     */
    private val canonicalAliasesByCategoryId: Map<String, List<String>> = mapOf(
        "cat-food-drink" to listOf("奶茶", "果茶", "鲜榨果汁"),
        "cat-food-snack" to listOf("面包房", "烘焙面包", "蛋糕店"),
        "cat-food-coffee" to listOf("现磨咖啡", "拿铁", "美式咖啡", "挂耳咖啡"),
        "cat-food-cooking" to listOf("买菜", "菜市场", "生鲜买菜"),
        "cat-transport-flight" to listOf("高铁票", "火车票", "铁路客票", "铁路12306", "飞机票", "航空机票", "航班机票"),
        "cat-transport-parking" to listOf("高速通行费", "电子不停车收费", "高速过路费", "停车收费", "停车场缴费", "临时停车费"),
        "cat-home-telecom" to listOf("宽带包年", "家庭宽带费", "宽带安装费", "话费充值", "手机话费", "流量包"),
        "cat-social-gift" to listOf("发红包", "节日红包", "生日红包"),
        "cat-health-insurance" to listOf("体检套餐", "健康体检", "医学筛查"),
        "cat-edu-exam" to listOf("资格考试报名", "考试报名费", "考证报名", "教材费", "学校教材", "专业教材"),
        "cat-sub-media" to listOf("音乐会员", "网易云音乐会员", "QQ音乐会员"),
        "cat-other-income-allowance" to listOf("家庭资助", "父母补贴", "家人资助"),
    )

    private val groups = listOf(
        Group("cat-food", "bowl", 10, listOf(
            child("delivery", "外卖", "scooter", "外卖配送", "外卖订单", "送餐费"),
            child("dineout", "餐厅堂食", "plate", "堂食", "到店餐饮", "餐厅用餐"),
            child("canteen", "食堂餐费", "bento", "校园食堂", "学生食堂", "职工食堂", "食堂餐费", "校园餐"),
            child("hotpot", "火锅烧烤", "hotpot", "火锅店", "烧烤店", "烤肉店", "麻辣烫"),
            child("prepared", "熟食预制菜", "cooking", "预制菜", "卤味熟食", "冷冻水饺"),
            child("dairy", "乳品饮品", "milk", "鲜牛奶", "常温牛奶", "酸奶饮品"),
        )),
        Group("cat-shop", "tote", 7, listOf(
            child("shoes", "鞋靴", "shoe", "运动鞋", "休闲鞋", "皮鞋", "雪地靴"),
            child("bags", "箱包配饰", "handbag", "双肩背包", "行李箱", "通勤包", "发饰"),
            child("jewelry", "首饰眼镜", "glasses", "配眼镜", "隐形眼镜", "银饰", "首饰店"),
            child("appliances", "家用电器", "plug", "洗衣机", "电饭煲", "洗碗机", "空气炸锅"),
            child("accessories", "数码配件", "plug", "充电线", "数据线", "手机壳", "移动电源"),
            child("cleaning", "清洁纸品", "spray", "洗衣液", "洗洁精", "厨房纸", "抽纸"),
            child("personal-care", "个人洗护", "spray", "洗发水", "沐浴露", "电动牙刷", "剃须刀"),
            child("pet-food", "宠物粮食", "paw", "猫粮", "狗粮", "宠物罐头", "宠物零食"),
            child("pet-care", "宠物医疗", "stethoscope", "宠物医院", "宠物疫苗", "宠物洗护", "宠物体检"),
            child("pet-supplies", "宠物用品", "paw", "猫砂", "宠物牵引绳", "猫抓板"),
        )),
        Group("cat-transport", "bus", 7, listOf(
            child("coach", "长途客车", "bus", "长途客车", "客运站", "大巴车票"),
            child("ferry", "轮渡船票", "ship", "轮渡", "客轮船票", "渡船票"),
            child("rental", "租车费用", "car", "汽车租赁费", "共享汽车租车", "租车订单"),
        )),
        Group("cat-home", "house", 7, listOf(
            child("property", "物业费用", "building", "物业费", "物业管理费", "小区物业"),
            child("gas", "燃气费用", "flame", "燃气费", "天然气缴费", "煤气费"),
            child("moving", "搬家服务", "truck", "搬家服务费", "搬家公司", "家具搬运"),
            child("renovation", "装修建材", "wrench", "装修施工", "装修建材", "墙面翻新", "家装工程"),
            child("home-textiles", "床品布艺", "bed", "四件套", "床上用品", "窗帘定制"),
        )),
        Group("cat-fun", "ticket", 6, listOf(
            child("attraction", "景点门票", "ticket", "景区门票", "博物馆门票", "主题乐园门票"),
            child("live-performance", "现场演出", "music", "演唱会门票", "音乐节门票", "话剧门票"),
            child("boardgame", "桌游密室", "dice", "桌游店", "密室逃脱", "剧本杀"),
            child("venue", "运动场馆", "dumbbell", "羽毛球馆", "球场预约", "游泳馆门票"),
            child("equipment", "运动装备", "dumbbell", "羽毛球拍", "健身器材", "钓鱼装备"),
            child("outdoor", "户外露营", "tent", "露营营地", "帐篷租赁", "户外徒步活动"),
            child("craft", "手作收藏", "palette", "手作工坊", "陶艺体验", "模型收藏"),
        )),
        Group("cat-sub", "subscription", 4, listOf(
            child("reading", "阅读会员", "book-open", "电子书会员", "阅读会员", "得到会员"),
            child("shopping-member", "购物会员", "store", "电商会员", "京东PLUS", "88VIP"),
            child("productivity", "办公订阅", "window", "办公软件订阅", "Office 365", "Microsoft 365"),
            child("security", "安全工具", "lock-shield", "密码管理器订阅", "杀毒软件订阅"),
            child("domain", "域名托管", "globe", "域名续费", "域名注册", "网站托管"),
        )),
        Group("cat-social", "red-envelope", 3, listOf(
            child("wedding", "婚礼随礼", "ring", "婚礼礼金", "婚礼份子钱", "婚宴随礼"),
            child("donation", "公益捐赠", "heart-hand", "公益捐款", "慈善捐助", "公益捐赠"),
            child("occasion", "节日探望", "gift", "探病礼品", "节日伴手礼", "上门探望礼"),
        )),
        Group("cat-health", "medical-kit", 3, listOf(
            child("dental", "口腔牙科", "tooth", "口腔门诊", "洁牙", "洗牙", "牙齿矫正"),
            child("vision", "眼科检查", "glasses", "眼科检查", "验光检查", "视力筛查"),
            child("hospital", "住院治疗", "building", "住院费用", "住院缴费", "手术费用"),
            child("mental", "心理咨询", "heart-pulse", "心理咨询", "心理治疗", "心理评估"),
            child("rehab", "康复理疗", "syringe", "康复训练", "物理治疗", "中医理疗"),
            child("vaccine", "疫苗接种", "syringe", "疫苗接种", "流感疫苗", "乙肝疫苗"),
            child("supplies", "医疗用品", "pill", "医用口罩", "血糖试纸", "血压计"),
        )),
        Group("cat-edu", "grad-cap", 3, listOf(
            child("online", "线上课程", "grad-cap", "网课学费", "在线课程", "课程包"),
            child("language", "语言学习", "globe", "语言培训", "英语口语课", "日语课程"),
            child("campus", "校园服务", "building", "校园洗浴", "校园服务费", "校园网费"),
        )),
        Group("cat-car", "car", 0, listOf(
            child("service", "车辆保养", "wrench", "汽车保养", "车辆保养", "更换机油"),
            child("repair", "车辆维修", "wrench", "汽车维修", "补胎换胎", "事故修车"),
            child("wash", "洗车美容", "car-wash", "洗车服务", "汽车美容", "精洗洗车"),
            child("insurance", "车辆保险", "lock-shield", "交强险", "车险保费", "车辆保险"),
            child("inspection", "车检年审", "car", "车辆年检", "机动车检测", "车检费用"),
        ), newParentName = "车辆养护", newParentOrder = 10),
        Group("cat-care", "baby", 0, listOf(
            child("baby", "母婴用品", "baby", "婴儿奶粉", "婴儿纸尿裤", "孕产用品"),
            child("childcare", "托育照护", "heart-hand", "幼儿托管", "托育服务", "托儿所费用"),
            child("eldercare", "长辈照护", "heart-hand", "老人护理", "陪诊服务", "养老护理费"),
            child("child-activity", "亲子活动", "ticket", "亲子活动报名", "儿童游乐场", "亲子乐园"),
        ), newParentName = "家庭照护", newParentOrder = 11),
        Group("cat-finance-cost", "percent-coin", 0, listOf(
            child("fee", "支付与提现手续费", "percent-coin", "提现手续费", "转账手续费", "提现服务费", "支付手续费"),
            child("interest", "借贷利息", "percent-coin", "贷款利息", "借款利息", "利息支出"),
            child("card", "银行卡费用", "card", "信用卡年费", "银行卡年费", "信用卡分期手续费"),
            child("personal-insurance", "个人商业保险", "lock-shield", "意外险保费", "寿险保费", "重疾险保费"),
            child("tax", "税费缴纳", "receipt", "个人所得税缴纳", "个人税费缴纳", "税款缴纳"),
        ), newParentName = "金融费用", newParentOrder = 12),
        Group("cat-salary", "banknote", 3, listOf(
            child("overtime", "加班收入", "banknote", "加班工资", "加班费到账"),
            child("commission", "绩效提成", "trophy", "绩效提成", "销售提成", "业绩佣金"),
            child("internship", "实习收入", "briefcase", "实习工资", "实习津贴"),
        ), entryType = "income"),
        Group("cat-other-income", "coin-sprout", 7, listOf(
            child("scholarship", "奖学助学金", "grad-cap", "奖学金", "助学金"),
            child("prize", "获奖收入", "trophy", "竞赛奖金", "比赛奖金", "获奖奖金"),
            child("reward", "平台奖励", "sparkles", "平台活动奖励", "推广奖励", "邀请奖励"),
        ), entryType = "income"),
        Group("cat-side-income", "store", 0, listOf(
            child("second-hand", "闲置出售", "tag", "闲置出售", "二手出售", "卖闲置"),
            child("freelance", "自由职业", "briefcase", "接单收入", "外包报酬", "自由职业收入"),
            child("royalties", "稿费版税", "pen", "稿费", "版税收入", "版权费收入"),
            child("business", "经营收入", "store", "店铺货款", "店铺营业款", "订单结算款"),
            child("rental", "租赁收入", "key", "房屋租金收入", "租金到账", "租赁回款"),
            child("content", "内容创作收入", "sparkles", "创作激励", "主播分成", "视频创作收益"),
        ), entryType = "income", newParentName = "经营与交易", newParentOrder = 2),
    )

    val aliasesByCategoryId: Map<String, List<String>> = buildMap {
        canonicalAliasesByCategoryId.forEach { (id, aliases) -> put(id, aliases) }
        groups.forEach { group ->
            group.children.forEach { child ->
                put("${group.id}-${child.key}", child.aliases)
            }
        }
    }

    val iconByCategoryId: Map<String, String> = buildMap {
        groups.forEach { group ->
            if (group.newParentName != null) {
                put(group.id, group.icon)
            }
            group.children.forEach { child ->
                put("${group.id}-${child.key}", child.icon)
            }
        }
    }

    fun additionalCategories(now: Long): List<CategoryEntity> = buildList {
        groups.forEach { group ->
            group.newParentName?.let { name ->
                add(CategoryEntity(group.id, null, group.entryType, name, group.icon, group.newParentOrder, createdAt = now))
            }
            group.children.forEachIndexed { index, child ->
                add(CategoryEntity(
                    id = "${group.id}-${child.key}",
                    parentId = group.id,
                    entryType = group.entryType,
                    name = child.name,
                    iconKey = child.icon,
                    sortOrder = group.firstChildOrder + index,
                    createdAt = now,
                ))
            }
        }
    }
}
