package com.mochi.ledger.feature.manage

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.components.TextInputDialog
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

private sealed interface LedgerModal {
    data class Action(val ledger: LedgerEntity) : LedgerModal
    data object Add : LedgerModal
    data class Rename(val ledger: LedgerEntity) : LedgerModal
    data class Archive(val ledger: LedgerEntity) : LedgerModal
}

@Composable
fun LedgersScreen(
    onBack: () -> Unit,
    vm: CatalogManageViewModel = hiltViewModel(),
) {
    val tones = LocalTones.current
    val ledgers by vm.ledgers.collectAsStateWithLifecycle()
    val archived by vm.archivedLedgers.collectAsStateWithLifecycle()
    val current by vm.selectedLedger.collectAsStateWithLifecycle()
    var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var activeModal by remember { mutableStateOf<LedgerModal?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var addSubmitting by remember { mutableStateOf(false) }

    LaunchedEffect(ledgers, archived) {
        counts = (ledgers + archived).associate { it.id to vm.ledgerEntryCount(it.id) }
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "账本管理",
            onBack = onBack,
            actions = { GlyphAction("新建", "plus", { error = null; activeModal = LedgerModal.Add }) },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { message ->
                item(key = "error") { Text(message, style = MochiType.note, color = tones.coral) }
            }
            item(key = "summary") {
                ManageSummaryStrip(
                    metrics = listOf(
                        ManageMetric("活跃账本", "${ledgers.size}"),
                        ManageMetric("累计流水", "${counts.values.sum()}"),
                        ManageMetric("已归档", "${archived.size}"),
                    ),
                )
            }
            item(key = "active") {
                ActiveLedgersSection(
                    ledgers = ledgers,
                    currentId = current?.id,
                    counts = counts,
                    onSelect = vm::selectLedger,
                    onMore = { activeModal = LedgerModal.Action(it) },
                )
            }
            if (archived.isNotEmpty()) {
                item(key = "archived") {
                    ArchivedLedgersSection(archived = archived, counts = counts, onRestore = vm::restoreLedger)
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    LedgerDialogs(
        vm = vm,
        activeCount = ledgers.size,
        currentId = current?.id,
        counts = counts,
        modal = activeModal,
        addSubmitting = addSubmitting,
        onModalChange = { activeModal = it },
        onSetSubmitting = { addSubmitting = it },
        onError = { error = it },
    )
}

@Composable
private fun ActiveLedgersSection(
    ledgers: List<LedgerEntity>,
    currentId: String?,
    counts: Map<String, Int>,
    onSelect: (String) -> Unit,
    onMore: (LedgerEntity) -> Unit,
) {
    val tones = LocalTones.current
    SectionHead("我的账本", "流水与统计按账本隔离，账户余额共享")
    MochiCard {
        ledgers.forEachIndexed { index, ledger ->
            if (index > 0) Hairline()
            val isCurrent = ledger.id == currentId
            val count = counts[ledger.id] ?: 0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onMore(ledger) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isCurrent) tones.pineSoft else tones.soft),
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph(
                        key = "book-open",
                        tint = if (isCurrent) tones.pine else tones.inkSoft,
                        modifier = Modifier.size(18.dp),
                        strokeWidthDp = 1.8f,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            ledger.name,
                            style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                            color = tones.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isCurrent) {
                            Text(
                                "当前",
                                style = MochiType.note.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = tones.pine,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(tones.pineSoft)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text("$count 笔流水", style = MochiType.note, color = tones.muted)
                }
                if (!isCurrent) {
                    Text(
                        "切换",
                        style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(tones.pineSoft)
                            .clickable { onSelect(ledger.id) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape).semantics { contentDescription = "账本操作" },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("more", tones.muted, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                }
            }
        }
    }
}

@Composable
private fun ArchivedLedgersSection(
    archived: List<LedgerEntity>,
    counts: Map<String, Int>,
    onRestore: (String) -> Unit,
) {
    val tones = LocalTones.current
    SectionHead("已归档", "历史流水仍完整保留")
    MochiCard {
        archived.forEachIndexed { index, ledger ->
            if (index > 0) Hairline()
            val count = counts[ledger.id] ?: 0
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tones.soft),
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph("book-open", tones.muted, Modifier.size(17.dp), strokeWidthDp = 1.8f)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ledger.name, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.muted)
                    Text("已归档 · $count 笔流水", style = MochiType.note, color = tones.muted)
                }
                Text(
                    "恢复",
                    style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    color = tones.pine,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(tones.pineSoft)
                        .clickable { onRestore(ledger.id) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun LedgerDialogs(
    vm: CatalogManageViewModel,
    activeCount: Int,
    currentId: String?,
    counts: Map<String, Int>,
    modal: LedgerModal?,
    addSubmitting: Boolean,
    onModalChange: (LedgerModal?) -> Unit,
    onSetSubmitting: (Boolean) -> Unit,
    onError: (String?) -> Unit,
) {
    when (modal) {
        is LedgerModal.Action -> {
            val ledger = modal.ledger
            val isCurrent = ledger.id == currentId
            val actions = buildList {
                if (!isCurrent) add(ManageSheetAction("切换为当前账本", "check") { vm.selectLedger(ledger.id) })
                add(ManageSheetAction("改名", "pen") { onModalChange(LedgerModal.Rename(ledger)) })
                if (activeCount > 1) {
                    add(ManageSheetAction("归档账本", "trash", danger = true) { onModalChange(LedgerModal.Archive(ledger)) })
                }
            }
            ManageActionSheetDialog(
                title = ledger.name,
                subtitle = "${counts[ledger.id] ?: 0} 笔流水",
                actions = actions,
                onDismiss = { onModalChange(null) },
            )
        }
        LedgerModal.Add -> TextInputDialog(
            title = "新建账本",
            label = "账本名称",
            placeholder = "例如：旅行账本",
            onConfirm = { name ->
                if (addSubmitting) return@TextInputDialog
                onSetSubmitting(true)
                onModalChange(null)
                onError(null)
                vm.createLedger(name) { result ->
                    onSetSubmitting(false)
                    result.exceptionOrNull()?.let { onError(it.message ?: "新建账本失败") }
                }
            },
            onDismiss = { onModalChange(null) },
        )
        is LedgerModal.Rename -> TextInputDialog(
            title = "账本改名",
            label = "新名称",
            initial = modal.ledger.name,
            onConfirm = { name -> onModalChange(null); vm.renameLedger(modal.ledger.id, name) },
            onDismiss = { onModalChange(null) },
        )
        is LedgerModal.Archive -> MochiAlertDialog(
            title = "归档「${modal.ledger.name}」？",
            text = "归档后不再出现在首页切换中，流水和账户余额都不变。",
            confirmLabel = "归档",
            danger = true,
            onConfirm = { onModalChange(null); vm.archiveLedger(modal.ledger.id) },
            onDismiss = { onModalChange(null) },
        )
        null -> Unit
    }
}
