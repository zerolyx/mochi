package com.mochi.ledger.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mochi.ledger.data.AccountType
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.theme.LocalTones

private val CATEGORY_GLYPH_MAP: Map<String, String> = mapOf(
    // 一级分类
    "food" to "bowl",
    "shop" to "tote",
    "transport" to "bus",
    "home" to "house",
    "fun" to "ticket",
    "sub" to "subscription",
    "social" to "red-envelope",
    "health" to "medical-kit",
    "salary" to "banknote",
    "income" to "coin-sprout",
    "other" to "tag",

    // 二级分类
    "dessert" to "cake",
    "lunch" to "bento",
    "utensils" to "bowl",
    "night" to "skewer",
    "supplies" to "bottle",
    "beauty" to "lipstick",
    "pet" to "paw",
    "shopping-bag" to "tote",
    "digital" to "phone",
    "card" to "phone",
    "clothes" to "shirt",
    "subway" to "train",
    "gas" to "fuel",
    "flight" to "plane-jet",
    "rent" to "key",
    "utility" to "bolt",
    "telecom" to "wifi",
    "repair" to "wrench",
    "goods" to "lamp",
    "game" to "gamepad-2",
    "travel" to "suitcase",
    "plane" to "suitcase",
    "sport" to "dumbbell",
    "software" to "window",
    "ai" to "cpu",
    "media" to "play-box",
    "party" to "clink",
    "family" to "heart-hand",
    "medicine" to "pill",
    "clinic" to "stethoscope",
    "insurance" to "shield-plus",
    "work" to "briefcase",
    "bonus" to "gift",
    "subsidy" to "coin-sprout",
    "piggy-bank" to "coin-sprout",
    "interest" to "percent-coin",
    "invest" to "investment",
)

fun categoryGlyphKey(key: String?): String = when {
    key == null -> "tag"
    CATEGORY_GLYPH_MAP.containsKey(key) -> CATEGORY_GLYPH_MAP.getValue(key)
    MochiGlyphKeySet.contains(key) -> key
    else -> "tag"
}

/** 兼容旧调用点：账户 subtype 转成同族账户字形。 */
fun accountGlyphKey(type: String, subtype: String): String = when {
    subtype == AccountType.CREDIT -> "credit-card"
    subtype == AccountType.BANK -> "bank"
    subtype == AccountType.CASH -> "cash"
    subtype == AccountType.WALLET -> "wallet"
    subtype == AccountType.INVESTMENT -> "investment"
    subtype == AccountType.RECEIVABLE -> "receivable"
    subtype == AccountType.PAYABLE -> "payable"
    type == AccountType.LIABILITY -> "credit-card"
    else -> "wallet"
}

private val MochiGlyphKeySet = setOf(
    "bowl", "breakfast", "bento", "dinner", "drink", "skewer", "coffee", "fruit", "cake", "cooking", "tea",
    "scooter", "plate", "hotpot", "milk",
    "tote", "bottle", "shirt", "phone", "lipstick", "paw", "shoe", "handbag", "glasses", "plug", "spray", "scissors",
    "bus", "train", "taxi", "bike", "fuel", "plane-jet", "parking", "car", "car-wash", "ship",
    "house", "key", "bolt", "lamp", "wifi", "wrench", "washer", "truck", "flame", "bed", "building",
    "ticket", "movie", "gamepad-2", "suitcase", "dumbbell", "music", "tent", "dice", "palette",
    "subscription", "window", "cloud", "cpu", "play-box", "globe", "lock-shield", "store",
    "red-envelope", "gift", "clink", "heart-hand", "ring", "baby",
    "medical-kit", "pill", "stethoscope", "shield-plus", "tooth", "syringe",
    "banknote", "briefcase", "coin-sprout", "percent-coin", "savings-jar", "book-open", "grad-cap", "trophy", "sparkles",
    "heart-pulse", "tag", "folder", "pie", "wallet", "bank", "card", "credit-card", "cash",
    "investment", "receivable", "payable", "nav-home", "nav-bill", "nav-chart",
    "nav-user", "plus", "pen", "scan", "moon", "sun", "chevron-right",
    "chevron-left", "chevron-down", "chevron-up", "more", "swap", "calendar", "note",
    "note-edit", "link", "download", "upload", "arrow-down", "arrow-up",
    "search", "filter", "tune", "check", "close", "copy", "trash", "replay",
    "backspace", "file", "receipt",
)

@Composable
fun CategoryGlyph(
    key: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidthDp: Float = 1.7f,
    contentDescription: String? = null,
) {
    val accessible = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    MochiGlyph(
        key = categoryGlyphKey(key),
        tint = tint,
        modifier = accessible,
        strokeWidthDp = strokeWidthDp,
    )
}

