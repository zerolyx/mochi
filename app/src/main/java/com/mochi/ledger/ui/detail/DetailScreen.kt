package com.mochi.ledger.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import android.graphics.BitmapFactory
import com.mochi.ledger.data.EntryAttachmentEntity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.components.dateLabel
import com.mochi.ledger.ui.components.fullDateLabel
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DetailScreen(
    vm: MochiViewModel,
    entryId: String,
    onBack: () -> Unit,
    onEdit: (EntryEntity) -> Unit,
    onCopy: (EntryEntity) -> Unit,
    onOpenRelated: ((String) -> Unit)? = null,
) {
    val tones = LocalTones.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accountRows by vm.accounts.collectAsStateWithLifecycle()
    val allTags by vm.tags.collectAsStateWithLifecycle()
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val accounts = remember(accountRows) { accountRows.associate { it.account.id to it.account } }

    var entry by remember { mutableStateOf<EntryEntity?>(null) }
    var tagIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var linked by remember { mutableStateOf<List<EntryEntity>>(emptyList()) }
    var original by remember { mutableStateOf<EntryEntity?>(null) }
    var showActions by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDelete by remember { mutableStateOf(false) }
    var showRefund by remember { mutableStateOf(false) }
    var showCopy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var attachments by remember { mutableStateOf<List<EntryAttachmentEntity>>(emptyList()) }
    var previewAttachment by remember { mutableStateOf<EntryAttachmentEntity?>(null) }
    var attachmentError by remember { mutableStateOf<String?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use {
                            com.mochi.ledger.data.FileLimits.readAtMost(
                                it,
                                com.mochi.ledger.data.MochiRepository.MAX_ATTACHMENT_BYTES,
                            )
                        } ?: error("读不到图片")
                    }
                    vm.addAttachment(
                        entryId = entryId,
                        fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "receipt.jpg",
                        mime = context.contentResolver.getType(uri) ?: "image/jpeg",
                        bytes = bytes,
                    )
                    attachments = vm.attachments(entryId)
                    attachmentError = null
                }.onFailure { attachmentError = it.message }
            }
        }
    }
    var showReimburse by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(entryId, reloadKey) {
        loading = true
        val loaded = vm.entry(entryId)
        entry = loaded
        if (loaded != null) {
            tagIds = vm.entryTagIds(entryId)
            linked = vm.linkedEntries(entryId)
            original = loaded.linkedEntryId?.let { vm.entry(it) }?.takeIf { it.ledgerId == loaded.ledgerId }
            attachments = runCatching { vm.attachments(entryId) }.getOrDefault(emptyList())
        }
        loading = false
    }

    val current = entry
    val refundedMinor = remember(linked) {
        linked.asSequence().filter { it.type == EntryType.REFUND }.sumOf { it.amountMinor }
    }
    val remainingRefundMinor = ((current?.amountMinor ?: 0L) - refundedMinor).coerceAtLeast(0L)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tones.paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        MochiTopBar(
            title = "交易详情",
            onBack = onBack,
            actions = {
                if (!loading && current != null) {
                    Text(
                        "编辑",
                        style = MochiType.body.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable { onEdit(current) }.padding(horizontal = 10.dp, vertical = 12.dp),
                    )
                    Box {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                                .clickable { showActions = true }.semantics { contentDescription = "更多交易操作" },
                            contentAlignment = Alignment.Center,
                        ) { MochiGlyph("more", tones.inkSoft, Modifier.size(18.dp)) }
                        DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }, containerColor = tones.card) {
                            DropdownMenuItem(text = { Text("复制账单") }, onClick = { showActions = false; showCopy = true })
                            if (current.type == EntryType.EXPENSE && remainingRefundMinor > 0L) {
                                DropdownMenuItem(text = { Text("记退款") }, onClick = { showActions = false; showRefund = true })
                            }
                            if (current.type == EntryType.EXPENSE) {
                                DropdownMenuItem(text = { Text("记报销") }, onClick = { showActions = false; showReimburse = true })
                            }
                            DetailDivider()
                            DropdownMenuItem(text = { Text("删除", color = tones.coral) }, onClick = { showActions = false; showDelete = true })
                        }
                    }
                }
            },
        )
        if (loading) {
            Text("正在读这笔流水…", style = MochiType.small, color = tones.muted, modifier = Modifier.padding(20.dp))
        } else if (current == null) {
            Text("这笔流水已经不在了。", style = MochiType.section, color = tones.ink, modifier = Modifier.padding(20.dp))
        } else {
            val category = current.categoryId?.let { categoryById[it] }
            val tags = allTags.filter { it.id in tagIds }
            Column(Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(tones.card)
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        EntryType.label(current.type),
                        style = MochiType.label,
                        color = tones.muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        Money.formatForType(current.type, current.amountMinor),
                        style = MochiType.display,
                        color = when (current.type) {
                            EntryType.EXPENSE, EntryType.LOAN_OUT -> tones.coral
                            EntryType.INCOME, EntryType.REFUND, EntryType.REIMBURSEMENT, EntryType.LOAN_IN -> tones.sage
                            else -> tones.pine
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        current.merchant.ifBlank { EntryType.label(current.type) },
                        style = MochiType.section,
                        color = tones.ink,
                    )
                    Text(fullDateLabel(current.occurredAt), style = MochiType.note, color = tones.muted)
                }

                if (original != null || linked.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    MochiCard {
                        Text(if (refundedMinor > 0L) "退款与关联记录" else "关联记录", style = MochiType.section, color = tones.ink)
                        if (current.type == EntryType.EXPENSE && refundedMinor > 0L) {
                            DetailRow("原额", Money.formatMinor(current.amountMinor))
                            DetailRow("已退", Money.formatMinor(refundedMinor))
                            DetailRow("净支出", Money.formatMinor(remainingRefundMinor))
                        }
                        original?.let { entry ->
                            RelatedEntryRow("原单", entry, onOpenRelated)
                        }
                        linked.forEach { related ->
                            RelatedEntryRow(EntryType.label(related.type), related, onOpenRelated)
                        }
                    }
                } else if (current.type == EntryType.REFUND) {
                    Spacer(Modifier.height(10.dp))
                    MochiCard {
                        Text("待关联原单", style = MochiType.section, color = tones.ink)
                        Spacer(Modifier.height(5.dp))
                        Text("选择原支出后，这笔退款会冲减对应的支出统计。", style = MochiType.note, color = tones.muted)
                        Spacer(Modifier.height(8.dp))
                        MochiButton("选择原单", { onEdit(current) }, primary = false)
                    }
                }

                Spacer(Modifier.height(10.dp))
                MochiCard {
                    DetailRow("分类", category?.name ?: "未分类", category?.iconKey)
                    DetailDivider()
                    DetailRow(
                        "账户",
                        if (current.type == EntryType.TRANSFER) {
                            "${current.primaryAccountId?.let { accounts[it]?.name } ?: "—"} → ${current.counterAccountId?.let { accounts[it]?.name } ?: "—"}"
                        } else {
                            current.primaryAccountId?.let { accounts[it]?.name } ?: "仅记账，不影响资产"
                        },
                        "wallet",
                    )
                    val counterOriginalMinor = current.counterOriginalAmountMinor
                    if (current.type == EntryType.TRANSFER && counterOriginalMinor != null) {
                        DetailDivider()
                        val counterCode = current.counterAccountId?.let { accounts[it]?.currency } ?: "CNY"
                        DetailRow(
                            "转入",
                            "${com.mochi.ledger.data.CurrencyUnits.originalText(counterOriginalMinor, counterCode)} · " +
                                "折合 ${Money.formatMinor(current.counterAmountMinor ?: current.amountMinor)} · " +
                                "汇率 ${java.math.BigDecimal(current.counterRateMicros).movePointLeft(6).stripTrailingZeros().toPlainString()}",
                            "swap",
                        )
                    }
                    DetailDivider()
                    DetailRow("余额影响", if (current.affectsAssets) "已计入账户余额" else "仅计入账单与统计", "check")
                    val originalMinor = current.originalAmountMinor
                    if (current.currency != "CNY" && originalMinor != null) {
                        DetailDivider()
                        DetailRow(
                            "原币",
                            "${com.mochi.ledger.data.CurrencyUnits.originalText(originalMinor, current.currency)} · " +
                                "汇率 ${java.math.BigDecimal(current.rateMicros).movePointLeft(6).stripTrailingZeros().toPlainString()}",
                            "wallet",
                        )
                    }
                    val splits = com.mochi.ledger.data.EntryMeta.splits(current.splitsJson)
                    if (splits.isNotEmpty()) {
                        DetailDivider()
                        DetailRow(
                            "拆分",
                            splits.joinToString("；") {
                                "${categories.firstOrNull { c -> c.id == it.categoryId }?.name ?: "未分类"} ${Money.formatMinor(it.amountMinor)}"
                            },
                            "folder",
                        )
                    }
                    val payments = com.mochi.ledger.data.EntryMeta.payments(current.paymentsJson)
                    if (payments.isNotEmpty()) {
                        DetailDivider()
                        DetailRow(
                            "付款分配",
                            payments.joinToString("；") {
                                "${accounts[it.accountId]?.name ?: "账户"} ${Money.formatMinor(it.amountMinor)}"
                            },
                            "wallet",
                        )
                    }
                    DetailDivider()
                    DetailRow("记录来源", sourceLabel(current), "source")
                    DetailDivider()
                    DetailRow("备注", current.note.ifBlank { "无" }, "note")
                    if (tags.isNotEmpty()) {
                        DetailDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("标签", style = MochiType.small.copy(fontSize = 11.sp), color = tones.muted, modifier = Modifier.width(64.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                tags.forEach { Pill(it.name, false, {}, small = true) }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                MochiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("凭证", style = MochiType.section, color = tones.ink)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "添加照片",
                            style = MochiType.note,
                            color = tones.pine,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .clickable { pickImage.launch("image/*") }
                                .padding(6.dp),
                        )
                    }
                    if (attachments.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            attachments.forEach { attachment ->
                                Box(Modifier.size(84.dp)) {
                                    var bitmap by remember(attachment.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
                                    LaunchedEffect(attachment.id) {
                                        bitmap = withContext(Dispatchers.Default) {
                                            decodeSampled(attachment.bytes, 240)
                                        }
                                    }
                                    val decodedBitmap = bitmap
                                    if (decodedBitmap != null) {
                                        Image(
                                            bitmap = decodedBitmap.asImageBitmap(),
                                            contentDescription = attachment.fileName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { previewAttachment = attachment },
                                        )
                                    }
                                    Text(
                                        "×",
                                        style = MochiType.note,
                                        color = tones.coral,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(tones.card.copy(alpha = .9f))
                                            .clickable {
                                                scope.launch {
                                                    runCatching { vm.deleteAttachment(entryId, attachment.id) }
                                                    attachments = vm.attachments(entryId)
                                                }
                                            }
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (attachmentError != null) {
                        Text(attachmentError!!, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 4.dp))
                    }
                }

                Spacer(Modifier.height(30.dp))
            }
        }
    }

    val target = current
    if (showDelete && target != null) {
        MochiAlertDialog(
            title = "删除这笔交易？",
            text = "挂了报销的支出要先处理报销；关联退款会一起进回收站，恢复时整组回来。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                showDelete = false
                scope.launch {
                    val result = vm.deleteEntry(target.id)
                    if (result.isSuccess) onBack() else error = result.exceptionOrNull()?.message
                }
            },
            onDismiss = { showDelete = false },
        )
    }
    previewAttachment?.let { attachment ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { previewAttachment = null }) {
            Box(
                Modifier.fillMaxWidth().heightIn(max = 680.dp).clip(RoundedCornerShape(18.dp)).background(tones.ink),
            ) {
                var bitmap by remember(attachment.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
                LaunchedEffect(attachment.id) {
                    bitmap = withContext(Dispatchers.Default) {
                        decodeSampled(attachment.bytes, 1600)
                    }
                }
                val decodedBitmap = bitmap
                if (decodedBitmap != null) {
                    Image(
                        bitmap = decodedBitmap.asImageBitmap(),
                        contentDescription = attachment.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                    )
                } else {
                    Text("图片无法解码，文件已保留", style = MochiType.note, color = tones.paper, modifier = Modifier.padding(20.dp))
                }
                Text(
                    "关闭",
                    style = MochiType.small,
                    color = tones.paper,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tones.ink.copy(alpha = .7f))
                        .clickable { previewAttachment = null }
                        .padding(8.dp),
                )
            }
        }
    }

    if (showCopy && target != null) {        val entry = target!!
        val originalDate = java.time.Instant.ofEpochMilli(entry.occurredAt)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val today = java.time.LocalDate.now()
        com.mochi.ledger.ui.components.MochiAlertDialog(
            title = "复制这笔流水",
            text = "原日期 ${originalDate}；今天 ${today}。选择复制后的日期，金额与字段保持不变。",
            confirmLabel = "使用今天",
            dismissLabel = "保留原日期",
            onConfirm = {
                showCopy = false
                onCopy(entry.copy(occurredAt = System.currentTimeMillis()))
            },
            onDismiss = {
                showCopy = false
                onCopy(entry)
            },
        )
    }
    if (showRefund && target != null) {
        RefundDialog(
            vm = vm,
            original = target,
            alreadyRefunded = linked.filter { it.type == EntryType.REFUND }.sumOf { it.amountMinor },
            onDone = { showRefund = false; reloadKey++ },
            onDismiss = { showRefund = false },
        )
    }
    if (showReimburse && target != null) {
        ReimburseDialog(
            vm = vm,
            original = target,
            onDone = { showReimburse = false; reloadKey++ },
            onDismiss = { showReimburse = false },
        )
    }
    if (error != null) {
        Text(error!!, style = MochiType.note, color = tones.coral, modifier = Modifier.padding(20.dp))
    }
}

