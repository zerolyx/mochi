package com.mochi.ledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.mochi.ledger.ui.glyph.arrowDown
import com.mochi.ledger.ui.glyph.arrowUp
import com.mochi.ledger.ui.glyph.baby
import com.mochi.ledger.ui.glyph.backspace
import com.mochi.ledger.ui.glyph.bank
import com.mochi.ledger.ui.glyph.banknote
import com.mochi.ledger.ui.glyph.bed
import com.mochi.ledger.ui.glyph.bento
import com.mochi.ledger.ui.glyph.bike
import com.mochi.ledger.ui.glyph.bolt
import com.mochi.ledger.ui.glyph.book
import com.mochi.ledger.ui.glyph.bottle
import com.mochi.ledger.ui.glyph.bowl
import com.mochi.ledger.ui.glyph.breakfast
import com.mochi.ledger.ui.glyph.briefcase
import com.mochi.ledger.ui.glyph.building
import com.mochi.ledger.ui.glyph.bus
import com.mochi.ledger.ui.glyph.cake
import com.mochi.ledger.ui.glyph.calendar
import com.mochi.ledger.ui.glyph.car
import com.mochi.ledger.ui.glyph.carWash
import com.mochi.ledger.ui.glyph.card
import com.mochi.ledger.ui.glyph.cash
import com.mochi.ledger.ui.glyph.check
import com.mochi.ledger.ui.glyph.chevronDown
import com.mochi.ledger.ui.glyph.chevronLeft
import com.mochi.ledger.ui.glyph.chevronRight
import com.mochi.ledger.ui.glyph.chevronUp
import com.mochi.ledger.ui.glyph.clink
import com.mochi.ledger.ui.glyph.close
import com.mochi.ledger.ui.glyph.cloud
import com.mochi.ledger.ui.glyph.coffee
import com.mochi.ledger.ui.glyph.coinSprout
import com.mochi.ledger.ui.glyph.cooking
import com.mochi.ledger.ui.glyph.copy
import com.mochi.ledger.ui.glyph.cpu
import com.mochi.ledger.ui.glyph.creditCard
import com.mochi.ledger.ui.glyph.dice
import com.mochi.ledger.ui.glyph.dinner
import com.mochi.ledger.ui.glyph.download
import com.mochi.ledger.ui.glyph.drink
import com.mochi.ledger.ui.glyph.dumbbell
import com.mochi.ledger.ui.glyph.eye
import com.mochi.ledger.ui.glyph.eyeOff
import com.mochi.ledger.ui.glyph.file
import com.mochi.ledger.ui.glyph.filter
import com.mochi.ledger.ui.glyph.fingerprint
import com.mochi.ledger.ui.glyph.flame
import com.mochi.ledger.ui.glyph.folder
import com.mochi.ledger.ui.glyph.fruit
import com.mochi.ledger.ui.glyph.fuel
import com.mochi.ledger.ui.glyph.gamepad
import com.mochi.ledger.ui.glyph.gift
import com.mochi.ledger.ui.glyph.glasses
import com.mochi.ledger.ui.glyph.globe
import com.mochi.ledger.ui.glyph.gradCap
import com.mochi.ledger.ui.glyph.handbag
import com.mochi.ledger.ui.glyph.heartHand
import com.mochi.ledger.ui.glyph.heartPulse
import com.mochi.ledger.ui.glyph.hotpot
import com.mochi.ledger.ui.glyph.house
import com.mochi.ledger.ui.glyph.image
import com.mochi.ledger.ui.glyph.investment
import com.mochi.ledger.ui.glyph.key
import com.mochi.ledger.ui.glyph.lamp
import com.mochi.ledger.ui.glyph.link
import com.mochi.ledger.ui.glyph.lipstick
import com.mochi.ledger.ui.glyph.lockShield
import com.mochi.ledger.ui.glyph.medicalKit
import com.mochi.ledger.ui.glyph.milk
import com.mochi.ledger.ui.glyph.moon
import com.mochi.ledger.ui.glyph.more
import com.mochi.ledger.ui.glyph.movie
import com.mochi.ledger.ui.glyph.music
import com.mochi.ledger.ui.glyph.navBill
import com.mochi.ledger.ui.glyph.navChart
import com.mochi.ledger.ui.glyph.navHome
import com.mochi.ledger.ui.glyph.navUser
import com.mochi.ledger.ui.glyph.note
import com.mochi.ledger.ui.glyph.noteEdit
import com.mochi.ledger.ui.glyph.palette
import com.mochi.ledger.ui.glyph.parking
import com.mochi.ledger.ui.glyph.paw
import com.mochi.ledger.ui.glyph.payable
import com.mochi.ledger.ui.glyph.pen
import com.mochi.ledger.ui.glyph.percentCoin
import com.mochi.ledger.ui.glyph.phone
import com.mochi.ledger.ui.glyph.pie
import com.mochi.ledger.ui.glyph.pill
import com.mochi.ledger.ui.glyph.planeJet
import com.mochi.ledger.ui.glyph.plate
import com.mochi.ledger.ui.glyph.playBox
import com.mochi.ledger.ui.glyph.plug
import com.mochi.ledger.ui.glyph.plus
import com.mochi.ledger.ui.glyph.receipt
import com.mochi.ledger.ui.glyph.receivable
import com.mochi.ledger.ui.glyph.redEnvelope
import com.mochi.ledger.ui.glyph.replay
import com.mochi.ledger.ui.glyph.ringIcon
import com.mochi.ledger.ui.glyph.savingsJar
import com.mochi.ledger.ui.glyph.scan
import com.mochi.ledger.ui.glyph.scissors
import com.mochi.ledger.ui.glyph.scooter
import com.mochi.ledger.ui.glyph.search
import com.mochi.ledger.ui.glyph.share
import com.mochi.ledger.ui.glyph.shieldPlus
import com.mochi.ledger.ui.glyph.ship
import com.mochi.ledger.ui.glyph.shirt
import com.mochi.ledger.ui.glyph.shoe
import com.mochi.ledger.ui.glyph.skewer
import com.mochi.ledger.ui.glyph.sort
import com.mochi.ledger.ui.glyph.sparkles
import com.mochi.ledger.ui.glyph.spray
import com.mochi.ledger.ui.glyph.stethoscope
import com.mochi.ledger.ui.glyph.store
import com.mochi.ledger.ui.glyph.subscription
import com.mochi.ledger.ui.glyph.suitcase
import com.mochi.ledger.ui.glyph.sun
import com.mochi.ledger.ui.glyph.swap
import com.mochi.ledger.ui.glyph.syringe
import com.mochi.ledger.ui.glyph.tag
import com.mochi.ledger.ui.glyph.taxi
import com.mochi.ledger.ui.glyph.tea
import com.mochi.ledger.ui.glyph.tent
import com.mochi.ledger.ui.glyph.ticket
import com.mochi.ledger.ui.glyph.tooth
import com.mochi.ledger.ui.glyph.tote
import com.mochi.ledger.ui.glyph.train
import com.mochi.ledger.ui.glyph.trash
import com.mochi.ledger.ui.glyph.trophy
import com.mochi.ledger.ui.glyph.truck
import com.mochi.ledger.ui.glyph.tune
import com.mochi.ledger.ui.glyph.upload
import com.mochi.ledger.ui.glyph.wallet
import com.mochi.ledger.ui.glyph.washer
import com.mochi.ledger.ui.glyph.wifi
import com.mochi.ledger.ui.glyph.window
import com.mochi.ledger.ui.glyph.wrench

