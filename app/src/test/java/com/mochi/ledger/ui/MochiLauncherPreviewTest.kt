package com.mochi.ledger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.test.ScreenshotTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@Category(ScreenshotTest::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rCN-w393dp-h852dp-xxhdpi")
class MochiLauncherPreviewTest {
    @Test
    fun renderAdaptiveLauncherIcon() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawable = requireNotNull(context.getDrawable(com.mochi.ledger.R.mipmap.ic_launcher))
        val bitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, 432, 432)
        drawable.draw(canvas)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "launcher_preview.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        val scaled = Bitmap.createScaledBitmap(bitmap, 96, 96, true)
        FileOutputStream(File(dir, "launcher_preview_96.png")).use {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val round = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val roundCanvas = Canvas(round)
        val path = android.graphics.Path().apply { addCircle(48f, 48f, 48f, android.graphics.Path.Direction.CW) }
        roundCanvas.clipPath(path)
        roundCanvas.drawBitmap(scaled, 0f, 0f, null)
        FileOutputStream(File(dir, "launcher_preview_round_96.png")).use {
            round.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        scaled.recycle()
        round.recycle()
        bitmap.recycle()

        val foreground = requireNotNull(context.getDrawable(com.mochi.ledger.R.drawable.ic_launcher_foreground_mochi))
        val fgBitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        val fgCanvas = Canvas(fgBitmap)
        fgCanvas.drawColor(android.graphics.Color.TRANSPARENT)
        foreground.setBounds(0, 0, 432, 432)
        foreground.draw(fgCanvas)
        FileOutputStream(File(dir, "launcher_foreground_preview.png")).use {
            fgBitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        fgBitmap.recycle()
    }
}
