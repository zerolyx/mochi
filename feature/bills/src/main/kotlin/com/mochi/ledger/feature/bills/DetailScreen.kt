package com.mochi.ledger.feature.bills

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryAttachmentEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntryRepository
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.fullDateLabel
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun EntryDetailRoute(
    entryId: String,
    callbacks: EntryDetailCallbacks,
    viewModel: EntryDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    EntryDetailScreen(
        state = state,
        entryId = entryId,
        viewModel = viewModel,
        callbacks = callbacks,
    )
}

@Composable
internal fun EntryDetailScreen(
    state: EntryDetailUiState,
    entryId: String,
    viewModel: EntryDetailViewModel,
    callbacks: EntryDetailCallbacks,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var bundle by remember(entryId) { mutableStateOf(EntryDetailBundle()) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var dialogMode by remember { mutableStateOf(DetailDialogMode.NONE) }
    var previewAttachment by remember { mutableStateOf<EntryAttachmentEntity?>(null) }

    LaunchedEffect(entryId, refreshNonce) {
        bundle = viewModel.loadDetailBundle(entryId)
    }

    val attachmentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            uploadAttachmentUri(context, entryId, uri, viewModel)
            bundle = bundle.copy(attachments = viewModel.attachments(entryId))
        }
    }

    val current = bundle.entry
    val categoryById = remember(state.categories) { state.categories.associateBy { it.id } }
    val accountById = remember(state.accounts) { state.accounts.associate { it.account.id to it.account } }
    val tagMap = remember(state.tags) { state.tags.associateBy { it.id } }

    Column(Modifier.fillMaxSize().background(tones.paper).statusBarsPadding().navigationBarsPadding()) {
        MochiTopBar(title = "交易详情", onBack = callbacks.onBack)
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.detail_not_found), style = MochiType.small, color = tones.muted)
            }
            return
        }
        val tags = bundle.tagIds.mapNotNull { tagMap[it] }
        val refundedMinor = bundle.linked.filter { it.type == EntryType.REFUND }.sumOf { it.amountMinor }
        val remainingRefundMinor = (current.amountMinor - refundedMinor).coerceAtLeast(0L)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DetailHeroCard(current, categoryById[current.categoryId], remainingRefundMinor, refundedMinor)
            DetailFactsCard(current, bundle.original, categoryById, accountById, tags, callbacks.onOpenEntry)
            DetailAttachmentsCard(
                attachments = bundle.attachments,
                onAdd = { attachmentLauncher.launch(arrayOf("image/*")) },
                onPreview = { previewAttachment = it },
                onDelete = { attachment ->
                    scope.launch {
                        viewModel.deleteAttachment(entryId, attachment.id)
                        bundle = bundle.copy(attachments = viewModel.attachments(entryId))
                    }
                },
            )
            if (bundle.linked.isNotEmpty()) {
                DetailRelatedCard(bundle.linked, callbacks.onOpenEntry)
            }
            DetailActionButtons(
                current = current,
                remainingRefundMinor = remainingRefundMinor,
                onRefund = { dialogMode = DetailDialogMode.REFUND },
                onReimburse = { dialogMode = DetailDialogMode.REIMBURSE },
                onEdit = { callbacks.onEdit(current.id) },
                onDuplicate = { callbacks.onDuplicate(current) },
                onDelete = { dialogMode = DetailDialogMode.DELETE },
            )
        }
    }

    DetailDialogsHost(
        current = current,
        dialogMode = dialogMode,
        previewAttachment = previewAttachment,
        accounts = state.accounts.map { it.account },
        bundle = bundle,
        viewModel = viewModel,
        onDismissDialog = { dialogMode = DetailDialogMode.NONE },
        onDismissPreview = { previewAttachment = null },
        onRefresh = { refreshNonce++ },
        onDeleted = callbacks.onBack,
    )
}

private enum class DetailDialogMode { NONE, DELETE, REFUND, REIMBURSE }

private suspend fun uploadAttachmentUri(
    context: android.content.Context,
    entryId: String,
    uri: Uri,
    viewModel: EntryDetailViewModel,
) {
    val payload = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
        val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
        val fileName = context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null } ?: "小票图片.jpg"
        Triple(fileName, mime, bytes)
    }
    if (payload == null) {
        viewModel.emitMessage("无法读取图片")
        return
    }
    if (payload.third.size > EntryRepository.MAX_ATTACHMENT_BYTES) {
        viewModel.emitMessage("附件超过 8 MiB，请压缩后再试")
        return
    }
    viewModel.addAttachment(entryId, payload.first, payload.second, payload.third)
}