/**
 * 糯记的图标笔触：24 单位网格、圆头墨线、两级线宽。
 *
 * 设计约束（改图标前先读）：
 * 1. 所有坐标都写在 24×24 的网格里，实际尺寸由 [unit] 缩放；不要写死 dp。
 * 2. 外轮廓统一 1.7 设计单位，内部细节 1.7 × 0.64。线宽随图标尺寸等比缩放，
 *    16dp 下不会糊成一团，24dp 下不会细成发丝。
 * 3. 主形尽量落在 3.2–20.8 的视觉安全区，保持光学居中；
 *    同一行里的图标重量要接近，不要一个实心一个细线。
 * 4. 分类图标优先用「真实物件」而不是抽象符号：碗筷、蒸笼、钥匙、药箱、
 *    红包、银行券。这是去掉 AI 味的关键，宁可少一笔也不要堆通用线性符号。
 */
@Composable
fun MochiGlyph(
    key: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidthDp: Float = 1.7f,
    contentDescription: String? = null,
) {
    val semanticsModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    Canvas(modifier = semanticsModifier) { drawMochiGlyph(key, tint, strokeWidthDp) }
}

/** 把图标画到任意 DrawScope 上：界面用 Canvas，测试里直接画进 Bitmap 验像素。 */
fun DrawScope.drawMochiGlyph(
    key: String?,
    tint: Color,
    strokeWidthDp: Float = 1.7f,
) {
    val side = size.minDimension
    if (side <= 0f) return
    val unit = side / 24f
    // 1dp 在画布上的像素数；把「设计单位」换算成真实像素，保证 16/24/48dp 的视觉重量一致。
    val dpPx = 1.dp.toPx()
    val strokePx = strokeWidthDp * dpPx * (side / (24f * dpPx))
    val g = GlyphScope(this, unit, strokePx, tint)
    val drawer = GLYPH_DRAWERS[canonicalMochiGlyphKey(key)] ?: GlyphScope::tag
    g.drawer()
}

