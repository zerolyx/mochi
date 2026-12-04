package com.mochi.ledger.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

@Composable
fun EmptyState(
    symbol: String,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val tones = LocalTones.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 42.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(symbol, style = MochiType.display, color = tones.pine)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(5.dp))
        Text(body, style = MochiType.small, color = tones.muted)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            MochiButton(actionLabel, onAction)
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit) {
    val tones = LocalTones.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("!", style = MochiType.display, color = tones.coral)
        Spacer(Modifier.height(6.dp))
        Text("暂时没能读出来", style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(5.dp))
        Text(message, style = MochiType.small, color = tones.muted)
        Spacer(Modifier.height(14.dp))
        MochiButton("重试", onRetry, primary = false)
    }
}

// ---------------------------------------------------------------- 头部