@Composable
fun AccountGlyph(
    type: String,
    subtype: String,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidthDp: Float = 1.7f,
) {
    MochiGlyph(
        key = accountGlyphKey(type, subtype),
        tint = tint,
        modifier = modifier,
        strokeWidthDp = strokeWidthDp,
    )
}

/** 账户定制徽章：按真实品牌/金融账户语义绘制柔和圆角双色微标，适配亮暗主题。 */
@Suppress("UnusedParameter")
@Composable
fun AccountBrandIcon(
    name: String,
    type: String,
    subtype: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val dark = tones.isDark
    val spec = resolveAccountBadgeSpec(name, type, subtype, dark)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 28))
            .background(spec.bg),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawAccountBadgeArt(spec)
        }
    }
}

private enum class AccountBadgeKind {
    WECHAT,
    ALIPAY,
    UNIONPAY,
    CASH,
    BANK,
    INVESTMENT,
    CREDIT_BLACK,
    HUABEI,
    BAITIAO,
    WALLET,
    PAYABLE,
    RECEIVABLE,
}

private data class AccountBadgeSpec(
    val kind: AccountBadgeKind,
    val bg: Color,
    val fg: Color,
    val accent: Color,
)

private data class AccountBadgePalette(
    val kind: AccountBadgeKind,
    val lightBg: Long,
    val darkBg: Long,
    val lightFg: Long,
    val darkFg: Long,
    val lightAccent: Long = 0xFFFFFFFF,
    val darkAccent: Long = 0xFFFFFFFF,
) {
    fun resolve(dark: Boolean): AccountBadgeSpec = AccountBadgeSpec(
        kind = kind,
        bg = Color(if (dark) darkBg else lightBg),
        fg = Color(if (dark) darkFg else lightFg),
        accent = Color(if (dark) darkAccent else lightAccent),
    )
}

private val BRAND_BADGE_RULES: List<Pair<List<String>, AccountBadgePalette>> = listOf(
    listOf("微信") to AccountBadgePalette(
        kind = AccountBadgeKind.WECHAT,
        lightBg = 0xFFE7F6EC, darkBg = 0xFF1D3326,
        lightFg = 0xFF07B155, darkFg = 0xFF42CA80,
        lightAccent = 0xFFFFFFFF, darkAccent = 0xFF1D3326,
    ),
    listOf("支付宝") to AccountBadgePalette(
        kind = AccountBadgeKind.ALIPAY,
        lightBg = 0xFFE8F2FE, darkBg = 0xFF1B2B3E,
        lightFg = 0xFF1677FF, darkFg = 0xFF5EA0FF,
    ),
    listOf("云闪付", "银联") to AccountBadgePalette(
        kind = AccountBadgeKind.UNIONPAY,
        lightBg = 0xFFFAEDE8, darkBg = 0xFF332320,
        lightFg = 0xFFC95A42, darkFg = 0xFFDF7E66,
        lightAccent = 0xFF2B6F79, darkAccent = 0xFF6CA5AD,
    ),
    listOf("花呗") to AccountBadgePalette(
        kind = AccountBadgeKind.HUABEI,
        lightBg = 0xFFE9F2FE, darkBg = 0xFF1C2C3F,
        lightFg = 0xFF1677FF, darkFg = 0xFF63A4FF,
        lightAccent = 0xFF69ADFF, darkAccent = 0xFF9AC4FF,
    ),
    listOf("白条") to AccountBadgePalette(
        kind = AccountBadgeKind.BAITIAO,
        lightBg = 0xFFFCECE8, darkBg = 0xFF362321,
        lightFg = 0xFFD6513C, darkFg = 0xFFE58671,
    ),
)

private val CREDIT_BLACK_PALETTE = AccountBadgePalette(
    kind = AccountBadgeKind.CREDIT_BLACK,
    lightBg = 0xFF262420, darkBg = 0xFF3A3731,
    lightFg = 0xFFE2BD74, darkFg = 0xFFE2BD74,
    lightAccent = 0xFFF4E6C3, darkAccent = 0xFFF4E6C3,
)

private val PAYABLE_PALETTE = AccountBadgePalette(
    kind = AccountBadgeKind.PAYABLE,
    lightBg = 0xFFF9EAE4, darkBg = 0xFF382722,
    lightFg = 0xFFC96442, darkFg = 0xFFE18E74,
)

