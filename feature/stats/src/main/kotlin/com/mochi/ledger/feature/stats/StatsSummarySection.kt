package com.mochi.ledger.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.domain.AaOffsetSummary
import com.mochi.ledger.domain.ExpenseStructureMetrics
import com.mochi.ledger.domain.FinancialHealthMetrics
import com.mochi.ledger.domain.IncomeComposition
import com.mochi.ledger.domain.Insight
import com.mochi.ledger.domain.KpiChange
import com.mochi.ledger.domain.Money
import com.mochi.ledger.domain.SavingsGrade
import com.mochi.ledger.domain.SpendingVelocity
import com.mochi.ledger.domain.StatsResult
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun StatsLeadCard(
    data: StatsResult,
    metric: StatsMetric,
    insight: Insight?,
    hasPreviousRecords: Boolean,
    scopeDescription: String,
    onInspectNetExpense: (() -> Unit)? = null,
) {
    val tones = LocalTones.current
    val (title, kpi) = when (metric) {
        StatsMetric.EXPENSE -> "净支出" to data.expense
        StatsMetric.INCOME -> "总收入" to data.income
        StatsMetric.NET -> "总结余" to data.net
    }
    val clickableNet = metric == StatsMetric.EXPENSE && onInspectNetExpense != null
    MochiCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (clickableNet) {
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onInspectNetExpense?.invoke() }
                            .padding(vertical = 2.dp)
                    } else {
                        Modifier
                    },
                ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(title, style = MochiType.small, color = tones.inkSoft)
                if (clickableNet) {
                    Text(
                        "查看构成 ›",
                        style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                        color = tones.pine,
                    )
                }
            }
            Text(
                Money.formatMinor(kpi.currentMinor),
                style = MochiType.heroMoney.copy(fontSize = 34.sp, lineHeight = 40.sp),
                color = if (kpi.currentMinor < 0L) tones.coral else tones.ink,
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(insight?.title ?: changeLabel(kpi, hasPreviousRecords), style = MochiType.body, color = tones.ink)
        Spacer(Modifier.height(3.dp))
        Text(
            scopeDescription.ifBlank { "按已记录账单计算" },
            style = MochiType.note,
            color = tones.muted,
        )
    }
}

internal data class SummaryCardModel(
    val data: StatsResult,
    val metric: StatsMetric,
    val periodTab: StatsPeriodTab,
    val health: FinancialHealthMetrics?,
    val velocity: SpendingVelocity?,
    val expenseStructure: ExpenseStructureMetrics,
    val hasPreviousRecords: Boolean,
    val excludeFixed: Boolean,
    val showBudget: Boolean,
    val dominantPassiveSupport: Boolean = false,
    val aaOffsetSummary: AaOffsetSummary = AaOffsetSummary(0, 0L, 0L),
)

@Composable
internal fun SummaryCard(
    model: SummaryCardModel,
    onInspectAaOffsets: () -> Unit = {},
    onInspectNetExpense: (() -> Unit)? = null,
) {
    val tones = LocalTones.current
    val (title, kpi, primaryColor) = resolveSummaryHeroMeta(model.metric, model.data, tones)
    val deltaText = changeLabel(kpi, model.hasPreviousRecords)
    val deltaTone = resolveSummaryDeltaTone(model.metric, kpi, model.hasPreviousRecords)

    MochiCard {
        SummaryHeroBlock(
            title = title,
            kpi = kpi,
            primaryColor = primaryColor,
            clickableNet = model.metric == StatsMetric.EXPENSE && onInspectNetExpense != null,
            onInspectNetExpense = onInspectNetExpense,
        )
        Spacer(Modifier.height(8.dp))
        SummaryBadgesRow(
            health = model.health,
            dominantPassiveSupport = model.dominantPassiveSupport,
            deltaText = deltaText,
            deltaTone = deltaTone,
        )
        Spacer(Modifier.height(12.dp))
        SummaryMetricsGrid(data = model.data, metric = model.metric)
        val velocity = model.velocity
        if (velocity != null && model.metric != StatsMetric.INCOME && model.data.expense.currentMinor > 0L) {
            SummaryVelocityBlock(
                data = model.data,
                metric = model.metric,
                periodTab = model.periodTab,
                velocity = velocity,
                expenseStructure = model.expenseStructure,
                excludeFixed = model.excludeFixed,
                aaOffsetSummary = model.aaOffsetSummary,
                onInspectAaOffsets = onInspectAaOffsets,
            )
        }
        SummaryBudgetOrProjectionSection(model = model, velocity = velocity)
    }
}

