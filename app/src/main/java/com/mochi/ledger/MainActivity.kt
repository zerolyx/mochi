package com.mochi.ledger

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.mochi.ledger.data.backup.LocalBackupScheduler
import com.mochi.ledger.notification.RecurringReminderScheduler
import com.mochi.ledger.ui.MochiRoot
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var openRecurring by mutableStateOf(false)
    private var openAssets by mutableStateOf(false)
    private var shortcut by mutableStateOf<String?>(null)
    private var sharedText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openRecurring = intent?.getBooleanExtra(EXTRA_OPEN_RECURRING, false) == true
        openAssets = intent?.getBooleanExtra(EXTRA_OPEN_ASSETS, false) == true
        shortcut = shortcutOf(intent)
        sharedText = sharedTextOf(intent)
        setContent {
            LaunchedEffect(Unit) {
                withFrameNanos { }
                withFrameNanos { }
                withContext(Dispatchers.IO) {
                    RecurringReminderScheduler.ensureScheduled(applicationContext)
                    LocalBackupScheduler.ensureScheduled(applicationContext)
                }
            }
            MochiRoot(
                openRecurring = openRecurring,
                onOpenedRecurring = { openRecurring = false },
                openAssets = openAssets,
                onOpenedAssets = { openAssets = false },
                shortcut = shortcut,
                onShortcutConsumed = { shortcut = null },
                sharedText = sharedText,
                onSharedTextConsumed = { sharedText = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_RECURRING, false)) {
            openRecurring = true
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_ASSETS, false)) {
            openAssets = true
        }
        shortcut = shortcutOf(intent)
        sharedText = sharedTextOf(intent) ?: sharedText
    }

    private fun sharedTextOf(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        return intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun shortcutOf(intent: Intent?): String? {
        val data = intent?.data ?: return null
        return when (data.toString()) {
            "mochi://shortcut/record" -> "record"
            "mochi://shortcut/import" -> "import"
            else -> null
        }
    }

    companion object {
        const val EXTRA_OPEN_RECURRING = "mochi_open_recurring"
        const val EXTRA_OPEN_ASSETS = "mochi_open_assets"
    }
}
