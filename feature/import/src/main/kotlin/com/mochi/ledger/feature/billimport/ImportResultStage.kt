package com.mochi.ledger.feature.billimport

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.ImportRowEntity
import com.mochi.ledger.data.ImportStatus
import com.mochi.ledger.data.MochiRepository
import com.mochi.ledger.data.bill.needsImportFollowUp
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

@Composable
internal fun ResultStage(
    result: MochiRepository.ImportCommitResult?,
    rows: List<ImportRowEntity>,
    fileName: String,
    platform: String,
    busy: Boolean,
    error: String?,
    onOpenBills: () -> Unit,
    onReview: (String) -> Unit,
    onUndo: () -> Unit,
    onAgain: () -> Unit,
) {
    val tones = LocalTones.current
    val now = remember(rows) { System.currentTimeMillis() }
    val fixRemaining = rows.count { needsImportFollowUp(it, rows, now) }
    val skipRemaining = rows.count { it.status != ImportStatus.IMPORTED && !needsImportFollowUp(it, rows, now) }
    val importedCounts = rows.filter { it.status == ImportStatus.IMPORTED }.groupingBy { it.normalizedType }.eachCount()

    Column(Modifier.fillMaxSize().background(tones.paper).verticalScroll(rememberScrollState()).padding(20.dp)) {
        ResultStatusCard(result, importedCounts.values.sum(), fixRemaining, skipRemaining)
        Spacer(Modifier.height(12.dp))
        ResultCompositionCard(importedCounts, fileName, platform, fixRemaining)
        Spacer(Modifier.height(14.dp))
        if (error != null) Text(error, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(bottom = 8.dp))
        ResultActionButtons(fixRemaining, skipRemaining, busy, onOpenBills, onReview, onUndo, onAgain)
    }
}

@Composable
private fun ResultStatusCard(
    result: MochiRepository.ImportCommitResult?,
    writtenCount: Int,
    fixRemaining: Int,
    skipRemaining: Int,
) {
    val tones = LocalTones.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tones.card).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(CircleShape).background(tones.pineSoft),
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                key = if (fixRemaining > 0) "info" else "check",
                tint = tones.pine,
                modifier = Modifier.size(28.dp).semantics {
                    contentDescription = if (fixRemaining > 0) "仍需核对" else "导入完成"
                },
                strokeWidthDp = 1.9f,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(if (fixRemaining > 0) "部分账单修正后可写入" else "这次导入完成", style = MochiType.section, color = tones.ink)
        val summaryText = if (result == null) "" else buildList {
            add("本次写入 $writtenCount")
            if (fixRemaining > 0) add("修正后可写入 $fixRemaining")
            if (skipRemaining > 0) add("本次跳过 $skipRemaining")
            if (result.duplicates > 0) add("其中重复 ${result.duplicates}")
        }.joinToString(" · ")
        Text(summaryText, style = MochiType.small, color = tones.inkSoft, modifier = Modifier.padding(top = 5.dp))
        Text("本次写入账单，账户余额保持不变。", style = MochiType.note, color = tones.pine, modifier = Modifier.padding(top = 5.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCompositionCard(
    importedCounts: Map<String, Int>,
    fileName: String,
    platform: String,
    fixRemaining: Int,
) {
    val tones = LocalTones.current
    MochiCard {
        Text("本批构成", style = MochiType.section, color = tones.ink)
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val orderedTypes = listOf(
                EntryType.EXPENSE, EntryType.INCOME, EntryType.TRANSFER,
                EntryType.REFUND, EntryType.REIMBURSEMENT,
                EntryType.LOAN_OUT, EntryType.LOAN_IN, EntryType.LOAN_REPAY,
            )
            orderedTypes.mapNotNull { type -> importedCounts[type]?.takeIf { it > 0 }?.let { type to it } }.forEach { (type, count) ->
                Text(
                    "${typeLabel(type)} $count",
                    style = MochiType.small.copy(fontSize = 10.sp),
                    color = tones.inkSoft,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .background(tones.soft)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            val unknown = importedCounts["unknown"] ?: 0
            if (unknown > 0) {
                Text(
                    "待确认 $unknown",
                    style = MochiType.small.copy(fontSize = 10.sp),
                    color = tones.coral,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .background(tones.coralSoft)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Text(
            "来源 ${platformLabel(platform)} · $fileName",
            style = MochiType.small.copy(fontSize = 10.5.sp),
            color = tones.muted,
            modifier = Modifier.padding(top = 7.dp),
        )
        if (fixRemaining > 0) {
            Text("也可以稍后从「最近导入」继续核对。", style = MochiType.note, color = tones.muted, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun ResultActionButtons(
    fixRemaining: Int,
    skipRemaining: Int,
    busy: Boolean,
    onOpenBills: () -> Unit,
    onReview: (String) -> Unit,
    onUndo: () -> Unit,
    onAgain: () -> Unit,
) {
    if (fixRemaining > 0) {
        MochiButton("继续处理 $fixRemaining 笔（修正后可写入）", { onReview("pending") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
        Spacer(Modifier.height(8.dp))
    }
    MochiButton("查看导入账单", onOpenBills, modifier = Modifier.fillMaxWidth(), primary = fixRemaining == 0)
    Spacer(Modifier.height(8.dp))
    if (skipRemaining > 0) {
        MochiButton(
            "查看 $skipRemaining 笔本次跳过",
            { onReview("skip") },
            modifier = Modifier.fillMaxWidth(),
            primary = false,
            enabled = !busy,
        )
        Spacer(Modifier.height(8.dp))
    }
    MochiButton("继续导入", onAgain, modifier = Modifier.fillMaxWidth(), primary = false)
    Spacer(Modifier.height(8.dp))
    MochiButton(if (busy) "正在撤销…" else "撤销本次导入", onUndo, modifier = Modifier.fillMaxWidth(), primary = false, enabled = !busy)
}