private fun resolveSummaryHeroMeta(
    metric: StatsMetric,
    data: StatsResult,
    tones: com.mochi.ledger.ui.theme.MochiTones,
): Triple<String, KpiChange, androidx.compose.ui.graphics.Color> = when (metric) {
    StatsMetric.EXPENSE -> Triple("净支出", data.expense, tones.ink)
    StatsMetric.INCOME -> Triple("总收入", data.income, tones.sage)
    StatsMetric.NET -> Triple(
        "总结余",
        data.net,
        if (data.net.currentMinor < 0) tones.coral else tones.ink,
    )
}

@Composable
private fun SummaryBudgetOrProjectionSection(
    model: SummaryCardModel,
    velocity: SpendingVelocity?,
) {
    val projected = model.health?.projectedExpenseMinor?.takeIf { (velocity?.activeDays ?: 0) >= 5 }
    val budget = model.data.budget
    if (model.showBudget && budget != null) {
        SummaryBudgetBlock(
            budget = budget,
            expenseStructure = model.expenseStructure,
            velocity = velocity,
            health = model.health,
            projected = projected,
        )
    } else if (model.periodTab != StatsPeriodTab.YEAR && projected != null && model.metric != StatsMetric.INCOME) {
        SummaryProjectionRow(projected = projected, mtdPrev = model.health?.mtdPreviousExpenseMinor)
    }
}

@Composable
private fun resolveSummaryDeltaTone(
    metric: StatsMetric,
    kpi: KpiChange,
    hasPreviousRecords: Boolean,
): androidx.compose.ui.graphics.Color {
    val tones = LocalTones.current
    if (!hasPreviousRecords || kpi.previousMinor == 0L || kpi.deltaMinor == 0L) return tones.muted
    val deltaUp = kpi.deltaMinor > 0L
    return if (metric == StatsMetric.EXPENSE) {
        if (deltaUp) tones.coral else tones.sage
    } else {
        if (deltaUp) tones.sage else tones.coral
    }
}

