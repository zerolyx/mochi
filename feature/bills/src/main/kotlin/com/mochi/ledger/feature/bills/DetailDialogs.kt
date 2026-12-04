package com.mochi.ledger.feature.bills

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mochi.ledger.data.AccountEntity
import com.mochi.ledger.data.EntryAttachmentEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.data.EntryMeta
import com.mochi.ledger.data.EntrySource
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.NewEntry
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlinx.coroutines.launch

@Composable
internal fun DetailRefundDialog(
    original: EntryEntity,
    remainingMinor: Long,
    accounts: List<AccountEntity>,
    viewModel: EntryDetailViewModel,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var amountText by remember { mutableStateOf(Money.inputText(remainingMinor)) }
    var accountId by remember { mutableStateOf(original.primaryAccountId) }
    var note by remember { mutableStateOf("退款：${original.merchant.ifBlank { original.note }}") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("登记退款 / 退货", style = MochiType.section, color = tones.ink) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("最多可退 ${Money.formatMinor(remainingMinor)}", style = MochiType.note, color = tones.muted)
                Spacer(Modifier.height(8.dp))
                MochiTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() || c == '.' }.take(12); error = null },
                    label = "退款金额",
                    keyboardType = KeyboardType.Decimal,
                )
                Spacer(Modifier.height(8.dp))
                MochiTextField(value = note, onValueChange = { note = it }, label = "备注")
                if (accounts.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("退回账户", style = MochiType.label, color = tones.muted)
                    Spacer(Modifier.height(4.dp))
                    accounts.filter { !it.archived }.forEach { acc ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (accountId == acc.id) tones.pineSoft else tones.soft)
                                .clickable { accountId = acc.id }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(acc.name, style = MochiType.small, color = if (accountId == acc.id) tones.pineDeep else tones.ink)
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
                if (error != null) Text(error.orEmpty(), style = MochiType.note, color = tones.coral)
            }
        },
        confirmButton = {
            Text(
                "确认退款",
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    val minor = Money.parsePositiveMinor(amountText)
                    when {
                        minor == null -> error = "请输入有效的退款金额"
                        minor > remainingMinor -> error = "退款金额不能超过剩余净支出"
                        else -> scope.launch {
                            val refundPayments = EntryMeta.scalePayments(original.paymentsJson, minor)
                            val refundAccount = EntryMeta.payments(refundPayments).firstOrNull()?.accountId ?: accountId
                            val result = viewModel.addEntry(
                                NewEntry(
                                    ledgerId = original.ledgerId,
                                    type = EntryType.REFUND,
                                    amountMinor = minor,
                                    categoryId = original.categoryId,
                                    primaryAccountId = refundAccount,
                                    occurredAt = System.currentTimeMillis(),
                                    merchant = original.merchant,
                                    note = note.trim(),
                                    source = EntrySource.MANUAL,
                                    linkedEntryId = original.id,
                                    paymentsJson = refundPayments,
                                ),
                            )
                            if (result.isSuccess) onDone() else error = result.exceptionOrNull()?.message
                        }
                    }
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@Composable
internal fun DetailReimburseDialog(
    original: EntryEntity,
    viewModel: EntryDetailViewModel,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(original.merchant.ifBlank { original.note }.ifBlank { "费用报销" }) }
    var amountText by remember { mutableStateOf(Money.inputText(original.amountMinor)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tones.card,
        title = { Text("登记报销", style = MochiType.section, color = tones.ink) },
        text = {
            Column {
                Text("报销单创建后可在「我的 → 待报销」跟踪到账进度。", style = MochiType.note, color = tones.muted)
                Spacer(Modifier.height(8.dp))
                MochiTextField(value = title, onValueChange = { title = it; error = null }, label = "报销事项")
                Spacer(Modifier.height(8.dp))
                MochiTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() || c == '.' }.take(12); error = null },
                    label = "报销金额",
                    keyboardType = KeyboardType.Decimal,
                )
                if (error != null) Text(error.orEmpty(), style = MochiType.note, color = tones.coral)
            }
        },
        confirmButton = {
            Text(
                "确认挂账",
                style = MochiType.small,
                color = tones.pine,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    val minor = Money.parsePositiveMinor(amountText)
                    when {
                        title.isBlank() -> error = "请输入报销事项"
                        minor == null -> error = "请输入有效金额"
                        minor > original.amountMinor -> error = "报销金额不能超过原支出"
                        else -> scope.launch {
                            val result = viewModel.createReimbursement(original.id, title.trim(), minor)
                            if (result.isSuccess) onDone() else error = result.exceptionOrNull()?.message
                        }
                    }
                }.padding(8.dp),
            )
        },
        dismissButton = {
            Text("取消", style = MochiType.small, color = tones.muted, modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp))
        },
    )
}

@Composable
internal fun DetailAttachmentViewerDialog(
    attachment: EntryAttachmentEntity,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val bitmap = remember(attachment.id) { decodeSampledAttachment(attachment.bytes, 1440) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(tones.card)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(attachment.fileName, style = MochiType.section, color = tones.ink)
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = attachment.fileName,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Text("无法预览该附件内容", style = MochiType.small, color = tones.muted)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "关闭",
                    style = MochiType.small,
                    color = tones.pine,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp),
                )
            }
        }
    }
}

internal fun decodeSampledAttachment(bytes: ByteArray, maxDimension: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
        sample *= 2
    }
    val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
}