@Composable
private fun DetailHeroCard(
    current: EntryEntity,
    category: CategoryEntity?,
    remainingRefundMinor: Long,
    refundedMinor: Long,
) {
    val tones = LocalTones.current
    val tint = categoryTone(category, tones)
    val amountColor = when (current.type) {
        EntryType.INCOME, EntryType.REFUND -> tones.pine
        EntryType.TRANSFER -> tones.ink
        else -> tones.ink
    }
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.bg),
                contentAlignment = Alignment.Center,
            ) {
                CategoryGlyph(category?.iconKey, tint.fg, Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    current.merchant.ifBlank { category?.name ?: EntryType.label(current.type) },
                    style = MochiType.title.copy(fontSize = 18.sp),
                    color = tones.ink,
                )
                Text(
                    "${EntryType.label(current.type)} · ${fullDateLabel(current.occurredAt)}",
                    style = MochiType.note,
                    color = tones.muted,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            Money.formatForType(current.type, current.amountMinor),
            style = MochiType.display,
            color = amountColor,
        )
        if (current.type == EntryType.EXPENSE && refundedMinor > 0L) {
            Spacer(Modifier.height(10.dp))
            DetailDivider()
            DetailRow("原额", Money.formatMinor(current.amountMinor))
            DetailRow("已退", Money.formatMinor(refundedMinor))
            DetailRow("净支出", Money.formatMinor(remainingRefundMinor))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailFactsCard(
    current: EntryEntity,
    original: EntryEntity?,
    categoryById: Map<String, CategoryEntity>,
    accountById: Map<String, AccountEntity>,
    tags: List<TagEntity>,
    onOpenEntry: (String) -> Unit,
) {
    val category = categoryById[current.categoryId]
    val account = accountById[current.primaryAccountId]
    val counter = accountById[current.counterAccountId]
    MochiCard {
        if (current.type != EntryType.TRANSFER) {
            DetailRow("分类", category?.let { billsCategoryPath(it, categoryById) } ?: "未分类", category?.iconKey)
            DetailDivider()
        }
        val accountValue = if (current.type == EntryType.TRANSFER) {
            "${account?.name ?: "未知"} → ${counter?.name ?: "未知"}"
        } else {
            account?.name ?: "仅记账（不影响资产）"
        }
        DetailRow("账户", accountValue, "wallet")
        DetailDivider()
        DetailRow("余额影响", if (current.affectsAssets) "已计入账户余额" else "仅计入账单与统计", "check")
        DetailExtraFactsRows(current, original, categoryById, accountById, tags, onOpenEntry)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailExtraFactsRows(
    current: EntryEntity,
    original: EntryEntity?,
    categoryById: Map<String, CategoryEntity>,
    accountById: Map<String, AccountEntity>,
    tags: List<TagEntity>,
    onOpenEntry: (String) -> Unit,
) {
    val tones = LocalTones.current
    val splits = EntryMeta.splits(current.splitsJson)
    val payments = EntryMeta.payments(current.paymentsJson)
    if (splits.isNotEmpty()) {
        DetailDivider()
        val summary = splits.joinToString("，") { s ->
            "${categoryById[s.categoryId]?.name ?: "未分类"} ${Money.formatMinor(s.amountMinor)}"
        }
        DetailRow("分类拆分", summary)
    }
    if (payments.isNotEmpty()) {
        DetailDivider()
        val summary = payments.joinToString("，") { p ->
            "${accountById[p.accountId]?.name ?: "账户"} ${Money.formatMinor(p.amountMinor)}"
        }
        DetailRow("多账户付款", summary)
    }
    if (original != null) {
        DetailDivider()
        RelatedEntryRow("原交易", original, onOpenEntry)
    }
    DetailDivider()
    DetailRow("记录来源", detailSourceLabel(current), "source")
    DetailDivider()
    DetailRow("备注", current.note.ifBlank { "无" }, "note")
    if (tags.isNotEmpty()) {
        DetailDivider()
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { Pill(it.name, false, {}, small = true) }
        }
    }
    if (current.platformStatus.isNotBlank()) {
        DetailDivider()
        Text("平台状态：${current.platformStatus}", style = MochiType.note, color = tones.muted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailAttachmentsCard(
    attachments: List<EntryAttachmentEntity>,
    onAdd: () -> Unit,
    onPreview: (EntryAttachmentEntity) -> Unit,
    onDelete: (EntryAttachmentEntity) -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.detail_attachments_title), style = MochiType.section, color = tones.ink)
            Text(
                stringResource(R.string.detail_add_attachment),
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onAdd).padding(4.dp),
            )
        }
        if (attachments.isEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("还没有小票或凭证照片。", style = MochiType.note, color = tones.muted)
        } else {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                attachments.forEach { attachment ->
                    val thumb = remember(attachment.id) { decodeSampledAttachment(attachment.bytes, 360) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tones.soft)
                                .clickable { onPreview(attachment) },
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = attachment.fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Text(
                            "移除",
                            style = MochiType.note,
                            color = tones.coral,
                            modifier = Modifier.clickable { onDelete(attachment) }.padding(4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRelatedCard(
    linked: List<EntryEntity>,
    onOpenEntry: (String) -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Text(stringResource(R.string.detail_related_records), style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(6.dp))
        linked.forEachIndexed { index, item ->
            RelatedEntryRow(EntryType.label(item.type), item, onOpenEntry)
            if (index != linked.lastIndex) DetailDivider()
        }
    }
}

@Composable
private fun DetailActionButtons(
    current: EntryEntity,
    remainingRefundMinor: Long,
    onRefund: () -> Unit,
    onReimburse: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val tones = LocalTones.current
    if (current.type == EntryType.EXPENSE && remainingRefundMinor > 0L) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiButton(
                stringResource(R.string.detail_refund_action),
                onClick = onRefund,
                primary = false,
                modifier = Modifier.weight(1f),
            )
            MochiButton(
                stringResource(R.string.detail_reimburse_action),
                onClick = onReimburse,
                primary = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MochiButton(stringResource(R.string.detail_edit), onClick = onEdit, modifier = Modifier.weight(1f))
        MochiButton("复制这笔流水", onClick = onDuplicate, primary = false, modifier = Modifier.weight(1f))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tones.coralSoft)
            .clickable(onClick = onDelete)
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.detail_delete), style = MochiType.small, color = tones.coral, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DetailDialogsHost(
    current: EntryEntity?,
    dialogMode: DetailDialogMode,
    previewAttachment: EntryAttachmentEntity?,
    accounts: List<AccountEntity>,
    bundle: EntryDetailBundle,
    viewModel: EntryDetailViewModel,
    onDismissDialog: () -> Unit,
    onDismissPreview: () -> Unit,
    onRefresh: () -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    previewAttachment?.let { DetailAttachmentViewerDialog(it, onDismissPreview) }
    current ?: return
    val refundedMinor = bundle.linked.filter { it.type == EntryType.REFUND }.sumOf { it.amountMinor }
    val remaining = (current.amountMinor - refundedMinor).coerceAtLeast(0L)
    when (dialogMode) {
        DetailDialogMode.DELETE -> MochiAlertDialog(
            title = "删除这笔交易？",
            text = stringResource(R.string.detail_delete_body),
            confirmLabel = stringResource(R.string.bills_move_to_trash),
            danger = true,
            onConfirm = {
                onDismissDialog()
                scope.launch {
                    val result = viewModel.deleteEntry(current.id)
                    if (result.isSuccess) {
                        withContext(Dispatchers.Main.immediate) { onDeleted() }
                    }
                }
            },
            onDismiss = onDismissDialog,
        )
        DetailDialogMode.REFUND -> DetailRefundDialog(
            original = current,
            remainingMinor = remaining,
            accounts = accounts,
            viewModel = viewModel,
            onDone = { onDismissDialog(); onRefresh() },
            onDismiss = onDismissDialog,
        )
        DetailDialogMode.REIMBURSE -> DetailReimburseDialog(
            original = current,
            viewModel = viewModel,
            onDone = { onDismissDialog(); onRefresh() },
            onDismiss = onDismissDialog,
        )
        DetailDialogMode.NONE -> Unit
    }
}

private fun detailSourceLabel(entry: EntryEntity): String = when (entry.source) {
    EntrySource.IMPORT -> "导入账单"
    EntrySource.OCR -> "截图/文字识别后确认"
    EntrySource.RECURRING -> "固定开销确认"
    EntrySource.TRANSFER_FEE -> "转账手续费"
    else -> "手动记账"
}

@Composable
private fun DetailRow(label: String, value: String, iconKey: String? = null) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (iconKey != null) MochiGlyph(iconKey, tones.muted, Modifier.size(14.dp), 1.8f)
            Text(label, style = MochiType.small, color = tones.muted)
        }
        Spacer(Modifier.width(12.dp))
        Text(value, style = MochiType.body.copy(fontSize = 14.sp), color = tones.ink)
    }
}

@Composable
private fun DetailDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalTones.current.line.copy(alpha = .5f)))
}

@Composable
private fun RelatedEntryRow(label: String, item: EntryEntity, onOpenEntry: (String) -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onOpenEntry(item.id) }
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .semantics { contentDescription = "$label ${Money.formatMinor(item.amountMinor)}" },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "$label · ${item.merchant.ifBlank { item.note.ifBlank { EntryType.label(item.type) } }}",
                style = MochiType.body.copy(fontSize = 13.5.sp),
                color = tones.ink,
            )
            Text(fullDateLabel(item.occurredAt), style = MochiType.note, color = tones.muted)
        }
        Text(Money.formatMinor(item.amountMinor), style = MochiType.small, color = tones.pine, fontWeight = FontWeight.SemiBold)
    }
}
