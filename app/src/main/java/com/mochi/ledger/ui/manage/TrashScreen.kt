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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.OperationLogEntity
import com.mochi.ledger.data.TrashEntryEntity
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@Composable
fun TrashScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("trash") }
    var trash by remember { mutableStateOf<List<TrashEntryEntity>>(emptyList()) }
    var logs by remember { mutableStateOf<List<OperationLogEntity>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var actionTarget by remember { mutableStateOf<TrashEntryEntity?>(null) }
    var purgeTarget by remember { mutableStateOf<TrashEntryEntity?>(null) }

    LaunchedEffect(reload) {
        trash = runCatching { vm.trashEntries() }.getOrDefault(emptyList())
        logs = runCatching { vm.operationLog(30) }.getOrDefault(emptyList())
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "回收站",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (trash.isNotEmpty() || logs.isNotEmpty()) {
                        ManageSummaryStrip(
                            metrics = listOf(
                                ManageMetric("已删除流水", trash.size.toString()),
                                ManageMetric("最近操作记录", logs.size.toString()),
                            ),
                        )
                    }
                    MochiSegmentedControl(
                        options = listOf("trash" to "已删除流水", "logs" to "操作记录"),
                        selected = tab,
                        onSelect = { tab = it },
                    )
                }
            }
            message?.let { msg ->
                item(key = "msg") {
                    Text(msg, style = MochiType.note, color = tones.pine)
                }
            }
            if (tab == "trash") {
                if (trash.isEmpty()) {
                    item(key = "emptyTrash") {
                        ManageEmptyCard(
                            glyph = "trash",
                            title = "回收站为空",
                            subtitle = "删除的流水会暂存于此，可随时恢复或彻底清理",
                        )
                    }
                } else {
                    item(key = "trashCard") {
                        MochiCard {
                            trash.forEachIndexed { index, item ->
                                if (index > 0) Hairline()
                                val timeStr = Instant.ofEpochMilli(item.deletedAt)
                                    .atZone(ZoneId.systemDefault())
                                    .toLocalDateTime()
                                    .toString()
                                    .replace('T', ' ')
                                    .take(16)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { actionTarget = item }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tones.soft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        MochiGlyph("trash", tones.inkSoft, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            item.summary,
                                            style = MochiType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                            color = tones.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text("删除于 $timeStr", style = MochiType.note, color = tones.muted)
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .semantics { contentDescription = "操作" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        MochiGlyph("more", tones.muted, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (logs.isEmpty()) {
                    item(key = "emptyLogs") {
                        ManageEmptyCard(
                            glyph = "file",
                            title = "暂无操作记录",
                            subtitle = "删除、恢复及重要账本变更会记录在这里",
                        )
                    }
                } else {
                    item(key = "logsCard") {
                        MochiCard {
                            logs.forEachIndexed { index, log ->
                                if (index > 0) Hairline()
                                val timeStr = Instant.ofEpochMilli(log.createdAt)
                                    .atZone(ZoneId.systemDefault())
                                    .toLocalDateTime()
                                    .toString()
                                    .replace('T', ' ')
                                    .take(16)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        log.detail,
                                        style = MochiType.small.copy(fontSize = 13.sp),
                                        color = tones.ink,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        timeStr,
                                        style = MochiType.note.copy(fontSize = 10.5.sp, fontFeatureSettings = "tnum"),
                                        color = tones.muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    actionTarget?.let { item ->
        ManageActionSheetDialog(
            title = item.summary,
            actions = listOf(
                ManageSheetAction("恢复这条流水", "replay") {
                    scope.launch {
                        val result = vm.restoreTrash(item.id)
                        message = if (result.isSuccess) "已恢复" else result.exceptionOrNull()?.message
                        reload++
                    }
                },
                ManageSheetAction("彻底删除", "trash", danger = true) {
                    purgeTarget = item
                },
            ),
            onDismiss = { actionTarget = null },
        )
    }

    purgeTarget?.let { target ->
        MochiAlertDialog(
            title = "彻底删除？",
            text = "彻底删除后无法恢复，关联附件也会一并清理。",
            confirmLabel = "彻底删除",
            danger = true,
            onConfirm = {
                purgeTarget = null
                scope.launch {
                    vm.purgeTrash(target.id)
                    reload++
                }
            },
            onDismiss = { purgeTarget = null },
        )
    }
}