private fun sourceLabel(entry: EntryEntity): String = when (entry.source) {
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
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MochiType.small.copy(fontSize = 11.sp), color = tones.muted, modifier = Modifier.width(64.dp))
        Text(
            value,
            style = MochiType.small.copy(fontSize = 12.5.sp),
            color = tones.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DetailDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalTones.current.line.copy(alpha = .5f)))
}

@Composable
private fun RelatedEntryRow(
    label: String,
    entry: EntryEntity,
    onOpen: ((String) -> Unit)?,
) {
    val tones = LocalTones.current
    DetailDivider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (onOpen == null) Modifier else Modifier.clickable { onOpen(entry.id) })
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                listOf(label, entry.merchant).filter { it.isNotBlank() }.joinToString(" · "),
                style = MochiType.small, color = tones.ink,
            )
            Text(dateLabel(entry.occurredAt), style = MochiType.note, color = tones.muted)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            Money.formatForType(entry.type, entry.amountMinor),
            style = MochiType.note,
            color = if (entry.type in setOf(EntryType.REFUND, EntryType.REIMBURSEMENT, EntryType.INCOME)) tones.sage else tones.ink,
        )
        if (onOpen != null) {
            Spacer(Modifier.width(8.dp))
            MochiGlyph("chevron-right", tones.muted, Modifier.size(14.dp))
        }
    }
}