private val CASH_PALETTE = AccountBadgePalette(
    kind = AccountBadgeKind.CASH,
    lightBg = 0xFFFBF0E1, darkBg = 0xFF33291E,
    lightFg = 0xFFC27232, darkFg = 0xFFE2A769,
    lightAccent = 0xFFE7B67D, darkAccent = 0xFFF3CFA0,
)

private val INVESTMENT_PALETTE = AccountBadgePalette(
    kind = AccountBadgeKind.INVESTMENT,
    lightBg = 0xFFF3EFE0, darkBg = 0xFF2D2A1F,
    lightFg = 0xFF9A772A, darkFg = 0xFFD8B86A,
    lightAccent = 0xFF4A7359, darkAccent = 0xFF93B8A0,
)

private val RECEIVABLE_PALETTE = AccountBadgePalette(
    kind = AccountBadgeKind.RECEIVABLE,
    lightBg = 0xFFEAF3EC, darkBg = 0xFF223027,
    lightFg = 0xFF4A7359, darkFg = 0xFF8CC29E,
)

private val WALLET_PALETTE = AccountBadgePalette(
    kind = AccountBadgeKind.WALLET,
    lightBg = 0xFFE9ECE6, darkBg = 0xFF282E2B,
    lightFg = 0xFF2B4C3F, darkFg = 0xFFA5C2B2,
)

private fun resolveAccountBadgeSpec(
    name: String,
    type: String,
    subtype: String,
    dark: Boolean,
): AccountBadgeSpec = brandBadgeSpec(name, dark) ?: subtypeBadgeSpec(type, subtype, name, dark)

private fun brandBadgeSpec(name: String, dark: Boolean): AccountBadgeSpec? =
    BRAND_BADGE_RULES.firstOrNull { (keys, _) -> keys.any(name::contains) }?.second?.resolve(dark)

private fun subtypeBadgeSpec(
    type: String,
    subtype: String,
    name: String,
    dark: Boolean,
): AccountBadgeSpec {
    if (subtype == AccountType.BANK) return bankBadgeSpec(name, dark)
    val palette = when {
        subtype == AccountType.CREDIT || (type == AccountType.LIABILITY && subtype != AccountType.PAYABLE) -> CREDIT_BLACK_PALETTE
        subtype == AccountType.PAYABLE || type == AccountType.LIABILITY -> PAYABLE_PALETTE
        subtype == AccountType.CASH || name.contains("现金") -> CASH_PALETTE
        subtype == AccountType.INVESTMENT || isInvestmentName(name) -> INVESTMENT_PALETTE
        subtype == AccountType.RECEIVABLE -> RECEIVABLE_PALETTE
        else -> WALLET_PALETTE
    }
    return palette.resolve(dark)
}

private fun isInvestmentName(name: String): Boolean =
    name.contains("理财") || name.contains("基金") || name.contains("股票")

private val BANK_COLORS = listOf(
    "招" to (Color(0xFFD1544D) to Color(0xFFFCECEB)),
    "工" to (Color(0xFFC94A4A) to Color(0xFFFCEBEB)),
    "建" to (Color(0xFF2B67B2) to Color(0xFFEBF2FB)),
    "农" to (Color(0xFF2C8A6D) to Color(0xFFE9F5F0)),
    "中" to (Color(0xFFA94D47) to Color(0xFFF8ECEB)),
)

private fun bankBadgeSpec(name: String, dark: Boolean): AccountBadgeSpec {
    val bankColors = BANK_COLORS.firstOrNull { (key, _) -> name.contains(key) }?.second
        ?: (Color(0xFF4A6B8C) to Color(0xFFECF1F7))
    return AccountBadgeSpec(
        kind = AccountBadgeKind.BANK,
        bg = if (dark) Color(0xFF232C36) else bankColors.second,
        fg = if (dark) bankColors.first.copy(alpha = 0.9f) else bankColors.first,
        accent = Color(0xFFE4BF76),
    )
}

private fun DrawScope.drawAccountBadgeArt(spec: AccountBadgeSpec) {
    val u = size.minDimension / 24f
    when (spec.kind) {
        AccountBadgeKind.WECHAT -> drawWechatBadge(spec, u)
        AccountBadgeKind.ALIPAY -> drawAlipayBadge(spec, u)
        AccountBadgeKind.UNIONPAY -> drawUnionPayBadge(spec, u)
        AccountBadgeKind.BANK -> drawBankBadge(spec, u)
        AccountBadgeKind.CASH -> drawCashBadge(spec, u)
        AccountBadgeKind.INVESTMENT -> drawInvestmentBadge(spec, u)
        AccountBadgeKind.CREDIT_BLACK -> drawCreditBlackBadge(spec, u)
        AccountBadgeKind.HUABEI -> drawHuabeiBadge(spec, u)
        AccountBadgeKind.BAITIAO -> drawBaitiaoBadge(spec, u)
        AccountBadgeKind.WALLET, AccountBadgeKind.PAYABLE, AccountBadgeKind.RECEIVABLE -> drawWalletBadge(spec, u)
    }
}

