package com.mochi.ledger.feature.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.CurrencyUnits
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.AmountExpression
import com.mochi.ledger.domain.Money
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

@Composable
internal fun EntryTopBar(
    form: EntryFormState,
    editing: Boolean,
    isSpecial: Boolean,
    isSaving: Boolean,
    dirty: Boolean,
    onClose: () -> Unit,
    onDelete: () -> Unit,
) {
    val tones = LocalTones.current
    val closeCd = stringResource(R.string.entry_close)
    val expenseLabel = stringResource(R.string.entry_type_expense)
    val incomeLabel = stringResource(R.string.entry_type_income)
    val transferLabel = stringResource(R.string.entry_type_transfer)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).clickable(enabled = !isSaving) {
                if (dirty) form.confirmDiscard = true else onClose()
            },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                key = "close",
                tint = tones.inkSoft,
                modifier = Modifier.size(19.dp).semantics { contentDescription = closeCd },
                strokeWidthDp = 1.8f,
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(tones.soft).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (isSpecial) {
                Text(
                    stringResource(R.string.entry_special_edit_format, EntryType.label(form.type)),
                    style = MochiType.small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.pine,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp),
                )
            } else {
                listOf(
                    EntryType.EXPENSE to expenseLabel,
                    EntryType.INCOME to incomeLabel,
                    EntryType.TRANSFER to transferLabel,
                ).forEach { (value, label) ->
                    val on = form.type == value
                    Text(
                        label,
                        style = MochiType.small.copy(
                            fontSize = 12.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (on) tones.ink else tones.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (on) tones.card else tones.soft)
                            .clickable {
                                if (!editing) {
                                    form.type = value
                                    form.selectedCategoryId = null
                                    form.categoryTouched = false
                                    form.error = null
                                }
                            }
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
        if (editing) {
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.entry_delete),
                style = MochiType.small.copy(fontSize = 12.sp),
                color = tones.coral,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(enabled = !isSaving, onClick = onDelete)
                    .padding(6.dp),
            )
        }
    }
}

@Composable
internal fun EntryUndoBanner(
    message: String,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val undoCd = stringResource(R.string.entry_undo_last_cd)
    val dismissCd = stringResource(R.string.entry_dismiss_undo_cd)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(tones.ink)
            .padding(start = 12.dp, end = 5.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            message,
            style = MochiType.note.copy(fontSize = 10.5.sp),
            color = tones.paper.copy(alpha = .88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.entry_undo),
            style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = tones.coral,
            modifier = Modifier
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onUndo)
                .padding(horizontal = 10.dp, vertical = 9.dp)
                .semantics { contentDescription = undoCd },
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss)
                .semantics { contentDescription = dismissCd },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph("close", tones.paper.copy(alpha = .68f), Modifier.size(14.dp), 1.8f)
        }
    }
}

@Composable
internal fun EntryAmountHeader(
    form: EntryFormState,
    editing: Boolean,
    compactHeight: Boolean,
    largeText: Boolean,
    hasInlineOperator: Boolean,
    amountMinor: Long?,
    amountError: Boolean,
    onClearFocus: () -> Unit,
) {
    val tones = LocalTones.current
    val currencyUnit = CurrencyUnits.of(form.currencyCode)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (editing) R.string.entry_amount_edit_label else R.string.entry_amount_label),
                style = MochiType.label.copy(fontSize = 10.5.sp),
                color = tones.muted,
                modifier = Modifier.weight(1f),
            )
            if (!editing) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (form.continuous) tones.pineSoft else Color.Transparent)
                        .clickable { form.continuous = !form.continuous }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MochiGlyph(
                        if (form.continuous) "check" else "replay",
                        if (form.continuous) tones.pine else tones.muted,
                        Modifier.size(12.dp),
                        1.8f,
                    )
                    Text(
                        stringResource(R.string.entry_continuous),
                        style = MochiType.small.copy(fontSize = 10.5.sp),
                        color = if (form.continuous) tones.pine else tones.muted,
                    )
                }
            }
        }
        val shown = if (form.expressionMode) form.expressionText.ifEmpty { "0.00" } else form.amountText.ifEmpty { "0.00" }
        val amountDisplay: @Composable (Modifier) -> Unit = { modifier ->
            AmountValueBlock(
                modifier = modifier,
                symbol = currencyUnit.symbol,
                shown = shown,
                compactHeight = compactHeight,
                largeText = largeText,
                hasInlineOperator = hasInlineOperator,
                amountMinor = amountMinor,
            )
        }
        val amountActions: @Composable () -> Unit = { AmountActionsRow(form = form, currencyCode = currencyUnit.code) }
        if (largeText) {
            amountDisplay(Modifier.fillMaxWidth().clickable(onClick = onClearFocus))
            amountActions()
        } else {
            Row(Modifier.fillMaxWidth().clickable(onClick = onClearFocus), verticalAlignment = Alignment.CenterVertically) {
                amountDisplay(Modifier.weight(1f))
                amountActions()
            }
        }
        if (amountError) {
            Text(form.error.orEmpty(), style = MochiType.note, color = tones.coral, modifier = Modifier.padding(top = 4.dp))
        }
        if (form.currencyCode != "CNY") {
            ForeignCurrencyRateRow(form = form, amountMinor = amountMinor)
        }
        if (form.showCurrencyOptions) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                CurrencyUnits.units.forEach { unit ->
                    Pill(unit.code, form.currencyCode == unit.code, {
                        form.currencyCode = unit.code
                        form.expressionMode = false
                        form.error = null
                        form.showCurrencyOptions = false
                    }, small = true)
                }
            }
        }
        if (form.expressionMode) {
            ExpressionInputBlock(form = form)
        }
    }
}

