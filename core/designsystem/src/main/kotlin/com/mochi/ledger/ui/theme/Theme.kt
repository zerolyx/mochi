package com.mochi.ledger.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mochi.ledger.core.designsystem.R
import kotlin.math.abs

/**
 * 设计令牌沿用 V1.9/V2.2 原型：暖纸、松墨绿、柔珊瑚，数字/标题用中文衬线。
 * V3 新增的 canvas / pineSoft / sage / coralSoft / isDark 保留为别名，避免改调用点。
 */
@Immutable
data class MochiTones(
    val paper: Color,
    val canvas: Color,
    val card: Color,
    val ink: Color,
    val inkSoft: Color,
    val muted: Color,
    val pine: Color,
    val pineDeep: Color,
    val pineSoft: Color,
    val sage: Color,
    val moss: Color,
    val coral: Color,
    val coralSoft: Color,
    val line: Color,
    val soft: Color,
    val gold: Color,
    val blue: Color,
    val peach: Color,
    val lilac: Color,
    val fab: Color,
    val isDark: Boolean,
)

internal val LightTones = MochiTones(
    paper = Color(0xFFF6F4EE),
    canvas = Color(0xFFEEECE5),
    card = Color(0xFFFFFDF9),
    ink = Color(0xFF1F1E1C),
    inkSoft = Color(0xFF4A4742),
    muted = Color(0xFF767168),
    pine = Color(0xFF2B4C3F),
    pineDeep = Color(0xFF233F34),
    pineSoft = Color(0xFFE9ECE6),
    sage = Color(0xFF4A7359),
    moss = Color(0xFF4A7359),
    coral = Color(0xFFC96442),
    coralSoft = Color(0xFFF7E7DF),
    line = Color(0xFFE6E1D7),
    soft = Color(0xFFF0EDE5),
    gold = Color(0xFFC99D52),
    blue = Color(0xFF5D7FA3),
    peach = Color(0xFFF7E7DF),
    lilac = Color(0xFF8C7FA6),
    fab = Color(0xFF2B4C3F),
    isDark = false,
)

internal val DarkTones = MochiTones(
    paper = Color(0xFF1A1917),
    canvas = Color(0xFF131210),
    card = Color(0xFF242320),
    ink = Color(0xFFF2EFE9),
    inkSoft = Color(0xFFC9C4BC),
    muted = Color(0xFF979187),
    pine = Color(0xFFA5C2B2),
    pineDeep = Color(0xFFB7D1C1),
    pineSoft = Color(0xFF2E3832),
    sage = Color(0xFF93B8A0),
    moss = Color(0xFF93B8A0),
    coral = Color(0xFFDC7B5A),
    coralSoft = Color(0xFF3E2D27),
    line = Color(0xFF35332E),
    soft = Color(0xFF2C2A26),
    gold = Color(0xFFD9B26C),
    blue = Color(0xFF8FAFD1),
    peach = Color(0xFF3E2D27),
    lilac = Color(0xFFB2A6CC),
    fab = Color(0xFFA5C2B2),
    isDark = true,
)

/** 分类的低饱和莫兰迪双色令牌：图标前景色与柔和圆底色。 */
@Immutable
data class CategoryTone(
    val fg: Color,
    val bg: Color,
)

private data class CategoryTonePair(
    val light: CategoryTone,
    val dark: CategoryTone,
)

private val MorandiPalette: List<CategoryTonePair> = listOf(
    CategoryTonePair(CategoryTone(Color(0xFFC87A46), Color(0xFFFBF0E6)), CategoryTone(Color(0xFFE4A476), Color(0xFF372B22))), // food
    CategoryTonePair(CategoryTone(Color(0xFFB86B82), Color(0xFFF9ECF0)), CategoryTone(Color(0xFFDDA0B2), Color(0xFF36262C))), // shop
    CategoryTonePair(CategoryTone(Color(0xFF5378A4), Color(0xFFEBF1F8)), CategoryTone(Color(0xFF93B4DA), Color(0xFF222E3B))), // transport
    CategoryTonePair(CategoryTone(Color(0xFF946D4E), Color(0xFFF5EFE9)), CategoryTone(Color(0xFFC8A588), Color(0xFF322922))), // home
    CategoryTonePair(CategoryTone(Color(0xFF7D6DA6), Color(0xFFF1EEF8)), CategoryTone(Color(0xFFB4A6D6), Color(0xFF2B2738))), // fun
    CategoryTonePair(CategoryTone(Color(0xFF3D7A72), Color(0xFFE8F3F1)), CategoryTone(Color(0xFF7FBDB5), Color(0xFF1F3330))), // sub
    CategoryTonePair(CategoryTone(Color(0xFFC06052), Color(0xFFFAEDE9)), CategoryTone(Color(0xFFE39A8E), Color(0xFF382624))), // social
    CategoryTonePair(CategoryTone(Color(0xFF4D8063), Color(0xFFE9F4EE)), CategoryTone(Color(0xFF8BC2A2), Color(0xFF213329))), // health
    CategoryTonePair(CategoryTone(Color(0xFF2E6B56), Color(0xFFE6F2EC)), CategoryTone(Color(0xFF7DC2A7), Color(0xFF1E332B))), // salary
    CategoryTonePair(
        light = CategoryTone(Color(0xFFA6813B), Color(0xFFF7F2E4)),
        dark = CategoryTone(Color(0xFFD9BA78), Color(0xFF342E1F)),
    ), // other-income
)

