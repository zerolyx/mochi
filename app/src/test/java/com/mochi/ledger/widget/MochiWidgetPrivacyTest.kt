package com.mochi.ledger.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.mochi.ledger.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MochiWidgetPrivacyTest {
    @Test
    fun enablingEitherPrivacySettingImmediatelyClearsCachedWidgetAmounts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
        val manager = AppWidgetManager.getInstance(context)
        val host = shadowOf(manager)
        prefs.edit().putBoolean("mask_amounts", true).apply()
        val widgetId = host.createWidget(MochiWidgetProvider::class.java, R.layout.widget_mochi)

        for (key in listOf("mask_amounts", "app_lock")) {
            prefs.edit().remove("mask_amounts").remove("app_lock").putBoolean(key, true).apply()
            manager.updateAppWidget(widgetId, RemoteViews(context.packageName, R.layout.widget_mochi).apply {
                setTextViewText(R.id.widget_title, "本月净支出 · 预算剩 ¥128.00")
                setTextViewText(R.id.widget_amount, "¥22.00")
            })
            if (key == "app_lock") capture(host.getViewFor(widgetId), "widget-before-app-lock")

            MochiWidgetProvider.refresh(context)

            val view = host.getViewFor(widgetId)
            assertEquals("本月净支出", view.findViewById<TextView>(R.id.widget_title).text.toString())
            assertEquals("¥•••", view.findViewById<TextView>(R.id.widget_amount).text.toString())
            assertTrue(view.findViewById<TextView>(R.id.widget_amount).hasOnClickListeners())
            if (key == "app_lock") capture(view, "widget-after-app-lock")
        }
    }

    private fun capture(view: View, name: String) {
        val density = view.resources.displayMetrics.density
        val width = (240 * density).toInt()
        val height = (110 * density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(image))
            val output = File("build/screenshots").apply { mkdirs() }
            File(output, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            image.recycle()
        }
    }
}