private fun DrawScope.drawWechatBadge(spec: AccountBadgeSpec, u: Float) {
    // 实心双气泡：主气泡 + 前景子气泡 + 内眼点
    val main = Path().apply {
        addOval(Rect(3.6f * u, 4.8f * u, 16.0f * u, 15.2f * u))
        moveTo(5.8f * u, 13.8f * u)
        lineTo(4.7f * u, 16.8f * u)
        lineTo(8.1f * u, 14.9f * u)
        close()
    }
    drawPath(main, spec.fg)
    val subBg = Path().apply { addOval(Rect(9.2f * u, 9.0f * u, 20.6f * u, 18.8f * u)) }
    drawPath(subBg, spec.bg)
    val sub = Path().apply {
        addOval(Rect(9.8f * u, 9.6f * u, 20.4f * u, 18.5f * u))
        moveTo(18.6f * u, 17.2f * u)
        lineTo(19.6f * u, 19.6f * u)
        lineTo(16.6f * u, 18.1f * u)
        close()
    }
    drawPath(sub, spec.fg)
    drawCircle(spec.accent, 0.9f * u, Offset(13.2f * u, 13.5f * u))
    drawCircle(spec.accent, 0.9f * u, Offset(17.0f * u, 13.5f * u))
}

private fun DrawScope.drawAlipayBadge(spec: AccountBadgeSpec, u: Float) {
    drawRoundRect(
        color = spec.fg,
        topLeft = Offset(4.4f * u, 4.4f * u),
        size = Size(15.2f * u, 15.2f * u),
        cornerRadius = CornerRadius(4.2f * u, 4.2f * u),
    )
    val strokes = Path().apply {
        moveTo(7.4f * u, 8.6f * u); lineTo(16.6f * u, 8.6f * u)
        moveTo(12.0f * u, 6.2f * u); lineTo(12.0f * u, 11.4f * u)
        moveTo(8.0f * u, 11.4f * u); lineTo(16.0f * u, 11.4f * u)
        cubicTo(14.3f * u, 14.6f * u, 11.2f * u, 16.8f * u, 7.2f * u, 17.8f * u)
        moveTo(9.2f * u, 13.2f * u)
        cubicTo(11.8f * u, 15.4f * u, 14.4f * u, 17.0f * u, 17.2f * u, 17.9f * u)
    }
    drawPath(strokes, spec.accent, style = Stroke(1.65f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawUnionPayBadge(spec: AccountBadgeSpec, u: Float) {
    drawRoundRect(
        color = spec.fg,
        topLeft = Offset(4.2f * u, 6.4f * u),
        size = Size(15.6f * u, 11.2f * u),
        cornerRadius = CornerRadius(2.4f * u, 2.4f * u),
    )
    drawRoundRect(
        color = spec.accent,
        topLeft = Offset(10.0f * u, 6.4f * u),
        size = Size(9.8f * u, 11.2f * u),
        cornerRadius = CornerRadius(2.4f * u, 2.4f * u),
    )
    drawLine(Color.White, Offset(6.5f * u, 14.4f * u), Offset(17.5f * u, 14.4f * u), 1.3f * u, cap = StrokeCap.Round)
}

private fun DrawScope.drawBankBadge(spec: AccountBadgeSpec, u: Float) {
    drawRoundRect(
        color = spec.fg,
        topLeft = Offset(3.8f * u, 5.8f * u),
        size = Size(16.4f * u, 12.4f * u),
        cornerRadius = CornerRadius(2.6f * u, 2.6f * u),
    )
    // 银行卡金属芯片与细条纹
    drawRoundRect(
        color = spec.accent,
        topLeft = Offset(6.4f * u, 8.8f * u),
        size = Size(4.2f * u, 3.2f * u),
        cornerRadius = CornerRadius(0.9f * u, 0.9f * u),
    )
    drawLine(
        color = Color.White.copy(alpha = 0.78f),
        start = Offset(6.4f * u, 14.8f * u),
        end = Offset(17.2f * u, 14.8f * u),
        strokeWidth = 1.35f * u,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawCashBadge(spec: AccountBadgeSpec, u: Float) {
    drawRoundRect(
        color = spec.accent,
        topLeft = Offset(5.2f * u, 5.4f * u),
        size = Size(14.4f * u, 9.2f * u),
        cornerRadius = CornerRadius(2.0f * u, 2.0f * u),
    )
    drawRoundRect(
        color = spec.fg,
        topLeft = Offset(3.8f * u, 8.2f * u),
        size = Size(15.0f * u, 9.8f * u),
        cornerRadius = CornerRadius(2.2f * u, 2.2f * u),
    )
    drawCircle(Color.White, 2.4f * u, Offset(11.3f * u, 13.1f * u), style = Stroke(1.3f * u))
}

private fun DrawScope.drawInvestmentBadge(spec: AccountBadgeSpec, u: Float) {
    val axis = Path().apply { moveTo(5.2f * u, 18.2f * u); lineTo(18.8f * u, 18.2f * u) }
    drawPath(axis, spec.fg.copy(alpha = 0.45f), style = Stroke(1.4f * u, cap = StrokeCap.Round))
    val chart = Path().apply {
        moveTo(5.4f * u, 15.6f * u)
        lineTo(9.8f * u, 11.8f * u)
        lineTo(13.2f * u, 13.6f * u)
        lineTo(18.4f * u, 7.0f * u)
    }
    drawPath(chart, spec.fg, style = Stroke(2.1f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(spec.accent, 2.0f * u, Offset(18.4f * u, 7.0f * u))
}

private fun DrawScope.drawCreditBlackBadge(spec: AccountBadgeSpec, u: Float) {
    // 卡片底已为深炭黑，画暖金 EMV 芯片、磁条细线与 NFC 波纹
    drawRoundRect(
        color = spec.fg,
        topLeft = Offset(4.8f * u, 6.2f * u),
        size = Size(5.6f * u, 4.4f * u),
        cornerRadius = CornerRadius(1.2f * u, 1.2f * u),
    )
    drawLine(spec.bg, Offset(6.8f * u, 6.4f * u), Offset(6.8f * u, 10.4f * u), 0.9f * u)
    drawLine(spec.fg.copy(alpha = 0.65f), Offset(4.8f * u, 15.8f * u), Offset(18.6f * u, 15.8f * u), 1.4f * u, cap = StrokeCap.Round)
    drawArc(
        color = spec.accent.copy(alpha = 0.85f),
        startAngle = -48f,
        sweepAngle = 96f,
        useCenter = false,
        topLeft = Offset(13.6f * u, 6.2f * u),
        size = Size(5.2f * u, 5.2f * u),
        style = Stroke(1.35f * u, cap = StrokeCap.Round),
    )
    drawArc(
        color = spec.accent.copy(alpha = 0.55f),
        startAngle = -48f,
        sweepAngle = 96f,
        useCenter = false,
        topLeft = Offset(11.6f * u, 5.0f * u),
        size = Size(7.6f * u, 7.6f * u),
        style = Stroke(1.3f * u, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawHuabeiBadge(spec: AccountBadgeSpec, u: Float) {
    drawArc(
        color = spec.fg,
        startAngle = 155f,
        sweepAngle = 230f,
        useCenter = false,
        topLeft = Offset(5.2f * u, 5.4f * u),
        size = Size(13.6f * u, 13.6f * u),
        style = Stroke(2.2f * u, cap = StrokeCap.Round),
    )
    drawCircle(spec.fg, 2.0f * u, Offset(12.0f * u, 12.2f * u))
}

private fun DrawScope.drawBaitiaoBadge(spec: AccountBadgeSpec, u: Float) {
    drawRoundRect(
        color = spec.fg,
        topLeft = Offset(4.0f * u, 6.2f * u),
        size = Size(16.0f * u, 11.6f * u),
        cornerRadius = CornerRadius(2.4f * u, 2.4f * u),
    )
    drawLine(spec.accent, Offset(7.2f * u, 10.2f * u), Offset(16.8f * u, 10.2f * u), 1.5f * u, cap = StrokeCap.Round)
    drawLine(spec.accent, Offset(7.2f * u, 14.0f * u), Offset(13.2f * u, 14.0f * u), 1.5f * u, cap = StrokeCap.Round)
}

private fun DrawScope.drawWalletBadge(spec: AccountBadgeSpec, u: Float) {
    val body = Path().apply {
        addRoundRect(RoundRect(Rect(4.4f * u, 6.2f * u, 19.6f * u, 17.8f * u), CornerRadius(2.8f * u)))
    }
    drawPath(body, spec.fg)
    drawCircle(spec.bg, 1.5f * u, Offset(15.6f * u, 12.0f * u))
}
