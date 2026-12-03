package com.mochi.ledger.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.MemoryStore
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone

@Composable
fun MemoryScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val ledger by vm.selectedLedger.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf("merchant") }
    var query by remember { mutableStateOf("") }
    var merchants by remember { mutableStateOf<List<String>>(emptyList()) }
    var notes by remember { mutableStateOf<List<String>>(emptyList()) }
    var hiddenMerchants by remember { mutableStateOf<Set<String>>(emptySet()) }
    var hiddenNotes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(ledger?.id, reload) {
        merchants = vm.merchantSuggestions()
        notes = vm.noteSuggestions()
        hiddenMerchants = MemoryStore.hiddenMerchants(context)
        hiddenNotes = MemoryStore.hiddenNotes(context)
    }

    val totalHidden = hiddenMerchants.size + hiddenNotes.size
    val activeItems = if (tab == "merchant") merchants else notes
    val hiddenSet = if (tab == "merchant") hiddenMerchants else hiddenNotes
    val visible = if (query.isBlank()) {
        activeItems
    } else {
        activeItems.filter { it.contains(query, ignoreCase = true) }
    }
    val itemTone = categoryTone(
        if (tab == "merchant") "cat-shop" else "cat-other-income",
        null,
        null,
        tones,
    )

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "记账记忆",
            onBack = onBack,
            actions = {
                GlyphAction("恢复全部", "replay", {
                    MemoryStore.restoreAll(context)
                    reload++
                })
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ManageSummaryStrip(
                        metrics = listOf(
                            ManageMetric("商户记忆", "${merchants.size}"),
                            ManageMetric("备注记忆", "${notes.size}"),
                            ManageMetric("已隐藏", "$totalHidden"),
                        ),
                    )
                    MochiSegmentedControl(
                        options = listOf("merchant" to "商户", "note" to "备注"),
                        selected = tab,
                        onSelect = { tab = it; query = "" },
                    )
                    if (activeItems.size >= 4) {
                        ManageSearchBar(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = if (tab == "merchant") "搜索商户名" else "搜索备注内容",
                        )
                    }
                }
            }
            item(key = "list") {
                if (visible.isEmpty()) {
                    ManageEmptyCard(
                        glyph = "note",
                        title = if (activeItems.isEmpty()) "暂无候选记忆" else "没有匹配条目",
                        subtitle = "记账后会自动沉淀常用商户与备注，隐藏候选不会删除历史流水",
                    )
                } else {
                    SectionHead(if (tab == "merchant") "常用商户" else "常用备注", "${visible.size} 项")
                    MochiCard {
                        visible.forEachIndexed { index, value ->
                            if (index > 0) Hairline()
                            val isHidden = value in hiddenSet
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isHidden) tones.soft else itemTone.bg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MochiGlyph(
                                        key = if (tab == "merchant") "tag" else "note",
                                        tint = if (isHidden) tones.muted else itemTone.fg,
                                        modifier = Modifier.size(16.dp),
                                        strokeWidthDp = 1.8f,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    value,
                                    style = MochiType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                    color = if (isHidden) tones.muted else tones.ink,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (isHidden) "恢复" else "隐藏",
                                    style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                    color = if (isHidden) tones.pine else tones.coral,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isHidden) tones.pineSoft else tones.coralSoft)
                                        .clickable {
                                            if (tab == "merchant") {
                                                if (isHidden) MemoryStore.clearMerchant(context, value)
                                                else MemoryStore.hideMerchant(context, value)
                                            } else {
                                                if (isHidden) MemoryStore.clearNote(context, value)
                                                else MemoryStore.hideNote(context, value)
                                            }
                                            reload++
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }
}