@Composable
private fun SummaryHeroBlock(
    title: String,
    kpi: KpiChange,
    primaryColor: androidx.compose.ui.graphics.Color,
    clickableNet: Boolean,
    onInspectNetExpense: (() -> Unit)?,
) {
    val tones = LocalTones.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (clickableNet) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onInspectNetExpense?.invoke() }
                        .padding(vertical = 2.dp)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                title,
                style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = tones.inkSoft,
            )
            if (clickableNet) {
                Text(
                    "查看构成 ›",
                    style = MochiType.note.copy(fontWeight = FontWeight.Medium),
                    color = tones.pine,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            Money.formatMinor(kpi.currentMinor),
            style = MochiType.heroMoney.copy(fontSize = 34.sp, lineHeight = 40.sp),
            color = primaryColor,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryBadgesRow(
    health: FinancialHealthMetrics?,
    dominantPassiveSupport: Boolean,
    deltaText: String,
    deltaTone: androidx.compose.ui.graphics.Color,
) {
    val tones = LocalTones.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val savingsPct = health?.savingsRatePercent
        if (savingsPct != null && health.savingsGrade != SavingsGrade.NO_INCOME) {
            val prefix = if (dominantPassiveSupport) "参考储蓄率 " else "储蓄率 "
            val pctText = "${"%.0f".format(savingsPct)}%"
            val (gradeLabel, gradeColor) = when (health.savingsGrade) {
                SavingsGrade.STRONG -> "$prefix$pctText" to tones.pine
                SavingsGrade.HEALTHY -> "$prefix$pctText" to tones.sage
                SavingsGrade.TIGHT -> "$prefix$pctText" to tones.gold
                SavingsGrade.DEFICIT -> "赤字 ${"%.0f".format(abs(savingsPct))}%" to tones.coral
                SavingsGrade.NO_INCOME -> "" to tones.muted
            }
            Text(
                gradeLabel,
                style = MochiType.small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = gradeColor,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(tones.soft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(
            deltaText,
            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
            color = deltaTone,
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(tones.soft)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun SummaryMetricsGrid(data: StatsResult, metric: StatsMetric) {
    val tones = LocalTones.current
    val largeText = LocalDensity.current.fontScale >= 1.3f
    val summaries = listOf(
        (if (metric == StatsMetric.NET) "总收入" else "收入") to data.income.currentMinor,
        if (metric == StatsMetric.NET) "净支出" to data.expense.currentMinor else "结余" to data.net.currentMinor,
        (if (metric == StatsMetric.NET) "日均支出" else "日均") to data.averageDailyMinor,
    )
    if (largeText) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            summaries.forEachIndexed { index, (label, amount) ->
                if (index > 0) HorizontalDivider(color = tones.line)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(label, modifier = Modifier.weight(1f), style = MochiType.small, color = tones.muted)
                    Text(
                        Money.formatMinor(amount),
                        modifier = Modifier.weight(2f),
                        style = MochiType.subMoney,
                        textAlign = TextAlign.End,
                        color = tones.ink,
                    )
                }
            }
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            summaries.forEachIndexed { index, (label, amount) ->
                if (index > 0) VerticalSep()
                SummarySubCell(
                    label,
                    Money.formatMinor(amount),
                    Modifier.weight(1f).padding(start = if (index > 0) 12.dp else 0.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryVelocityBlock(
    data: StatsResult,
    metric: StatsMetric,
    periodTab: StatsPeriodTab,
    velocity: SpendingVelocity,
    expenseStructure: ExpenseStructureMetrics,
    excludeFixed: Boolean,
    aaOffsetSummary: AaOffsetSummary,
    onInspectAaOffsets: () -> Unit,
) {
    val tones = LocalTones.current
    HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 9.dp), color = tones.line.copy(alpha = 0.6f))
    val spendingNotes = buildSpendingNotes(data, periodTab, velocity, expenseStructure, excludeFixed)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        spendingNotes.forEach { note ->
            Text(
                note,
                style = MochiType.small.copy(fontSize = 11.5.sp, fontFeatureSettings = "tnum"),
                color = tones.muted,
            )
        }
    }
    if (metric == StatsMetric.EXPENSE && aaOffsetSummary.estimatedOffsetMinor > 0L) {
        AaOffsetHintRow(aaOffsetSummary = aaOffsetSummary, onInspectAaOffsets = onInspectAaOffsets)
    }
}

private fun buildSpendingNotes(
    data: StatsResult,
    periodTab: StatsPeriodTab,
    velocity: SpendingVelocity,
    expenseStructure: ExpenseStructureMetrics,
    excludeFixed: Boolean,
): List<String> = if (periodTab == StatsPeriodTab.YEAR) {
    val activeMonths = data.buckets.count { it.expenseMinor > 0L }.coerceAtLeast(1)
    val monthlyAvg = data.expense.currentMinor / activeMonths
    val peakMonth = data.buckets.maxByOrNull { it.expenseMinor }
    buildList {
        add("月均 ${Money.formatMinor(monthlyAvg)}")
        if (peakMonth != null && peakMonth.expenseMinor > 0L) {
            add("峰值 ${peakMonth.label} ${Money.formatMinor(peakMonth.expenseMinor)}")
        }
        if (expenseStructure.fixedMinor > 0L) {
            add("固定 ${Money.formatMinor(expenseStructure.fixedMinor)}")
        }
    }
} else {
    buildList {
        add("消费 ${velocity.activeDays}/${velocity.totalDays} 天")
        add("笔均 ${Money.formatMinor(velocity.avgTicketMinor)}")
        if (expenseStructure.fixedMinor > 0L && !excludeFixed) {
            add("弹性日均 ${Money.formatMinor(velocity.discretionaryDailyAvgMinor)}")
        } else if (velocity.activeDayAvgMinor > 0L) {
            add("消费日均 ${Money.formatMinor(velocity.activeDayAvgMinor)}")
        }
    }
}

@Composable
private fun AaOffsetHintRow(
    aaOffsetSummary: AaOffsetSummary,
    onInspectAaOffsets: () -> Unit,
) {
    val tones = LocalTones.current
    val offsetAmt = Money.formatMinor(aaOffsetSummary.estimatedOffsetMinor)
    val netAmt = Money.formatMinor(aaOffsetSummary.estimatedRealExpenseMinor)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tones.pineSoft)
            .clickable { onInspectAaOffsets() }
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "疑似 AA／代付回款约 $offsetAmt（${aaOffsetSummary.matchedExpenseCount} 笔，净消耗约 $netAmt）",
            style = MochiType.note.copy(fontSize = 10.5.sp, fontFeatureSettings = "tnum"),
            color = tones.pineDeep,
            modifier = Modifier.weight(1f),
        )
        Text(
            "核对",
            style = MochiType.note.copy(fontWeight = FontWeight.SemiBold),
            color = tones.pine,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun SummaryBudgetBlock(
    budget: com.mochi.ledger.domain.BudgetProgress,
    expenseStructure: ExpenseStructureMetrics,
    velocity: SpendingVelocity?,
    health: FinancialHealthMetrics?,
    projected: Long?,
) {
    val tones = LocalTones.current
    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = tones.line.copy(alpha = 0.65f))
    val pct = budget.percent.roundToInt()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("本月预算", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.ink)
        Spacer(Modifier.weight(1f))
        Text(
            if (budget.over) "已用 $pct% · 超支 ${Money.formatMinor(-budget.remainingMinor)}"
            else "已用 $pct% · 剩余 ${Money.formatMinor(budget.remainingMinor)}",
            style = MochiType.small.copy(fontFeatureSettings = "tnum"),
            color = if (budget.over) tones.coral else tones.pine,
        )
    }
    Spacer(Modifier.height(6.dp))
    val barShare = (budget.percent / 100.0).toFloat().coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(tones.soft)) {
        Box(
            Modifier
                .fillMaxWidth(barShare)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (budget.over) tones.coral else tones.pine),
        )
    }
    if (expenseStructure.fixedMinor > 0L && velocity != null) {
        Spacer(Modifier.height(7.dp))
        val discretionaryText = Money.formatMinor(expenseStructure.discretionaryMinor)
        val discretionaryPct = (expenseStructure.discretionaryMinor * 100.0 / budget.totalMinor).roundToInt()
        Text(
            "不含固定 $discretionaryText（$discretionaryPct%）",
            style = MochiType.small.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
            color = tones.muted,
        )
    } else {
        val quota = health?.dailyBudgetQuotaMinor
        if (quota != null || projected != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                buildList {
                    quota?.let { add("剩余日均可用 ${Money.formatMinor(it)}") }
                    projected?.let { add("按节奏预计全月 ${Money.formatMinor(it)}") }
                }.joinToString(" · "),
                style = MochiType.small.copy(fontSize = 11.5.sp, fontFeatureSettings = "tnum"),
                color = tones.muted,
            )
        }
    }
}

@Composable
private fun SummaryProjectionRow(projected: Long, mtdPrev: Long?) {
    val tones = LocalTones.current
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tones.soft)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            buildString {
                append("按日均推算预计全期 ${Money.formatMinor(projected)}")
                if (mtdPrev != null && mtdPrev > 0L) {
                    append(" · 上期同期 ${Money.formatMinor(mtdPrev)}")
                }
            },
            style = MochiType.small.copy(fontSize = 11.5.sp, fontFeatureSettings = "tnum"),
            color = tones.inkSoft,
        )
    }
}