@Composable
private fun RefundDialog(
    vm: MochiViewModel,
    original: EntryEntity,
    alreadyRefunded: Long,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val remaining = (original.amountMinor - alreadyRefunded).coerceAtLeast(0)
    var amount by remember { mutableStateOf(Money.inputText(remaining)) }
    var occurredAt by remember { mutableStateOf(System.currentTimeMillis()) }
    var error by remember { mutableStateOf<String?>(null) }
    val refundZone = java.time.ZoneId.systemDefault()
    val refundDate = java.time.Instant.ofEpochMilli(occurredAt).atZone(refundZone).toLocalDate()
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(tones.card)
                .padding(20.dp),
        ) {
            Text("退回一笔", style = MochiType.section, color = tones.ink)
            Text(
                "冲减原支出 ${Money.formatMinor(original.amountMinor)}；原消费保留，不做删除。",
                style = MochiType.note,
                color = tones.muted,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
            MochiTextField(
                value = amount,
                onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' } },
                label = "退款金额",
                keyboardType = KeyboardType.Decimal,
            )
            if (error != null) Text(error!!, style = MochiType.note, color = tones.coral)
            Text(
                "退款日期 $refundDate（点击改）",
                style = MochiType.note,
                color = tones.pine,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clickable {
                        val current = java.time.Instant.ofEpochMilli(occurredAt).atZone(refundZone).toLocalDate()
                        android.app.DatePickerDialog(
                            context,
                            { _, year, month, day ->
                                occurredAt = java.time.LocalDate.of(year, month + 1, day)
                                    .atTime(java.time.Instant.ofEpochMilli(occurredAt).atZone(refundZone).toLocalTime())
                                    .atZone(refundZone).toInstant().toEpochMilli()
                            },
                            current.year,
                            current.monthValue - 1,
                            current.dayOfMonth,
                        ).show()
                    },
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiButton("记下退款", {
                    val minor = Money.parsePositiveMinor(amount)
                    when {
                        minor == null || minor <= 0 -> error = "请输入大于 0 的金额"
                        minor > remaining -> error = "不能超过剩余可退 ${Money.formatMinor(remaining)}"
                        else -> scope.launch {
                            val refundPayments = com.mochi.ledger.data.EntryMeta.scalePayments(original.paymentsJson, minor)
                            val refundAccount = com.mochi.ledger.data.EntryMeta.payments(refundPayments)
                                .firstOrNull()?.accountId ?: original.primaryAccountId
                            val result = vm.addEntry(
                                NewEntry(
                                    ledgerId = original.ledgerId,
                                    type = EntryType.REFUND,
                                    amountMinor = minor,
                                    categoryId = original.categoryId,
                                    primaryAccountId = refundAccount,
                                    occurredAt = occurredAt,
                                    merchant = original.merchant,
                                    note = "退款",
                                    linkedEntryId = original.id,
                                    paymentsJson = refundPayments,
                                ),
                            )
                            if (result.isSuccess) onDone() else error = result.exceptionOrNull()?.message
                        }
                    }
                })
                MochiButton("取消", onDismiss, primary = false)
            }
        }
    }
}