private val GLYPH_DRAWERS: Map<String, GlyphScope.() -> Unit> = mapOf(
    // 分类：真实物件
    "bowl" to GlyphScope::bowl,
    "breakfast" to GlyphScope::breakfast,
    "bento" to GlyphScope::bento,
    "dinner" to GlyphScope::dinner,
    "drink" to GlyphScope::drink,
    "skewer" to GlyphScope::skewer,
    "tote" to GlyphScope::tote,
    "bottle" to GlyphScope::bottle,
    "shirt" to GlyphScope::shirt,
    "phone" to GlyphScope::phone,
    "bus" to GlyphScope::bus,
    "train" to GlyphScope::train,
    "taxi" to GlyphScope::taxi,
    "bike" to GlyphScope::bike,
    "house" to GlyphScope::house,
    "key" to GlyphScope::key,
    "bolt" to GlyphScope::bolt,
    "lamp" to GlyphScope::lamp,
    "ticket" to GlyphScope::ticket,
    "movie" to GlyphScope::movie,
    "gamepad-2" to GlyphScope::gamepad,
    "suitcase" to GlyphScope::suitcase,
    "subscription" to GlyphScope::subscription,
    "window" to GlyphScope::window,
    "cloud" to GlyphScope::cloud,
    "red-envelope" to GlyphScope::redEnvelope,
    "gift" to GlyphScope::gift,
    "clink" to GlyphScope::clink,
    "medical-kit" to GlyphScope::medicalKit,
    "pill" to GlyphScope::pill,
    "stethoscope" to GlyphScope::stethoscope,
    "banknote" to GlyphScope::banknote,
    "briefcase" to GlyphScope::briefcase,
    "coin-sprout" to GlyphScope::coinSprout,
    "percent-coin" to GlyphScope::percentCoin,
    "savings-jar" to GlyphScope::savingsJar,
    "coffee" to GlyphScope::coffee,
    "fruit" to GlyphScope::fruit,
    "cake" to GlyphScope::cake,
    "cooking" to GlyphScope::cooking,
    "tea" to GlyphScope::tea,
    "lipstick" to GlyphScope::lipstick,
    "paw" to GlyphScope::paw,
    "fuel" to GlyphScope::fuel,
    "plane-jet" to GlyphScope::planeJet,
    "parking" to GlyphScope::parking,
    "wifi" to GlyphScope::wifi,
    "wrench" to GlyphScope::wrench,
    "dumbbell" to GlyphScope::dumbbell,
    "music" to GlyphScope::music,
    "cpu" to GlyphScope::cpu,
    "play-box" to GlyphScope::playBox,
    "heart-hand" to GlyphScope::heartHand,
    "shield-plus" to GlyphScope::shieldPlus,
    "book-open" to GlyphScope::book,
    "heart-pulse" to GlyphScope::heartPulse,
    "scooter" to GlyphScope::scooter,
    "plate" to GlyphScope::plate,
    "hotpot" to GlyphScope::hotpot,
    "milk" to GlyphScope::milk,
    "shoe" to GlyphScope::shoe,
    "handbag" to GlyphScope::handbag,
    "glasses" to GlyphScope::glasses,
    "plug" to GlyphScope::plug,
    "spray" to GlyphScope::spray,
    "scissors" to GlyphScope::scissors,
    "car" to GlyphScope::car,
    "car-wash" to GlyphScope::carWash,
    "ship" to GlyphScope::ship,
    "washer" to GlyphScope::washer,
    "truck" to GlyphScope::truck,
    "flame" to GlyphScope::flame,
    "bed" to GlyphScope::bed,
    "building" to GlyphScope::building,
    "tent" to GlyphScope::tent,
    "dice" to GlyphScope::dice,
    "palette" to GlyphScope::palette,
    "ring" to GlyphScope::ringIcon,
    "tooth" to GlyphScope::tooth,
    "syringe" to GlyphScope::syringe,
    "grad-cap" to GlyphScope::gradCap,
    "baby" to GlyphScope::baby,
    "globe" to GlyphScope::globe,
    "lock-shield" to GlyphScope::lockShield,
    "store" to GlyphScope::store,
    "trophy" to GlyphScope::trophy,
    "sparkles" to GlyphScope::sparkles,
    "tag" to GlyphScope::tag,
    "folder" to GlyphScope::folder,
    "pie" to GlyphScope::pie,

    // 账户
    "wallet" to GlyphScope::wallet,
    "bank" to GlyphScope::bank,
    "card" to GlyphScope::card,
    "credit-card" to GlyphScope::creditCard,
    "cash" to GlyphScope::cash,
    "investment" to GlyphScope::investment,
    "receivable" to GlyphScope::receivable,
    "payable" to GlyphScope::payable,

    // 界面零件
    "nav-home" to GlyphScope::navHome,
    "nav-bill" to GlyphScope::navBill,
    "nav-chart" to GlyphScope::navChart,
    "nav-user" to GlyphScope::navUser,
    "plus" to GlyphScope::plus,
    "pen" to GlyphScope::pen,
    "scan" to GlyphScope::scan,
    "moon" to GlyphScope::moon,
    "sun" to GlyphScope::sun,
    "chevron-right" to GlyphScope::chevronRight,
    "chevron-left" to GlyphScope::chevronLeft,
    "chevron-down" to GlyphScope::chevronDown,
    "chevron-up" to GlyphScope::chevronUp,
    "more" to GlyphScope::more,
    "swap" to GlyphScope::swap,
    "calendar" to GlyphScope::calendar,
    "note" to GlyphScope::note,
    "note-edit" to GlyphScope::noteEdit,
    "link" to GlyphScope::link,
    "download" to GlyphScope::download,
    "upload" to GlyphScope::upload,
    "arrow-down" to GlyphScope::arrowDown,
    "arrow-up" to GlyphScope::arrowUp,
    "search" to GlyphScope::search,
    "filter" to GlyphScope::filter,
    "tune" to GlyphScope::tune,
    "check" to GlyphScope::check,
    "close" to GlyphScope::close,
    "copy" to GlyphScope::copy,
    "trash" to GlyphScope::trash,
    "replay" to GlyphScope::replay,
    "backspace" to GlyphScope::backspace,
    "file" to GlyphScope::file,
    "receipt" to GlyphScope::receipt,
    "eye" to GlyphScope::eye,
    "eye-off" to GlyphScope::eyeOff,
    "share" to GlyphScope::share,
    "image" to GlyphScope::image,
    "sort" to GlyphScope::sort,
    "fingerprint" to GlyphScope::fingerprint,
)

