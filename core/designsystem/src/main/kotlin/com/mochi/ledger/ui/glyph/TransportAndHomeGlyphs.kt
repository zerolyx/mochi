package com.mochi.ledger.ui.glyph

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mochi.ledger.ui.GlyphScope

internal fun GlyphScope.bus() {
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
internal fun GlyphScope.train() {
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
internal fun GlyphScope.taxi() {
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
internal fun GlyphScope.bike() {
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
internal fun GlyphScope.house() {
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
internal fun GlyphScope.key() {
    ring(8.2f, 8.2f, 3.4f)
    line(10.6f, 10.6f, 19.4f, 19.4f)
    line(15.8f, 15.8f, 18.0f, 13.6f)
    line(17.8f, 17.8f, 20.0f, 15.6f)
}

/** 水电：一道闪电。 */
internal fun GlyphScope.bolt() {
    path {
        moveTo(13.6f, 2.8f); lineTo(6.0f, 13.2f); lineTo(10.8f, 13.2f)
        lineTo(10.2f, 21.2f); lineTo(18.0f, 10.4f); lineTo(13.2f, 10.4f)
        close()
    }
}

/** 家居：一盏台灯，灯罩 + 灯杆 + 底座。 */
internal fun GlyphScope.lamp() {
    path {
        moveTo(7.0f, 5.0f); lineTo(17.0f, 5.0f)
        lineTo(19.2f, 11.0f); lineTo(4.8f, 11.0f)
        close()
    }
    line(12.0f, 11.0f, 12.0f, 18.8f)
    line(8.2f, 20.2f, 15.8f, 20.2f)
}

/** 娱乐：一张带缺口和撕线的票券。 */
internal fun GlyphScope.ticket() {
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
internal fun GlyphScope.movie() {
    roundRect(3.8f, 5.0f, 16.4f, 12.4f, 2.0f)
    fill {
        moveTo(10.0f, 8.6f); lineTo(15.4f, 11.2f); lineTo(10.0f, 13.8f)
        close()
    }
    line(12.0f, 17.4f, 12.0f, 20.2f, detailPx)
    line(8.4f, 20.2f, 15.6f, 20.2f, detailPx)
}

/** 游戏：手柄 + 十字键 + 两颗动作键。 */
internal fun GlyphScope.gamepad() {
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
internal fun GlyphScope.suitcase() {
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
internal fun GlyphScope.subscription() {
    roundRect(4.2f, 4.8f, 15.6f, 9.4f, 2.0f)
    line(4.2f, 7.6f, 19.8f, 7.6f, detailPx)
    arc(16.8f, 16.8f, 3.2f, 30f, 280f)
    path {
        moveTo(19.8f, 15.2f); lineTo(20.2f, 18.2f); lineTo(17.2f, 17.6f)
    }
}

/** 软件：应用窗口，标题栏 + 三个窗口点。 */
internal fun GlyphScope.window() {
    roundRect(3.8f, 4.6f, 16.4f, 14.8f, 2.2f)
    line(3.8f, 8.2f, 20.2f, 8.2f, detailPx)
    dot(6.2f, 6.4f, 0.6f)
    dot(8.0f, 6.4f, 0.6f)
    dot(9.8f, 6.4f, 0.6f)
}

/** 云服务：一朵云。 */
internal fun GlyphScope.cloud() {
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

internal fun GlyphScope.car() {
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
internal fun GlyphScope.carWash() {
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
internal fun GlyphScope.ship() {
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
internal fun GlyphScope.washer() {
    roundRect(4.8f, 3.6f, 14.4f, 16.8f, 2.4f)
    line(4.8f, 7.6f, 19.2f, 7.6f, detailPx)
    dot(8.0f, 5.6f, 0.8f)
    dot(10.6f, 5.6f, 0.8f)
    ring(12.0f, 13.8f, 3.8f)
}

/** 快递跑腿 / 搬家：侧视厢式货车。 */
internal fun GlyphScope.truck() {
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
internal fun GlyphScope.flame() {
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
internal fun GlyphScope.bed() {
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
internal fun GlyphScope.building() {
    roundRect(5.2f, 4.0f, 13.6f, 16.4f, 1.8f)
    line(3.6f, 20.4f, 20.4f, 20.4f)
    line(8.8f, 8.2f, 10.4f, 8.2f, detailPx)
    line(13.6f, 8.2f, 15.2f, 8.2f, detailPx)
    line(8.8f, 12.0f, 10.4f, 12.0f, detailPx)
    line(13.6f, 12.0f, 15.2f, 12.0f, detailPx)
    roundRect(10.4f, 15.4f, 3.2f, 5.0f, 0.6f, detailPx)
}

/** 户外露营：三角帐篷 + 门帘开角。 */
internal fun GlyphScope.tent() {
    path {
        moveTo(12.0f, 4.6f); lineTo(20.2f, 19.0f)
        lineTo(3.8f, 19.0f); close()
    }
    path(detailPx) {
        moveTo(9.4f, 19.0f); lineTo(12.0f, 13.0f); lineTo(14.6f, 19.0f)
    }
}

/** 桌游密室：圆角骰子 + 三点。 */
internal fun GlyphScope.dice() {
    roundRect(4.6f, 4.6f, 14.8f, 14.8f, 3.2f)
    dot(8.6f, 8.6f, 1.1f)
    dot(12.0f, 12.0f, 1.1f)
    dot(15.4f, 15.4f, 1.1f)
}

/** 手作收藏：调色盘弧形 + 三个点位。 */
