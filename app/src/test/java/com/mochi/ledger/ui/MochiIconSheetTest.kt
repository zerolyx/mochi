package com.mochi.ledger.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.test.ScreenshotTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * 图标不是“看一眼代码觉得还行”就交付的。
 * 这张测试把每个 key 按 14/16/20/24/32/40dp 实际像素画出来，
 * 用放大后的像素检查光学重量、重心、笔画粘连和暗色下的可读性。
 */
@Category(ScreenshotTest::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MochiIconSheetTest {

    private val sizes = listOf(14, 16, 20, 24, 32, 40)
    private val density = 3f

    private val categories = listOf(
        "bowl", "breakfast", "bento", "dinner", "drink", "skewer", "tote", "bottle", "shirt", "phone",
        "scooter", "plate", "hotpot", "milk", "shoe", "handbag", "glasses", "plug", "spray", "scissors",
        "bus", "train", "taxi", "bike", "car", "car-wash", "ship",
        "house", "key", "bolt", "lamp", "washer", "truck", "flame", "bed", "building",
        "ticket", "movie", "gamepad-2", "suitcase", "tent", "dice", "palette",
        "subscription", "window", "cloud", "globe", "lock-shield", "store",
        "red-envelope", "gift", "clink", "ring", "baby",
        "medical-kit", "pill", "stethoscope", "tooth", "syringe",
        "banknote", "briefcase", "coin-sprout", "percent-coin", "coffee", "fruit", "cake",
        "cooking", "tea", "lipstick", "paw", "fuel", "plane-jet", "parking", "wifi", "wrench",
        "dumbbell", "music", "cpu", "play-box", "heart-hand", "shield-plus",
        "book-open", "grad-cap", "trophy", "sparkles", "heart-pulse", "tag", "folder", "pie",
    )

    private val accounts = listOf(
        "wallet", "bank", "card", "credit-card", "cash", "investment",
        "receivable", "payable",
    )

    private val interfaceGlyphs = listOf(
        "nav-home", "nav-bill", "nav-chart", "nav-user", "plus", "pen", "scan",
        "moon", "sun", "chevron-right", "chevron-left", "chevron-down",
        "chevron-up", "more", "swap", "calendar", "note", "note-edit", "link",
        "download", "upload", "arrow-down", "arrow-up", "search", "filter",
        "tune", "check", "close", "copy", "trash", "replay", "backspace",
        "file", "receipt",
    )

    @Test
    fun renderIconSheets() {
        renderSheet("glyph_categories_light", "分类与账户 · Light", categories, dark = false)
        renderSheet("glyph_categories_dark", "分类与账户 · Dark", categories, dark = true)
        renderSheet("glyph_accounts_light", "账户 · Light", accounts, dark = false)
        renderSheet("glyph_accounts_dark", "账户 · Dark", accounts, dark = true)
        renderSheet("glyph_ui_light", "界面零件 · Light", interfaceGlyphs, dark = false)
        renderSheet("glyph_ui_dark", "界面零件 · Dark", interfaceGlyphs, dark = true)
    }

    private fun renderSheet(name: String, title: String, keys: List<String>, dark: Boolean) {
        val labelWidth = 340
        val cellWidth = 156
        val rowHeight = 156
        val headerHeight = 120
        val width = labelWidth + cellWidth * sizes.size
        val height = headerHeight + rowHeight * keys.size + 24

        val background = if (dark) Color(0xFF141C19) else Color(0xFFFAF9F6)
        val rowA = if (dark) Color(0xFF1B2622) else Color(0xFFFDFCF8)
        val rowB = if (dark) Color(0xFF17211D) else Color(0xFFF1EFE8)
        val ink = if (dark) Color(0xFFF2EFE4) else Color(0xFF293A34)
        val muted = if (dark) Color(0xFFA9B8AF) else Color(0xFF66716A)

        val sheet = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(background.toArgb())

        drawSheetHeader(canvas, title, ink, muted, labelWidth, cellWidth)

        val labelPaint = createTextPaint(ink.toArgb(), 26f)
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) 0x22FFFFFF else 0x14000000
            strokeWidth = 1f
        }

        keys.forEachIndexed { row, key ->
            val top = headerHeight + row * rowHeight
            cellPaint.color = (if (row % 2 == 0) rowA else rowB).toArgb()
            canvas.drawRect(RectF(0f, top.toFloat(), width.toFloat(), (top + rowHeight).toFloat()), cellPaint)
            canvas.drawText(key, 32f, top + rowHeight / 2f + 9f, labelPaint)
            drawGlyphRow(canvas, key, ink, labelWidth, cellWidth, rowHeight, top)
            canvas.drawLine(0f, (top + rowHeight).toFloat(), width.toFloat(), (top + rowHeight).toFloat(), dividerPaint)
        }

        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out ->
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        sheet.recycle()
    }

    private fun drawSheetHeader(
        canvas: Canvas,
        title: String,
        ink: Color,
        muted: Color,
        labelWidth: Int,
        cellWidth: Int,
    ) {
        val titlePaint = createTextPaint(ink.toArgb(), 38f, "sans-serif-medium")
        val metaPaint = createTextPaint(muted.toArgb(), 22f)
        val sizePaint = createTextPaint(muted.toArgb(), 16f)
        canvas.drawText(title, 32f, 52f, titlePaint)
        canvas.drawText("actual px · ${sizes.joinToString(" / ")}dp · stroke 1.7 design units", 32f, 86f, metaPaint)
        sizes.forEachIndexed { index, dp ->
            canvas.drawText("${dp}dp", labelWidth + cellWidth * index + 12f, 108f, sizePaint)
        }
    }

    private fun drawGlyphRow(
        canvas: Canvas,
        key: String,
        ink: Color,
        labelWidth: Int,
        cellWidth: Int,
        rowHeight: Int,
        top: Int,
    ) {
        sizes.forEachIndexed { index, dp ->
            val glyphPx = (dp * density).roundToInt()
            val cell = Bitmap.createBitmap(glyphPx, glyphPx, Bitmap.Config.ARGB_8888)
            val cellCanvas = Canvas(cell)
            CanvasDrawScope().draw(
                density = Density(density),
                layoutDirection = LayoutDirection.Ltr,
                canvas = androidx.compose.ui.graphics.Canvas(cellCanvas),
                size = Size(glyphPx.toFloat(), glyphPx.toFloat()),
            ) {
                drawMochiGlyph(key, ink, 1.7f)
            }
            val left = labelWidth + cellWidth * index + (cellWidth - glyphPx) / 2f
            val glyphTop = top + (rowHeight - glyphPx) / 2f
            canvas.drawBitmap(cell, left, glyphTop, null)
            cell.recycle()
        }
    }

    private fun createTextPaint(colorArgb: Int, sizePx: Float, family: String = "sans-serif"): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            textSize = sizePx
            typeface = Typeface.create(family, Typeface.NORMAL)
        }

    private fun Color.toArgb(): Int = android.graphics.Color.argb(
        (alpha * 255).roundToInt(),
        (red * 255).roundToInt(),
        (green * 255).roundToInt(),
        (blue * 255).roundToInt(),
    )
}
