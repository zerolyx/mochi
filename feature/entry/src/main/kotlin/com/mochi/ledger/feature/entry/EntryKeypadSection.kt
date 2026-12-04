package com.mochi.ledger.feature.entry

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType

@Composable
internal fun EntryKeypadSection(
    form: EntryFormState,
    editing: Boolean,
    compactHeight: Boolean,
    hasInlineOperator: Boolean,
    saveBlocked: Boolean,
    readyToSave: Boolean,
    amountError: Boolean,
    saveLabel: String,
    onSave: () -> Unit,
) {
    val tones = LocalTones.current
    Hairline()
    Column(
        Modifier
            .fillMaxWidth()
            .background(tones.card)
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 6.dp),
    ) {
        if (!form.expressionMode && !form.remarkFocused) {
            val actionLabel = when {
                hasInlineOperator -> "="
                editing -> stringResource(R.string.entry_keypad_save)
                else -> stringResource(R.string.entry_keypad_confirm)
            }
            EntryKeypad(
                compact = compactHeight,
                hasOperator = hasInlineOperator,
                actionLabel = actionLabel,
                actionEnabled = hasInlineOperator || (!saveBlocked && readyToSave),
                onDigit = { ch -> form.error = null; form.amountText = appendAmount(form.amountText, ch) },
                onDot = { form.error = null; form.amountText = appendDecimalDot(form.amountText) },
                onOperator = { op -> form.error = null; form.amountText = appendAmountOperator(form.amountText, op) },
                onClear = { form.error = null; form.amountText = "" },
                onBackspace = { form.error = null; form.amountText = form.amountText.dropLast(1) },
                onAction = {
                    if (hasInlineOperator) {
                        val evaluated = evaluateSimpleAmountExpression(form.amountText)
                        if (evaluated == null) {
                            form.error = "算式格式有误"
                        } else {
                            form.amountText = evaluated
                            form.error = null
                        }
                    } else {
                        onSave()
                    }
                },
            )
        }
        if (form.error != null && !amountError) {
            Text(
                form.error.orEmpty(),
                style = MochiType.note,
                color = tones.coral,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        EntrySaveButton(
            compactHeight = compactHeight,
            saveBlocked = saveBlocked,
            readyToSave = readyToSave,
            saveLabel = saveLabel,
            onSave = onSave,
        )
    }
}

@Composable
private fun EntrySaveButton(
    compactHeight: Boolean,
    saveBlocked: Boolean,
    readyToSave: Boolean,
    saveLabel: String,
    onSave: () -> Unit,
) {
    val tones = LocalTones.current
    val bgColor = when {
        saveBlocked -> tones.pine.copy(alpha = .55f)
        readyToSave -> tones.pine
        else -> tones.pineSoft
    }
    val fgColor = if (readyToSave || saveBlocked) tones.card else tones.pineDeep
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .heightIn(min = if (compactHeight) 44.dp else 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .clickable(enabled = !saveBlocked && readyToSave, role = Role.Button, onClick = onSave)
            .semantics {
                role = Role.Button
                contentDescription = saveLabel
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiGlyph(
            key = if (readyToSave) "check" else "pen",
            tint = fgColor,
            modifier = Modifier.size(15.dp),
            strokeWidthDp = 2f,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            saveLabel,
            style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = fgColor,
        )
    }
}

@Composable
private fun EntryKeypad(
    compact: Boolean = false,
    hasOperator: Boolean = false,
    actionLabel: String,
    actionEnabled: Boolean = true,
    onDigit: (Char) -> Unit,
    onDot: () -> Unit,
    onOperator: (Char) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    onAction: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val rows = listOf(
        listOf("7", "8", "9", "+"),
        listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "back"),
        listOf("clear", "0", ".", "action"),
    )
    val gap = if (compact) 5.dp else 6.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { key ->
                    EntryKeypadCell(
                        key = key,
                        compact = compact,
                        hasOperator = hasOperator,
                        actionLabel = actionLabel,
                        actionEnabled = actionEnabled,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            dispatchKeypadKey(key, onDigit, onDot, onOperator, onClear, onBackspace, onAction)
                        },
                    )
                }
            }
        }
    }
}

private fun dispatchKeypadKey(
    key: String,
    onDigit: (Char) -> Unit,
    onDot: () -> Unit,
    onOperator: (Char) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    onAction: () -> Unit,
) {
    when (key) {
        "." -> onDot()
        "+" -> onOperator('+')
        "−" -> onOperator('-')
        "clear" -> onClear()
        "back" -> onBackspace()
        "action" -> onAction()
        else -> onDigit(key.first())
    }
}

@Composable
private fun EntryKeypadCell(
    key: String,
    compact: Boolean,
    hasOperator: Boolean,
    actionLabel: String,
    actionEnabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val isOperator = key == "+" || key == "−"
    val isAction = key == "action"
    val bgColor = when {
        isAction && hasOperator -> tones.pine
        isAction && actionEnabled -> tones.pineSoft
        isOperator -> tones.pineSoft
        else -> tones.soft
    }
    Box(
        modifier = modifier
            .height(if (compact) 34.dp else 44.dp)
            .clip(RoundedCornerShape(if (compact) 10.dp else 13.dp))
            .background(bgColor)
            .clickable(enabled = !isAction || actionEnabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EntryKeypadCellLabel(
            key = key,
            compact = compact,
            hasOperator = hasOperator,
            actionLabel = actionLabel,
            actionEnabled = actionEnabled,
            isOperator = isOperator,
        )
    }
}

@Composable
private fun EntryKeypadCellLabel(
    key: String,
    compact: Boolean,
    hasOperator: Boolean,
    actionLabel: String,
    actionEnabled: Boolean,
    isOperator: Boolean,
) {
    val tones = LocalTones.current
    val backspaceCd = stringResource(R.string.entry_keypad_backspace_cd)
    when (key) {
        "back" -> MochiGlyph(
            key = "backspace",
            tint = tones.inkSoft,
            modifier = Modifier.size(if (compact) 18.dp else 21.dp).semantics { contentDescription = backspaceCd },
            strokeWidthDp = 1.8f,
        )
        "clear" -> Text("C", style = MochiType.title.copy(fontSize = if (compact) 16.sp else 18.sp), color = tones.inkSoft)
        "action" -> {
            val actionColor = when {
                hasOperator -> tones.card
                actionEnabled -> tones.pineDeep
                else -> tones.muted
            }
            Text(
                actionLabel,
                style = MochiType.small.copy(fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.SemiBold),
                color = actionColor,
            )
        }
        else -> Text(
            key,
            style = MochiType.title.copy(fontSize = if (compact) 18.sp else 21.sp),
            color = if (isOperator) tones.pineDeep else tones.ink,
        )
    }
}
