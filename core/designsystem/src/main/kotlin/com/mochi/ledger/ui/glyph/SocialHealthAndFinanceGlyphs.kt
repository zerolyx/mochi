package com.mochi.ledger.ui.glyph

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mochi.ledger.ui.GlyphScope

internal fun GlyphScope.redEnvelope() {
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
internal fun GlyphScope.gift() {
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
internal fun GlyphScope.clink() {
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
internal fun GlyphScope.medicalKit() {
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
internal fun GlyphScope.pill() {
    rotated(-35f) {
        roundRect(3.6f, 9.2f, 16.8f, 5.6f, 2.8f)
        line(12.0f, 9.2f, 12.0f, 14.8f, detailPx)
    }
}

/** 门诊：听诊器，U 形管 + 耳件 + 胸件。 */
internal fun GlyphScope.stethoscope() {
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
internal fun GlyphScope.banknote() {
    roundRect(3.4f, 6.6f, 17.2f, 10.8f, 2.0f)
    line(12.0f, 9.2f, 12.0f, 15.2f)
    line(9.2f, 11.2f, 14.8f, 11.2f, detailPx)
    line(9.2f, 13.4f, 14.8f, 13.4f, detailPx)
    line(9.8f, 9.2f, 12.0f, 11.4f, detailPx)
    line(14.2f, 9.2f, 12.0f, 11.4f, detailPx)
}

/** 工作：公文包 + 提手 + 锁扣。 */
internal fun GlyphScope.briefcase() {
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
internal fun GlyphScope.coinSprout() {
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
internal fun GlyphScope.savingsJar() {
    roundRect(6.2f, 8.4f, 11.6f, 11.4f, 2.8f)
    roundRect(7.4f, 4.8f, 9.2f, 2.8f, 1.0f)
    line(8.2f, 7.6f, 8.2f, 8.8f, detailPx)
    line(15.8f, 7.6f, 15.8f, 8.8f, detailPx)
    line(8.8f, 12.2f, 15.2f, 12.2f, detailPx)
}

/** 利息：铜钱里的百分号。 */
internal fun GlyphScope.percentCoin() {
    ring(12.0f, 12.0f, 5.6f)
    ring(9.4f, 9.4f, 1.2f)
    ring(14.6f, 14.6f, 1.2f)
    line(9.0f, 15.0f, 15.0f, 9.0f)
}

/** 咖啡：带把手的杯子 + 两道热气。 */
internal fun GlyphScope.coffee() {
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
internal fun GlyphScope.book() {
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
internal fun GlyphScope.heartPulse() {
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
internal fun GlyphScope.tag() {
    path {
        moveTo(11.2f, 4.4f); lineTo(19.6f, 4.4f); lineTo(19.6f, 12.8f)
        lineTo(11.6f, 20.4f); lineTo(3.8f, 12.6f)
        close()
    }
    ring(15.4f, 8.6f, 1.15f, detailPx)
}

/** 分类：带页签的文件夹；比“窗口”更像在整理东西。 */
internal fun GlyphScope.folder() {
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
internal fun GlyphScope.pie() {
    arc(12.0f, 12.0f, 7.4f, 0f, 300f)
    line(12.0f, 12.0f, 19.4f, 12.0f)
    line(12.0f, 12.0f, 15.7f, 5.6f)
    dot(12.0f, 12.0f, 1.0f)
}

// ------------------------------------------------------------ 账户

/** 钱包：对折钱包 + 搭扣。 */
internal fun GlyphScope.wallet() {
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
internal fun GlyphScope.bank() {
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
internal fun GlyphScope.card() {
    roundRect(3.6f, 6.2f, 16.8f, 11.6f, 2.2f)
    line(3.6f, 9.2f, 20.4f, 9.2f, detailPx)
    roundRect(6.6f, 11.8f, 3.4f, 2.6f, 0.6f, detailPx)
    line(13.0f, 13.4f, 17.4f, 13.4f, detailPx)
}

/** 信用卡：卡面 + 芯片 + 右侧感应弧。 */
internal fun GlyphScope.creditCard() {
    roundRect(3.4f, 6.2f, 17.2f, 11.8f, 2.2f)
    line(3.4f, 9.2f, 20.6f, 9.2f, detailPx)
    roundRect(6.4f, 11.8f, 3.2f, 2.4f, 0.6f, detailPx)
    arc(16.6f, 13.6f, 1.2f, -55f, 110f, detailPx)
    arc(16.6f, 13.6f, 2.2f, -55f, 110f, detailPx)
}

/** 现金：一张带人民币符号的钞票 + 一枚硬币。 */
internal fun GlyphScope.cash() {
    roundRect(3.8f, 7.0f, 15.0f, 9.2f, 1.8f)
    ring(17.6f, 17.2f, 3.2f)
    line(10.6f, 9.4f, 10.6f, 13.8f, detailPx)
    line(8.6f, 11.0f, 12.6f, 11.0f, detailPx)
    line(8.6f, 12.6f, 12.6f, 12.6f, detailPx)
    line(9.0f, 9.4f, 10.6f, 11.0f, detailPx)
    line(12.2f, 9.4f, 10.6f, 11.0f, detailPx)
}

/** 投资：铜钱里一条上扬折线。 */
internal fun GlyphScope.investment() {
    ring(12.0f, 12.0f, 6.0f)
    path {
        moveTo(7.2f, 14.6f); lineTo(10.2f, 11.6f); lineTo(12.4f, 13.4f); lineTo(16.8f, 8.8f)
        moveTo(13.4f, 8.8f); lineTo(16.8f, 8.8f); lineTo(16.8f, 12.2f)
    }
}

/** 应收：铜钱里一支指向左下的箭头。 */
internal fun GlyphScope.receivable() {
    ring(12.0f, 12.0f, 6.0f)
    line(16.4f, 7.6f, 8.8f, 15.2f)
    line(8.8f, 15.2f, 11.6f, 14.8f)
    line(8.8f, 15.2f, 9.2f, 12.4f)
}

/** 应付：铜钱里一支指向右上的箭头。 */
internal fun GlyphScope.payable() {
    ring(12.0f, 12.0f, 6.0f)
    line(7.6f, 16.4f, 15.2f, 8.8f)
    line(15.2f, 8.8f, 12.4f, 9.2f)
    line(15.2f, 8.8f, 14.8f, 11.6f)
}

// ------------------------------------------------------------ 界面零件

/** 底部导航：微翘屋檐 + 门。 */

internal fun GlyphScope.palette() {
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
internal fun GlyphScope.ringIcon() {
    ring(12.0f, 14.4f, 5.4f)
    path {
        moveTo(9.4f, 7.2f); lineTo(12.0f, 4.4f)
        lineTo(14.6f, 7.2f); lineTo(12.0f, 9.2f); close()
    }
}

/** 口腔牙科：简约双根牙齿轮廓。 */
internal fun GlyphScope.tooth() {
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
internal fun GlyphScope.syringe() {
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
internal fun GlyphScope.gradCap() {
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
internal fun GlyphScope.baby() {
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
internal fun GlyphScope.globe() {
    ring(12.0f, 12.0f, 8.2f)
    path(detailPx) {
        moveTo(12.0f, 3.8f)
        cubicTo(15.2f, 7.6f, 15.2f, 16.4f, 12.0f, 20.2f)
        cubicTo(8.8f, 16.4f, 8.8f, 7.6f, 12.0f, 3.8f)
    }
    line(4.0f, 12.0f, 20.0f, 12.0f, detailPx)
}

/** 安全工具 / 商业保险：盾牌内小锁孔。 */
internal fun GlyphScope.lockShield() {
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
internal fun GlyphScope.store() {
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
internal fun GlyphScope.trophy() {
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
internal fun GlyphScope.sparkles() {
    path {
        moveTo(12.0f, 3.8f); lineTo(14.0f, 10.0f); lineTo(20.2f, 12.0f)
        lineTo(14.0f, 14.0f); lineTo(12.0f, 20.2f); lineTo(10.0f, 14.0f)
        lineTo(3.8f, 12.0f); lineTo(10.0f, 10.0f); close()
    }
    line(17.8f, 4.6f, 17.8f, 7.4f, detailPx)
    line(16.4f, 6.0f, 19.2f, 6.0f, detailPx)
}