@Composable
private fun AmountValueBlock(
    modifier: Modifier,
    symbol: String,
    shown: String,
    compactHeight: Boolean,
    largeText: Boolean,
    hasInlineOperator: Boolean,
    amountMinor: Long?,
) {
    val tones = LocalTones.current
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(symbol, style = MochiType.title.copy(fontSize = 18.sp), color = tones.pineDeep)
            Spacer(Modifier.width(4.dp))
            Text(
                shown,
                style = MochiType.total.copy(
                    fontSize = when {
                        compactHeight || largeText -> 28.sp
                        shown.length > 9 -> 30.sp
                        else -> 36.sp
                    },
                ),
                color = if (shown == "0.00") tones.muted else tones.ink,
                maxLines = 1,
            )
        }
        if (hasInlineOperator && amountMinor != null) {
            Text(
                "= ${Money.formatMinor(amountMinor)}",
                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                color = tones.pine,
            )
        }
    }
}

@Composable
private fun AmountActionsRow(form: EntryFormState, currencyCode: String) {
    val tones = LocalTones.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "$currencyCode ▾",
            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
            color = if (form.showCurrencyOptions) tones.pineDeep else tones.inkSoft,
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(if (form.showCurrencyOptions) tones.pineSoft else tones.soft)
                .clickable { form.showCurrencyOptions = !form.showCurrencyOptions }
                .padding(horizontal = 9.dp, vertical = 6.dp),
        )
        if (form.currencyCode == "CNY") {
            Text(
                stringResource(if (form.expressionMode) R.string.entry_expr_collapse else R.string.entry_expr_expand),
                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                color = if (form.expressionMode) tones.pineDeep else tones.muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .clickable { toggleExpressionMode(form) }
                    .padding(horizontal = 7.dp, vertical = 6.dp),
            )
        }
    }
}

private fun toggleExpressionMode(form: EntryFormState) {
    if (!form.expressionMode) {
        form.expressionMode = true
        if (form.expressionText.isEmpty()) form.expressionText = form.amountText
        form.error = null
    } else {
        val evaluated = AmountExpression.evaluate(form.expressionText)
        if (evaluated == null || evaluated <= 0) {
            form.error = "算式格式有误"
        } else {
            val formatted = Money.inputText(evaluated)
            form.amountText = formatted
            form.expressionText = formatted
            form.expressionMode = false
            form.error = null
        }
    }
}

@Composable
private fun ForeignCurrencyRateRow(form: EntryFormState, amountMinor: Long?) {
    val tones = LocalTones.current
    Spacer(Modifier.height(5.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("1 ${form.currencyCode} ≈", style = MochiType.note.copy(fontSize = 10.sp), color = tones.muted)
        Spacer(Modifier.width(6.dp))
        MochiTextField(
            value = form.rateText,
            onValueChange = { input ->
                form.rateText = input.filter { it.isDigit() || it == '.' }.take(12)
                form.error = null
            },
            label = stringResource(R.string.entry_rate_label),
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f),
        )
        if (amountMinor != null) {
            Spacer(Modifier.width(8.dp))
            Text("= ${Money.formatMinor(amountMinor)}", style = MochiType.small.copy(fontSize = 11.sp), color = tones.pine)
        }
    }
}

@Composable
private fun ExpressionInputBlock(form: EntryFormState) {
    val tones = LocalTones.current
    Spacer(Modifier.height(4.dp))
    MochiTextField(
        value = form.expressionText,
        onValueChange = { form.expressionText = it.take(40); form.error = null },
        label = stringResource(R.string.entry_expr_label),
        placeholder = stringResource(R.string.entry_expr_placeholder),
        keyboardType = KeyboardType.Text,
    )
    val evaluated = AmountExpression.evaluate(form.expressionText)
    Text(
        if (evaluated != null) "= ${Money.formatMinor(evaluated)}" else stringResource(R.string.entry_expr_guide),
        style = MochiType.note,
        color = if (evaluated != null) tones.pine else tones.muted,
        modifier = Modifier.padding(top = 4.dp),
    )
}
