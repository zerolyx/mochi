package com.mochi.ledger.feature.billimport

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.ImportBatchEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

@Composable
internal fun PickStage(
    batches: List<ImportBatchEntity>,
    busy: Boolean,
    error: String?,
    onPick: () -> Unit,
    onUndoBatch: (ImportBatchEntity) -> Unit,
    onContinueBatch: (ImportBatchEntity) -> Unit = {},
) {
    val tones = LocalTones.current
    var rulesOpen by rememberSaveable { mutableStateOf(false) }
    var showAllHistory by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    ) {
        item(key = "promise") {
            Text(
                "在本机预览，确认后导入。导入仅计入账单，账户余额保持原值。",
                style = MochiType.note,
                color = tones.muted,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        item(key = "pick") { PickFileButtonSection(busy = busy, error = error, onPick = onPick) }
        item(key = "rules") { ImportRulesCollapsible(rulesOpen = rulesOpen, onToggle = { rulesOpen = !rulesOpen }) }
        if (batches.isNotEmpty()) {
            item(key = "historyHead") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("最近导入", style = MochiType.section, color = tones.ink)
                    Spacer(Modifier.weight(1f))
                    Text("${batches.size} 次", style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.muted)
                }
            }
            val shown = if (showAllHistory) batches else batches.take(3)
            items(shown, key = { it.id }) { batch ->
                ImportBatchHistoryCard(batch = batch, onUndoBatch = onUndoBatch, onContinueBatch = onContinueBatch)
            }
            if (batches.size > 3 && !showAllHistory) {
                item(key = "historyMore") {
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { showAllHistory = true }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("查看全部 ${batches.size} 次", style = MochiType.small.copy(fontSize = 11.sp), color = tones.pine)
                        MochiGlyph("chevron-down", tones.pine, Modifier.size(11.dp), 2f)
                    }
                }
            }
        } else {
            item(key = "historyEmpty") {
                Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                    Text("还没有导入批次", style = MochiType.small.copy(fontSize = 11.sp), color = tones.muted)
                    Text(
                        "导入完成后，可在这里按批次撤销该批流水。",
                        style = MochiType.small.copy(fontSize = 10.sp),
                        color = tones.muted.copy(alpha = .8f),
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PickFileButtonSection(busy: Boolean, error: String?, onPick: () -> Unit) {
    val tones = LocalTones.current
    Column(Modifier.padding(top = 14.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(if (busy) tones.pine.copy(alpha = .45f) else tones.pine)
                .clickable(enabled = !busy, onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (busy) "解析中…" else "选择文件",
                style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                color = tones.card,
            )
        }
        Text(
            "微信 / 支付宝 CSV、XLSX · 单个文件不超过 12MB",
            style = MochiType.small.copy(fontSize = 10.5.sp),
            color = tones.muted,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (error != null) Text(error, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun ImportRulesCollapsible(rulesOpen: Boolean, onToggle: () -> Unit) {
    val tones = LocalTones.current
    Column(Modifier.padding(top = 18.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(tones.soft)
                .clickable(onClick = onToggle)
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("导入会怎么处理？", style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium), color = tones.ink)
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (rulesOpen) "收起" else "展开", style = MochiType.small.copy(fontSize = 10.5.sp), color = tones.pine)
                MochiGlyph(if (rulesOpen) "chevron-up" else "chevron-down", tones.pine, Modifier.size(11.dp), 2f)
            }
        }
        if (rulesOpen) {
            MochiCard(Modifier.padding(top = 8.dp)) {
                listOf(
                    "来源有明确收/支方向：按来源方向。",
                    "来源没有方向：负金额算支出，正金额算收入。",
                    "转账、退款、报销、借贷本金保留专用类型，不伪装成普通收支。",
                    "无法判断方向的行留在预览里，行内选支出/收入。",
                    "同一交易号的疑似重复只提示，不静默删除。",
                    "确认导入只写账单和统计；账户余额保持不变。",
                ).forEach { rule ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("·", style = MochiType.small, color = tones.pine, modifier = Modifier.width(10.dp))
                        Text(rule, style = MochiType.note, color = tones.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportBatchHistoryCard(
    batch: ImportBatchEntity,
    onUndoBatch: (ImportBatchEntity) -> Unit,
    onContinueBatch: (ImportBatchEntity) -> Unit,
) {
    val tones = LocalTones.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 7.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(tones.card)
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                batch.fileName.ifBlank { "未命名文件" },
                style = MochiType.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                color = tones.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                statusLabel(batch.status),
                style = MochiType.small.copy(fontSize = 10.sp),
                color = if (batch.status == ImportStatus.BATCH_UNDONE) tones.muted else tones.pine,
            )
        }
        Text(
            "${formatDate(batch.createdAt)} · 导入 ${batch.importedRows} · 跳过 ${batch.skippedRows} · " +
                "待确认 ${batch.pendingRows} · 重复 ${batch.duplicateRows}",
            style = MochiType.small.copy(fontSize = 10.sp),
            color = tones.muted,
            modifier = Modifier.padding(top = 3.dp),
        )
        if (batch.status != ImportStatus.BATCH_UNDONE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (batch.status == ImportStatus.BATCH_PARTIAL && (batch.pendingRows > 0 || batch.failedRows > 0)) {
                    Text(
                        "继续处理剩余 ${batch.pendingRows + batch.failedRows} 行",
                        style = MochiType.small.copy(fontSize = 10.5.sp),
                        color = tones.pine,
                        modifier = Modifier
                            .padding(top = 4.dp, end = 10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onContinueBatch(batch) }
                            .padding(vertical = 3.dp),
                    )
                }
                Text(
                    "撤销这批导入",
                    style = MochiType.small.copy(fontSize = 10.5.sp),
                    color = tones.coral,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onUndoBatch(batch) }
                        .padding(vertical = 3.dp),
                )
            }
        }
    }
}
