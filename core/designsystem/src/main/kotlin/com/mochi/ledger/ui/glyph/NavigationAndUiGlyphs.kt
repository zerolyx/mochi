package com.mochi.ledger.ui.glyph

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mochi.ledger.ui.GlyphScope

internal fun GlyphScope.navHome() {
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
internal fun GlyphScope.navBill() {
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
internal fun GlyphScope.navChart() {
    line(4.0f, 4.4f, 4.0f, 19.6f)
    line(4.0f, 19.6f, 20.6f, 19.6f)
    path {
        moveTo(7.0f, 15.4f); lineTo(10.8f, 10.8f)
        lineTo(14.4f, 13.2f); lineTo(19.8f, 6.4f)
    }
    dot(19.8f, 6.4f, 0.9f)
}

/** 底部导航：头像。 */
internal fun GlyphScope.navUser() {
    ring(12.0f, 8.4f, 3.6f)
    path {
        moveTo(4.8f, 20.4f)
        cubicTo(4.8f, 16.8f, 7.6f, 14.4f, 12.0f, 14.4f)
        cubicTo(16.4f, 14.4f, 19.2f, 16.8f, 19.2f, 20.4f)
    }
}

internal fun GlyphScope.plus() {
    line(12.0f, 4.8f, 12.0f, 19.2f)
    line(4.8f, 12.0f, 19.2f, 12.0f)
}

/** 笔：钢笔尖 + 笔杆，斜 45°。 */
internal fun GlyphScope.pen() {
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
internal fun GlyphScope.scan() {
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

internal fun GlyphScope.moon() {
    path {
        moveTo(19.2f, 15.4f)
        cubicTo(12.6f, 14.6f, 8.8f, 10.2f, 8.2f, 4.2f)
        cubicTo(4.2f, 7.2f, 2.8f, 12.4f, 5.6f, 16.4f)
        cubicTo(8.4f, 20.4f, 14.4f, 21.2f, 18.0f, 17.8f)
        cubicTo(18.8f, 17.0f, 19.2f, 16.2f, 19.2f, 15.4f)
        close()
    }
}

internal fun GlyphScope.sun() {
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

internal fun GlyphScope.chevronRight() {
    path { moveTo(9.2f, 5.0f); lineTo(16.0f, 12.0f); lineTo(9.2f, 19.0f) }
}

internal fun GlyphScope.chevronLeft() {
    path { moveTo(14.8f, 5.0f); lineTo(8.0f, 12.0f); lineTo(14.8f, 19.0f) }
}

internal fun GlyphScope.chevronDown() {
    path { moveTo(5.0f, 9.2f); lineTo(12.0f, 16.0f); lineTo(19.0f, 9.2f) }
}

internal fun GlyphScope.chevronUp() {
    path { moveTo(5.0f, 14.8f); lineTo(12.0f, 8.0f); lineTo(19.0f, 14.8f) }
}

internal fun GlyphScope.more() {
    dot(6.0f, 12.0f, 1.3f)
    dot(12.0f, 12.0f, 1.3f)
    dot(18.0f, 12.0f, 1.3f)
}

/** 转账：一进一出两根箭头。 */
internal fun GlyphScope.swap() {
    line(4.2f, 8.4f, 16.8f, 8.4f)
    path { moveTo(13.8f, 5.4f); lineTo(16.8f, 8.4f); lineTo(13.8f, 11.4f) }
    line(19.8f, 15.6f, 7.2f, 15.6f)
    path { moveTo(10.2f, 12.6f); lineTo(7.2f, 15.6f); lineTo(10.2f, 18.6f) }
}

/** 日期：账页上的日历，中央一颗日期印。 */
internal fun GlyphScope.calendar() {
    roundRect(5.0f, 5.2f, 14.0f, 15.2f, 2.2f)
    line(5.0f, 9.2f, 19.0f, 9.2f, detailPx)
    line(9.0f, 3.4f, 9.0f, 7.0f)
    line(15.0f, 3.4f, 15.0f, 7.0f)
    dot(12.0f, 14.8f, 1.8f)
}

/** 备注：一页短笺，右上折角。 */
internal fun GlyphScope.note() {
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
internal fun GlyphScope.noteEdit() {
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
internal fun GlyphScope.link() {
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
internal fun GlyphScope.download() {
    line(4.0f, 15.8f, 4.0f, 20.0f)
    line(4.0f, 20.0f, 20.0f, 20.0f)
    line(20.0f, 15.8f, 20.0f, 20.0f)
    line(12.0f, 4.0f, 12.0f, 14.6f)
    path { moveTo(8.0f, 10.8f); lineTo(12.0f, 14.8f); lineTo(16.0f, 10.8f) }
}

/** 导出/上传：箭头离开托盘。 */
internal fun GlyphScope.upload() {
    line(4.0f, 15.8f, 4.0f, 20.0f)
    line(4.0f, 20.0f, 20.0f, 20.0f)
    line(20.0f, 15.8f, 20.0f, 20.0f)
    line(12.0f, 14.8f, 12.0f, 4.2f)
    path { moveTo(8.0f, 8.0f); lineTo(12.0f, 4.0f); lineTo(16.0f, 8.0f) }
}

internal fun GlyphScope.arrowDown() {
    line(12.0f, 4.6f, 12.0f, 19.4f)
    line(7.6f, 15.0f, 12.0f, 19.4f)
    line(16.4f, 15.0f, 12.0f, 19.4f)
}

internal fun GlyphScope.arrowUp() {
    line(12.0f, 19.4f, 12.0f, 4.6f)
    line(7.6f, 9.0f, 12.0f, 4.6f)
    line(16.4f, 9.0f, 12.0f, 4.6f)
}

/** 搜索：放大镜 + 镜片左上角一道高光。 */
internal fun GlyphScope.search() {
    ring(10.4f, 10.4f, 5.4f)
    line(14.4f, 14.4f, 19.6f, 19.6f)
    line(7.6f, 9.0f, 9.0f, 7.6f, detailPx)
}

/** 筛选：漏斗。 */
internal fun GlyphScope.filter() {
    path {
        moveTo(3.8f, 5.0f); lineTo(20.2f, 5.0f); lineTo(13.6f, 12.6f)
        lineTo(13.6f, 19.4f); lineTo(10.4f, 20.8f); lineTo(10.4f, 12.6f)
        close()
    }
}

/** 调节：两根滑杆。 */
internal fun GlyphScope.tune() {
    line(7.8f, 3.8f, 7.8f, 8.0f)
    line(7.8f, 12.0f, 7.8f, 20.2f)
    ring(7.8f, 10.0f, 2.0f)
    line(16.2f, 3.8f, 16.2f, 12.0f)
    line(16.2f, 16.0f, 16.2f, 20.2f)
    ring(16.2f, 14.0f, 2.0f)
}

internal fun GlyphScope.check() {
    path { moveTo(4.8f, 12.4f); lineTo(9.4f, 17.0f); lineTo(19.2f, 6.8f) }
}

internal fun GlyphScope.close() {
    line(6.0f, 6.0f, 18.0f, 18.0f)
    line(18.0f, 6.0f, 6.0f, 18.0f)
}

internal fun GlyphScope.copy() {
    roundRect(8.4f, 3.8f, 11.8f, 13.4f, 2.0f)
    roundRect(4.0f, 7.2f, 11.8f, 13.4f, 2.0f)
}

internal fun GlyphScope.trash() {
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
internal fun GlyphScope.replay() {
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
internal fun GlyphScope.backspace() {
    path {
        moveTo(3.2f, 12.0f); lineTo(9.2f, 5.8f); lineTo(20.4f, 5.8f)
        lineTo(20.4f, 18.2f); lineTo(9.2f, 18.2f)
        close()
    }
    line(12.0f, 9.4f, 16.2f, 14.6f, detailPx)
    line(16.2f, 9.4f, 12.0f, 14.6f, detailPx)
}

/** 文件：折角页 + 三行。 */
internal fun GlyphScope.file() {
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
internal fun GlyphScope.receipt() {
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

/** 隐私明文展示：眼睛轮廓 + 瞳孔。 */
internal fun GlyphScope.eye() {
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
internal fun GlyphScope.eyeOff() {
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
internal fun GlyphScope.share() {
    line(12.0f, 15.0f, 12.0f, 4.6f)
    path {
        moveTo(8.2f, 8.2f); lineTo(12.0f, 4.4f); lineTo(15.8f, 8.2f)
    }
    path {
        moveTo(5.0f, 14.0f); lineTo(5.0f, 19.0f); lineTo(19.0f, 19.0f); lineTo(19.0f, 14.0f)
    }
}

/** 附件照片 / 小票选图：圆角相框 + 山峰太阳。 */
internal fun GlyphScope.image() {
    roundRect(3.6f, 4.8f, 16.8f, 14.4f, 2.2f)
    dot(8.4f, 9.4f, 1.15f)
    path(detailPx) {
        moveTo(5.2f, 17.0f); lineTo(10.0f, 12.2f); lineTo(13.2f, 15.0f)
        lineTo(15.6f, 12.8f); lineTo(18.8f, 17.0f)
    }
}

/** 列表排序切换：双向升降箭头。 */
internal fun GlyphScope.sort() {
    line(8.2f, 5.2f, 8.2f, 18.8f)
    path { moveTo(5.4f, 8.0f); lineTo(8.2f, 5.0f); lineTo(11.0f, 8.0f) }
    line(15.8f, 5.2f, 15.8f, 18.8f)
    path { moveTo(13.0f, 16.0f); lineTo(15.8f, 19.0f); lineTo(18.6f, 16.0f) }
}

/** 生物识别指纹：同心指纹纹路。 */
internal fun GlyphScope.fingerprint() {
    arc(12.0f, 12.2f, 7.6f, 210f, 140f)
    arc(12.0f, 12.2f, 5.2f, 195f, 175f)
    arc(12.0f, 12.2f, 2.8f, 190f, 190f)
    line(12.0f, 11.5f, 12.0f, 18.8f)
    arc(12.0f, 14.2f, 5.2f, 25f, 65f, detailPx)
}
