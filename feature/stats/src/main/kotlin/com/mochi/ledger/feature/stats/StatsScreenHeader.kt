package com.mochi.ledger.feature.stats

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.data.EntryType
import com.mochi.ledger.domain.StatsRangeType
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.components.InfoIconButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.Pill
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import java.time.LocalDate

@Immutable
internal data class StatsHeaderState(
    val metric: StatsMetric,
    val rangeType: StatsRangeType,
    val periodTab: StatsPeriodTab,
    val periodTitle: String,
    val shortRangeText: String,
    val largeText: Boolean,
    val canMoveForward: Boolean,
    val hasShiftedPeriod: Boolean,
    val canExport: Boolean,
    val customExpanded: Boolean,
    val customStart: LocalDate,
    val customEnd: LocalDate,
    val filter: StatsFilter,
    val activeFilterCount: Int,
    val activeScopeCount: Int,
    val reportStatusMessage: String?,
    val categoryById: Map<String, CategoryEntity>,
    val accountNameById: Map<String, String>,
)

@Immutable
internal data class StatsHeaderActions(
    val onSelectMetric: (StatsMetric) -> Unit,
    val onLaunchExport: () -> Unit,
    val onOpenFilter: () -> Unit,
    val onSelectPeriodTab: (StatsPeriodTab) -> Unit,
    val onShiftPeriod: (Long) -> Unit,
    val onResetPeriod: () -> Unit,
    val onToggleCustomExpanded: () -> Unit,
    val onSelectPresetRange: (StatsRangeType) -> Unit,
    val onCustomStartChange: (LocalDate) -> Unit,
    val onCustomEndChange: (LocalDate) -> Unit,
    val onClearFilter: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatsHeaderSection(
    header: StatsHeaderState,
    actions: StatsHeaderActions,
) {
    val tones = LocalTones.current
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        StatsTopToolbar(header, actions)
        Spacer(Modifier.height(10.dp))
        StatsPeriodSelectorRow(header, actions)
        Spacer(Modifier.height(8.dp))
        StatsPeriodNavigator(header, actions)

        if (header.periodTab == StatsPeriodTab.RECENT) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                listOf(StatsRangeType.LAST_7, StatsRangeType.LAST_30, StatsRangeType.LAST_90).forEach { preset ->
                    Pill(
                        text = preset.label,
                        selected = header.rangeType == preset,
                        onClick = { actions.onSelectPresetRange(preset) },
                        small = true,
                    )
                }
            }
        }
        header.reportStatusMessage?.let { msg ->
            Text(
                msg,
                style = MochiType.note,
                color = if (msg.startsWith("导出失败")) tones.coral else tones.pine,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (header.periodTab == StatsPeriodTab.CUSTOM && header.customExpanded) {
            Spacer(Modifier.height(8.dp))
            StatsCustomRangeCard(header, context, actions)
        }
        if (header.activeFilterCount > 0) {
            Spacer(Modifier.height(8.dp))
            StatsActiveFilterBanner(header, actions.onClearFilter)
        }
    }
}

@Composable
private fun StatsTopToolbar(header: StatsHeaderState, actions: StatsHeaderActions) {
    val tones = LocalTones.current
    var showMetricMenu by remember { mutableStateOf(false) }
    val exportCd = stringResource(R.string.stats_export_cd)
    val filterCd = stringResource(R.string.stats_filter_cd)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.stats_title), style = MochiType.title, color = tones.ink)
        Spacer(Modifier.width(4.dp))
        InfoIconButton(
            title = stringResource(R.string.stats_methodology_title),
            message = stringResource(R.string.stats_methodology_body),
        )
        Spacer(Modifier.weight(1f))
        Box {
            Row(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tones.soft)
                    .clickable { showMetricMenu = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    header.metric.label,
                    style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.pine,
                )
                MochiGlyph("chevron-down", tones.pine, Modifier.size(12.dp), 1.9f)
            }
            DropdownMenu(
                expanded = showMetricMenu,
                onDismissRequest = { showMetricMenu = false },
                containerColor = tones.card,
            ) {
                StatsMetric.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                option.label,
                                style = MochiType.body.copy(
                                    fontWeight = if (option == header.metric) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (option == header.metric) tones.pine else tones.ink,
                            )
                        },
                        onClick = {
                            actions.onSelectMetric(option)
                            showMetricMenu = false
                        },
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        if (header.canExport) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tones.soft)
                    .clickable(onClick = actions.onLaunchExport)
                    .semantics { contentDescription = exportCd },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("share", tones.inkSoft, Modifier.size(17.dp), 1.85f)
            }
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(38.dp)
                .clip(CircleShape)
                .background(if (header.activeScopeCount > 0) tones.pineSoft else tones.soft)
                .clickable(onClick = actions.onOpenFilter)
                .semantics { contentDescription = filterCd },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                key = "filter",
                tint = if (header.activeScopeCount > 0) tones.pine else tones.inkSoft,
                modifier = Modifier.size(17.dp),
                strokeWidthDp = 1.85f,
            )
            if (header.activeScopeCount > 0) {
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).size(15.dp).clip(CircleShape).background(tones.pine),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${header.activeScopeCount}",
                        style = MochiType.small.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = tones.card,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsPeriodSelectorRow(header: StatsHeaderState, actions: StatsHeaderActions) {
    if (header.largeText) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatsPeriodTab.entries.forEach { tab ->
                Pill(text = tab.label, selected = header.periodTab == tab, onClick = { actions.onSelectPeriodTab(tab) }, small = true)
            }
        }
    } else {
        MochiSegmentedControl(
            options = StatsPeriodTab.entries.map { it to it.label },
            selected = header.periodTab,
            onSelect = actions.onSelectPeriodTab,
        )
    }
}

