package com.mochi.ledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.pressScale
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

@Composable
fun MochiCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tones = LocalTones.current
    val interaction = remember { MutableInteractionSource() }
    val base = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .background(tones.card)
        .border(0.8.dp, tones.line.copy(alpha = .7f), RoundedCornerShape(18.dp))
        .then(
            if (onClick != null) {
                Modifier
                    .clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                    ) { onClick() }
                    .pressScale(interaction)
            } else Modifier,
        )
    Column(modifier = modifier.then(base).padding(18.dp), content = content)
}

@Composable
fun SectionHead(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionGlyph: String? = null,
) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MochiType.section, color = tones.ink)
            if (subtitle != null) {
                Text(subtitle, style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (actionLabel != null && onAction != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAction() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (actionGlyph != null) {
                    MochiGlyph(
                        key = actionGlyph,
                        tint = tones.pine,
                        modifier = Modifier.size(11.dp),
                        strokeWidthDp = 2f,
                    )
                }
                Text(
                    actionLabel,
                    style = MochiType.small.copy(fontSize = 11.sp),
                    color = tones.pine,
                )
            }
        }
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    small: Boolean = false,
    enabled: Boolean = true,
) {
    val tones = LocalTones.current
    Text(
        text,
        style = MochiType.small.copy(fontSize = if (small) 10.5.sp else 12.sp),
        color = when {
            !enabled -> tones.muted.copy(alpha = .5f)
            selected -> tones.card
            else -> tones.inkSoft
        },
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) tones.pine else tones.card)
            .border(1.dp, if (selected) tones.pine else tones.line, RoundedCornerShape(20.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = if (small) 9.dp else 11.dp, vertical = if (small) 5.dp else 7.dp),
    )
}

@Composable
fun Hairline() {
    val tones = LocalTones.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line.copy(alpha = .55f)))
}