@Composable
private fun SummarySubCell(label: String, value: String, modifier: Modifier = Modifier) {
    val tones = LocalTones.current
    Column(modifier) {
        Text(label, style = MochiType.small, color = tones.muted)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = MochiType.subMoney.copy(fontSize = 14.5.sp),
            color = tones.ink,
        )
    }
}

@Composable
private fun VerticalSep() {
    Box(Modifier.width(1.dp).height(26.dp).background(LocalTones.current.line))
}

private fun changeLabel(kpi: KpiChange, hasPreviousRecords: Boolean): String {
    if (!hasPreviousRecords) return "上期无记录"
    if (kpi.previousMinor == 0L) {
        return if (kpi.currentMinor == 0L) "与上期持平" else "上期金额为零"
    }
    val pct = kpi.percent ?: return "上期无记录"
    if (abs(pct) < 0.05) return "与上期持平"
    val arrow = if (kpi.deltaMinor > 0L) "↑" else "↓"
    return "较上期 $arrow${"%.1f".format(abs(pct))}%"
}

@Composable
internal fun InsightsCard(insights: List<Insight>) {
    val tones = LocalTones.current
    MochiCard {
        Text("数据摘要", style = MochiType.section, color = tones.ink)
        Spacer(Modifier.height(8.dp))
        insights.forEachIndexed { index, item ->
            Text(item.title, style = MochiType.body.copy(fontWeight = FontWeight.Medium), color = tones.ink)
            Text(item.body, style = MochiType.small, color = tones.muted, modifier = Modifier.padding(top = 2.dp))
            if (index != insights.lastIndex) {
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = tones.line.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
internal fun IncomeCompositionCard(composition: IncomeComposition) {
    val tones = LocalTones.current
    val segments = listOf(
        Triple("主动劳动与经营", composition.earnedMinor, tones.pine),
        Triple("生活费与补助", composition.allowanceMinor, tones.sage),
        Triple("AA回款与礼金", composition.aaAndGiftMinor, tones.gold),
        Triple("理财及其他", composition.otherMinor, tones.muted),
    ).filter { it.second > 0L }
    if (segments.isEmpty()) return
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("收入来源构成", style = MochiType.section, color = tones.ink)
            Spacer(Modifier.weight(1f))
            if (composition.dominantPassiveSupport) {
                Text("外部补给为主", style = MochiType.note, color = tones.muted)
            }
        }
        Spacer(Modifier.height(10.dp))
        segments.forEachIndexed { index, (label, amount, color) ->
            val pct = if (composition.totalMinor <= 0L) 0 else (amount.toDouble() / composition.totalMinor * 100.0).roundToInt()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(8.dp))
                Text(label, style = MochiType.small, color = tones.ink, modifier = Modifier.weight(1f))
                Text(
                    "$pct%",
                    style = MochiType.note.copy(fontFeatureSettings = "tnum"),
                    color = tones.muted,
                    modifier = Modifier.padding(end = 10.dp),
                )
                Text(Money.formatMinor(amount), style = MochiType.subMoney.copy(fontSize = 13.sp), color = tones.ink)
            }
            if (index != segments.lastIndex) {
                HorizontalDivider(color = tones.line.copy(alpha = 0.45f))
            }
        }
    }
}

