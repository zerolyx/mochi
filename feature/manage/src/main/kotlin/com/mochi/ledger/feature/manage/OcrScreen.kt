package com.mochi.ledger.feature.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.AccountWithBalance
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.QuickEntryParser
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone

private val OcrQuickExamples = listOf(
    "微信支付午饭 35.5",
    "星巴克拿铁 32 信用卡",
    "工资到账 12000",
    "打车回家 24.8 支付宝",
)

@Composable
fun OcrScreen(
    onBack: () -> Unit,
    onOpenEntryDraft: (QuickDraft) -> Unit,
    vm: CatalogManageViewModel = hiltViewModel(),
) {
    val tones = LocalTones.current
    val clipboard = LocalClipboardManager.current
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var draft by remember { mutableStateOf<QuickDraft?>(null) }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(title = "OCR 与小票识图", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "input") {
                SectionHead("文字识别记账", "粘贴小票识别文稿、短信扣款通知或支付通知")
                MochiCard {
                    MochiTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = "识别文本",
                        placeholder = "例如：星巴克 38.5 支付宝 / 发工资 12000",
                    )
                    Spacer(Modifier.height(10.dp))
                    OcrExamplesStrip(
                        onPickExample = { sample ->
                            text = sample
                            draft = QuickEntryParser.parse(
                                raw = sample,
                                accounts = accounts.map { it.account },
                                categories = categories,
                            )
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochiButton(
                            "解析成草稿",
                            onClick = {
                                draft = QuickEntryParser.parse(
                                    raw = text,
                                    accounts = accounts.map { it.account },
                                    categories = categories,
                                )
                            },
                            enabled = text.isNotBlank(),
                        )
                        MochiButton(
                            "粘贴剪贴板",
                            onClick = {
                                val clip = clipboard.getText()?.text?.trim().orEmpty()
                                if (clip.isNotBlank()) {
                                    text = clip
                                    draft = QuickEntryParser.parse(
                                        raw = clip,
                                        accounts = accounts.map { it.account },
                                        categories = categories,
                                    )
                                }
                            },
                            primary = false,
                        )
                        MochiButton("清空", { text = ""; draft = null }, primary = false)
                    }
                }
            }
            draft?.let { itemDraft ->
                item(key = "draft") {
                    OcrDraftPreviewCard(
                        itemDraft = itemDraft,
                        accounts = accounts,
                        categories = categories,
                        onConfirm = { onOpenEntryDraft(itemDraft) },
                    )
                }
            }
            item(key = "footnote") {
                Text(
                    "全部在本地解析，确认后才正式写入账本；也支持从其他应用分享文字到 Mochi 直接速记。",
                    style = MochiType.note,
                    color = tones.muted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun OcrExamplesStrip(onPickExample: (String) -> Unit) {
    val tones = LocalTones.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OcrQuickExamples.forEach { sample ->
            Text(
                sample,
                style = MochiType.note,
                color = tones.inkSoft,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(tones.paper)
                    .border(0.8.dp, tones.line, RoundedCornerShape(8.dp))
                    .clickable { onPickExample(sample) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun OcrDraftPreviewCard(
    itemDraft: QuickDraft,
    accounts: List<AccountWithBalance>,
    categories: List<CategoryEntity>,
    onConfirm: () -> Unit,
) {
    val tones = LocalTones.current
    val matchedCat = categories.firstOrNull { it.id == itemDraft.categoryId }
    val matchedAcc = accounts.firstOrNull { it.account.id == itemDraft.accountId }?.account
    val catTone = categoryTone(matchedCat, tones)

    SectionHead("解析预览", "核对后确认入账")
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (itemDraft.type == "income") "收入草稿" else "支出草稿",
                    style = MochiType.small,
                    color = tones.muted,
                )
                Text(
                    itemDraft.amountMinor?.let { Money.formatMinor(it) } ?: "未识别金额",
                    style = MochiType.displaySmall,
                    color = if (itemDraft.amountMinor != null) tones.ink else tones.coral,
                )
            }
            if (matchedCat != null) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(catTone.bg),
                    contentAlignment = Alignment.Center,
                ) {
                    CategoryGlyph(matchedCat.iconKey, catTone.fg, Modifier.size(18.dp), strokeWidthDp = 1.8f)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Hairline()
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("分类", style = MochiType.note, color = tones.muted, modifier = Modifier.width(56.dp))
            Text(matchedCat?.name ?: "待确认", style = MochiType.body.copy(fontSize = 14.sp), color = tones.ink)
        }
        Hairline()
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("账户", style = MochiType.note, color = tones.muted, modifier = Modifier.width(56.dp))
            if (matchedAcc != null) {
                AccountBrandIcon(matchedAcc.name, matchedAcc.type, matchedAcc.subtype, tones.ink, Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(matchedAcc.name, style = MochiType.body.copy(fontSize = 14.sp), color = tones.ink)
            } else {
                Text("仅记账（未指定账户）", style = MochiType.body.copy(fontSize = 14.sp), color = tones.muted)
            }
        }
        Hairline()
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("商户", style = MochiType.note, color = tones.muted, modifier = Modifier.width(56.dp))
            Text(itemDraft.merchant.ifBlank { "待补充" }, style = MochiType.body.copy(fontSize = 14.sp), color = tones.ink)
        }
        if (itemDraft.hints.isNotEmpty()) {
            Text(
                itemDraft.hints.joinToString("；"),
                style = MochiType.small,
                color = tones.coral,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        MochiButton("确认并继续记账", onConfirm)
    }
}