private val NeutralCategoryTone = CategoryTonePair(
    light = CategoryTone(Color(0xFF66716A), Color(0xFFF0F3EB)),
    dark = CategoryTone(Color(0xFFADB8AC), Color(0xFF293830)),
)

private data class CategoryToneRule(
    val prefix: String,
    val icons: Set<String> = emptySet(),
    val pair: CategoryTonePair,
)

private val CategoryToneRules = listOf(
    CategoryToneRule(
        prefix = "cat-food",
        icons = setOf(
            "bowl", "breakfast", "bento", "drink", "skewer", "coffee", "utensils", "lunch",
            "dinner", "night", "fruit", "cake", "cooking", "tea", "scooter", "plate", "hotpot", "milk",
        ),
        pair = MorandiPalette[0],
    ),
    CategoryToneRule(
        prefix = "cat-shop",
        icons = setOf(
            "tote", "bottle", "phone", "shirt", "shopping-bag", "supplies", "digital", "clothes",
            "lipstick", "paw", "shoe", "handbag", "glasses", "plug", "spray", "scissors",
        ),
        pair = MorandiPalette[1],
    ),
    CategoryToneRule(
        prefix = "cat-transport",
        icons = setOf(
            "bus", "train", "taxi", "bike", "subway", "fuel", "plane-jet", "parking", "car", "car-wash", "ship",
        ),
        pair = MorandiPalette[2],
    ),
    CategoryToneRule(
        prefix = "cat-home",
        icons = setOf(
            "house", "key", "bolt", "lamp", "rent", "utility", "goods", "wifi",
            "wrench", "washer", "truck", "flame", "bed", "building",
        ),
        pair = MorandiPalette[3],
    ),
    CategoryToneRule(
        prefix = "cat-fun",
        icons = setOf(
            "ticket", "movie", "gamepad-2", "suitcase", "game", "travel",
            "plane", "dumbbell", "music", "tent", "dice", "palette",
        ),
        pair = MorandiPalette[4],
    ),
    CategoryToneRule(
        prefix = "cat-sub",
        icons = setOf("subscription", "window", "cloud", "software", "cpu", "play-box", "globe", "lock-shield", "store"),
        pair = MorandiPalette[5],
    ),
    CategoryToneRule(
        prefix = "cat-social",
        icons = setOf("red-envelope", "gift", "clink", "party", "heart-hand", "ring", "baby"),
        pair = MorandiPalette[6],
    ),
    CategoryToneRule(
        prefix = "cat-health",
        icons = setOf("medical-kit", "pill", "stethoscope", "medicine", "clinic", "shield-plus", "tooth", "syringe"),
        pair = MorandiPalette[7],
    ),
    CategoryToneRule(prefix = "cat-edu", icons = setOf("grad-cap", "book-open"), pair = MorandiPalette[2]),
    CategoryToneRule(prefix = "cat-car", pair = MorandiPalette[2]),
    CategoryToneRule(prefix = "cat-care", pair = MorandiPalette[6]),
    CategoryToneRule(prefix = "cat-finance-cost", pair = MorandiPalette[3]),
    CategoryToneRule(
        prefix = "cat-salary",
        icons = setOf("banknote", "briefcase", "work", "bonus"),
        pair = MorandiPalette[8],
    ),
    CategoryToneRule(prefix = "cat-side-income", pair = MorandiPalette[8]),
    CategoryToneRule(
        prefix = "cat-other-income",
        icons = setOf("coin-sprout", "percent-coin", "subsidy", "interest", "piggy-bank", "investment", "trophy", "sparkles"),
        pair = MorandiPalette[9],
    ),
    CategoryToneRule(prefix = "cat-other-expense", pair = NeutralCategoryTone),
)

private fun CategoryToneRule.matches(root: String?, iconKey: String?): Boolean {
    val rootMatched = root == prefix || root?.startsWith("$prefix-") == true
    val iconMatched = iconKey != null && iconKey in icons
    return rootMatched || iconMatched
}

fun categoryTone(
    categoryId: String?,
    parentId: String?,
    iconKey: String?,
    tones: MochiTones,
): CategoryTone {
    val root = parentId?.takeIf { it.isNotBlank() } ?: categoryId?.takeIf { it.isNotBlank() }
    val pair = CategoryToneRules.firstOrNull { it.matches(root, iconKey) }?.pair
        ?: if (root != null) MorandiPalette[abs(root.hashCode()) % MorandiPalette.size] else NeutralCategoryTone
    return if (tones.isDark) pair.dark else pair.light
}

