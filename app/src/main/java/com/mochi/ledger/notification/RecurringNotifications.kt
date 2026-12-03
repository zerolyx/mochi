package com.mochi.ledger.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mochi.ledger.MainActivity
import com.mochi.ledger.R
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.RecurringReminderPlanner

object RecurringNotifications {
    const val CHANNEL_ID = "mochi_recurring_reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "固定开销提醒",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "在固定开销到期前提醒你确认，不会自动入账"
        }
        manager.createNotificationChannel(channel)
    }

    /** 返回 true 表示通知已经发出；权限关闭时返回 false，不写入“已提醒”记录。 */
    fun notifyCreditDue(
        context: Context,
        accountId: String,
        accountName: String,
        amountMinor: Long,
        dueText: String,
        daysUntilDue: Long,
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        ensureChannel(context)
        val whenText = when (daysUntilDue) {
            0L -> "今天还款"
            1L -> "明天还款"
            else -> "${daysUntilDue} 天后还款"
        }
        val body = "$accountName · 待还 ${Money.formatMinor(amountMinor)} · $dueText · $whenText"
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ASSETS, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            accountId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_mochi)
            .setContentTitle("信用卡还款提醒")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\n打开 Mochi 核对账期与当前欠款。"))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(accountId.hashCode(), notification)
        return true
    }

    fun notify(context: Context, reminder: RecurringReminderPlanner.Reminder): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false

        ensureChannel(context)
        val days = reminder.daysUntilDue
        val whenText = when (days) {
            0L -> "今天到期"
            1L -> "明天到期"
            else -> "${days} 天后到期"
        }
        val body = "${reminder.rule.name} · ${Money.formatMinor(reminder.rule.amountMinor)} · $whenText"
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_RECURRING, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            reminder.rule.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_mochi)
            .setContentTitle("固定开销提醒")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\n打开 Mochi 确认本期是否记入。"))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(reminder.rule.id.hashCode(), notification)
        return true
    }
}
