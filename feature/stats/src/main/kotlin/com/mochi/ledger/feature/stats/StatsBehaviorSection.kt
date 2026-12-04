package com.mochi.ledger.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryEntity
import com.mochi.ledger.domain.ChannelAttribution
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.RecurringPattern
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.domain.TicketBucket
import com.mochi.ledger.domain.TimeSlotSlice
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.EntryRow
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun TopEntriesCard(
    entries: List<Pair<EntryEntity, Long>>,
    isIncome: Boolean,
    categoryById: Map<String, CategoryEntity>,
    accountNameById: Map<String, String>,
    onClickEntry: (EntryEntity) -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Text(
            if (isIncome) "大额收入 Top 5" else "大额支出 Top 5",
            style = MochiType.section,
            color = tones.ink,
        )
        Spacer(Modifier.height(6.dp))
        entries.forEachIndexed { index, (entry, net) ->
            val adjusted = if (entry.amountMinor != net) entry.copy(amountMinor = net) else entry
            EntryRow(
                entry = adjusted,
                category = entry.categoryId?.let { categoryById[it] },
                showDate = true,
                accountName = entry.primaryAccountId?.let { accountNameById[it] },
                onClick = { onClickEntry(entry) },
            )
            if (index != entries.lastIndex) {
                HorizontalDivider(color = tones.line.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
internal fun MerchantAndAccountCard(
    data: StatsResult,
    channelAttribution: ChannelAttribution,
    onDrillMerchant: (String) -> Unit,
) {
    val tones = LocalTones.current
    val merchants = data.merchants.take(5)
    val accountSlices = data.accountSlices.take(5)
    MochiCard {
        if (merchants.isNotEmpty()) {
            Text("商户排行 Top 5", style = MochiType.section, color = tones.ink)
            Spacer(Modifier.height(8.dp))
            merchants.forEachIndexed { index, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onDrillMerchant(row.merchant) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${index + 1}",
                        style = MochiType.label.copy(fontWeight = FontWeight.SemiBold),
                        color = if (index < 3) tones.coral else tones.muted,
                        modifier = Modifier.width(22.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            row.displayName,
                            style = MochiType.body.copy(fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${row.count} 笔 · 均价 ${Money.formatMinor(row.averageMinor)}",
                            style = MochiType.small,
                            color = tones.muted,
                        )
                    }
                    Text(
                        Money.formatMinor(row.amountMinor),
                        style = MochiType.subMoney,
                        color = tones.ink,
                    )
                    Spacer(Modifier.width(6.dp))
                    MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
                }
                if (index != merchants.lastIndex) {
                    HorizontalDivider(color = tones.line.copy(alpha = 0.55f))
                }
            }
        }

        if (merchants.isNotEmpty() && accountSlices.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = tones.line.copy(alpha = 0.7f))
        }

        if (accountSlices.isNotEmpty()) {
            Text("账户分布", style = MochiType.section, color = tones.ink)
            Spacer(Modifier.height(8.dp))
            if (channelAttribution.totalMinor > 0L && (channelAttribution.creditMinor > 0L || channelAttribution.assetMinor > 0L)) {
                val assetPct = (channelAttribution.assetShare * 100f).roundToInt()
                val creditPct = (channelAttribution.creditShare * 100f).roundToInt()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(tones.soft)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "资产直付 $assetPct% · 信用消费 $creditPct%",
                            style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                            color = tones.inkSoft,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        channelAttribution.topChannelName?.let { topName ->
                            Text(
                                "主力 $topName",
                                style = MochiType.small.copy(fontSize = 11.sp),
                                color = tones.pine,
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Row(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(tones.card)) {
                        if (channelAttribution.assetShare > 0f) {
                            Box(
                                Modifier
                                    .weight(channelAttribution.assetShare.coerceAtLeast(0.02f))
                                    .height(5.dp)
                                    .background(tones.pine),
                            )
                        }
                        if (channelAttribution.creditShare > 0f) {
                            Box(
                                Modifier
                                    .weight(channelAttribution.creditShare.coerceAtLeast(0.02f))
                                    .height(5.dp)
                                    .background(tones.coral),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            val maxAcc = accountSlices.maxOf { it.amountMinor }.coerceAtLeast(1L)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accountSlices.forEach { slice ->
                    Column(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                slice.name,
                                style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                color = tones.ink,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                Money.formatMinor(slice.amountMinor),
                                style = MochiType.small.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = tones.ink,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(tones.soft)) {
                            Box(
                                Modifier
                                    .fillMaxWidth((slice.amountMinor.toFloat() / maxAcc).coerceIn(0.04f, 1f))
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(tones.pine),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeepBreakdownSection(
    ticketBuckets: List<TicketBucket>,
    timeSlotSlices: List<TimeSlotSlice>,
    onDrillBucket: (TicketBucket) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        if (ticketBuckets.isNotEmpty()) {
            TicketDistributionCard(ticketBuckets, onDrillBucket)
        }
        if (timeSlotSlices.isNotEmpty()) {
            TimeSlotCard(timeSlotSlices)
        }
    }
}

@Composable
private fun TicketDistributionCard(
    buckets: List<TicketBucket>,
    onDrillBucket: (TicketBucket) -> Unit,
) {
    val tones = LocalTones.current
    val nonZero = buckets.filter { it.count > 0 }
    if (nonZero.isEmpty()) return
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("单笔金额分档", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            Text("按支出净额", style = MochiType.small, color = tones.muted)
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            buckets.forEach { bucket ->
                val pct = (bucket.amountShare * 100f).roundToInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = bucket.count > 0) { onDrillBucket(bucket) }
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(88.dp)) {
                        Text(
                            bucket.label,
                            style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                            color = tones.ink,
                        )
                        Text(bucket.subLabel, style = MochiType.note.copy(fontSize = 10.sp), color = tones.muted)
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(tones.soft),
                    ) {
                        if (bucket.amountShare > 0f) {
                            val minMinor = bucket.minMinor
                            Box(
                                Modifier
                                    .fillMaxWidth(bucket.amountShare.coerceIn(0.03f, 1f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (minMinor != null && minMinor >= 50_000L) tones.coral else tones.pine),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(86.dp)) {
                        Text(
                            Money.formatMinor(bucket.totalMinor),
                            style = MochiType.subMoney.copy(fontSize = 12.5.sp),
                            color = tones.ink,
                            maxLines = 1,
                        )
                        Text("${bucket.count} 笔 · $pct%", style = MochiType.note.copy(fontSize = 10.sp), color = tones.muted, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeSlotCard(slots: List<TimeSlotSlice>) {
    val tones = LocalTones.current
    if (slots.all { it.count == 0 }) return
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("消费时段分布", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            Text("按已记录时间", style = MochiType.small, color = tones.muted)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            slots.forEach { slot ->
                val pct = (slot.share * 100f).roundToInt()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tones.soft)
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(slot.label, style = MochiType.body.copy(fontWeight = FontWeight.SemiBold), color = tones.ink)
                    Text(slot.rangeLabel, style = MochiType.note.copy(fontSize = 9.5.sp), color = tones.muted)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Money.formatMinor(slot.amountMinor),
                        style = MochiType.subMoney.copy(fontSize = 11.5.sp),
                        color = if (slot.count > 0) tones.pineDeep else tones.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("${slot.count} 笔 · $pct%", style = MochiType.note.copy(fontSize = 9.5.sp), color = tones.muted, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun RecurringPatternsCard(
    patterns: List<RecurringPattern>,
    onDrillMerchant: (String) -> Unit,
) {
    val tones = LocalTones.current
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("订阅与周期账单", style = MochiType.section, color = tones.ink)
            Spacer(Modifier.weight(1f))
            Text("金额稳定且跨月出现", style = MochiType.note, color = tones.muted)
        }
        Spacer(Modifier.height(8.dp))
        patterns.forEachIndexed { index, pattern ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onDrillMerchant(pattern.merchant) }
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            pattern.merchant,
                            style = MochiType.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            color = tones.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (pattern.isFixedAmount) {
                            Text(
                                "固定金额",
                                style = MochiType.note.copy(fontSize = 9.5.sp),
                                color = tones.pineDeep,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(tones.pineSoft)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        listOfNotNull(
                            pattern.categoryName,
                            "跨 ${pattern.monthCount} 个月 · ${pattern.count} 笔",
                            "均 ${Money.formatMinor(pattern.avgTicketMinor)}",
                        ).joinToString(" · "),
                        style = MochiType.note,
                        color = tones.muted,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "月均 ${Money.formatMinor(pattern.estimatedMonthlyMinor)}",
                        style = MochiType.subMoney.copy(fontSize = 12.5.sp),
                        color = tones.ink,
                    )
                    Text(
                        "累计 ${Money.formatMinor(pattern.totalMinor)}",
                        style = MochiType.note.copy(fontSize = 10.sp),
                        color = tones.muted,
                    )
                }
                Spacer(Modifier.width(4.dp))
                MochiGlyph("chevron-right", tones.muted, Modifier.size(13.dp), 1.7f)
            }
            if (index != patterns.lastIndex) {
                HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
            }
        }
    }
}
