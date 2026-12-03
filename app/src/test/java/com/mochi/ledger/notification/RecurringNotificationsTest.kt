package com.mochi.ledger.notification

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mochi.ledger.MochiApplication
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.RecurringRuleEntity
import com.mochi.ledger.domain.RecurringReminderPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class RecurringNotificationsTest {
    @Test
    fun postsReminderNotificationWhenPermissionGranted() {
        val context = ApplicationProvider.getApplicationContext<MochiApplication>()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val zone = ZoneId.systemDefault()
        val start = LocalDate.of(2026, 1, 15).atStartOfDay(zone).toInstant().toEpochMilli()
        val rule = RecurringRuleEntity(
            id = "rule-rent",
            ledgerId = "ledger-1",
            name = "房租",
            type = EntryType.EXPENSE,
            amountMinor = 240_000,
            categoryId = null,
            accountId = null,
            frequency = "monthly",
            dayOfMonth = 15,
            startDate = start,
            reminderDaysBefore = 3,
            enabled = true,
            createdAt = start,
        )
        val reminder = RecurringReminderPlanner.reminderFor(rule, LocalDate.of(2026, 11, 12))!!
        assertTrue(RecurringNotifications.notify(context, reminder))
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals(1, shadowOf(manager).size())
    }
}
