package com.mochi.ledger.ui.manage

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.QuickDraft
import com.mochi.ledger.domain.QuickEntryParser
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.AccountBrandIcon
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.feature.entry.EntryCallbacks
import com.mochi.ledger.feature.entry.EntryRoute
import com.mochi.ledger.feature.entry.EntryRouteInput
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone

private val OcrQuickExamples = listOf(
    "午饭 32 微信",
    "咖啡 18 支付宝",
    "打车 25",
)

@Composable
fun OcrScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf<QuickDraft?>(null) }
    var confirmed by remember { mutableStateOf<QuickDraft?>(null) }

    if (confirmed != null) {
        EntryRoute(
            input = EntryRouteInput(initialDraft = confirmed),
            callbacks = EntryCallbacks(
                onClose = { confirmed = null },
                onSaved = { confirmed = null; onBack() },
            ),
        )
        return
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "一句话速记",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "input") {
                MochiCard {
                    MochiTextField(
                        value = text,
                        onValueChange = { text = it; draft = null },
                        label = "输入消费描述",
                        placeholder = "例如：昨天晚饭 35 元，微信支付",
                    )
                    Spacer(Modifier.height(10.dp))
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
                                    .clickable {
                                        text = sample
                                        draft = QuickEntryParser.parse(
                                            raw = sample,
                                            accounts = accounts.map { it.account },
                                            categories = categories,
                                        )
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochiButton("解析成草稿", {
                            draft = QuickEntryParser.parse(
                                raw = text,
                                accounts = accounts.map { it.account },
                                categories = categories,
                            )
                        }, enabled = text.isNotBlank())
                        MochiButton("粘贴剪贴板", {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isNotBlank()) {
                                text = clip
                                draft = QuickEntryParser.parse(
                                    raw = clip,
                                    accounts = accounts.map { it.account },
                                    categories = categories,
                                )
                            }
                        }, primary = false)
                        MochiButton("清空", { text = ""; draft = null }, primary = false)
                    }
                }
            }
            draft?.let { itemDraft ->
                val matchedCat = categories.firstOrNull { it.id == itemDraft.categoryId }
                val matchedAcc = accounts.firstOrNull { it.account.id == itemDraft.accountId }?.account
                val catTone = categoryTone(matchedCat, tones)
                item(key = "draft") {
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
                        MochiButton("确认并继续记账", { confirmed = itemDraft })
                    }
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
