package com.mochi.ledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.mochi.ledger.MainActivity
import com.mochi.ledger.R
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.MochiDatabase
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.domain.BillingCycle
import com.mochi.ledger.domain.Money
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

internal fun computeWidgetNetExpenseMinor(entries: List<EntryEntity>): Long {
    val expenseIds = entries.asSequence()
        .filter { it.type == EntryType.EXPENSE }
        .map { it.id }
        .toSet()
    val grossExpense = entries.asSequence()
        .filter { it.type == EntryType.EXPENSE }
        .sumOf { it.amountMinor }
    val linkedRefund = entries.asSequence()
        .filter { it.type == EntryType.REFUND && it.linkedEntryId in expenseIds }
        .sumOf { it.amountMinor }
    return (grossExpense - linkedRefund).coerceAtLeast(0L)
}

class MochiWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (amountsHidden(context)) {
            publish(context, appWidgetManager, appWidgetIds, TITLE, HIDDEN_AMOUNT)
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val amounts = withContext(Dispatchers.IO) {
                    if (amountsHidden(context)) null
                    else runCatching { readAmounts(context) }.getOrDefault(TITLE to "¥0.00")
                }
                if (amountsHidden(context)) {
                    publish(context, appWidgetManager, appWidgetIds, TITLE, HIDDEN_AMOUNT)
                } else if (amounts != null) {
                    publish(context, appWidgetManager, appWidgetIds, amounts.first, amounts.second)
                }
            } finally {
                pending?.finish()
            }
        }
    }

    private suspend fun readAmounts(context: Context): Pair<String, String> {
        val startDay = context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
            .getInt("month_start_day", 1).coerceIn(1, 28)
        val db = MochiDatabase.build(context)
        try {
            val repo = MochiRepository(db)
            val ledger = repo.ledgersNow().firstOrNull() ?: return TITLE to "¥0.00"
            val billingMonth = BillingCycle.currentBillingMonth(LocalDate.now(), startDay)
            val entries = repo.entriesForMonth(ledger.id, billingMonth, startDay = startDay)
            val net = computeWidgetNetExpenseMinor(entries)
            val budget = repo.monthlyBudget(ledger.id, billingMonth)
            val header = when {
                budget == null || budget.totalMinor <= 0L -> TITLE
                net > budget.totalMinor -> "$TITLE · 超预算 ${Money.formatMinor(net - budget.totalMinor)}"
                else -> "$TITLE · 预算剩 ${Money.formatMinor(budget.totalMinor - net)}"
            }
            return header to Money.formatMinor(net)
        } finally {
            db.close()
        }
    }

    companion object {
        private const val TITLE = "本月净支出"
        private const val HIDDEN_AMOUNT = "¥•••"

        internal fun amountsHidden(context: Context): Boolean {
            val prefs = context.getSharedPreferences("mochi_prefs", Context.MODE_PRIVATE)
            return prefs.getBoolean("mask_amounts", false) || prefs.getBoolean("app_lock", false)
        }

        internal fun buildRemoteViews(
            context: Context,
            title: String,
            amount: String,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_mochi)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_amount, amount)
            val intent = Intent(context, MainActivity::class.java).apply {
                data = android.net.Uri.parse("mochi://shortcut/record")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val click = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_amount, click)
            views.setOnClickPendingIntent(R.id.widget_title, click)
            return views
        }

        private fun publish(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            title: String,
            amount: String,
        ) {
            manager.updateAppWidget(ids, buildRemoteViews(context, title, amount))
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, MochiWidgetProvider::class.java))
            if (ids.isEmpty()) return
            if (amountsHidden(context)) {
                publish(context, manager, ids, TITLE, HIDDEN_AMOUNT)
                return
            }
            val intent = Intent(context, MochiWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }
}
