package com.mochi.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.R
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

@Composable
internal fun MochiBottomNav(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    onAdd: () -> Unit,
) {
    val tones = LocalTones.current
    val quickRecordCd = stringResource(R.string.nav_quick_record_cd)
    Column(Modifier.fillMaxWidth().background(tones.paper).testTag("mobile_navigation_bar")) {
        HorizontalDivider(color = tones.line, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(MainTab.HOME, MainTab.STATS).forEach { tab ->
                BottomNavTabItem(tab = tab, isSelected = tab == selected, modifier = Modifier.weight(1f)) {
                    onSelect(tab)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 44.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(tones.pine)
                        .testTag("nav_add_entry")
                        .clickable(role = Role.Button, onClick = onAdd)
                        .semantics { contentDescription = quickRecordCd },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("plus", tones.card, Modifier.size(19.dp), strokeWidthDp = 2.1f)
                }
            }
            listOf(MainTab.ASSETS, MainTab.ME).forEach { tab ->
                BottomNavTabItem(tab = tab, isSelected = tab == selected, modifier = Modifier.weight(1f)) {
                    onSelect(tab)
                }
            }
        }
    }
}

@Composable
private fun BottomNavTabItem(
    tab: MainTab,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val tabLabel = stringResource(tab.labelRes)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .testTag("tab_${tab.name.lowercase()}")
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                this.selected = isSelected
                contentDescription = tabLabel
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MochiGlyph(tab.glyph, if (isSelected) tones.pine else tones.muted, Modifier.size(20.dp), 1.75f)
        Text(
            tabLabel,
            style = MochiType.note.copy(
                fontSize = 10.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (isSelected) tones.pine else tones.muted,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
internal fun MochiNavigationRail(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    onAdd: () -> Unit,
) {
    val tones = LocalTones.current
    val quickRecordCd = stringResource(R.string.nav_quick_record_cd)
    Row(
        Modifier
            .fillMaxHeight()
            .background(tones.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("tablet_navigation_rail"),
    ) {
        Column(
            modifier = Modifier
                .width(76.dp)
                .fillMaxHeight()
                .padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(tones.pine)
                    .testTag("nav_add_entry")
                    .clickable(role = Role.Button, onClick = onAdd)
                    .semantics { contentDescription = quickRecordCd },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("plus", tones.card, Modifier.size(19.dp), strokeWidthDp = 2.1f)
            }
            Spacer(Modifier.height(6.dp))
            MainTab.entries.forEach { tab ->
                val isSelected = tab == selected
                val tabLabel = stringResource(tab.labelRes)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) tones.pineSoft else tones.paper)
                        .testTag("tab_" + tab.name.lowercase())
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .semantics {
                            this.selected = isSelected
                            contentDescription = tabLabel
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MochiGlyph(tab.glyph, if (isSelected) tones.pine else tones.muted, Modifier.size(20.dp), 1.75f)
                    Text(
                        tabLabel,
                        style = MochiType.note.copy(
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) tones.pine else tones.muted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(tones.line))
    }
}

@Composable
internal fun UndoPill(
    message: String,
    tag: String,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tones = LocalTones.current
    val undoText = stringResource(R.string.nav_undo)
    val closeCd = stringResource(R.string.nav_close_cd)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tones.card)
            .border(1.dp, tones.line, RoundedCornerShape(999.dp))
            .testTag(tag)
            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(tones.sage))
        Text(
            message,
            style = MochiType.small.copy(fontSize = 12.5.sp),
            color = tones.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            undoText,
            style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            color = tones.pine,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(tones.pineSoft)
                .clickable(role = Role.Button, onClick = onUndo)
                .testTag(tag + "_undo")
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss)
                .semantics { contentDescription = closeCd }
                .testTag(tag + "_dismiss"),
            contentAlignment = Alignment.Center,
        ) {
            Text("×", style = MochiType.small.copy(fontSize = 14.sp), color = tones.muted)
        }
    }
}