@Composable
private fun ReimburseDialog(
    vm: MochiViewModel,
    original: EntryEntity,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var amount by remember { mutableStateOf(Money.inputText(original.amountMinor)) }
    var title by remember { mutableStateOf(original.merchant.ifBlank { "报销" }) }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(tones.card)
                .padding(20.dp),
        ) {
            Text("挂一笔报销", style = MochiType.section, color = tones.ink)
            Text(
                "原支出保留；到账时再登记，不计普通收入。",
                style = MochiType.note,
                color = tones.muted,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
            MochiTextField(title, { title = it }, label = "报销事项")
            Spacer(Modifier.height(8.dp))
            MochiTextField(
                amount,
                { amount = it.filter { c -> c.isDigit() || c == '.' } },
                label = "申请金额",
                keyboardType = KeyboardType.Decimal,
            )
            if (error != null) Text(error!!, style = MochiType.note, color = tones.coral)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiButton("挂到这笔支出", {
                    val minor = Money.parsePositiveMinor(amount)
                    if (minor == null || minor <= 0) {
                        error = "请输入大于 0 的金额"
                    } else {
                        scope.launch {
                            val result = vm.createReimbursement(original.id, title.trim(), minor)
                            if (result.isSuccess) onDone() else error = result.exceptionOrNull()?.message
                        }
                    }
                })
                MochiButton("取消", onDismiss, primary = false)
            }
        }
    }
}

/** 按最长边采样，避免原图直接进入缩略图导致内存峰值。 */
private fun decodeSampled(bytes: ByteArray, maxDimension: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}
