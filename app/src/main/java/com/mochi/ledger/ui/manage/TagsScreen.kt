package com.mochi.ledger.ui.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.TagEntity
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.Hairline
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiButton
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.components.SectionHead
import com.mochi.ledger.ui.components.TextInputDialog
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.launch

private val TagToneSeeds = listOf(
    "cat-food",
    "cat-transport",
    "cat-fun",
    "cat-shop",
    "cat-sub",
    "cat-home",
)

private val QuickTagPresets = listOf("出差", "旅行", "报销", "聚餐", "装修", "宠物", "学习", "体检", "人情")

@Composable
fun TagsScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val tags by vm.tags.collectAsStateWithLifecycle()
    var usage by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<TagEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<TagEntity?>(null) }
    var renameTarget by remember { mutableStateOf<TagEntity?>(null) }
    var mergeTarget by remember { mutableStateOf<TagEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tags) {
        usage = tags.associate { it.id to vm.tagUsage(it.id) }
    }

    val totalUsage = usage.values.sum()
    val topTagName = tags
        .filter { (usage[it.id] ?: 0) > 0 }
        .maxByOrNull { usage[it.id] ?: 0 }
        ?.name ?: "—"
    val visibleTags = if (query.isBlank()) {
        tags
    } else {
        tags.filter { it.name.contains(query, ignoreCase = true) }
    }
    val availablePresets = QuickTagPresets.filter { preset -> tags.none { it.name == preset } }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "标签管理",
            onBack = onBack,
            actions = {
                if (tags.isNotEmpty()) GlyphAction("新建", "plus", { showAdd = true })
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { message ->
                item(key = "error") {
                    Text(message, style = MochiType.note, color = tones.coral)
                }
            }
            if (tags.isNotEmpty()) {
                item(key = "summary") {
                    ManageSummaryStrip(
                        metrics = listOf(
                            ManageMetric(label = "全部标签", value = "${tags.size}"),
                            ManageMetric(label = "关联流水", value = "$totalUsage"),
                            ManageMetric(label = "高频标签", value = topTagName),
                        ),
                    )
                }
            }
            if (tags.size >= 4) {
                item(key = "search") {
                    ManageSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "搜索标签名称",
                    )
                }
            }
            item(key = "tag_list") {
                if (visibleTags.isEmpty()) {
                    MochiCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(tones.soft),
                                contentAlignment = Alignment.Center,
                            ) {
                                MochiGlyph("tag", tones.pine, Modifier.size(21.dp), strokeWidthDp = 1.75f)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = if (query.isNotBlank()) "没有匹配的标签" else "暂无标签",
                                style = MochiType.section,
                                color = tones.ink,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "用于跨分类归类出差、装修或宠物等专题支出",
                                style = MochiType.note,
                                color = tones.muted,
                            )
                            if (query.isBlank()) {
                                Spacer(Modifier.height(14.dp))
                                MochiButton("新建标签", { showAdd = true })
                            }
                        }
                    }
                } else {
                    SectionHead("我的标签", "${visibleTags.size} 个")
                    MochiCard {
                        visibleTags.forEachIndexed { index, tag ->
                            if (index > 0) Hairline()
                            val toneSeed = TagToneSeeds[index % TagToneSeeds.size]
                            val tagTone = categoryTone(toneSeed, null, null, tones)
                            val count = usage[tag.id] ?: 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { actionTarget = tag }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(tagTone.bg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MochiGlyph("tag", tagTone.fg, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    tag.name,
                                    style = MochiType.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                                    color = tones.ink,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "$count 笔",
                                    style = MochiType.note.copy(fontFeatureSettings = "tnum"),
                                    color = tones.muted,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(tones.soft)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .semantics { contentDescription = "标签操作" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MochiGlyph("more", tones.muted, Modifier.size(16.dp), strokeWidthDp = 1.8f)
                                }
                            }
                        }
                    }
                }
            }
            if (availablePresets.isNotEmpty()) {
                item(key = "presets") {
                    SectionHead("常用标签", "点击快速添加")
                    MochiCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            availablePresets.chunked(3).forEach { rowPresets ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowPresets.forEach { preset ->
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(tones.paper)
                                                .border(0.8.dp, tones.line.copy(alpha = 0.8f), RoundedCornerShape(11.dp))
                                                .clickable {
                                                    error = null
                                                    scope.launch {
                                                        val res = vm.createTag(preset)
                                                        if (res.isFailure) error = res.exceptionOrNull()?.message
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 9.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            MochiGlyph("plus", tones.pine, Modifier.size(12.dp), strokeWidthDp = 2f)
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                preset,
                                                style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                                                color = tones.ink,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    repeat(3 - rowPresets.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    actionTarget?.let { tag ->
        val pos = tags.indexOfFirst { it.id == tag.id }
        ManageActionSheetDialog(
            title = "# ${tag.name}",
            subtitle = "关联 ${usage[tag.id] ?: 0} 笔流水",
            actions = listOf(
                ManageSheetAction("改名", "pen") { renameTarget = tag },
                ManageSheetAction("上移", "arrow-up", enabled = pos > 0) {
                    scope.launch { vm.reorderTag(tag.id, -1) }
                },
                ManageSheetAction("下移", "arrow-down", enabled = pos >= 0 && pos < tags.lastIndex) {
                    scope.launch { vm.reorderTag(tag.id, 1) }
                },
                ManageSheetAction("合并到其他标签", "swap", enabled = tags.size > 1) {
                    mergeTarget = tag
                },
                ManageSheetAction("删除标签", "trash", danger = true) {
                    deleteTarget = tag
                },
            ),
            onDismiss = { actionTarget = null },
        )
    }

    if (showAdd) {
        TextInputDialog(
            title = "新建标签",
            label = "标签名称",
            placeholder = "例如：出差",
            onConfirm = { name ->
                showAdd = false
                error = null
                scope.launch {
                    val result = vm.createTag(name)
                    if (result.isFailure) error = result.exceptionOrNull()?.message
                }
            },
            onDismiss = { showAdd = false },
        )
    }

    renameTarget?.let { tag ->
        TextInputDialog(
            title = "标签改名",
            label = "名称",
            initial = tag.name,
            onConfirm = { name ->
                renameTarget = null
                scope.launch { vm.renameTag(tag.id, name) }
            },
            onDismiss = { renameTarget = null },
        )
    }

    mergeTarget?.let { source ->
        val candidates = tags.filter { it.id != source.id }
        ManagePickerDialog(
            title = "合并「${source.name}」到…",
            subtitle = "关联流水将全部迁移至目标标签，不删除流水。",
            items = candidates,
            emptyText = "没有其他可合并标签",
            onSelect = { target ->
                scope.launch {
                    vm.mergeTag(source.id, target.id)
                    mergeTarget = null
                }
            },
            onDismiss = { mergeTarget = null },
        ) { target ->
            val tone = categoryTone(TagToneSeeds[candidates.indexOf(target) % TagToneSeeds.size], null, null, tones)
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(tone.bg),
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph("tag", tone.fg, Modifier.size(15.dp), strokeWidthDp = 1.8f)
            }
            Spacer(Modifier.width(12.dp))
            Text(target.name, style = MochiType.body.copy(fontSize = 14.5.sp), color = tones.ink, modifier = Modifier.weight(1f))
            Text("${usage[target.id] ?: 0} 笔", style = MochiType.note, color = tones.muted)
        }
    }

    deleteTarget?.let { tag ->
        MochiAlertDialog(
            title = "删除标签「${tag.name}」？",
            text = "删除后将从关联流水上移除此标签，流水本身不会被删除。",
            confirmLabel = "删除",
            danger = true,
            onConfirm = {
                deleteTarget = null
                error = null
                scope.launch {
                    val result = vm.deleteTag(tag.id)
                    if (result.isFailure) error = result.exceptionOrNull()?.message
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}
