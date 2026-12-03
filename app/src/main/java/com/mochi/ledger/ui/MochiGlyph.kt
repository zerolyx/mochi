package com.mochi.ledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
) {
    Canvas(modifier = modifier) { drawMochiGlyph(key, tint, strokeWidthDp) }
}

/** 把图标画到任意 DrawScope 上：界面用 Canvas，测试里直接画进 Bitmap 验像素。 */
internal fun DrawScope.drawMochiGlyph(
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
    when (canonicalMochiGlyphKey(key)) {
        // 分类：真实物件
        "bowl" -> g.bowl()
        "breakfast" -> g.breakfast()
        "bento" -> g.bento()
        "dinner" -> g.dinner()
        "drink" -> g.drink()
        "skewer" -> g.skewer()
        "tote" -> g.tote()
        "bottle" -> g.bottle()
        "shirt" -> g.shirt()
        "phone" -> g.phone()
        "bus" -> g.bus()
        "train" -> g.train()
        "taxi" -> g.taxi()
        "bike" -> g.bike()
        "house" -> g.house()
        "key" -> g.key()
        "bolt" -> g.bolt()
        "lamp" -> g.lamp()
        "ticket" -> g.ticket()
        "movie" -> g.movie()
        "gamepad-2" -> g.gamepad()
        "suitcase" -> g.suitcase()
        "subscription" -> g.subscription()
        "window" -> g.window()
        "cloud" -> g.cloud()
        "red-envelope" -> g.redEnvelope()
        "gift" -> g.gift()
        "clink" -> g.clink()
        "medical-kit" -> g.medicalKit()
        "pill" -> g.pill()
        "stethoscope" -> g.stethoscope()
        "banknote" -> g.banknote()
        "briefcase" -> g.briefcase()
        "coin-sprout" -> g.coinSprout()
        "percent-coin" -> g.percentCoin()
        "savings-jar" -> g.savingsJar()
        "coffee" -> g.coffee()
        "fruit" -> g.fruit()
        "cake" -> g.cake()
        "cooking" -> g.cooking()
        "tea" -> g.tea()
        "lipstick" -> g.lipstick()
        "paw" -> g.paw()
        "fuel" -> g.fuel()
        "plane-jet" -> g.planeJet()
        "parking" -> g.parking()
        "wifi" -> g.wifi()
        "wrench" -> g.wrench()
        "dumbbell" -> g.dumbbell()
        "music" -> g.music()
        "cpu" -> g.cpu()
        "play-box" -> g.playBox()
        "heart-hand" -> g.heartHand()
        "shield-plus" -> g.shieldPlus()
        "book-open" -> g.book()
        "heart-pulse" -> g.heartPulse()
        "scooter" -> g.scooter()
        "plate" -> g.plate()
        "hotpot" -> g.hotpot()
        "milk" -> g.milk()
        "shoe" -> g.shoe()
        "handbag" -> g.handbag()
        "glasses" -> g.glasses()
        "plug" -> g.plug()
        "spray" -> g.spray()
        "scissors" -> g.scissors()
        "car" -> g.car()
        "car-wash" -> g.carWash()
        "ship" -> g.ship()
        "washer" -> g.washer()
        "truck" -> g.truck()
        "flame" -> g.flame()
        "bed" -> g.bed()
        "building" -> g.building()
        "tent" -> g.tent()
        "dice" -> g.dice()
        "palette" -> g.palette()
        "ring" -> g.ringIcon()
        "tooth" -> g.tooth()
        "syringe" -> g.syringe()
        "grad-cap" -> g.gradCap()
        "baby" -> g.baby()
        "globe" -> g.globe()
        "lock-shield" -> g.lockShield()
        "store" -> g.store()
        "trophy" -> g.trophy()
        "sparkles" -> g.sparkles()
        "tag" -> g.tag()
        "folder" -> g.folder()
        "pie" -> g.pie()

        // 账户
        "wallet" -> g.wallet()
        "bank" -> g.bank()
        "card" -> g.card()
        "credit-card" -> g.creditCard()
        "cash" -> g.cash()
        "investment" -> g.investment()
        "receivable" -> g.receivable()
        "payable" -> g.payable()

        // 界面零件
        "nav-home" -> g.navHome()
        "nav-bill" -> g.navBill()
        "nav-chart" -> g.navChart()
        "nav-user" -> g.navUser()
        "plus" -> g.plus()
        "pen" -> g.pen()
        "scan" -> g.scan()
        "moon" -> g.moon()
        "sun" -> g.sun()
        "chevron-right" -> g.chevronRight()
        "chevron-left" -> g.chevronLeft()
        "chevron-down" -> g.chevronDown()
        "chevron-up" -> g.chevronUp()
        "more" -> g.more()
        "swap" -> g.swap()
        "calendar" -> g.calendar()
        "note" -> g.note()
        "note-edit" -> g.noteEdit()
        "link" -> g.link()
        "download" -> g.download()
        "upload" -> g.upload()
        "arrow-down" -> g.arrowDown()
        "arrow-up" -> g.arrowUp()
        "search" -> g.search()
        "filter" -> g.filter()
        "tune" -> g.tune()
        "check" -> g.check()
        "close" -> g.close()
        "copy" -> g.copy()
        "trash" -> g.trash()
        "replay" -> g.replay()
        "backspace" -> g.backspace()
        "file" -> g.file()
        "receipt" -> g.receipt()
        "eye" -> g.eye()
        "eye-off" -> g.eyeOff()
        "share" -> g.share()
        "image" -> g.image()
        "sort" -> g.sort()
        "fingerprint" -> g.fingerprint()
        else -> g.tag()
    }
}

/**
 * 把历史 key / 语义别名收敛到当前字形。
 * 数据层仍可能存着旧 Lucide 名（utensils / shopping-bag / plane…），这里做一次兼容，
 * 以后新增分类只改这里和 [com.mochi.ledger.ui.components.categoryGlyphKey]。
 */
fun canonicalMochiGlyphKey(key: String?): String = when (key) {
    null, "" -> "tag"
    "utensils" -> "bowl"
    "lunch" -> "bento"
    "shopping-bag" -> "tote"
    "plane", "travel" -> "suitcase"
    "subway", "metro" -> "train"
    "piggy-bank" -> "coin-sprout"
    "trending-up" -> "investment"
    "edit" -> "pen"
    "description" -> "file"
    "receipt-long" -> "receipt"
    "payment" -> "banknote"
    "accounts" -> "wallet"
    else -> key
}

