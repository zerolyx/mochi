package com.mochi.ledger.ui.glyph

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mochi.ledger.ui.GlyphScope

/** 餐饮：一只盛了米饭的碗 + 一双斜搁的筷子。 */
internal fun GlyphScope.bowl() {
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
internal fun GlyphScope.breakfast() {
    roundRect(4.2f, 7.2f, 15.6f, 3.2f, 1.6f)
    line(10.8f, 5.2f, 13.2f, 5.2f, detailPx)
    roundRect(4.6f, 10.4f, 14.8f, 9.2f, 2.4f)
    line(4.6f, 13.6f, 19.4f, 13.6f, detailPx)
    line(4.6f, 16.8f, 19.4f, 16.8f, detailPx)
    line(4.6f, 11.8f, 2.8f, 11.8f, detailPx)
    line(19.4f, 11.8f, 21.2f, 11.8f, detailPx)
}

/** 午餐：分格便当盒。 */
internal fun GlyphScope.bento() {
    roundRect(3.8f, 6.2f, 16.4f, 12.2f, 3.0f)
    line(11.4f, 6.2f, 11.4f, 18.4f, detailPx)
    line(11.4f, 12.3f, 20.2f, 12.3f, detailPx)
    ring(7.6f, 12.3f, 1.9f, detailPx)
}

/** 晚餐：圆盘配左右刀叉。 */
internal fun GlyphScope.dinner() {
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
internal fun GlyphScope.drink() {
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
internal fun GlyphScope.skewer() {
    line(6.2f, 20.6f, 17.8f, 3.4f)
    ring(9.0f, 15.4f, 2.2f)
    ring(12.0f, 11.0f, 2.2f)
    ring(15.0f, 6.6f, 2.2f)
}

/** 购物：帆布托特袋，带提手和侧缝。 */
internal fun GlyphScope.tote() {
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
internal fun GlyphScope.bottle() {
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
internal fun GlyphScope.shirt() {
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
internal fun GlyphScope.phone() {
    roundRect(6.8f, 3.2f, 10.4f, 17.6f, 2.8f)
    line(10.6f, 5.4f, 13.4f, 5.4f, detailPx)
    dot(12.0f, 18.2f, 0.7f)
}

/** 公交：正面公交车，车顶路牌 + 挡风玻璃 + 后视镜 + 轮子。 */

internal fun GlyphScope.fruit() {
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
internal fun GlyphScope.cake() {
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
internal fun GlyphScope.cooking() {
    ring(9.8f, 13.4f, 5.6f)
    ring(9.8f, 13.4f, 2.8f, detailPx)
    line(14.6f, 10.2f, 20.2f, 5.8f)
    line(8.2f, 4.6f, 8.2f, 6.2f, detailPx)
    line(11.4f, 4.2f, 11.4f, 5.8f, detailPx)
}

/** 茶饮：陶瓷茶杯 + 杯托 + 热气弧线。 */
internal fun GlyphScope.tea() {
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
internal fun GlyphScope.lipstick() {
    roundRect(8.2f, 13.2f, 7.6f, 7.0f, 1.4f)
    roundRect(9.2f, 9.8f, 5.6f, 3.4f, 0.8f, detailPx)
    path {
        moveTo(9.8f, 9.8f); lineTo(9.8f, 6.4f)
        lineTo(14.2f, 4.2f); lineTo(14.2f, 9.8f)
    }
}

/** 宠物：中央肉垫 + 四枚小脚趾。 */
internal fun GlyphScope.paw() {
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
internal fun GlyphScope.fuel() {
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
internal fun GlyphScope.planeJet() {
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
internal fun GlyphScope.parking() {
    roundRect(4.4f, 4.4f, 15.2f, 15.2f, 3.2f)
    line(9.4f, 8.0f, 9.4f, 16.4f)
    path {
        moveTo(9.4f, 8.0f); lineTo(13.0f, 8.0f)
        cubicTo(15.4f, 8.0f, 15.4f, 12.6f, 13.0f, 12.6f)
        lineTo(9.4f, 12.6f)
    }
}

/** 话费宽带：三道 Wi-Fi 弧线 + 原点。 */
internal fun GlyphScope.wifi() {
    arc(12.0f, 17.4f, 11.4f, 226f, 88f)
    arc(12.0f, 17.4f, 7.6f, 226f, 88f)
    arc(12.0f, 17.4f, 4.0f, 224f, 92f)
    dot(12.0f, 17.8f, 1.35f)
}

/** 维修家政：斜置开口扳手。 */
internal fun GlyphScope.wrench() {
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
internal fun GlyphScope.dumbbell() {
    line(5.8f, 12.0f, 18.2f, 12.0f)
    roundRect(3.6f, 8.6f, 2.4f, 6.8f, 1.0f)
    roundRect(6.2f, 6.6f, 2.6f, 10.8f, 1.1f)
    roundRect(15.2f, 6.6f, 2.6f, 10.8f, 1.1f)
    roundRect(18.0f, 8.6f, 2.4f, 6.8f, 1.0f)
}

/** 演出音乐：双连八分音符。 */
internal fun GlyphScope.music() {
    path {
        moveTo(9.4f, 16.6f); lineTo(9.4f, 6.2f)
        lineTo(18.4f, 4.6f); lineTo(18.4f, 15.0f)
    }
    line(9.4f, 9.6f, 18.4f, 8.0f, detailPx)
    ring(7.4f, 16.8f, 2.2f)
    ring(16.4f, 15.2f, 2.2f)
}

/** AI / 工具软件：四边引脚芯片。 */
internal fun GlyphScope.cpu() {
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
internal fun GlyphScope.playBox() {
    roundRect(3.8f, 5.6f, 16.4f, 12.8f, 3.0f)
    path {
        moveTo(10.2f, 9.2f); lineTo(15.4f, 12.0f); lineTo(10.2f, 14.8f); close()
    }
}

/** 家庭长辈：温暖心形轮廓。 */
internal fun GlyphScope.heartHand() {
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
internal fun GlyphScope.shieldPlus() {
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
internal fun GlyphScope.scooter() {
    roundRect(4.4f, 6.2f, 7.6f, 6.4f, 1.4f)
    path {
        moveTo(4.0f, 15.8f); lineTo(12.4f, 15.8f)
        lineTo(15.2f, 8.8f); lineTo(18.0f, 8.8f)
    }
    ring(6.8f, 17.6f, 2.2f)
    ring(17.6f, 17.6f, 2.2f)
}

/** 堂食 / 食堂餐盘：掀开钟形餐盖。 */
internal fun GlyphScope.plate() {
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
internal fun GlyphScope.hotpot() {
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
internal fun GlyphScope.milk() {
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
internal fun GlyphScope.shoe() {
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
internal fun GlyphScope.handbag() {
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
internal fun GlyphScope.glasses() {
    ring(7.2f, 13.4f, 3.4f)
    ring(16.8f, 13.4f, 3.4f)
    line(10.6f, 13.0f, 13.4f, 13.0f)
    line(3.8f, 12.6f, 5.2f, 8.4f, detailPx)
    line(20.2f, 12.6f, 18.8f, 8.4f, detailPx)
}

/** 家用电器 / 数码配件：双脚插头。 */
internal fun GlyphScope.plug() {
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
internal fun GlyphScope.spray() {
    roundRect(7.4f, 10.0f, 8.2f, 10.6f, 2.2f)
    line(11.5f, 6.2f, 11.5f, 10.0f)
    line(9.2f, 6.2f, 16.2f, 6.2f)
    line(17.8f, 5.2f, 19.6f, 4.4f, detailPx)
    line(17.8f, 7.4f, 19.6f, 8.2f, detailPx)
}

/** 理发护理：交叉剪刀双环。 */
internal fun GlyphScope.scissors() {
    ring(7.2f, 17.2f, 2.4f)
    ring(16.8f, 17.2f, 2.4f)
    line(8.8f, 15.2f, 17.2f, 4.6f)
    line(15.2f, 15.2f, 6.8f, 4.6f)
}

/** 车辆养护 / 租车：正面小汽车，车顶 + 大灯 + 轮拱。 */
