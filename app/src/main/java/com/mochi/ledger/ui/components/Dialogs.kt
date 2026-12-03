package com.mochi.ledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mochi.ledger.data.LedgerEntity
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.YearMonth

@Composable
fun MochiAlertDialog(
    title: String,
    text: String,
    confirmLabel: String = "确定",
    dismissLabel: String? = "取消",
    confirmEnabled: Boolean = true,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(330.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(tones.card)
                .padding(20.dp),
        ) {
            Text(title, style = MochiType.section, color = tones.ink)
            Spacer(Modifier.height(8.dp))
            Text(text, style = MochiType.small, color = tones.muted)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (dismissLabel != null) {
                    Text(
                        dismissLabel,
                        style = MochiType.small.copy(fontSize = 12.sp),
                        color = tones.muted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    confirmLabel,
                    style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = when {
                        !confirmEnabled -> tones.muted.copy(alpha = .5f)
                        danger -> tones.card
                        else -> tones.card
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            when {
                                !confirmEnabled -> tones.soft
                                danger -> tones.coral
                                else -> tones.pine
                            },
                        )
                        .clickable(enabled = confirmEnabled) { onConfirm() }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    placeholder: String = "",
    confirmLabel: String = "保存",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var value by rememberSaveable { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(330.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(tones.card)
                .padding(20.dp),
        ) {
            Text(title, style = MochiType.section, color = tones.ink)
            Spacer(Modifier.height(12.dp))
            MochiTextField(
                value = value,
                onValueChange = { value = it },
                label = label,
                placeholder = placeholder,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "取消",
                    style = MochiType.small.copy(fontSize = 12.sp),
                    color = tones.muted,
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).clickable { onDismiss() }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    confirmLabel,
                    style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.card,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (value.trim().isEmpty()) tones.muted.copy(alpha = .4f) else tones.pine)
                        .clickable(enabled = value.trim().isNotEmpty()) { onConfirm(value.trim()) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
fun LedgerPickerDialog(
    ledgers: List<LedgerEntity>,
    currentId: String?,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(330.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(tones.card)
                .padding(18.dp),
        ) {
            Text("切换账本", style = MochiType.section, color = tones.ink)
            Text("账本只改变流水和统计范围，不会复制账户余额。", style = MochiType.note, color = tones.muted)
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                ledgers.forEach { ledger ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (ledger.id == currentId) tones.pineSoft else tones.card)
                            .clickable { onSelect(ledger.id); onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ledger.name, style = MochiType.body, color = tones.ink, modifier = Modifier.weight(1f))
                        if (ledger.id == currentId) {
                            Text("当前", style = MochiType.note, color = tones.pine)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiButton("新建账本", onCreate, primary = false)
                MochiButton("管理账本", onManage, primary = false)
            }
        }
    }
}

@Composable
fun MonthPickerDialog(
    initial: YearMonth,
    onPick: (YearMonth) -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    var year by rememberSaveable { mutableStateOf(initial.year) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(330.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(tones.card)
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable { year -= 1 },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph(
                        key = "chevron-left",
                        tint = tones.inkSoft,
                        modifier = Modifier
                            .size(19.dp)
                            .semantics { contentDescription = "上一年" },
                        strokeWidthDp = 1.8f,
                    )
                }
                Text("$year 年", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable { year += 1 },
                    contentAlignment = Alignment.Center,
                ) {
                    MochiGlyph(
                        key = "chevron-right",
                        tint = tones.inkSoft,
                        modifier = Modifier
                            .size(19.dp)
                            .semantics { contentDescription = "下一年" },
                        strokeWidthDp = 1.8f,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            (0..11).chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { index ->
                        val month = index + 1
                        val selected = year == initial.year && month == initial.monthValue
                        Text(
                            "${month}月",
                            style = MochiType.small.copy(fontSize = 12.sp),
                            color = if (selected) tones.card else tones.ink,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) tones.pine else tones.soft)
                                .clickable { onPick(YearMonth.of(year, month)); onDismiss() }
                                .padding(vertical = 10.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
            }
        }
    }
}