val LocalTones = staticCompositionLocalOf { LightTones }

/** 随包携带 Noto Serif CJK SC 子集，仅保留用于品牌 Logo / 闪屏 / 年报标题。 */
object MochiFonts {
    val Serif: FontFamily = FontFamily(
        Font(R.font.mochi_serif, FontWeight.Normal, FontStyle.Normal),
    )
    val Sans: FontFamily = FontFamily.SansSerif
}

object MochiType {
    val Serif = MochiFonts.Serif
    val Sans = MochiFonts.Sans

    val display = TextStyle(
        fontFamily = Serif, fontSize = 34.sp, lineHeight = 40.sp,
        fontWeight = FontWeight.Medium, letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum",
    )
    val displaySmall = TextStyle(
        fontFamily = Serif, fontSize = 28.sp, lineHeight = 34.sp,
        fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
    )
    val title = TextStyle(
        fontFamily = Serif, fontSize = 23.sp, lineHeight = 29.sp,
        fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp,
    )
    val section = TextStyle(
        fontFamily = Sans, fontSize = 15.5.sp, lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp,
    )
    val sectionTitle = section
    val eyebrow = TextStyle(
        fontFamily = Sans, fontSize = 11.sp, lineHeight = 15.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp,
    )
    val label = TextStyle(
        fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp,
    )
    val body = TextStyle(
        fontFamily = Sans, fontSize = 14.5.sp, lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    )
    val small = TextStyle(
        fontFamily = Sans, fontSize = 12.sp, lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    )
    val note = TextStyle(
        fontFamily = Sans, fontSize = 12.sp, lineHeight = 17.sp,
        fontStyle = FontStyle.Normal,
    )
    val money = TextStyle(
        fontFamily = Serif, fontSize = 36.sp, lineHeight = 42.sp,
        fontWeight = FontWeight.Medium, letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum",
    )
    fun moneyAt(size: TextUnit): TextStyle = money.copy(
        fontSize = size,
        lineHeight = size * 1.15f,
        letterSpacing = (-0.024f * size.value).sp,
    )
    val heroMoney = TextStyle(
        fontFamily = Serif, fontSize = 38.sp, lineHeight = 44.sp,
        fontWeight = FontWeight.Medium, letterSpacing = (-0.9).sp,
        fontFeatureSettings = "tnum",
    )
    val heroSymbol = TextStyle(
        fontFamily = Sans, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium,
    )
    val subMoney = TextStyle(
        fontFamily = Sans, fontSize = 15.sp, lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    )
    val moneySymbol = TextStyle(
        fontFamily = Sans, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )
    val moneySm = TextStyle(
        fontFamily = Sans, fontSize = 15.sp, lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp,
        fontFeatureSettings = "tnum",
    )
    val total = TextStyle(
        fontFamily = Sans, fontSize = 28.sp, lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum",
    )
}

@Composable
fun MochiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val tones = if (darkTheme) DarkTones else LightTones
    val motionOn = com.mochi.ledger.ui.animationsEnabled()
    CompositionLocalProvider(
        LocalTones provides tones,
        com.mochi.ledger.ui.LocalMochiAnimations provides motionOn,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) {
                darkColorScheme(
                    primary = tones.pine, onPrimary = tones.paper,
                    primaryContainer = tones.pineSoft, onPrimaryContainer = tones.pineDeep,
                    secondary = tones.coral, onSecondary = tones.paper,
                    secondaryContainer = tones.peach, onSecondaryContainer = tones.ink,
                    tertiary = tones.sage, onTertiary = tones.paper,
                    background = tones.paper, onBackground = tones.ink,
                    surface = tones.card, onSurface = tones.ink,
                    surfaceVariant = tones.soft, onSurfaceVariant = tones.muted,
                    outline = tones.line, outlineVariant = tones.line,
                    error = Color(0xFFFFB4AB), onError = tones.paper,
                )
            } else {
                lightColorScheme(
                    primary = tones.pine, onPrimary = tones.paper,
                    primaryContainer = tones.pineSoft, onPrimaryContainer = tones.pineDeep,
                    secondary = tones.coral, onSecondary = tones.paper,
                    secondaryContainer = tones.peach, onSecondaryContainer = tones.ink,
                    tertiary = tones.sage, onTertiary = tones.paper,
                    background = tones.paper, onBackground = tones.ink,
                    surface = tones.card, onSurface = tones.ink,
                    surfaceVariant = tones.soft, onSurfaceVariant = tones.muted,
                    outline = tones.line, outlineVariant = tones.line,
                    error = Color(0xFFB4553F), onError = tones.paper,
                )
            },
            typography = MaterialTheme.typography.copy(
                bodyLarge = MochiType.body,
                bodyMedium = MochiType.small,
                titleLarge = MochiType.title,
                titleMedium = MochiType.section,
                labelLarge = MochiType.small,
            ),
            content = content,
        )
    }
}