@Composable
internal fun AaOffsetAuditCard(
    summary: AaOffsetSummary,
    onDrillAa: () -> Unit,
) {
    if (summary.estimatedOffsetMinor <= 0L) return
    val tones = LocalTones.current
    MochiCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("AA 拼单与垫付核对", style = MochiType.section, color = tones.ink, modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDrillAa)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("查看涉及流水", style = MochiType.small.copy(fontWeight = FontWeight.Medium), color = tones.pine)
                MochiGlyph("chevron-right", tones.pine, Modifier.size(12.dp), 1.9f)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("匹配支出", style = MochiType.note, color = tones.muted)
                Text("${summary.matchedExpenseCount} 笔", style = MochiType.subMoney.copy(fontSize = 14.sp), color = tones.ink)
            }
            Column(Modifier.weight(1f)) {
                Text("估计回款冲减", style = MochiType.note, color = tones.muted)
                Text(Money.formatMinor(summary.estimatedOffsetMinor), style = MochiType.subMoney.copy(fontSize = 14.sp), color = tones.sage)
            }
            Column(Modifier.weight(1f)) {
                Text("估计净自担", style = MochiType.note, color = tones.muted)
                Text(
                    Money.formatMinor(summary.estimatedRealExpenseMinor),
                    style = MochiType.subMoney.copy(fontSize = 14.sp),
                    color = tones.ink,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "依据紧随消费后的群收款与常见均摊比例估算；确认无误可前往对应消费详情或报销中心实账冲减。",
            style = MochiType.note,
            color = tones.muted,
        )
    }
}