private class GlyphScope(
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

    // ------------------------------------------------------------ 分类

    /** 餐饮：一只盛了米饭的碗 + 一双斜搁的筷子。 */
    fun bowl() {
        path {
            moveTo(3.6f, 10.8f); lineTo(20.4f, 10.8f)
            cubicTo(20.0f, 14.8f, 17.0f, 18.8f, 12.0f, 18.8f)
            cubicTo(7.0f, 18.8f, 4.0f, 14.8f, 3.6f, 10.8f)
            close()
        }
        path(detailPx) {
            moveTo(8.8f, 10.4f)
            cubicTo(9.8f, 8.4f, 14.2f, 8.4f, 15.2f, 10.4f)
        }
        line(9.4f, 21.2f, 14.6f, 21.2f)
        line(9.4f, 8.8f, 20.8f, 4.4f)
        line(10.4f, 10.4f, 21.4f, 6.4f, detailPx)
    }

    /** 早餐：竹蒸笼，盖钮 + 两侧提手 + 两层蒸格。 */
    fun breakfast() {
        roundRect(4.2f, 7.2f, 15.6f, 3.2f, 1.6f)
        line(10.8f, 5.2f, 13.2f, 5.2f, detailPx)
        roundRect(4.6f, 10.4f, 14.8f, 9.2f, 2.4f)
        line(4.6f, 13.6f, 19.4f, 13.6f, detailPx)
        line(4.6f, 16.8f, 19.4f, 16.8f, detailPx)
        line(4.6f, 11.8f, 2.8f, 11.8f, detailPx)
        line(19.4f, 11.8f, 21.2f, 11.8f, detailPx)
    }

    /** 午餐：分格便当盒。 */
    fun bento() {
        roundRect(3.8f, 6.2f, 16.4f, 12.2f, 3.0f)
        line(11.4f, 6.2f, 11.4f, 18.4f, detailPx)
        line(11.4f, 12.3f, 20.2f, 12.3f, detailPx)
        ring(7.6f, 12.3f, 1.9f, detailPx)
    }

    /** 晚餐：圆盘配左右刀叉。 */
    fun dinner() {
        line(4.2f, 6.2f, 4.2f, 18.8f, detailPx)
        path(detailPx) {
            moveTo(3.1f, 6.2f); lineTo(3.1f, 9.8f)
            lineTo(5.3f, 9.8f); lineTo(5.3f, 6.2f)
        }
        ring(12.0f, 12.5f, 4.8f)
        ring(12.0f, 12.5f, 2.3f, detailPx)
        line(19.6f, 6.2f, 19.6f, 18.8f, detailPx)
        path(detailPx) {
            moveTo(19.6f, 6.2f)
            cubicTo(21.2f, 7.6f, 21.0f, 11.2f, 19.6f, 12.6f)
        }
    }

    /** 饮品：带盖外带杯 + 吸管。 */
    fun drink() {
        path {
            moveTo(8.0f, 8.2f); lineTo(16.0f, 8.2f)
            lineTo(14.8f, 20.0f); lineTo(9.2f, 20.0f)
            close()
        }
        line(6.4f, 8.2f, 17.6f, 8.2f)
        line(13.2f, 8.2f, 15.8f, 3.2f)
        line(9.0f, 12.2f, 15.2f, 12.2f, detailPx)
    }

    /** 夜宵：一根签子串三颗丸子/糖葫芦。 */
    fun skewer() {
        line(6.2f, 20.6f, 17.8f, 3.4f)
        ring(9.0f, 15.4f, 2.2f)
        ring(12.0f, 11.0f, 2.2f)
        ring(15.0f, 6.6f, 2.2f)
    }

    /** 购物：帆布托特袋，带提手和侧缝。 */
    fun tote() {
        path {
            moveTo(5.2f, 8.6f); lineTo(18.8f, 8.6f)
            lineTo(17.8f, 20.2f)
            cubicTo(17.7f, 20.8f, 17.3f, 21.2f, 16.7f, 21.2f)
            lineTo(7.3f, 21.2f)
            cubicTo(6.7f, 21.2f, 6.3f, 20.8f, 6.2f, 20.2f)
            close()
        }
        path {
            moveTo(9.0f, 8.6f)
            cubicTo(9.0f, 4.0f, 15.0f, 4.0f, 15.0f, 8.6f)
        }
        line(12.0f, 10.4f, 12.0f, 21.2f, detailPx)
    }

    /** 日用品：洗发水/清洁剂瓶，瓶盖 + 瓶身 + 标签。 */
    fun bottle() {
        roundRect(9.8f, 3.2f, 4.4f, 2.2f, 0.7f)
        path {
            moveTo(10.6f, 5.4f); lineTo(10.6f, 7.0f); lineTo(7.2f, 9.6f)
            lineTo(7.2f, 18.4f)
            cubicTo(7.2f, 19.8f, 8.2f, 20.8f, 9.6f, 20.8f)
            lineTo(14.4f, 20.8f)
            cubicTo(15.8f, 20.8f, 16.8f, 19.8f, 16.8f, 18.4f)
            lineTo(16.8f, 9.6f); lineTo(13.4f, 7.0f); lineTo(13.4f, 5.4f)
        }
        line(9.4f, 12.6f, 14.6f, 12.6f, detailPx)
        line(9.4f, 15.8f, 14.6f, 15.8f, detailPx)
    }

    /** 服饰：一件 T 恤，领口单独收一笔。 */
    fun shirt() {
        path {
            moveTo(9.2f, 4.2f); lineTo(14.8f, 4.2f)
            lineTo(19.8f, 6.6f); lineTo(17.4f, 10.8f); lineTo(16.8f, 10.0f)
            lineTo(16.8f, 20.2f); lineTo(7.2f, 20.2f); lineTo(7.2f, 10.0f)
            lineTo(6.6f, 10.8f); lineTo(4.2f, 6.6f)
            close()
        }
        path(detailPx) {
            moveTo(9.2f, 4.2f)
            cubicTo(10.2f, 6.2f, 13.8f, 6.2f, 14.8f, 4.2f)
        }
    }

    /** 数码：直板手机，听筒 + Home 点。 */
    fun phone() {
        roundRect(6.8f, 3.2f, 10.4f, 17.6f, 2.8f)
        line(10.6f, 5.4f, 13.4f, 5.4f, detailPx)
        dot(12.0f, 18.2f, 0.7f)
    }

    /** 公交：正面公交车，车顶路牌 + 挡风玻璃 + 后视镜 + 轮子。 */
    fun bus() {
        roundRect(4.8f, 4.8f, 14.4f, 14.4f, 3.0f)
        roundRect(8.2f, 2.8f, 7.6f, 2.0f, 0.7f, detailPx)
        roundRect(7.2f, 7.0f, 9.6f, 5.0f, 1.2f, detailPx)
        dot(7.8f, 15.4f, 0.8f)
        dot(16.2f, 15.4f, 0.8f)
        dot(7.4f, 19.4f, 1.3f)
        dot(16.6f, 19.4f, 1.3f)
        line(4.8f, 9.2f, 3.0f, 8.4f, detailPx)
        line(19.2f, 9.2f, 21.0f, 8.4f, detailPx)
    }

    /** 地铁：侧视列车，三扇窗 + 车轮 + 双轨，和正面公交拉开轮廓。 */
    fun train() {
        roundRect(3.6f, 7.2f, 16.8f, 8.6f, 2.4f)
        roundRect(5.4f, 8.6f, 2.8f, 3.2f, 0.7f, detailPx)
        roundRect(9.4f, 8.6f, 2.8f, 3.2f, 0.7f, detailPx)
        roundRect(13.4f, 8.6f, 2.8f, 3.2f, 0.7f, detailPx)
        ring(7.4f, 15.8f, 1.5f)
        ring(16.6f, 15.8f, 1.5f)
        line(2.8f, 19.6f, 21.2f, 19.6f)
        line(2.8f, 21.2f, 21.2f, 21.2f, detailPx)
    }

    /** 打车：侧视小车 + 顶灯 + 两个车轮。 */
    fun taxi() {
        path {
            moveTo(3.8f, 15.8f); lineTo(5.4f, 11.2f); lineTo(8.8f, 10.2f)
            lineTo(10.2f, 7.2f); lineTo(13.8f, 7.2f); lineTo(15.2f, 10.2f)
            lineTo(18.6f, 11.2f); lineTo(20.2f, 15.8f)
            close()
        }
        roundRect(10.2f, 4.4f, 3.6f, 2.2f, 0.7f, detailPx)
        ring(6.8f, 16.8f, 1.9f)
        ring(17.2f, 16.8f, 1.9f)
    }

    /** 骑行：两轮 + 车架 + 座垫/车把。 */
    fun bike() {
        ring(6.4f, 16.0f, 3.8f)
        ring(17.6f, 16.0f, 3.8f)
        path {
            moveTo(6.4f, 16.0f); lineTo(10.2f, 9.4f); lineTo(15.0f, 9.4f); lineTo(17.6f, 16.0f)
            moveTo(10.2f, 9.4f); lineTo(12.6f, 16.0f)
        }
        line(9.0f, 8.4f, 11.4f, 8.4f, detailPx)
        line(15.0f, 9.4f, 16.4f, 7.6f, detailPx)
    }

    /** 居住：微翘的屋檐 + 墙 + 门。 */
    fun house() {
        path {
            moveTo(3.2f, 11.6f)
            cubicTo(6.8f, 8.4f, 9.2f, 6.2f, 12.0f, 4.2f)
            cubicTo(14.8f, 6.2f, 17.2f, 8.4f, 20.8f, 11.6f)
        }
        path {
            moveTo(5.6f, 11.0f); lineTo(5.6f, 20.4f)
            lineTo(18.4f, 20.4f); lineTo(18.4f, 11.0f)
        }
        path {
            moveTo(10.0f, 20.4f); lineTo(10.0f, 14.6f)
            lineTo(14.0f, 14.6f); lineTo(14.0f, 20.4f)
        }
    }

    /** 房租：一把斜放的钥匙，钥匙齿是两笔短横。 */
    fun key() {
        ring(8.2f, 8.2f, 3.4f)
        line(10.6f, 10.6f, 19.4f, 19.4f)
        line(15.8f, 15.8f, 18.0f, 13.6f)
        line(17.8f, 17.8f, 20.0f, 15.6f)
    }

    /** 水电：一道闪电。 */
    fun bolt() {
        path {
            moveTo(13.6f, 2.8f); lineTo(6.0f, 13.2f); lineTo(10.8f, 13.2f)
            lineTo(10.2f, 21.2f); lineTo(18.0f, 10.4f); lineTo(13.2f, 10.4f)
            close()
        }
    }

    /** 家居：一盏台灯，灯罩 + 灯杆 + 底座。 */
    fun lamp() {
        path {
            moveTo(7.0f, 5.0f); lineTo(17.0f, 5.0f)
            lineTo(19.2f, 11.0f); lineTo(4.8f, 11.0f)
            close()
        }
        line(12.0f, 11.0f, 12.0f, 18.8f)
        line(8.2f, 20.2f, 15.8f, 20.2f)
    }

    /** 娱乐：一张带缺口和撕线的票券。 */
    fun ticket() {
        path {
            moveTo(4.2f, 7.0f); lineTo(19.8f, 7.0f)
            cubicTo(20.4f, 7.0f, 20.8f, 7.4f, 20.8f, 8.0f)
            lineTo(20.8f, 10.0f)
            cubicTo(19.5f, 10.4f, 19.5f, 13.6f, 20.8f, 14.0f)
            lineTo(20.8f, 16.0f)
            cubicTo(20.8f, 16.6f, 20.4f, 17.0f, 19.8f, 17.0f)
            lineTo(4.2f, 17.0f)
            cubicTo(3.6f, 17.0f, 3.2f, 16.6f, 3.2f, 16.0f)
            lineTo(3.2f, 14.0f)
            cubicTo(4.5f, 13.6f, 4.5f, 10.4f, 3.2f, 10.0f)
            lineTo(3.2f, 8.0f)
            cubicTo(3.2f, 7.4f, 3.6f, 7.0f, 4.2f, 7.0f)
            close()
        }
        line(15.2f, 9.2f, 15.2f, 14.8f, detailPx)
    }

    /** 电影：银幕 + 实心播放三角 + 底座。 */
    fun movie() {
        roundRect(3.8f, 5.0f, 16.4f, 12.4f, 2.0f)
        fill {
            moveTo(10.0f, 8.6f); lineTo(15.4f, 11.2f); lineTo(10.0f, 13.8f)
            close()
        }
        line(12.0f, 17.4f, 12.0f, 20.2f, detailPx)
        line(8.4f, 20.2f, 15.6f, 20.2f, detailPx)
    }

    /** 游戏：手柄 + 十字键 + 两颗动作键。 */
    fun gamepad() {
        path {
            moveTo(7.2f, 6.4f); lineTo(16.8f, 6.4f)
            cubicTo(18.8f, 6.4f, 19.8f, 8.0f, 20.2f, 10.2f)
            cubicTo(20.7f, 12.8f, 21.0f, 16.4f, 19.2f, 17.8f)
            cubicTo(17.8f, 18.9f, 16.8f, 17.6f, 16.0f, 16.2f)
            lineTo(15.2f, 14.8f); lineTo(8.8f, 14.8f); lineTo(8.0f, 16.2f)
            cubicTo(7.2f, 17.6f, 6.2f, 18.9f, 4.8f, 17.8f)
            cubicTo(3.0f, 16.4f, 3.3f, 12.8f, 3.8f, 10.2f)
            cubicTo(4.2f, 8.0f, 5.2f, 6.4f, 7.2f, 6.4f)
            close()
        }
        line(8.0f, 9.2f, 8.0f, 12.0f)
        line(6.6f, 10.6f, 9.4f, 10.6f)
        dot(16.0f, 9.6f, 0.8f)
        dot(17.8f, 11.4f, 0.8f)
    }

    /** 旅行：行李箱，提手 + 两条束带 + 轮子。 */
    fun suitcase() {
        roundRect(4.2f, 7.8f, 15.6f, 12.4f, 2.2f)
        path {
            moveTo(9.0f, 7.8f); lineTo(9.0f, 5.2f)
            cubicTo(9.0f, 4.4f, 9.6f, 3.8f, 10.4f, 3.8f)
            lineTo(13.6f, 3.8f)
            cubicTo(14.4f, 3.8f, 15.0f, 4.4f, 15.0f, 5.2f)
            lineTo(15.0f, 7.8f)
        }
        line(8.0f, 11.2f, 8.0f, 18.0f, detailPx)
        line(16.0f, 11.2f, 16.0f, 18.0f, detailPx)
        dot(7.0f, 20.4f, 0.9f)
        dot(17.0f, 20.4f, 0.9f)
    }

    /** 订阅：卡面 + 下方循环箭头，表示自动续费。 */
    fun subscription() {
        roundRect(4.2f, 4.8f, 15.6f, 9.4f, 2.0f)
        line(4.2f, 7.6f, 19.8f, 7.6f, detailPx)
        arc(16.8f, 16.8f, 3.2f, 30f, 280f)
        path {
            moveTo(19.8f, 15.2f); lineTo(20.2f, 18.2f); lineTo(17.2f, 17.6f)
        }
    }

    /** 软件：应用窗口，标题栏 + 三个窗口点。 */
    fun window() {
        roundRect(3.8f, 4.6f, 16.4f, 14.8f, 2.2f)
        line(3.8f, 8.2f, 20.2f, 8.2f, detailPx)
        dot(6.2f, 6.4f, 0.6f)
        dot(8.0f, 6.4f, 0.6f)
        dot(9.8f, 6.4f, 0.6f)
    }

    /** 云服务：一朵云。 */
    fun cloud() {
        path {
            moveTo(7.2f, 18.0f)
            cubicTo(4.0f, 18.0f, 2.2f, 15.6f, 3.0f, 13.0f)
            cubicTo(3.6f, 10.8f, 5.6f, 9.6f, 7.8f, 9.8f)
            cubicTo(8.6f, 6.4f, 11.4f, 4.4f, 14.4f, 5.0f)
            cubicTo(17.2f, 5.6f, 19.0f, 7.8f, 19.0f, 10.2f)
            cubicTo(21.4f, 10.6f, 22.6f, 12.8f, 21.8f, 15.0f)
            cubicTo(21.2f, 16.8f, 19.4f, 18.0f, 17.4f, 18.0f)
            close()
        }
    }

    /** 人情：红包，封口 + 铜钱印。 */
    fun redEnvelope() {
        path {
            moveTo(4.2f, 5.4f); lineTo(19.8f, 5.4f)
            cubicTo(20.5f, 5.4f, 21.0f, 5.9f, 21.0f, 6.6f)
            lineTo(21.0f, 18.4f)
            cubicTo(21.0f, 19.1f, 20.5f, 19.6f, 19.8f, 19.6f)
            lineTo(4.2f, 19.6f)
            cubicTo(3.5f, 19.6f, 3.0f, 19.1f, 3.0f, 18.4f)
            lineTo(3.0f, 6.6f)
            cubicTo(3.0f, 5.9f, 3.5f, 5.4f, 4.2f, 5.4f)
            close()
        }
        path(detailPx) {
            moveTo(3.0f, 6.6f)
            cubicTo(7.4f, 10.4f, 10.0f, 12.0f, 12.0f, 12.0f)
            cubicTo(14.0f, 12.0f, 16.6f, 10.4f, 21.0f, 6.6f)
        }
        ring(12.0f, 15.4f, 2.8f)
        path(detailPx) {
            moveTo(11.0f, 14.4f); lineTo(13.0f, 14.4f)
            lineTo(13.0f, 16.4f); lineTo(11.0f, 16.4f)
            close()
        }
    }

    /** 礼物：礼盒 + 蝴蝶结。 */
    fun gift() {
        roundRect(4.2f, 9.2f, 15.6f, 10.4f, 1.6f)
        line(4.2f, 12.6f, 19.8f, 12.6f)
        line(12.0f, 9.2f, 12.0f, 19.6f)
        path {
            moveTo(12.0f, 9.2f)
            cubicTo(9.0f, 9.2f, 7.0f, 7.4f, 7.6f, 5.6f)
            cubicTo(8.2f, 3.8f, 11.2f, 4.4f, 12.0f, 7.2f)
            cubicTo(12.8f, 4.4f, 15.8f, 3.8f, 16.4f, 5.6f)
            cubicTo(17.0f, 7.4f, 15.0f, 9.2f, 12.0f, 9.2f)
        }
    }

    /** 聚会：拉炮 + 彩纸。 */
    fun clink() {
        path {
            moveTo(4.0f, 20.4f); lineTo(6.6f, 10.0f); lineTo(13.0f, 16.4f)
            close()
        }
        line(5.6f, 12.4f, 9.0f, 15.8f, detailPx)
        line(13.6f, 5.0f, 15.4f, 3.2f, detailPx)
        dot(18.4f, 6.6f, 0.9f)
        dot(10.0f, 4.6f, 0.8f)
        dot(19.4f, 13.4f, 0.9f)
        line(16.6f, 10.4f, 18.8f, 11.6f, detailPx)
    }

    /** 医疗：药箱 + 提手 + 十字。 */
    fun medicalKit() {
        roundRect(3.8f, 8.0f, 16.4f, 11.6f, 2.4f)
        path {
            moveTo(9.0f, 8.0f); lineTo(9.0f, 5.4f)
            cubicTo(9.0f, 4.6f, 9.6f, 4.0f, 10.4f, 4.0f)
            lineTo(13.6f, 4.0f)
            cubicTo(14.4f, 4.0f, 15.0f, 4.6f, 15.0f, 5.4f)
            lineTo(15.0f, 8.0f)
        }
        line(12.0f, 10.8f, 12.0f, 16.8f)
        line(9.0f, 13.8f, 15.0f, 13.8f)
    }

    /** 药品：斜放的胶囊，中间一道分界。 */
    fun pill() {
        rotated(-35f) {
            roundRect(3.6f, 9.2f, 16.8f, 5.6f, 2.8f)
            line(12.0f, 9.2f, 12.0f, 14.8f, detailPx)
        }
    }

    /** 门诊：听诊器，U 形管 + 耳件 + 胸件。 */
    fun stethoscope() {
        path {
            moveTo(6.4f, 4.2f); lineTo(6.4f, 10.4f)
            cubicTo(6.4f, 13.8f, 8.8f, 16.2f, 12.0f, 16.2f)
            cubicTo(15.2f, 16.2f, 17.6f, 13.8f, 17.6f, 10.4f)
            lineTo(17.6f, 4.2f)
        }
        dot(6.4f, 3.4f, 0.9f)
        dot(17.6f, 3.4f, 0.9f)
        line(12.0f, 16.2f, 12.0f, 16.8f, detailPx)
        ring(12.0f, 19.6f, 2.8f)
        dot(12.0f, 19.6f, 0.7f)
    }

    /** 工资：银行券 + 中央人民币符号。 */
    fun banknote() {
        roundRect(3.4f, 6.6f, 17.2f, 10.8f, 2.0f)
        line(12.0f, 9.2f, 12.0f, 15.2f)
        line(9.2f, 11.2f, 14.8f, 11.2f, detailPx)
        line(9.2f, 13.4f, 14.8f, 13.4f, detailPx)
        line(9.8f, 9.2f, 12.0f, 11.4f, detailPx)
        line(14.2f, 9.2f, 12.0f, 11.4f, detailPx)
    }

    /** 工作：公文包 + 提手 + 锁扣。 */
    fun briefcase() {
        roundRect(4.0f, 8.2f, 16.0f, 11.4f, 2.0f)
        path {
            moveTo(9.0f, 8.2f); lineTo(9.0f, 5.6f)
            cubicTo(9.0f, 4.8f, 9.6f, 4.2f, 10.4f, 4.2f)
            lineTo(13.6f, 4.2f)
            cubicTo(14.4f, 4.2f, 15.0f, 4.8f, 15.0f, 5.6f)
            lineTo(15.0f, 8.2f)
        }
        line(4.0f, 13.0f, 20.0f, 13.0f)
        roundRect(10.8f, 12.0f, 2.4f, 2.2f, 0.5f, detailPx)
    }

    /** 其他收入：铜钱上长出新芽。 */
    fun coinSprout() {
        ring(12.0f, 14.8f, 4.8f)
        line(12.0f, 10.0f, 12.0f, 6.4f)
        path {
            moveTo(12.0f, 7.6f)
            cubicTo(9.6f, 7.8f, 8.0f, 6.2f, 8.0f, 4.4f)
            cubicTo(10.4f, 4.4f, 12.0f, 5.8f, 12.0f, 7.6f)
            cubicTo(14.4f, 7.8f, 16.0f, 6.2f, 16.0f, 4.4f)
            cubicTo(13.6f, 4.4f, 12.0f, 5.8f, 12.0f, 7.6f)
        }
    }

    /** 储蓄目标：带投币口的玻璃罐，比“铜钱长草”在小尺寸下更可读。 */
    fun savingsJar() {
        roundRect(6.2f, 8.4f, 11.6f, 11.4f, 2.8f)
        roundRect(7.4f, 4.8f, 9.2f, 2.8f, 1.0f)
        line(8.2f, 7.6f, 8.2f, 8.8f, detailPx)
        line(15.8f, 7.6f, 15.8f, 8.8f, detailPx)
        line(8.8f, 12.2f, 15.2f, 12.2f, detailPx)
    }

    /** 利息：铜钱里的百分号。 */
    fun percentCoin() {
        ring(12.0f, 12.0f, 5.6f)
        ring(9.4f, 9.4f, 1.2f)
        ring(14.6f, 14.6f, 1.2f)
        line(9.0f, 15.0f, 15.0f, 9.0f)
    }

    /** 咖啡：带把手的杯子 + 两道热气。 */
    fun coffee() {
        path {
            moveTo(5.2f, 9.4f); lineTo(17.4f, 9.4f)
            lineTo(16.4f, 18.6f); lineTo(6.2f, 18.6f)
            close()
        }
        path {
            moveTo(17.4f, 10.6f)
            cubicTo(20.6f, 10.6f, 20.6f, 15.6f, 17.4f, 15.6f)
        }
        line(8.6f, 4.4f, 8.6f, 7.2f, detailPx)
        line(12.2f, 4.4f, 12.2f, 7.2f, detailPx)
    }

    /** 账本：摊开的书，中缝 + 页边。 */
    fun book() {
        path {
            moveTo(12.0f, 6.2f)
            cubicTo(9.8f, 4.6f, 6.4f, 4.6f, 4.5f, 5.6f)
            lineTo(4.5f, 18.6f)
            cubicTo(6.4f, 17.6f, 9.8f, 17.6f, 12.0f, 19.2f)
            cubicTo(14.2f, 17.6f, 17.6f, 17.6f, 19.5f, 18.6f)
            lineTo(19.5f, 5.6f)
            cubicTo(17.6f, 4.6f, 14.2f, 4.6f, 12.0f, 6.2f)
            close()
        }
        line(12.0f, 6.2f, 12.0f, 19.2f)
    }

    /** 数据健康：心形里穿过一条心电。 */
    fun heartPulse() {
        path {
            moveTo(12.0f, 19.8f)
            cubicTo(4.6f, 14.6f, 3.4f, 9.6f, 6.2f, 6.8f)
            cubicTo(8.4f, 4.6f, 11.2f, 5.8f, 12.0f, 8.2f)
            cubicTo(12.8f, 5.8f, 15.6f, 4.6f, 17.8f, 6.8f)
            cubicTo(20.6f, 9.6f, 19.4f, 14.6f, 12.0f, 19.8f)
            close()
        }
        path {
            moveTo(4.2f, 12.6f); lineTo(8.0f, 12.6f); lineTo(9.4f, 9.6f)
            lineTo(11.4f, 15.6f); lineTo(13.0f, 12.6f); lineTo(19.8f, 12.6f)
        }
    }

    /** 标签：斜挂的吊牌 + 穿绳孔。 */
    fun tag() {
        path {
            moveTo(11.2f, 4.4f); lineTo(19.6f, 4.4f); lineTo(19.6f, 12.8f)
            lineTo(11.6f, 20.4f); lineTo(3.8f, 12.6f)
            close()
        }
        ring(15.4f, 8.6f, 1.15f, detailPx)
    }

    /** 分类：带页签的文件夹；比“窗口”更像在整理东西。 */
    fun folder() {
        path {
            moveTo(3.4f, 7.6f)
            lineTo(9.0f, 7.6f); lineTo(10.8f, 5.4f); lineTo(18.8f, 5.4f)
            cubicTo(20.1f, 5.4f, 21.0f, 6.3f, 21.0f, 7.6f)
            lineTo(21.0f, 18.4f)
            cubicTo(21.0f, 19.7f, 20.1f, 20.6f, 18.8f, 20.6f)
            lineTo(5.2f, 20.6f)
            cubicTo(3.9f, 20.6f, 3.0f, 19.7f, 3.0f, 18.4f)
            lineTo(3.0f, 9.4f)
            cubicTo(3.0f, 8.1f, 2.9f, 7.6f, 3.4f, 7.6f)
            close()
        }
        line(3.0f, 11.2f, 21.0f, 11.2f, detailPx)
    }

    /** 预算：一块切掉一角的饼图，避免和“日期”的日历、时钟撞车。 */
    fun pie() {
        arc(12.0f, 12.0f, 7.4f, 0f, 300f)
        line(12.0f, 12.0f, 19.4f, 12.0f)
        line(12.0f, 12.0f, 15.7f, 5.6f)
        dot(12.0f, 12.0f, 1.0f)
    }

    // ------------------------------------------------------------ 账户

    /** 钱包：对折钱包 + 搭扣。 */
    fun wallet() {
        path {
            moveTo(4.2f, 7.6f)
            cubicTo(4.2f, 6.4f, 5.2f, 5.4f, 6.4f, 5.4f)
            lineTo(17.6f, 5.4f)
            cubicTo(18.8f, 5.4f, 19.8f, 6.4f, 19.8f, 7.6f)
            lineTo(19.8f, 17.8f)
            cubicTo(19.8f, 19.0f, 18.8f, 20.0f, 17.6f, 20.0f)
            lineTo(6.4f, 20.0f)
            cubicTo(5.2f, 20.0f, 4.2f, 19.0f, 4.2f, 17.8f)
            close()
        }
        line(4.2f, 10.4f, 19.8f, 10.4f, detailPx)
        roundRect(14.2f, 12.4f, 5.6f, 3.8f, 1.2f)
        dot(17.0f, 14.3f, 0.55f)
    }

    /** 银行：山花顶 + 三根柱子 + 底座。 */
    fun bank() {
        path {
            moveTo(3.8f, 9.2f); lineTo(12.0f, 4.2f); lineTo(20.2f, 9.2f)
        }
        line(4.8f, 9.2f, 19.2f, 9.2f, detailPx)
        line(6.6f, 11.0f, 6.6f, 17.8f)
        line(12.0f, 11.0f, 12.0f, 17.8f)
        line(17.4f, 11.0f, 17.4f, 17.8f)
        line(4.2f, 19.8f, 19.8f, 19.8f)
    }

    /** 银行卡：卡面 + 磁条 + 芯片。 */
    fun card() {
        roundRect(3.6f, 6.2f, 16.8f, 11.6f, 2.2f)
        line(3.6f, 9.2f, 20.4f, 9.2f, detailPx)
        roundRect(6.6f, 11.8f, 3.4f, 2.6f, 0.6f, detailPx)
        line(13.0f, 13.4f, 17.4f, 13.4f, detailPx)
    }

    /** 信用卡：卡面 + 芯片 + 右侧感应弧。 */
    fun creditCard() {
        roundRect(3.4f, 6.2f, 17.2f, 11.8f, 2.2f)
        line(3.4f, 9.2f, 20.6f, 9.2f, detailPx)
        roundRect(6.4f, 11.8f, 3.2f, 2.4f, 0.6f, detailPx)
        arc(16.6f, 13.6f, 1.2f, -55f, 110f, detailPx)
        arc(16.6f, 13.6f, 2.2f, -55f, 110f, detailPx)
    }

    /** 现金：一张带人民币符号的钞票 + 一枚硬币。 */
    fun cash() {
        roundRect(3.8f, 7.0f, 15.0f, 9.2f, 1.8f)
        ring(17.6f, 17.2f, 3.2f)
        line(10.6f, 9.4f, 10.6f, 13.8f, detailPx)
        line(8.6f, 11.0f, 12.6f, 11.0f, detailPx)
        line(8.6f, 12.6f, 12.6f, 12.6f, detailPx)
        line(9.0f, 9.4f, 10.6f, 11.0f, detailPx)
        line(12.2f, 9.4f, 10.6f, 11.0f, detailPx)
    }

    /** 投资：铜钱里一条上扬折线。 */
    fun investment() {
        ring(12.0f, 12.0f, 6.0f)
        path {
            moveTo(7.2f, 14.6f); lineTo(10.2f, 11.6f); lineTo(12.4f, 13.4f); lineTo(16.8f, 8.8f)
            moveTo(13.4f, 8.8f); lineTo(16.8f, 8.8f); lineTo(16.8f, 12.2f)
        }
    }

    /** 应收：铜钱里一支指向左下的箭头。 */
    fun receivable() {
        ring(12.0f, 12.0f, 6.0f)
        line(16.4f, 7.6f, 8.8f, 15.2f)
        line(8.8f, 15.2f, 11.6f, 14.8f)
        line(8.8f, 15.2f, 9.2f, 12.4f)
    }

    /** 应付：铜钱里一支指向右上的箭头。 */
    fun payable() {
        ring(12.0f, 12.0f, 6.0f)
        line(7.6f, 16.4f, 15.2f, 8.8f)
        line(15.2f, 8.8f, 12.4f, 9.2f)
        line(15.2f, 8.8f, 14.8f, 11.6f)
    }

    // ------------------------------------------------------------ 界面零件

    /** 底部导航：微翘屋檐 + 门。 */
    fun navHome() {
        path {
            moveTo(3.4f, 10.4f)
            cubicTo(6.4f, 8.0f, 9.2f, 5.8f, 12.0f, 3.4f)
            cubicTo(14.8f, 5.8f, 17.6f, 8.0f, 20.6f, 10.4f)
        }
        path {
            moveTo(5.2f, 10.0f); lineTo(5.2f, 19.6f)
            lineTo(18.8f, 19.6f); lineTo(18.8f, 10.0f)
        }
        path {
            moveTo(9.6f, 19.6f); lineTo(9.6f, 14.4f)
            lineTo(14.4f, 14.4f); lineTo(14.4f, 19.6f)
        }
    }

    /** 底部导航：锯齿下沿的账单。 */
    fun navBill() {
        path {
            moveTo(5.8f, 3.6f); lineTo(18.2f, 3.6f); lineTo(18.2f, 20.8f)
            lineTo(15.4f, 19.0f); lineTo(12.0f, 20.8f)
            lineTo(8.6f, 19.0f); lineTo(5.8f, 20.8f)
            close()
        }
        line(9.0f, 8.0f, 15.0f, 8.0f, detailPx)
        line(9.0f, 12.0f, 15.0f, 12.0f, detailPx)
        line(9.0f, 16.0f, 12.8f, 16.0f, detailPx)
    }

    /** 底部导航：坐标轴 + 折线。 */
    fun navChart() {
        line(4.0f, 4.4f, 4.0f, 19.6f)
        line(4.0f, 19.6f, 20.6f, 19.6f)
        path {
            moveTo(7.0f, 15.4f); lineTo(10.8f, 10.8f)
            lineTo(14.4f, 13.2f); lineTo(19.8f, 6.4f)
        }
        dot(19.8f, 6.4f, 0.9f)
    }

    /** 底部导航：头像。 */
    fun navUser() {
        ring(12.0f, 8.4f, 3.6f)
        path {
            moveTo(4.8f, 20.4f)
            cubicTo(4.8f, 16.8f, 7.6f, 14.4f, 12.0f, 14.4f)
            cubicTo(16.4f, 14.4f, 19.2f, 16.8f, 19.2f, 20.4f)
        }
    }

    fun plus() {
        line(12.0f, 4.8f, 12.0f, 19.2f)
        line(4.8f, 12.0f, 19.2f, 12.0f)
    }

    /** 笔：钢笔尖 + 笔杆，斜 45°。 */
    fun pen() {
        path {
            moveTo(4.0f, 20.0f); lineTo(5.0f, 15.4f)
            lineTo(15.8f, 4.6f); lineTo(19.4f, 8.2f)
            lineTo(8.6f, 19.0f)
            close()
        }
        line(14.4f, 6.0f, 18.0f, 9.6f, detailPx)
        line(5.0f, 15.4f, 8.6f, 19.0f, detailPx)
        dot(7.0f, 17.0f, 0.55f)
    }

    /** 截图识别：四角取景框 + 三行内容。 */
    fun scan() {
        path {
            moveTo(8.0f, 3.4f); lineTo(4.4f, 3.4f)
            cubicTo(3.8f, 3.4f, 3.4f, 3.8f, 3.4f, 4.4f)
            lineTo(3.4f, 8.0f)
            moveTo(16.0f, 3.4f); lineTo(19.6f, 3.4f)
            cubicTo(20.2f, 3.4f, 20.6f, 3.8f, 20.6f, 4.4f)
            lineTo(20.6f, 8.0f)
            moveTo(3.4f, 16.0f); lineTo(3.4f, 19.6f)
            cubicTo(3.4f, 20.2f, 3.8f, 20.6f, 4.4f, 20.6f)
            lineTo(8.0f, 20.6f)
            moveTo(20.6f, 16.0f); lineTo(20.6f, 19.6f)
            cubicTo(20.6f, 20.2f, 20.2f, 20.6f, 19.6f, 20.6f)
            lineTo(16.0f, 20.6f)
        }
        line(7.4f, 10.2f, 16.6f, 10.2f, detailPx)
        line(7.4f, 13.8f, 16.6f, 13.8f, detailPx)
        line(7.4f, 17.4f, 12.6f, 17.4f, detailPx)
    }

    fun moon() {
        path {
            moveTo(19.2f, 15.4f)
            cubicTo(12.6f, 14.6f, 8.8f, 10.2f, 8.2f, 4.2f)
            cubicTo(4.2f, 7.2f, 2.8f, 12.4f, 5.6f, 16.4f)
            cubicTo(8.4f, 20.4f, 14.4f, 21.2f, 18.0f, 17.8f)
            cubicTo(18.8f, 17.0f, 19.2f, 16.2f, 19.2f, 15.4f)
            close()
        }
    }

    fun sun() {
        ring(12.0f, 12.0f, 4.0f)
        line(12.0f, 2.6f, 12.0f, 5.4f)
        line(12.0f, 18.6f, 12.0f, 21.4f)
        line(2.6f, 12.0f, 5.4f, 12.0f)
        line(18.6f, 12.0f, 21.4f, 12.0f)
        line(5.4f, 5.4f, 7.4f, 7.4f)
        line(16.6f, 16.6f, 18.6f, 18.6f)
        line(18.6f, 5.4f, 16.6f, 7.4f)
        line(7.4f, 16.6f, 5.4f, 18.6f)
    }

    fun chevronRight() {
        path { moveTo(9.2f, 5.0f); lineTo(16.0f, 12.0f); lineTo(9.2f, 19.0f) }
    }

    fun chevronLeft() {
        path { moveTo(14.8f, 5.0f); lineTo(8.0f, 12.0f); lineTo(14.8f, 19.0f) }
    }

    fun chevronDown() {
        path { moveTo(5.0f, 9.2f); lineTo(12.0f, 16.0f); lineTo(19.0f, 9.2f) }
    }

    fun chevronUp() {
        path { moveTo(5.0f, 14.8f); lineTo(12.0f, 8.0f); lineTo(19.0f, 14.8f) }
    }

    fun more() {
        dot(6.0f, 12.0f, 1.3f)
        dot(12.0f, 12.0f, 1.3f)
        dot(18.0f, 12.0f, 1.3f)
    }

    /** 转账：一进一出两根箭头。 */
    fun swap() {
        line(4.2f, 8.4f, 16.8f, 8.4f)
        path { moveTo(13.8f, 5.4f); lineTo(16.8f, 8.4f); lineTo(13.8f, 11.4f) }
        line(19.8f, 15.6f, 7.2f, 15.6f)
        path { moveTo(10.2f, 12.6f); lineTo(7.2f, 15.6f); lineTo(10.2f, 18.6f) }
    }

    /** 日期：账页上的日历，中央一颗日期印。 */
    fun calendar() {
        roundRect(5.0f, 5.2f, 14.0f, 15.2f, 2.2f)
        line(5.0f, 9.2f, 19.0f, 9.2f, detailPx)
        line(9.0f, 3.4f, 9.0f, 7.0f)
        line(15.0f, 3.4f, 15.0f, 7.0f)
        dot(12.0f, 14.8f, 1.8f)
    }

    /** 备注：一页短笺，右上折角。 */
    fun note() {
        path {
            moveTo(6.0f, 3.8f); lineTo(14.8f, 3.8f); lineTo(18.6f, 7.6f)
            lineTo(18.6f, 20.2f); lineTo(6.0f, 20.2f)
            close()
        }
        path(detailPx) {
            moveTo(14.8f, 3.8f); lineTo(14.8f, 7.6f); lineTo(18.6f, 7.6f)
        }
        line(8.6f, 11.4f, 16.0f, 11.4f, detailPx)
        line(8.6f, 14.4f, 16.0f, 14.4f, detailPx)
        line(8.6f, 17.4f, 13.2f, 17.4f, detailPx)
    }

    /** 记备注：短笺 + 右下角一支小笔。 */
    fun noteEdit() {
        path {
            moveTo(5.4f, 3.6f); lineTo(13.8f, 3.6f); lineTo(17.6f, 7.4f)
            lineTo(17.6f, 16.0f); lineTo(5.4f, 16.0f)
            close()
        }
        path(detailPx) {
            moveTo(13.8f, 3.6f); lineTo(13.8f, 7.4f); lineTo(17.6f, 7.4f)
        }
        line(8.0f, 10.2f, 14.8f, 10.2f, detailPx)
        path {
            moveTo(13.8f, 20.4f); lineTo(15.0f, 16.8f)
            lineTo(20.6f, 11.2f); lineTo(22.0f, 12.6f)
            lineTo(16.4f, 18.2f)
            close()
        }
        line(18.0f, 13.8f, 19.4f, 15.2f, detailPx)
    }

    /** 关联：两枚扣在一起的环。 */
    fun link() {
        path {
            moveTo(10.2f, 8.4f)
            cubicTo(8.4f, 8.4f, 7.0f, 9.8f, 7.0f, 11.6f)
            lineTo(7.0f, 12.4f)
            cubicTo(7.0f, 14.2f, 8.4f, 15.6f, 10.2f, 15.6f)
            moveTo(13.8f, 8.4f)
            cubicTo(15.6f, 8.4f, 17.0f, 9.8f, 17.0f, 11.6f)
            lineTo(17.0f, 12.4f)
            cubicTo(17.0f, 14.2f, 15.6f, 15.6f, 13.8f, 15.6f)
            moveTo(9.4f, 12.0f); lineTo(14.6f, 12.0f)
        }
    }

    /** 导入/下载：箭头落进托盘。 */
    fun download() {
        line(4.0f, 15.8f, 4.0f, 20.0f)
        line(4.0f, 20.0f, 20.0f, 20.0f)
        line(20.0f, 15.8f, 20.0f, 20.0f)
        line(12.0f, 4.0f, 12.0f, 14.6f)
        path { moveTo(8.0f, 10.8f); lineTo(12.0f, 14.8f); lineTo(16.0f, 10.8f) }
    }

    /** 导出/上传：箭头离开托盘。 */
    fun upload() {
        line(4.0f, 15.8f, 4.0f, 20.0f)
        line(4.0f, 20.0f, 20.0f, 20.0f)
        line(20.0f, 15.8f, 20.0f, 20.0f)
        line(12.0f, 14.8f, 12.0f, 4.2f)
        path { moveTo(8.0f, 8.0f); lineTo(12.0f, 4.0f); lineTo(16.0f, 8.0f) }
    }

    fun arrowDown() {
        line(12.0f, 4.6f, 12.0f, 19.4f)
        line(7.6f, 15.0f, 12.0f, 19.4f)
        line(16.4f, 15.0f, 12.0f, 19.4f)
    }

    fun arrowUp() {
        line(12.0f, 19.4f, 12.0f, 4.6f)
        line(7.6f, 9.0f, 12.0f, 4.6f)
        line(16.4f, 9.0f, 12.0f, 4.6f)
    }

    /** 搜索：放大镜 + 镜片左上角一道高光。 */
    fun search() {
        ring(10.4f, 10.4f, 5.4f)
        line(14.4f, 14.4f, 19.6f, 19.6f)
        line(7.6f, 9.0f, 9.0f, 7.6f, detailPx)
    }

    /** 筛选：漏斗。 */
    fun filter() {
        path {
            moveTo(3.8f, 5.0f); lineTo(20.2f, 5.0f); lineTo(13.6f, 12.6f)
            lineTo(13.6f, 19.4f); lineTo(10.4f, 20.8f); lineTo(10.4f, 12.6f)
            close()
        }
    }

    /** 调节：两根滑杆。 */
    fun tune() {
        line(7.8f, 3.8f, 7.8f, 8.0f)
        line(7.8f, 12.0f, 7.8f, 20.2f)
        ring(7.8f, 10.0f, 2.0f)
        line(16.2f, 3.8f, 16.2f, 12.0f)
        line(16.2f, 16.0f, 16.2f, 20.2f)
        ring(16.2f, 14.0f, 2.0f)
    }

    fun check() {
        path { moveTo(4.8f, 12.4f); lineTo(9.4f, 17.0f); lineTo(19.2f, 6.8f) }
    }

    fun close() {
        line(6.0f, 6.0f, 18.0f, 18.0f)
        line(18.0f, 6.0f, 6.0f, 18.0f)
    }

    fun copy() {
        roundRect(8.4f, 3.8f, 11.8f, 13.4f, 2.0f)
        roundRect(4.0f, 7.2f, 11.8f, 13.4f, 2.0f)
    }

    fun trash() {
        line(4.2f, 6.6f, 19.8f, 6.6f)
        path {
            moveTo(9.4f, 6.6f); lineTo(9.4f, 4.4f)
            lineTo(14.6f, 4.4f); lineTo(14.6f, 6.6f)
        }
        path {
            moveTo(6.4f, 6.6f); lineTo(7.4f, 20.0f)
            lineTo(16.6f, 20.0f); lineTo(17.6f, 6.6f)
        }
        line(10.4f, 10.2f, 10.8f, 17.0f, detailPx)
        line(13.6f, 10.2f, 13.2f, 17.0f, detailPx)
    }

    /** 再来一笔：缺口圆 + 箭头。 */
    fun replay() {
        path {
            moveTo(6.4f, 12.0f)
            cubicTo(6.4f, 8.9f, 8.9f, 6.4f, 12.0f, 6.4f)
            cubicTo(15.1f, 6.4f, 17.6f, 8.9f, 17.6f, 12.0f)
            cubicTo(17.6f, 15.1f, 15.1f, 17.6f, 12.0f, 17.6f)
            cubicTo(10.3f, 17.6f, 8.8f, 16.9f, 7.7f, 15.8f)
        }
        path {
            moveTo(7.7f, 15.8f); lineTo(10.8f, 16.0f); lineTo(8.4f, 13.6f)
        }
    }

    /** 退格：左侧带尖角的键 + 一个叉。 */
    fun backspace() {
        path {
            moveTo(3.2f, 12.0f); lineTo(9.2f, 5.8f); lineTo(20.4f, 5.8f)
            lineTo(20.4f, 18.2f); lineTo(9.2f, 18.2f)
            close()
        }
        line(12.0f, 9.4f, 16.2f, 14.6f, detailPx)
        line(16.2f, 9.4f, 12.0f, 14.6f, detailPx)
    }

    /** 文件：折角页 + 三行。 */
    fun file() {
        path {
            moveTo(6.0f, 3.8f); lineTo(14.8f, 3.8f); lineTo(18.6f, 7.6f)
            lineTo(18.6f, 20.2f); lineTo(6.0f, 20.2f)
            close()
        }
        path(detailPx) {
            moveTo(14.8f, 3.8f); lineTo(14.8f, 7.6f); lineTo(18.6f, 7.6f)
        }
        line(8.6f, 11.4f, 16.0f, 11.4f, detailPx)
        line(8.6f, 14.4f, 16.0f, 14.4f, detailPx)
        line(8.6f, 17.4f, 13.2f, 17.4f, detailPx)
    }

    /** 小票：锯齿下沿 + 两行。 */
    fun receipt() {
        path {
            moveTo(5.6f, 3.8f); lineTo(18.4f, 3.8f); lineTo(18.4f, 20.2f)
            lineTo(15.8f, 18.6f); lineTo(13.2f, 20.2f); lineTo(10.6f, 18.6f)
            lineTo(8.0f, 20.2f); lineTo(5.6f, 18.6f)
            close()
        }
        line(8.8f, 8.2f, 15.2f, 8.2f, detailPx)
        line(8.8f, 12.0f, 15.2f, 12.0f, detailPx)
        line(8.8f, 15.8f, 12.4f, 15.8f, detailPx)
    }

    /** 水果：圆润苹果 + 枝梗 + 单叶。 */
    fun fruit() {
        path {
            moveTo(12.0f, 8.4f)
            cubicTo(9.2f, 7.6f, 5.4f, 9.4f, 5.6f, 13.8f)
            cubicTo(5.8f, 18.0f, 8.6f, 20.2f, 11.2f, 19.6f)
            cubicTo(11.7f, 19.5f, 12.3f, 19.5f, 12.8f, 19.6f)
            cubicTo(15.4f, 20.2f, 18.2f, 18.0f, 18.4f, 13.8f)
            cubicTo(18.6f, 9.4f, 14.8f, 7.6f, 12.0f, 8.4f)
            close()
        }
        line(12.0f, 8.4f, 12.4f, 4.4f)
        path(detailPx) {
            moveTo(12.4f, 5.8f)
            cubicTo(14.8f, 4.4f, 17.2f, 5.2f, 16.4f, 7.2f)
            cubicTo(15.2f, 7.6f, 13.4f, 7.0f, 12.4f, 5.8f)
        }
    }

    /** 甜点蛋糕：纸杯蛋糕底 + 奶油顶 + 小樱桃。 */
    fun cake() {
        path {
            moveTo(6.4f, 13.2f); lineTo(17.6f, 13.2f)
            lineTo(16.2f, 19.8f); lineTo(7.8f, 19.8f); close()
        }
        path {
            moveTo(5.4f, 13.2f)
            cubicTo(5.2f, 10.2f, 8.2f, 8.4f, 12.0f, 8.4f)
            cubicTo(15.8f, 8.4f, 18.8f, 10.2f, 18.6f, 13.2f)
        }
        ring(12.0f, 6.0f, 1.8f)
        line(10.2f, 13.4f, 10.6f, 19.6f, detailPx)
        line(13.8f, 13.4f, 13.4f, 19.6f, detailPx)
    }

    /** 买菜做饭：长柄平底锅 + 锅内热气。 */
    fun cooking() {
        ring(9.8f, 13.4f, 5.6f)
        ring(9.8f, 13.4f, 2.8f, detailPx)
        line(14.6f, 10.2f, 20.2f, 5.8f)
        line(8.2f, 4.6f, 8.2f, 6.2f, detailPx)
        line(11.4f, 4.2f, 11.4f, 5.8f, detailPx)
    }

    /** 茶饮：陶瓷茶杯 + 杯托 + 热气弧线。 */
    fun tea() {
        path {
            moveTo(5.6f, 10.2f); lineTo(16.8f, 10.2f)
            cubicTo(16.8f, 15.2f, 14.4f, 17.6f, 11.2f, 17.6f)
            cubicTo(8.0f, 17.6f, 5.6f, 15.2f, 5.6f, 10.2f)
            close()
        }
        arc(17.0f, 13.0f, 2.2f, -85f, 170f)
        line(4.8f, 19.8f, 17.6f, 19.8f)
        line(9.6f, 5.2f, 9.6f, 7.6f, detailPx)
        line(12.8f, 4.6f, 12.8f, 7.4f, detailPx)
    }

    /** 美妆护肤：口红斜切膏体 + 两段管身。 */
    fun lipstick() {
        roundRect(8.2f, 13.2f, 7.6f, 7.0f, 1.4f)
        roundRect(9.2f, 9.8f, 5.6f, 3.4f, 0.8f, detailPx)
        path {
            moveTo(9.8f, 9.8f); lineTo(9.8f, 6.4f)
            lineTo(14.2f, 4.2f); lineTo(14.2f, 9.8f)
        }
    }

    /** 宠物：中央肉垫 + 四枚小脚趾。 */
    fun paw() {
        path {
            moveTo(7.4f, 16.4f)
            cubicTo(7.4f, 13.6f, 9.6f, 11.8f, 12.0f, 11.8f)
            cubicTo(14.4f, 11.8f, 16.6f, 13.6f, 16.6f, 16.4f)
            cubicTo(16.6f, 18.4f, 14.8f, 19.4f, 12.0f, 18.8f)
            cubicTo(9.2f, 19.4f, 7.4f, 18.4f, 7.4f, 16.4f)
            close()
        }
        ring(6.2f, 10.6f, 1.5f)
        ring(9.6f, 7.4f, 1.5f)
        ring(14.4f, 7.4f, 1.5f)
        ring(17.8f, 10.6f, 1.5f)
    }

    /** 加油充电：加油机方箱 + 油表窗 + 侧面油管。 */
    fun fuel() {
        roundRect(5.2f, 4.6f, 9.6f, 15.2f, 1.6f)
        roundRect(7.4f, 7.0f, 5.2f, 3.8f, 0.8f, detailPx)
        line(4.0f, 19.8f, 16.0f, 19.8f)
        path {
            moveTo(14.8f, 10.0f); lineTo(17.6f, 10.0f); lineTo(18.6f, 12.2f)
            lineTo(18.6f, 16.8f)
            cubicTo(18.6f, 18.4f, 16.4f, 18.4f, 16.4f, 16.6f)
            lineTo(16.4f, 13.0f)
        }
    }

    /** 机票飞行：斜飞客机轮廓。 */
    fun planeJet() {
        rotated(-38f) {
            path {
                moveTo(12.0f, 3.8f); lineTo(13.6f, 9.6f); lineTo(19.8f, 12.6f)
                lineTo(19.8f, 14.6f); lineTo(13.6f, 13.0f); lineTo(13.2f, 17.4f)
                lineTo(15.6f, 19.2f); lineTo(15.6f, 20.6f); lineTo(12.0f, 19.4f)
                lineTo(8.4f, 20.6f); lineTo(8.4f, 19.2f); lineTo(10.8f, 17.4f)
                lineTo(10.4f, 13.0f); lineTo(4.2f, 14.6f); lineTo(4.2f, 12.6f)
                lineTo(10.4f, 9.6f); close()
            }
        }
    }

    /** 停车过路：圆角方牌 + P 字母。 */
    fun parking() {
        roundRect(4.4f, 4.4f, 15.2f, 15.2f, 3.2f)
        line(9.4f, 8.0f, 9.4f, 16.4f)
        path {
            moveTo(9.4f, 8.0f); lineTo(13.0f, 8.0f)
            cubicTo(15.4f, 8.0f, 15.4f, 12.6f, 13.0f, 12.6f)
            lineTo(9.4f, 12.6f)
        }
    }

    /** 话费宽带：三道 Wi-Fi 弧线 + 原点。 */
    fun wifi() {
        arc(12.0f, 17.4f, 11.4f, 226f, 88f)
        arc(12.0f, 17.4f, 7.6f, 226f, 88f)
        arc(12.0f, 17.4f, 4.0f, 224f, 92f)
        dot(12.0f, 17.8f, 1.35f)
    }

    /** 维修家政：斜置开口扳手。 */
    fun wrench() {
        rotated(-45f) {
            path {
                moveTo(9.8f, 4.4f)
                cubicTo(7.4f, 5.2f, 6.8f, 8.4f, 9.4f, 10.2f)
                lineTo(9.4f, 19.0f)
                cubicTo(9.4f, 20.4f, 14.6f, 20.4f, 14.6f, 19.0f)
                lineTo(14.6f, 10.2f)
                cubicTo(17.2f, 8.4f, 16.6f, 5.2f, 14.2f, 4.4f)
                lineTo(14.2f, 7.8f); lineTo(12.0f, 8.8f); lineTo(9.8f, 7.8f); close()
            }
        }
    }

    /** 运动健身：横杠哑铃。 */
    fun dumbbell() {
        line(5.8f, 12.0f, 18.2f, 12.0f)
        roundRect(3.6f, 8.6f, 2.4f, 6.8f, 1.0f)
        roundRect(6.2f, 6.6f, 2.6f, 10.8f, 1.1f)
        roundRect(15.2f, 6.6f, 2.6f, 10.8f, 1.1f)
        roundRect(18.0f, 8.6f, 2.4f, 6.8f, 1.0f)
    }

    /** 演出音乐：双连八分音符。 */
    fun music() {
        path {
            moveTo(9.4f, 16.6f); lineTo(9.4f, 6.2f)
            lineTo(18.4f, 4.6f); lineTo(18.4f, 15.0f)
        }
        line(9.4f, 9.6f, 18.4f, 8.0f, detailPx)
        ring(7.4f, 16.8f, 2.2f)
        ring(16.4f, 15.2f, 2.2f)
    }

    /** AI / 工具软件：四边引脚芯片。 */
    fun cpu() {
        roundRect(6.6f, 6.6f, 10.8f, 10.8f, 2.0f)
        roundRect(9.8f, 9.8f, 4.4f, 4.4f, 0.8f, detailPx)
        line(9.6f, 3.8f, 9.6f, 6.4f, detailPx)
        line(14.4f, 3.8f, 14.4f, 6.4f, detailPx)
        line(9.6f, 17.6f, 9.6f, 20.2f, detailPx)
        line(14.4f, 17.6f, 14.4f, 20.2f, detailPx)
        line(3.8f, 9.6f, 6.4f, 9.6f, detailPx)
        line(3.8f, 14.4f, 6.4f, 14.4f, detailPx)
        line(17.6f, 9.6f, 20.2f, 9.6f, detailPx)
        line(17.6f, 14.4f, 20.2f, 14.4f, detailPx)
    }

    /** 影音会员：圆角屏幕 + 居中播放三角。 */
    fun playBox() {
        roundRect(3.8f, 5.6f, 16.4f, 12.8f, 3.0f)
        path {
            moveTo(10.2f, 9.2f); lineTo(15.4f, 12.0f); lineTo(10.2f, 14.8f); close()
        }
    }

    /** 家庭长辈：温暖心形轮廓。 */
    fun heartHand() {
        path {
            moveTo(12.0f, 19.4f)
            cubicTo(6.2f, 15.2f, 4.0f, 11.4f, 4.4f, 8.6f)
            cubicTo(4.8f, 5.8f, 8.2f, 4.8f, 10.8f, 7.0f)
            lineTo(12.0f, 8.2f)
            lineTo(13.2f, 7.0f)
            cubicTo(15.8f, 4.8f, 19.2f, 5.8f, 19.6f, 8.6f)
            cubicTo(20.0f, 11.4f, 17.8f, 15.2f, 12.0f, 19.4f)
            close()
        }
    }

    /** 体检保险：盾牌轮廓 + 居中十字。 */
    fun shieldPlus() {
        path {
            moveTo(12.0f, 3.8f)
            lineTo(18.6f, 6.2f)
            lineTo(18.6f, 11.8f)
            cubicTo(18.6f, 16.0f, 15.4f, 18.8f, 12.0f, 20.4f)
            cubicTo(8.6f, 18.8f, 5.4f, 16.0f, 5.4f, 11.8f)
            lineTo(5.4f, 6.2f)
            close()
        }
        line(12.0f, 8.8f, 12.0f, 14.8f, detailPx)
        line(9.0f, 11.8f, 15.0f, 11.8f, detailPx)
    }

    /** 外卖：配送餐箱 + 骑行车轮轮廓。 */
    fun scooter() {
        roundRect(4.4f, 6.2f, 7.6f, 6.4f, 1.4f)
        path {
            moveTo(4.0f, 15.8f); lineTo(12.4f, 15.8f)
            lineTo(15.2f, 8.8f); lineTo(18.0f, 8.8f)
        }
        ring(6.8f, 17.6f, 2.2f)
        ring(17.6f, 17.6f, 2.2f)
    }

    /** 堂食 / 食堂餐盘：掀开钟形餐盖。 */
    fun plate() {
        line(10.8f, 6.2f, 13.2f, 6.2f)
        path {
            moveTo(4.8f, 15.2f)
            cubicTo(4.8f, 10.2f, 8.0f, 7.8f, 12.0f, 7.8f)
            cubicTo(16.0f, 7.8f, 19.2f, 10.2f, 19.2f, 15.2f)
            close()
        }
        line(3.6f, 18.2f, 20.4f, 18.2f)
    }

    /** 火锅烧烤：带双耳圆锅 + 两缕热气。 */
    fun hotpot() {
        path {
            moveTo(5.2f, 10.6f); lineTo(18.8f, 10.6f)
            cubicTo(18.6f, 16.0f, 15.8f, 18.8f, 12.0f, 18.8f)
            cubicTo(8.2f, 18.8f, 5.4f, 16.0f, 5.2f, 10.6f)
            close()
        }
        line(3.2f, 12.0f, 5.2f, 12.0f, detailPx)
        line(18.8f, 12.0f, 20.8f, 12.0f, detailPx)
        line(9.4f, 5.2f, 9.4f, 8.2f, detailPx)
        line(14.6f, 5.2f, 14.6f, 8.2f, detailPx)
    }

    /** 乳品早餐饮品：尖顶纸盒牛奶。 */
    fun milk() {
        path {
            moveTo(8.2f, 4.4f); lineTo(15.8f, 4.4f)
            lineTo(17.2f, 8.4f); lineTo(17.2f, 19.8f)
            lineTo(6.8f, 19.8f); lineTo(6.8f, 8.4f)
            close()
        }
        line(6.8f, 8.4f, 17.2f, 8.4f, detailPx)
        roundRect(9.2f, 11.4f, 5.6f, 5.0f, 1.0f, detailPx)
    }

    /** 鞋靴：侧视运动鞋轮廓。 */
    fun shoe() {
        path {
            moveTo(4.2f, 16.8f); lineTo(20.0f, 16.8f)
            cubicTo(20.2f, 14.6f, 18.8f, 13.6f, 16.2f, 13.0f)
            lineTo(12.2f, 9.2f); lineTo(9.8f, 10.6f)
            cubicTo(8.4f, 10.6f, 7.2f, 9.6f, 6.2f, 8.4f)
            lineTo(4.2f, 11.2f)
            close()
        }
        line(4.4f, 19.2f, 19.8f, 19.2f, detailPx)
    }

    /** 箱包配饰：梯形手提包 + 弧形提手。 */
    fun handbag() {
        path {
            moveTo(5.6f, 9.4f); lineTo(18.4f, 9.4f)
            lineTo(19.6f, 19.6f); lineTo(4.4f, 19.6f)
            close()
        }
        path {
            moveTo(8.8f, 9.4f)
            cubicTo(8.8f, 4.8f, 15.2f, 4.8f, 15.2f, 9.4f)
        }
        line(10.2f, 13.0f, 13.8f, 13.0f, detailPx)
    }

    /** 首饰眼镜 / 眼科：双圆镜框 + 鼻梁横杆。 */
    fun glasses() {
        ring(7.2f, 13.4f, 3.4f)
        ring(16.8f, 13.4f, 3.4f)
        line(10.6f, 13.0f, 13.4f, 13.0f)
        line(3.8f, 12.6f, 5.2f, 8.4f, detailPx)
        line(20.2f, 12.6f, 18.8f, 8.4f, detailPx)
    }

    /** 家用电器 / 数码配件：双脚插头。 */
    fun plug() {
        line(9.6f, 4.0f, 9.6f, 8.2f)
        line(14.4f, 4.0f, 14.4f, 8.2f)
        path {
            moveTo(7.2f, 8.2f); lineTo(16.8f, 8.2f)
            lineTo(16.8f, 12.2f)
            cubicTo(16.8f, 15.0f, 14.6f, 16.8f, 12.0f, 16.8f)
            cubicTo(9.4f, 16.8f, 7.2f, 15.0f, 7.2f, 12.2f)
            close()
        }
        line(12.0f, 16.8f, 12.0f, 20.6f)
    }

    /** 清洁纸品 / 个人洗护：按压喷雾瓶。 */
    fun spray() {
        roundRect(7.4f, 10.0f, 8.2f, 10.6f, 2.2f)
        line(11.5f, 6.2f, 11.5f, 10.0f)
        line(9.2f, 6.2f, 16.2f, 6.2f)
        line(17.8f, 5.2f, 19.6f, 4.4f, detailPx)
        line(17.8f, 7.4f, 19.6f, 8.2f, detailPx)
    }

    /** 理发护理：交叉剪刀双环。 */
    fun scissors() {
        ring(7.2f, 17.2f, 2.4f)
        ring(16.8f, 17.2f, 2.4f)
        line(8.8f, 15.2f, 17.2f, 4.6f)
        line(15.2f, 15.2f, 6.8f, 4.6f)
    }

    /** 车辆养护 / 租车：正面小汽车，车顶 + 大灯 + 轮拱。 */
    fun car() {
        path {
            moveTo(5.6f, 11.2f); lineTo(7.4f, 6.4f); lineTo(16.6f, 6.4f)
            lineTo(18.4f, 11.2f); lineTo(19.6f, 11.8f); lineTo(19.6f, 17.0f)
            lineTo(4.4f, 17.0f); lineTo(4.4f, 11.8f); close()
        }
        line(6.2f, 11.4f, 17.8f, 11.4f, detailPx)
        dot(7.6f, 14.2f, 0.9f)
        dot(16.4f, 14.2f, 0.9f)
        line(6.0f, 17.0f, 6.0f, 19.6f)
        line(18.0f, 17.0f, 18.0f, 19.6f)
    }

    /** 洗车美容：水滴落向车身轮廓。 */
    fun carWash() {
        path(detailPx) {
            moveTo(12.0f, 3.6f)
            cubicTo(14.4f, 6.4f, 14.4f, 8.6f, 12.0f, 8.6f)
            cubicTo(9.6f, 8.6f, 9.6f, 6.4f, 12.0f, 3.6f)
        }
        roundRect(4.6f, 12.0f, 14.8f, 5.4f, 2.0f)
        line(6.8f, 17.4f, 6.8f, 19.8f)
        line(17.2f, 17.4f, 17.2f, 19.8f)
    }

    /** 轮渡船票：船体 + 船舱 + 水波线。 */
    fun ship() {
        roundRect(8.4f, 5.0f, 7.2f, 5.4f, 1.2f)
        path {
            moveTo(4.2f, 10.6f); lineTo(19.8f, 10.6f)
            lineTo(17.6f, 16.6f); lineTo(6.4f, 16.6f); close()
        }
        path(detailPx) {
            moveTo(3.8f, 19.6f)
            cubicTo(6.4f, 18.2f, 9.2f, 21.0f, 12.0f, 19.6f)
            cubicTo(14.8f, 18.2f, 17.6f, 21.0f, 20.2f, 19.6f)
        }
    }

    /** 洗衣保洁：滚筒洗衣机方框 + 圆门。 */
    fun washer() {
        roundRect(4.8f, 3.6f, 14.4f, 16.8f, 2.4f)
        line(4.8f, 7.6f, 19.2f, 7.6f, detailPx)
        dot(8.0f, 5.6f, 0.8f)
        dot(10.6f, 5.6f, 0.8f)
        ring(12.0f, 13.8f, 3.8f)
    }

    /** 快递跑腿 / 搬家：侧视厢式货车。 */
    fun truck() {
        roundRect(3.6f, 6.8f, 10.8f, 9.6f, 1.6f)
        path {
            moveTo(14.4f, 9.4f); lineTo(18.2f, 9.4f)
            lineTo(20.4f, 12.4f); lineTo(20.4f, 16.4f)
            lineTo(14.4f, 16.4f)
        }
        ring(7.4f, 17.6f, 1.9f)
        ring(17.2f, 17.6f, 1.9f)
    }

    /** 燃气费用：简约火苗外轮廓 + 内焰。 */
    fun flame() {
        path {
            moveTo(12.0f, 3.6f)
            cubicTo(17.2f, 8.2f, 18.4f, 12.6f, 17.2f, 16.2f)
            cubicTo(16.2f, 19.0f, 14.2f, 20.4f, 12.0f, 20.4f)
            cubicTo(9.8f, 20.4f, 7.8f, 19.0f, 6.8f, 16.2f)
            cubicTo(5.6f, 12.6f, 7.4f, 9.2f, 12.0f, 3.6f)
            close()
        }
        path(detailPx) {
            moveTo(12.0f, 11.4f)
            cubicTo(14.0f, 13.4f, 14.0f, 16.8f, 12.0f, 17.4f)
            cubicTo(10.0f, 16.8f, 10.0f, 13.4f, 12.0f, 11.4f)
        }
    }

    /** 酒店住宿 / 床品布艺：床架 + 枕头。 */
    fun bed() {
        line(3.8f, 7.2f, 3.8f, 18.8f)
        line(20.2f, 11.8f, 20.2f, 18.8f)
        line(3.8f, 15.8f, 20.2f, 15.8f)
        roundRect(5.8f, 10.2f, 4.4f, 3.0f, 1.0f, detailPx)
        path {
            moveTo(10.8f, 11.0f); lineTo(18.2f, 11.0f)
            cubicTo(19.4f, 11.0f, 20.2f, 12.0f, 20.2f, 13.4f)
            lineTo(20.2f, 15.8f)
        }
    }

    /** 物业费用 / 住院 / 校园：高层建筑窗格。 */
    fun building() {
        roundRect(5.2f, 4.0f, 13.6f, 16.4f, 1.8f)
        line(3.6f, 20.4f, 20.4f, 20.4f)
        line(8.8f, 8.2f, 10.4f, 8.2f, detailPx)
        line(13.6f, 8.2f, 15.2f, 8.2f, detailPx)
        line(8.8f, 12.0f, 10.4f, 12.0f, detailPx)
        line(13.6f, 12.0f, 15.2f, 12.0f, detailPx)
        roundRect(10.4f, 15.4f, 3.2f, 5.0f, 0.6f, detailPx)
    }

    /** 户外露营：三角帐篷 + 门帘开角。 */
    fun tent() {
        path {
            moveTo(12.0f, 4.6f); lineTo(20.2f, 19.0f)
            lineTo(3.8f, 19.0f); close()
        }
        path(detailPx) {
            moveTo(9.4f, 19.0f); lineTo(12.0f, 13.0f); lineTo(14.6f, 19.0f)
        }
    }

    /** 桌游密室：圆角骰子 + 三点。 */
    fun dice() {
        roundRect(4.6f, 4.6f, 14.8f, 14.8f, 3.2f)
        dot(8.6f, 8.6f, 1.1f)
        dot(12.0f, 12.0f, 1.1f)
        dot(15.4f, 15.4f, 1.1f)
    }

    /** 手作收藏：调色盘弧形 + 三个点位。 */
    fun palette() {
        path {
            moveTo(12.0f, 4.0f)
            cubicTo(17.2f, 4.0f, 20.4f, 7.6f, 20.0f, 12.2f)
            cubicTo(19.6f, 15.2f, 16.6f, 15.0f, 15.0f, 15.6f)
            cubicTo(13.8f, 16.0f, 14.8f, 19.8f, 11.8f, 20.0f)
            cubicTo(7.0f, 20.2f, 4.0f, 16.6f, 4.0f, 12.0f)
            cubicTo(4.0f, 7.2f, 7.6f, 4.0f, 12.0f, 4.0f)
            close()
        }
        dot(8.6f, 9.4f, 1.0f)
        dot(12.6f, 7.8f, 1.0f)
        dot(7.8f, 13.6f, 1.0f)
    }

    /** 婚礼随礼：指环 + 菱形钻面。 */
    fun ringIcon() {
        ring(12.0f, 14.4f, 5.4f)
        path {
            moveTo(9.4f, 7.2f); lineTo(12.0f, 4.4f)
            lineTo(14.6f, 7.2f); lineTo(12.0f, 9.2f); close()
        }
    }

    /** 口腔牙科：简约双根牙齿轮廓。 */
    fun tooth() {
        path {
            moveTo(7.2f, 5.2f)
            cubicTo(9.2f, 4.4f, 11.2f, 5.4f, 12.0f, 6.2f)
            cubicTo(12.8f, 5.4f, 14.8f, 4.4f, 16.8f, 5.2f)
            cubicTo(19.2f, 6.2f, 19.0f, 10.6f, 17.6f, 14.6f)
            lineTo(16.2f, 19.6f)
            cubicTo(15.8f, 20.4f, 14.6f, 20.4f, 14.2f, 19.4f)
            lineTo(12.0f, 14.8f)
            lineTo(9.8f, 19.4f)
            cubicTo(9.4f, 20.4f, 8.2f, 20.4f, 7.8f, 19.6f)
            lineTo(6.4f, 14.6f)
            cubicTo(5.0f, 10.6f, 4.8f, 6.2f, 7.2f, 5.2f)
            close()
        }
    }

    /** 疫苗 / 康复：斜置针筒。 */
    fun syringe() {
        rotated(-45f) {
            roundRect(9.8f, 6.4f, 4.4f, 10.2f, 1.0f)
            line(12.0f, 2.8f, 12.0f, 6.4f)
            line(9.6f, 2.8f, 14.4f, 2.8f, detailPx)
            line(12.0f, 16.6f, 12.0f, 20.8f)
            line(9.8f, 10.2f, 12.6f, 10.2f, detailPx)
            line(9.8f, 13.0f, 12.6f, 13.0f, detailPx)
        }
    }

    /** 学习教育：博士帽菱形 + 帽檐流苏。 */
    fun gradCap() {
        path {
            moveTo(3.2f, 10.0f); lineTo(12.0f, 5.6f)
            lineTo(20.8f, 10.0f); lineTo(12.0f, 14.4f); close()
        }
        path {
            moveTo(6.8f, 12.0f); lineTo(6.8f, 16.6f)
            cubicTo(8.8f, 18.6f, 15.2f, 18.6f, 17.2f, 16.6f)
            lineTo(17.2f, 12.0f)
        }
        line(20.0f, 10.4f, 20.0f, 16.4f, detailPx)
    }

    /** 家庭照护 / 母婴：圆润笑脸 + 小芽发梢。 */
    fun baby() {
        ring(12.0f, 13.0f, 6.8f)
        path(detailPx) {
            moveTo(12.0f, 6.2f)
            cubicTo(11.6f, 4.0f, 13.6f, 3.6f, 14.6f, 4.6f)
        }
        dot(9.6f, 12.4f, 0.9f)
        dot(14.4f, 12.4f, 0.9f)
        arc(12.0f, 14.0f, 2.4f, 20f, 140f, detailPx)
    }

    /** 域名托管 / 语言学习：经纬地球。 */
    fun globe() {
        ring(12.0f, 12.0f, 8.2f)
        path(detailPx) {
            moveTo(12.0f, 3.8f)
            cubicTo(15.2f, 7.6f, 15.2f, 16.4f, 12.0f, 20.2f)
            cubicTo(8.8f, 16.4f, 8.8f, 7.6f, 12.0f, 3.8f)
        }
        line(4.0f, 12.0f, 20.0f, 12.0f, detailPx)
    }

    /** 安全工具 / 商业保险：盾牌内小锁孔。 */
    fun lockShield() {
        path {
            moveTo(12.0f, 3.8f); lineTo(18.6f, 6.2f); lineTo(18.6f, 11.8f)
            cubicTo(18.6f, 16.0f, 15.4f, 18.8f, 12.0f, 20.4f)
            cubicTo(8.6f, 18.8f, 5.4f, 16.0f, 5.4f, 11.8f)
            lineTo(5.4f, 6.2f); close()
        }
        roundRect(9.8f, 11.2f, 4.4f, 3.8f, 0.8f, detailPx)
        path(detailPx) {
            moveTo(10.6f, 11.2f)
            cubicTo(10.6f, 9.0f, 13.4f, 9.0f, 13.4f, 11.2f)
        }
    }

    /** 经营与交易 / 购物会员：波浪店篷 + 店面门框。 */
    fun store() {
        path {
            moveTo(4.2f, 8.8f); lineTo(5.8f, 4.8f); lineTo(18.2f, 4.8f)
            lineTo(19.8f, 8.8f); close()
        }
        path {
            moveTo(5.4f, 9.0f); lineTo(5.4f, 19.6f)
            lineTo(18.6f, 19.6f); lineTo(18.6f, 9.0f)
        }
        roundRect(9.8f, 13.6f, 4.4f, 6.0f, 0.6f, detailPx)
    }

    /** 获奖 / 绩效：双耳奖杯。 */
    fun trophy() {
        path {
            moveTo(7.4f, 5.2f); lineTo(16.6f, 5.2f)
            lineTo(16.0f, 11.4f)
            cubicTo(15.6f, 14.0f, 14.0f, 15.4f, 12.0f, 15.4f)
            cubicTo(10.0f, 15.4f, 8.4f, 14.0f, 8.0f, 11.4f)
            close()
        }
        path(detailPx) {
            moveTo(7.4f, 6.8f); lineTo(4.8f, 6.8f); lineTo(4.8f, 9.6f)
            cubicTo(4.8f, 11.0f, 6.2f, 11.6f, 7.8f, 11.4f)
        }
        path(detailPx) {
            moveTo(16.6f, 6.8f); lineTo(19.2f, 6.8f); lineTo(19.2f, 9.6f)
            cubicTo(19.2f, 11.0f, 17.8f, 11.6f, 16.2f, 11.4f)
        }
        line(12.0f, 15.4f, 12.0f, 19.6f)
        line(8.2f, 19.6f, 15.8f, 19.6f)
    }

    /** 内容创作 / 平台奖励：四角星芒。 */
    fun sparkles() {
        path {
            moveTo(12.0f, 3.8f); lineTo(14.0f, 10.0f); lineTo(20.2f, 12.0f)
            lineTo(14.0f, 14.0f); lineTo(12.0f, 20.2f); lineTo(10.0f, 14.0f)
            lineTo(3.8f, 12.0f); lineTo(10.0f, 10.0f); close()
        }
        line(17.8f, 4.6f, 17.8f, 7.4f, detailPx)
        line(16.4f, 6.0f, 19.2f, 6.0f, detailPx)
    }

    /** 隐私明文展示：眼睛轮廓 + 瞳孔。 */
    fun eye() {
        path {
            moveTo(2.8f, 12.0f)
            cubicTo(5.6f, 7.4f, 9.2f, 6.2f, 12.0f, 6.2f)
            cubicTo(14.8f, 6.2f, 18.4f, 7.4f, 21.2f, 12.0f)
            cubicTo(18.4f, 16.6f, 14.8f, 17.8f, 12.0f, 17.8f)
            cubicTo(9.2f, 17.8f, 5.6f, 16.6f, 2.8f, 12.0f)
            close()
        }
        ring(12.0f, 12.0f, 2.5f)
    }

    /** 隐私遮罩展示：睁眼轮廓 + 斜杠。 */
    fun eyeOff() {
        path {
            moveTo(3.2f, 12.0f)
            cubicTo(5.8f, 7.6f, 9.2f, 6.4f, 12.0f, 6.4f)
            cubicTo(14.8f, 6.4f, 18.2f, 7.6f, 20.8f, 12.0f)
        }
        path(detailPx) {
            moveTo(5.0f, 14.6f)
            cubicTo(7.4f, 17.0f, 9.8f, 17.6f, 12.0f, 17.6f)
            cubicTo(14.2f, 17.6f, 16.6f, 17.0f, 19.0f, 14.6f)
        }
        line(4.0f, 4.0f, 20.0f, 20.0f)
    }

    /** 导出 / 分享长图：向上箭头 + 托盘。 */
    fun share() {
        line(12.0f, 15.0f, 12.0f, 4.6f)
        path {
            moveTo(8.2f, 8.2f); lineTo(12.0f, 4.4f); lineTo(15.8f, 8.2f)
        }
        path {
            moveTo(5.0f, 14.0f); lineTo(5.0f, 19.0f); lineTo(19.0f, 19.0f); lineTo(19.0f, 14.0f)
        }
    }

    /** 附件照片 / 小票选图：圆角相框 + 山峰太阳。 */
    fun image() {
        roundRect(3.6f, 4.8f, 16.8f, 14.4f, 2.2f)
        dot(8.4f, 9.4f, 1.15f)
        path(detailPx) {
            moveTo(5.2f, 17.0f); lineTo(10.0f, 12.2f); lineTo(13.2f, 15.0f)
            lineTo(15.6f, 12.8f); lineTo(18.8f, 17.0f)
        }
    }

    /** 列表排序切换：双向升降箭头。 */
    fun sort() {
        line(8.2f, 5.2f, 8.2f, 18.8f)
        path { moveTo(5.4f, 8.0f); lineTo(8.2f, 5.0f); lineTo(11.0f, 8.0f) }
        line(15.8f, 5.2f, 15.8f, 18.8f)
        path { moveTo(13.0f, 16.0f); lineTo(15.8f, 19.0f); lineTo(18.6f, 16.0f) }
    }

    /** 生物识别指纹：同心指纹纹路。 */
    fun fingerprint() {
        arc(12.0f, 12.2f, 7.6f, 210f, 140f)
        arc(12.0f, 12.2f, 5.2f, 195f, 175f)
        arc(12.0f, 12.2f, 2.8f, 190f, 190f)
        line(12.0f, 11.5f, 12.0f, 18.8f)
        arc(12.0f, 14.2f, 5.2f, 25f, 65f, detailPx)
    }
}
