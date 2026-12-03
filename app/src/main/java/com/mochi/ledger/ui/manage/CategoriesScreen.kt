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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.ui.MochiGlyph
import com.mochi.ledger.ui.MochiViewModel
import com.mochi.ledger.ui.components.CategoryGlyph
import com.mochi.ledger.ui.components.GlyphAction
import com.mochi.ledger.ui.components.MochiAlertDialog
import com.mochi.ledger.ui.components.MochiCard
import com.mochi.ledger.ui.components.MochiSegmentedControl
import com.mochi.ledger.ui.components.MochiTextField
import com.mochi.ledger.ui.components.MochiTopBar
import com.mochi.ledger.ui.theme.LocalTones
import com.mochi.ledger.ui.theme.MochiType
import com.mochi.ledger.ui.theme.categoryTone
import kotlinx.coroutines.launch

private data class CategoryEditorState(
    val parent: CategoryEntity?,
    val editing: CategoryEntity?,
)

private sealed interface SubcatTile {
    data class Child(val entity: CategoryEntity) : SubcatTile
    data object Add : SubcatTile
}

@Composable
fun CategoriesScreen(vm: MochiViewModel, onBack: () -> Unit) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf("expense") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var editorState by remember { mutableStateOf<CategoryEditorState?>(null) }
    var actionParent by remember { mutableStateOf<CategoryEntity?>(null) }
    var actionChild by remember { mutableStateOf<Pair<CategoryEntity, CategoryEntity>?>(null) }
    var archiveTarget by remember { mutableStateOf<CategoryEntity?>(null) }
    var mergeTarget by remember { mutableStateOf<CategoryEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val allOfType = categories.filter { it.entryType == type }
    val activeParentsCount = allOfType.count { it.parentId == null && !it.archived }
    val activeChildrenCount = allOfType.count { it.parentId != null && !it.archived }
    val archivedCount = allOfType.count { it.archived }

    val visibleSource = if (showArchived) allOfType else allOfType.filter { !it.archived }
    val parents = visibleSource.filter { it.parentId == null }.sortedBy { it.sortOrder }
    val visibleParents = if (query.isBlank()) parents else parents.filter { parent ->
        parent.name.contains(query, ignoreCase = true) ||
            visibleSource.any { it.parentId == parent.id && it.name.contains(query, ignoreCase = true) }
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "分类管理",
            onBack = onBack,
            actions = {
                GlyphAction(
                    text = "新建",
                    glyph = "plus",
                    onClick = { editorState = CategoryEditorState(parent = null, editing = null) },
                )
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
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MochiSegmentedControl(
                        options = listOf("expense" to "支出分类", "income" to "收入分类"),
                        selected = type,
                        onSelect = { type = it; expanded = null },
                    )
                    ManageSummaryStrip(
                        metrics = listOf(
                            ManageMetric(label = "一级分类", value = "$activeParentsCount"),
                            ManageMetric(label = "二级子项", value = "$activeChildrenCount"),
                            ManageMetric(
                                label = if (showArchived) "含已停用" else "已停用",
                                value = "$archivedCount",
                                highlight = showArchived,
                                onClick = { showArchived = !showArchived },
                            ),
                        ),
                    )
                    ManageSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "搜索一级或二级分类",
                    )
                }
            }
            if (visibleParents.isEmpty()) {
                item(key = "empty") {
                    MochiCard {
                        Text(
                            text = if (query.isNotBlank()) "没有匹配的分类" else "暂无分类，点击右上角「新建」添加",
                            style = MochiType.small,
                            color = tones.muted,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
            }
            visibleParents.forEach { parent ->
                item(key = "p-${parent.id}") {
                    val allChildren = visibleSource
                        .filter { it.parentId == parent.id }
                        .sortedBy { it.sortOrder }
                    val matchingChildren = if (query.isBlank() || parent.name.contains(query, ignoreCase = true)) {
                        allChildren
                    } else {
                        allChildren.filter { it.name.contains(query, ignoreCase = true) }
                    }
                    val isExpanded = expanded == parent.id || (query.isNotBlank() && matchingChildren.isNotEmpty())
                    val parentTone = categoryTone(parent, tones)
                    MochiCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { expanded = if (expanded == parent.id) null else parent.id }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(parentTone.bg),
                                contentAlignment = Alignment.Center,
                            ) {
                                CategoryGlyph(
                                    key = parent.iconKey,
                                    tint = if (parent.archived) tones.muted else parentTone.fg,
                                    modifier = Modifier.size(19.dp),
                                    strokeWidthDp = 1.8f,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    parent.name,
                                    style = MochiType.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (parent.archived) tones.muted else tones.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (parent.archived) "已停用 · ${allChildren.size} 个子分类" else "${allChildren.size} 个子分类",
                                    style = MochiType.note,
                                    color = tones.muted,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable { actionParent = parent }
                                    .semantics { contentDescription = "操作" },
                                contentAlignment = Alignment.Center,
                            ) {
                                MochiGlyph(
                                    key = "more",
                                    tint = tones.muted,
                                    modifier = Modifier.size(16.dp),
                                    strokeWidthDp = 1.8f,
                                )
                            }
                            Spacer(Modifier.width(2.dp))
                            MochiGlyph(
                                key = if (isExpanded) "chevron-up" else "chevron-down",
                                tint = tones.muted,
                                modifier = Modifier
                                    .size(16.dp)
                                    .semantics { contentDescription = if (isExpanded) "收起" else "展开" },
                                strokeWidthDp = 1.8f,
                            )
                        }
                        if (isExpanded) {
                            Spacer(Modifier.height(12.dp))
                            val tiles = buildList<SubcatTile> {
                                matchingChildren.forEach { add(SubcatTile.Child(it)) }
                                if (!parent.archived && query.isBlank()) add(SubcatTile.Add)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(tones.paper)
                                    .border(0.8.dp, tones.line.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                tiles.chunked(4).forEach { rowTiles ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        rowTiles.forEach { tile ->
                                            when (tile) {
                                                is SubcatTile.Child -> {
                                                    val child = tile.entity
                                                    val childTone = categoryTone(child, tones)
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(11.dp))
                                                            .clickable { actionChild = child to parent }
                                                            .padding(vertical = 6.dp, horizontal = 2.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(38.dp)
                                                                .clip(CircleShape)
                                                                .background(if (child.archived) tones.soft else childTone.bg),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            CategoryGlyph(
                                                                key = child.iconKey ?: parent.iconKey,
                                                                tint = if (child.archived) tones.muted else childTone.fg,
                                                                modifier = Modifier.size(18.dp),
                                                                strokeWidthDp = 1.75f,
                                                            )
                                                        }
                                                        Spacer(Modifier.height(5.dp))
                                                        Text(
                                                            child.name,
                                                            style = MochiType.small.copy(fontSize = 11.5.sp),
                                                            color = if (child.archived) tones.muted else tones.ink,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            textAlign = TextAlign.Center,
                                                        )
                                                    }
                                                }
                                                SubcatTile.Add -> {
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(11.dp))
                                                            .clickable {
                                                                editorState = CategoryEditorState(parent = parent, editing = null)
                                                            }
                                                            .padding(vertical = 6.dp, horizontal = 2.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(38.dp)
                                                                .clip(CircleShape)
                                                                .background(tones.soft),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            MochiGlyph(
                                                                key = "plus",
                                                                tint = tones.pine,
                                                                modifier = Modifier.size(16.dp),
                                                                strokeWidthDp = 1.9f,
                                                            )
                                                        }
                                                        Spacer(Modifier.height(5.dp))
                                                        Text(
                                                            "添加",
                                                            style = MochiType.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                                                            color = tones.pine,
                                                            maxLines = 1,
                                                            textAlign = TextAlign.Center,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        repeat(4 - rowTiles.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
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

    actionParent?.let { parent ->
        val activeParents = allOfType.filter { it.parentId == null && !it.archived }.sortedBy { it.sortOrder }
        val parentIdx = activeParents.indexOfFirst { it.id == parent.id }
        val parentTone = categoryTone(parent, tones)
        val actions = buildList {
            if (!parent.archived) {
                add(ManageSheetAction("新增二级分类", "plus") {
                    expanded = parent.id
                    editorState = CategoryEditorState(parent = parent, editing = null)
                })
                add(ManageSheetAction("编辑名称与图标", "pen") {
                    editorState = CategoryEditorState(parent = null, editing = parent)
                })
                add(ManageSheetAction("上移一级", "arrow-up", enabled = parentIdx > 0) {
                    scope.launch { vm.moveCategory(parent.id, -1) }
                })
                add(ManageSheetAction("下移一级", "arrow-down", enabled = parentIdx >= 0 && parentIdx < activeParents.lastIndex) {
                    scope.launch { vm.moveCategory(parent.id, 1) }
                })
                add(ManageSheetAction("合并到其他分类", "swap") {
                    mergeTarget = parent
                })
                add(ManageSheetAction("停用该分类", "trash", danger = true) {
                    archiveTarget = parent
                })
            } else {
                add(ManageSheetAction("恢复使用", "replay") {
                    scope.launch { vm.restoreCategory(parent.id) }
                })
            }
        }
        ManageActionSheetDialog(
            title = parent.name,
            subtitle = if (parent.archived) "已停用的一级分类" else "一级分类操作",
            actions = actions,
            onDismiss = { actionParent = null },
        )
    }

    actionChild?.let { (child, parent) ->
        val siblings = allOfType.filter { it.parentId == parent.id && !it.archived }.sortedBy { it.sortOrder }
        val childIdx = siblings.indexOfFirst { it.id == child.id }
        val actions = buildList {
            if (!child.archived) {
                add(ManageSheetAction("编辑名称与图标", "pen") {
                    editorState = CategoryEditorState(parent = parent, editing = child)
                })
                add(ManageSheetAction("向前移动", "arrow-up", enabled = childIdx > 0) {
                    scope.launch { vm.moveCategory(child.id, -1) }
                })
                add(ManageSheetAction("向后移动", "arrow-down", enabled = childIdx >= 0 && childIdx < siblings.lastIndex) {
                    scope.launch { vm.moveCategory(child.id, 1) }
                })
                add(ManageSheetAction("合并到同级分类", "swap") {
                    mergeTarget = child
                })
                add(ManageSheetAction("停用子分类", "trash", danger = true) {
                    archiveTarget = child
                })
            } else {
                add(ManageSheetAction("恢复使用", "replay") {
                    scope.launch { vm.restoreCategory(child.id) }
                })
            }
        }
        ManageActionSheetDialog(
            title = child.name,
            subtitle = "归属：${parent.name}",
            actions = actions,
            onDismiss = { actionChild = null },
        )
    }

    editorState?.let { state ->
        CategoryEditorDialog(
            state = state,
            entryType = type,
            onDismiss = { editorState = null },
            onSave = { name, iconKey ->
                editorState = null
                error = null
                scope.launch {
                    val result = if (state.editing == null) {
                        vm.createCategory(state.parent?.id, type, name, iconKey).map { Unit }
                    } else {
                        vm.updateCategory(state.editing.id, name, iconKey)
                    }
                    if (result.isFailure) error = result.exceptionOrNull()?.message
                    else state.parent?.let { expanded = it.id }
                }
            },
        )
    }

    mergeTarget?.let { source ->
        val candidates = categories.filter {
            it.id != source.id && !it.archived && it.entryType == source.entryType &&
                ((source.parentId == null && it.parentId == null) ||
                    (source.parentId != null && it.parentId == source.parentId))
        }
        ManagePickerDialog(
            title = "合并「${source.name}」到…",
            subtitle = "历史流水会改至目标分类，源分类停用，流水与预算均保留。",
            items = candidates,
            emptyText = "没有可合并的同级分类",
            onSelect = { target ->
                scope.launch {
                    vm.mergeCategory(source.id, target.id)
                    mergeTarget = null
                }
            },
            onDismiss = { mergeTarget = null },
        ) { target ->
            val tone = categoryTone(target, tones)
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(tone.bg),
                contentAlignment = Alignment.Center,
            ) {
                CategoryGlyph(target.iconKey, tone.fg, Modifier.size(16.dp), strokeWidthDp = 1.75f)
            }
            Spacer(Modifier.width(12.dp))
            Text(target.name, style = MochiType.body.copy(fontSize = 14.5.sp), color = tones.ink)
        }
    }

    archiveTarget?.let { target ->
        MochiAlertDialog(
            title = "停用「${target.name}」？",
            text = "历史流水仍保留原分类，新增记账不再显示它。一级分类下还有启用中的子分类时不能直接停用。",
            confirmLabel = "停用",
            danger = true,
            onConfirm = {
                archiveTarget = null
                error = null
                scope.launch {
                    val result = vm.archiveCategory(target.id)
                    if (result.isFailure) error = result.exceptionOrNull()?.message
                }
            },
            onDismiss = { archiveTarget = null },
        )
    }
}

@Composable
private fun CategoryEditorDialog(
    state: CategoryEditorState,
    entryType: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    val tones = LocalTones.current
    val initialIcon = state.editing?.iconKey
        ?: state.parent?.iconKey
        ?: if (entryType == "income") "salary" else "food"
    var name by rememberSaveable(state) { mutableStateOf(state.editing?.name.orEmpty()) }
    var iconKey by rememberSaveable(state) { mutableStateOf(initialIcon) }
    val previewTone = categoryTone(
        categoryId = state.editing?.id ?: state.parent?.id ?: "cat-$iconKey",
        parentId = state.parent?.id,
        iconKey = iconKey,
        tones = tones,
    )
    val title = when {
        state.editing != null -> "编辑「${state.editing.name}」"
        state.parent != null -> "新增子分类 · ${state.parent.name}"
        else -> if (entryType == "income") "新增收入一级分类" else "新增支出一级分类"
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(334.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(tones.card)
                .border(0.8.dp, tones.line, RoundedCornerShape(22.dp))
                .padding(20.dp),
        ) {
            Text(title, style = MochiType.section.copy(fontSize = 17.sp), color = tones.ink)
            Spacer(Modifier.height(14.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(previewTone.bg),
                    contentAlignment = Alignment.Center,
                ) {
                    CategoryGlyph(
                        key = iconKey,
                        tint = previewTone.fg,
                        modifier = Modifier.size(24.dp),
                        strokeWidthDp = 1.85f,
                    )
                }
                Box(Modifier.weight(1f)) {
                    MochiTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "分类名称",
                        placeholder = if (state.parent != null) "例如：咖啡 / 甜点" else "例如：宠物 / 居家",
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("选择图标", style = MochiType.label, color = tones.muted)
            Spacer(Modifier.height(8.dp))
            CategoryIconPickerGrid(
                selectedKey = iconKey,
                accentBg = previewTone.bg,
                accentFg = previewTone.fg,
                onSelect = { iconKey = it },
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "取消",
                    style = MochiType.small.copy(fontSize = 12.5.sp),
                    color = tones.muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
                Spacer(Modifier.width(6.dp))
                val canSave = name.trim().isNotEmpty()
                Text(
                    "保存",
                    style = MochiType.small.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                    color = tones.card,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (canSave) tones.pine else tones.muted.copy(alpha = 0.4f))
                        .clickable(enabled = canSave) { onSave(name.trim(), iconKey) }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}