@Composable
private fun StatsPeriodNavigator(header: StatsHeaderState, actions: StatsHeaderActions) {
    val tones = LocalTones.current
    val prevCd = stringResource(R.string.stats_prev_period_cd)
    val nextCd = stringResource(R.string.stats_next_period_cd)
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(header.periodTab, header.canMoveForward, header.hasShiftedPeriod, header.rangeType) {
                var dragTotal = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragTotal += dragAmount
                    },
                    onDragEnd = {
                        if (dragTotal > swipeThresholdPx) actions.onShiftPeriod(-1)
                        else if (dragTotal < -swipeThresholdPx && header.canMoveForward) actions.onShiftPeriod(1)
                    },
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable { actions.onShiftPeriod(-1) }
                .semantics { contentDescription = prevCd },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph("chevron-left", tones.inkSoft, Modifier.size(16.dp), 1.8f)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = header.periodTab == StatsPeriodTab.CUSTOM, onClick = actions.onToggleCustomExpanded)
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (header.largeText) header.periodTitle else "${header.periodTitle} · ${header.shortRangeText}",
                style = MochiType.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = tones.ink,
                textAlign = TextAlign.Center,
            )
            if (header.largeText) {
                Text(header.shortRangeText, style = MochiType.note, color = tones.muted, textAlign = TextAlign.Center)
            }
        }
        if (header.hasShiftedPeriod) {
            Text(
                stringResource(R.string.stats_back_current_period),
                style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                color = tones.pine,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = actions.onResetPeriod).padding(6.dp, 4.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable(enabled = header.canMoveForward) { actions.onShiftPeriod(1) }
                .semantics {
                    contentDescription = nextCd
                    if (!header.canMoveForward) disabled()
                },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(
                "chevron-right",
                if (header.canMoveForward) tones.inkSoft else tones.muted.copy(alpha = 0.45f),
                Modifier.size(16.dp),
                1.8f,
            )
        }
    }
}

@Composable
private fun StatsCustomRangeCard(
    header: StatsHeaderState,
    context: android.content.Context,
    actions: StatsHeaderActions,
) {
    MochiCard {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                StatsRangeType.LAST_MONTH,
                StatsRangeType.THIS_HALF_YEAR,
                StatsRangeType.LAST_HALF_YEAR,
                StatsRangeType.CUSTOM,
            ).forEach { preset ->
                Pill(
                    text = if (preset == StatsRangeType.CUSTOM) "自选日期" else preset.label,
                    selected = header.rangeType == preset,
                    onClick = { actions.onSelectPresetRange(preset) },
                    small = true,
                )
            }
        }
        if (header.rangeType == StatsRangeType.CUSTOM) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateButton(header.customStart, "开始日期", Modifier.weight(1f)) {
                    DatePickerDialog(
                        context,
                        { _, y, m, d -> actions.onCustomStartChange(LocalDate.of(y, m + 1, d)) },
                        header.customStart.year,
                        header.customStart.monthValue - 1,
                        header.customStart.dayOfMonth,
                    ).show()
                }
                DateButton(header.customEnd, "结束日期", Modifier.weight(1f)) {
                    DatePickerDialog(
                        context,
                        { _, y, m, d -> actions.onCustomEndChange(LocalDate.of(y, m + 1, d)) },
                        header.customEnd.year,
                        header.customEnd.monthValue - 1,
                        header.customEnd.dayOfMonth,
                    ).show()
                }
            }
        }
    }
}

@Composable
private fun StatsActiveFilterBanner(header: StatsHeaderState, onClear: () -> Unit) {
    val tones = LocalTones.current
    val filterDesc = buildList {
        if (header.filter.type != "all") add(EntryType.label(header.filter.type))
        header.filter.categoryId?.let { id -> header.categoryById[id]?.name?.let { add(it) } }
        header.filter.accountId?.let { id -> header.accountNameById[id]?.let { add(it) } }
        header.filter.source?.let { add("来源:$it") }
        if (header.filter.amountMinMinor != null || header.filter.amountMaxMinor != null) add("金额范围")
    }.joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(tones.pineSoft)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "已筛选：$filterDesc",
            style = MochiType.small,
            color = tones.pine,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            stringResource(R.string.stats_clear_filter),
            style = MochiType.small.copy(fontWeight = FontWeight.SemiBold),
            color = tones.pine,
            modifier = Modifier.clickable(onClick = onClear).padding(start = 8.dp),
        )
    }
}