private val CANONICAL_GLYPH_ALIASES: Map<String, String> = mapOf(
    "utensils" to "bowl",
    "lunch" to "bento",
    "shopping-bag" to "tote",
    "plane" to "suitcase",
    "travel" to "suitcase",
    "subway" to "train",
    "metro" to "train",
    "piggy-bank" to "coin-sprout",
    "trending-up" to "investment",
    "edit" to "pen",
    "description" to "file",
    "receipt-long" to "receipt",
    "payment" to "banknote",
    "accounts" to "wallet",
)

/**
 * 把历史 key / 语义别名收敛到当前字形。
 * 数据层仍可能存着旧 Lucide 名（utensils / shopping-bag / plane…），这里做一次兼容，
 * 以后新增分类只改这里和 [com.mochi.ledger.ui.components.categoryGlyphKey]。
 */
fun canonicalMochiGlyphKey(key: String?): String = when {
    key.isNullOrEmpty() -> "tag"
    else -> CANONICAL_GLYPH_ALIASES[key] ?: key
}

internal class GlyphScope(
    val d: DrawScope,
    val unit: Float,
    val strokePx: Float,
    val tint: Color,
) {
    val detailPx: Float = strokePx * 0.64f

    fun p(x: Float, y: Float) = Offset(x * unit, y * unit)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = strokePx) {
        d.drawLine(tint, p(x1, y1), p(x2, y2), width, StrokeCap.Round)
    }

    fun path(width: Float = strokePx, block: Path.() -> Unit) {
        val path = Path().apply { block() }
        path.transform(Matrix().apply { scale(unit, unit) })
        d.drawPath(path, tint, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    fun fill(block: Path.() -> Unit) {
        val path = Path().apply { block() }
        path.transform(Matrix().apply { scale(unit, unit) })
        d.drawPath(path, tint)
    }

    fun dot(x: Float, y: Float, r: Float = 1.05f) {
        d.drawCircle(tint, r * unit, p(x, y))
    }

    fun ring(x: Float, y: Float, r: Float, width: Float = strokePx) {
        d.drawCircle(tint, r * unit, p(x, y), style = Stroke(width, cap = StrokeCap.Round))
    }

    fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, width: Float = strokePx) {
        d.drawArc(
            color = tint,
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = p(cx - r, cy - r),
            size = Size(2f * r * unit, 2f * r * unit),
            style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }

    fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float, width: Float = strokePx) {
        path(width) {
            addRoundRect(RoundRect(Rect(x, y, x + w, y + h), CornerRadius(r, r)))
        }
    }

    fun rotated(degrees: Float, block: GlyphScope.() -> Unit) {
        d.rotate(degrees, pivot = p(12f, 12f)) {
            this@GlyphScope.block()
        }
    }

}
