package com.mochi.ledger.feature.stats

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.mochi.ledger.domain.CategorySlice
import com.mochi.ledger.domain.Insight
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.StatsResult
import java.io.ByteArrayOutputStream

internal object StatsReportExporter {
    fun renderPng(
        ledgerName: String,
        periodTitle: String,
        rangeText: String,
        data: StatsResult,
        slices: List<CategorySlice>,
        insights: List<Insight>,
        metricLabel: String,
    ): ByteArray {
        val width = 1080
        val topSlices = slices.take(6)
        val topInsights = insights.take(3)
        val height = 740 + topSlices.size * 94 + (if (topInsights.isNotEmpty()) 110 + topInsights.size * 84 else 0)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaper = Color.parseColor("#F7F5EE")
        val cardColor = Color.parseColor("#FFFFFF")
        val softColor = Color.parseColor("#EFECE3")
        val pine = Color.parseColor("#2F5D4E")
        val ink = Color.parseColor("#1D2B26")
        val muted = Color.parseColor("#6A746F")
        val coral = Color.parseColor("#C75B4B")
        val sage = Color.parseColor("#3E7B64")

        canvas.drawColor(bgPaper)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val pad = 56f
        val contentWidth = width - pad * 2

        // Top accent pill
        paint.color = pine
        canvas.drawRoundRect(RectF(pad, 52f, pad + 180f, 62f), 5f, 5f, paint)

        paint.color = pine
        paint.textSize = 30f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Mochi · 本地统计简报", pad, 108f, paint)

        paint.color = ink
        paint.textSize = 48f
        canvas.drawText("$ledgerName · $periodTitle", pad, 174f, paint)

        paint.color = muted
        paint.textSize = 26f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("$rangeText · 口径：$metricLabel", pad, 218f, paint)

        // Hero KPI card
        val heroTop = 252f
        val heroBottom = 466f
        paint.color = cardColor
        canvas.drawRoundRect(RectF(pad, heroTop, width - pad, heroBottom), 28f, 28f, paint)

        val metrics = listOf(
            Triple("净支出", Money.formatMinor(data.expense.currentMinor), ink),
            Triple("总收入", Money.formatMinor(data.income.currentMinor), sage),
            Triple(
                "总结余",
                Money.formatMinor(data.net.currentMinor),
                if (data.net.currentMinor < 0L) coral else ink,
            ),
        )
        val colW = contentWidth / 3f
        metrics.forEachIndexed { idx, (label, value, color) ->
            val x = pad + 32f + idx * colW
            paint.color = muted
            paint.textSize = 24f
            paint.typeface = Typeface.DEFAULT
            canvas.drawText(label, x, heroTop + 66f, paint)

            paint.color = color
            paint.textSize = 38f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText(value, x, heroTop + 126f, paint)
        }
        paint.color = muted
        paint.textSize = 23f
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("共记录 ${data.sampleCount} 笔有效流水（离线本地生成，不上传任何数据）", pad + 32f, heroBottom - 34f, paint)

        var y = heroBottom + 44f

        // Category breakdown card
        if (topSlices.isNotEmpty()) {
            val cardBottom = y + 92f + topSlices.size * 94f
            paint.color = cardColor
            canvas.drawRoundRect(RectF(pad, y, width - pad, cardBottom), 28f, 28f, paint)
            paint.color = ink
            paint.textSize = 32f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("重点分类构成", pad + 32f, y + 58f, paint)

            var rowY = y + 108f
            topSlices.forEach { slice ->
                paint.color = ink
                paint.textSize = 26f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText("${slice.name} (${slice.count}笔)", pad + 32f, rowY, paint)

                val amt = Money.formatMinor(slice.amountMinor)
                val pct = "%.1f%%".format(slice.percent * 100.0)
                val rightLabel = "$amt · $pct"
                val textW = paint.measureText(rightLabel)
                canvas.drawText(rightLabel, width - pad - 32f - textW, rowY, paint)

                val barTop = rowY + 18f
                val barWidth = contentWidth - 64f
                paint.color = softColor
                canvas.drawRoundRect(RectF(pad + 32f, barTop, pad + 32f + barWidth, barTop + 14f), 7f, 7f, paint)
                paint.color = pine
                val fillW = (barWidth * slice.percent.toFloat()).coerceIn(14f, barWidth)
                canvas.drawRoundRect(RectF(pad + 32f, barTop, pad + 32f + fillW, barTop + 14f), 7f, 7f, paint)
                rowY += 94f
            }
            y = cardBottom + 36f
        }

        if (topInsights.isNotEmpty()) {
            val insBottom = y + 84f + topInsights.size * 84f
            paint.color = cardColor
            canvas.drawRoundRect(RectF(pad, y, width - pad, insBottom), 28f, 28f, paint)
            paint.color = ink
            paint.textSize = 32f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("周期财务观察", pad + 32f, y + 56f, paint)
            var iy = y + 104f
            topInsights.forEach { ins ->
                paint.color = pine
                paint.textSize = 25f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText("• ${ins.title}", pad + 32f, iy, paint)
                paint.color = muted
                paint.textSize = 22f
                paint.typeface = Typeface.DEFAULT
                canvas.drawText(ins.body, pad + 48f, iy + 32f, paint)
                iy += 84f
            }
        }

        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }
}
