package com.mochi.ledger.feature.manage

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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochi.ledger.data.CategoryEntity
import com.mochi.ledger.ui.MochiGlyph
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private data class CategoryEditorState(
    val parent: CategoryEntity?,
    val editing: CategoryEntity?,
)

private sealed interface SubcatTile {
    data class Child(val entity: CategoryEntity) : SubcatTile
    data object Add : SubcatTile
}

private sealed interface CategoryModal {
    data class ParentActions(val parent: CategoryEntity) : CategoryModal
    data class ChildActions(val child: CategoryEntity, val parent: CategoryEntity) : CategoryModal
    data class Editor(val state: CategoryEditorState) : CategoryModal
    data class Merge(val source: CategoryEntity) : CategoryModal
    data class Archive(val target: CategoryEntity) : CategoryModal
}

@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    vm: CatalogManageViewModel = hiltViewModel(),
) {
    val tones = LocalTones.current
    val scope = rememberCoroutineScope()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf("expense") }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var modal by remember { mutableStateOf<CategoryModal?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val allOfType = categories.filter { it.entryType == type }
    val activeParentsCount = allOfType.count { it.parentId == null && !it.archived }
    val activeChildrenCount = allOfType.count { it.parentId != null && !it.archived }
    val archivedCount = allOfType.count { it.archived }
    val visibleSource = if (showArchived) allOfType else allOfType.filter { !it.archived }
    val parents = visibleSource.filter { it.parentId == null }.sortedBy { it.sortOrder }
    val visibleParents = if (query.isBlank()) {
        parents
    } else {
        parents.filter { parent ->
            parent.name.contains(query, ignoreCase = true) ||
                visibleSource.any { it.parentId == parent.id && it.name.contains(query, ignoreCase = true) }
        }
    }

    Column(Modifier.fillMaxSize().background(tones.paper)) {
        MochiTopBar(
            title = "分类管理",
            onBack = onBack,
            actions = { GlyphAction("新建", "plus", { modal = CategoryModal.Editor(CategoryEditorState(null, null)) }) },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { message ->
                item(key = "error") { Text(message, style = MochiType.note, color = tones.coral) }
            }
            item(key = "controls") {
                CategoryControlsSection(
                    type = type,
                    activeParentsCount = activeParentsCount,
                    activeChildrenCount = activeChildrenCount,
                    archivedCount = archivedCount,
                    showArchived = showArchived,
                    query = query,
                    onTypeChange = { type = it; expanded = null },
                    onToggleArchived = { showArchived = !showArchived },
                    onQueryChange = { query = it },
                )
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
                    CategoryParentCard(
                        parent = parent,
                        visibleSource = visibleSource,
                        expanded = expanded,
                        query = query,
                        onToggleExpand = { expanded = if (expanded == parent.id) null else parent.id },
                        onParentAction = { modal = CategoryModal.ParentActions(parent) },
                        onChildAction = { child -> modal = CategoryModal.ChildActions(child, parent) },
                        onAddChild = { modal = CategoryModal.Editor(CategoryEditorState(parent, null)) },
                    )
                }
            }
            item(key = "bottom_pad") { Spacer(Modifier.height(16.dp)) }
        }
    }

    CategoryActionDialogs(
        vm = vm,
        scope = scope,
        allOfType = allOfType,
        allCategories = categories,
        type = type,
        modal = modal,
        onModalChange = { modal = it },
        onExpand = { expanded = it },
        onError = { error = it },
    )
}

@Composable
private fun CategoryControlsSection(
    type: String,
    activeParentsCount: Int,
    activeChildrenCount: Int,
    archivedCount: Int,
    showArchived: Boolean,
    query: String,
    onTypeChange: (String) -> Unit,
    onToggleArchived: () -> Unit,
    onQueryChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MochiSegmentedControl(
            options = listOf("expense" to "支出分类", "income" to "收入分类"),
            selected = type,
            onSelect = onTypeChange,
        )
        ManageSummaryStrip(
            metrics = listOf(
                ManageMetric(label = "一级分类", value = "$activeParentsCount"),
                ManageMetric(label = "二级子项", value = "$activeChildrenCount"),
                ManageMetric(
                    label = if (showArchived) "含已停用" else "已停用",
                    value = "$archivedCount",
                    highlight = showArchived,
                    onClick = onToggleArchived,
                ),
            ),
        )
        ManageSearchBar(value = query, onValueChange = onQueryChange, placeholder = "搜索一级或二级分类")
    }
}

@Composable
private fun CategoryParentCard(
    parent: CategoryEntity,
    visibleSource: List<CategoryEntity>,
    expanded: String?,
    query: String,
    onToggleExpand: () -> Unit,
    onParentAction: () -> Unit,
    onChildAction: (CategoryEntity) -> Unit,
    onAddChild: () -> Unit,
) {
    val tones = LocalTones.current
    val allChildren = visibleSource.filter { it.parentId == parent.id }.sortedBy { it.sortOrder }
    val matchingChildren = if (query.isBlank() || parent.name.contains(query, ignoreCase = true)) {
        allChildren
    } else {
        allChildren.filter { it.name.contains(query, ignoreCase = true) }
    }
    val isExpanded = expanded == parent.id || (query.isNotBlank() && matchingChildren.isNotEmpty())
    val parentTone = categoryTone(parent, tones)
    val childSummary = if (parent.archived) "已停用 · ${allChildren.size} 个子分类" else "${allChildren.size} 个子分类"

    MochiCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleExpand)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(parentTone.bg), contentAlignment = Alignment.Center) {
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
                Text(text = childSummary, style = MochiType.note, color = tones.muted)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onParentAction)
                    .semantics { contentDescription = "操作" },
                contentAlignment = Alignment.Center,
            ) {
                MochiGlyph(key = "more", tint = tones.muted, modifier = Modifier.size(16.dp), strokeWidthDp = 1.8f)
            }
            Spacer(Modifier.width(2.dp))
            MochiGlyph(
                key = if (isExpanded) "chevron-up" else "chevron-down",
                tint = tones.muted,
                modifier = Modifier.size(16.dp).semantics { contentDescription = if (isExpanded) "收起" else "展开" },
                strokeWidthDp = 1.8f,
            )
        }
        if (isExpanded) {
            Spacer(Modifier.height(12.dp))
            val tiles = buildList<SubcatTile> {
                matchingChildren.forEach { add(SubcatTile.Child(it)) }
                if (!parent.archived && query.isBlank()) add(SubcatTile.Add)
            }
            SubcategoryTilesGrid(parent = parent, tiles = tiles, onChildClick = onChildAction, onAddChild = onAddChild)
        }
    }
}

@Composable
private fun SubcategoryTilesGrid(
    parent: CategoryEntity,
    tiles: List<SubcatTile>,
    onChildClick: (CategoryEntity) -> Unit,
    onAddChild: () -> Unit,
) {
    val tones = LocalTones.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tones.paper)
            .border(0.8.dp, tones.line.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tiles.chunked(SUBCATS_PER_ROW).forEach { rowTiles ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowTiles.forEach { tile ->
                    when (tile) {
                        is SubcatTile.Child -> SubcategoryChildTile(
                            child = tile.entity,
                            parentIcon = parent.iconKey,
                            modifier = Modifier.weight(1f),
                            onClick = { onChildClick(tile.entity) },
                        )
                        SubcatTile.Add -> SubcategoryAddTile(modifier = Modifier.weight(1f), onClick = onAddChild)
                    }
                }
                repeat(SUBCATS_PER_ROW - rowTiles.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SubcategoryChildTile(
    child: CategoryEntity,
    parentIcon: String?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val tones = LocalTones.current
    val childTone = categoryTone(child, tones)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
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
                key = child.iconKey ?: parentIcon,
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

@Composable
private fun SubcategoryAddTile(modifier: Modifier, onClick: () -> Unit) {
    val tones = LocalTones.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(tones.soft),
            contentAlignment = Alignment.Center,
        ) {
            MochiGlyph(key = "plus", tint = tones.pine, modifier = Modifier.size(16.dp), strokeWidthDp = 1.9f)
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

@Composable
private fun CategoryActionDialogs(
    vm: CatalogManageViewModel,
    scope: CoroutineScope,
    allOfType: List<CategoryEntity>,
    allCategories: List<CategoryEntity>,
    type: String,
    modal: CategoryModal?,
    onModalChange: (CategoryModal?) -> Unit,
    onExpand: (String) -> Unit,
    onError: (String?) -> Unit,
) {
    when (modal) {
        is CategoryModal.ParentActions -> CategoryParentActionsDialog(
            parent = modal.parent,
            allOfType = allOfType,
            vm = vm,
            scope = scope,
            onExpand = onExpand,
            onModalChange = onModalChange,
        )
        is CategoryModal.ChildActions -> CategoryChildActionsDialog(
            child = modal.child,
            parent = modal.parent,
            allOfType = allOfType,
            vm = vm,
            scope = scope,
            onModalChange = onModalChange,
        )
        is CategoryModal.Editor -> CategoryEditorSaveDialog(
            state = modal.state,
            type = type,
            vm = vm,
            scope = scope,
            onDismiss = { onModalChange(null) },
            onExpand = onExpand,
            onError = onError,
        )
        is CategoryModal.Merge -> CategoryMergePickerDialog(
            source = modal.source,
            allCategories = allCategories,
            vm = vm,
            scope = scope,
            onDismiss = { onModalChange(null) },
        )
        is CategoryModal.Archive -> MochiAlertDialog(
            title = "停用「${modal.target.name}」？",
            text = "历史流水仍保留原分类，新增记账不再显示它。一级分类下还有启用中的子分类时不能直接停用。",
            confirmLabel = "停用",
            danger = true,
            onConfirm = {
                onModalChange(null)
                onError(null)
                scope.launch {
                    val result = vm.archiveCategory(modal.target.id)
                    if (result.isFailure) onError(result.exceptionOrNull()?.message)
                }
            },
            onDismiss = { onModalChange(null) },
        )
        null -> Unit
    }
}

@Composable
private fun CategoryParentActionsDialog(
    parent: CategoryEntity,
    allOfType: List<CategoryEntity>,
    vm: CatalogManageViewModel,
    scope: CoroutineScope,
    onExpand: (String) -> Unit,
    onModalChange: (CategoryModal?) -> Unit,
) {
    val activeParents = allOfType.filter { it.parentId == null && !it.archived }.sortedBy { it.sortOrder }
    val parentIdx = activeParents.indexOfFirst { it.id == parent.id }
    val actions = buildParentSheetActions(
        parent = parent,
        canMoveUp = parentIdx > 0,
        canMoveDown = parentIdx >= 0 && parentIdx < activeParents.lastIndex,
        onAddChild = { onExpand(parent.id); onModalChange(CategoryModal.Editor(CategoryEditorState(parent, null))) },
        onEdit = { onModalChange(CategoryModal.Editor(CategoryEditorState(null, parent))) },
        onMove = { dir -> scope.launch { vm.moveCategory(parent.id, dir) } },
        onMerge = { onModalChange(CategoryModal.Merge(parent)) },
        onArchive = { onModalChange(CategoryModal.Archive(parent)) },
        onRestore = { scope.launch { vm.restoreCategory(parent.id) } },
    )
    ManageActionSheetDialog(
        title = parent.name,
        subtitle = if (parent.archived) "已停用的一级分类" else "一级分类操作",
        actions = actions,
        onDismiss = { onModalChange(null) },
    )
}

@Composable
private fun CategoryChildActionsDialog(
    child: CategoryEntity,
    parent: CategoryEntity,
    allOfType: List<CategoryEntity>,
    vm: CatalogManageViewModel,
    scope: CoroutineScope,
    onModalChange: (CategoryModal?) -> Unit,
) {
    val siblings = allOfType.filter { it.parentId == parent.id && !it.archived }.sortedBy { it.sortOrder }
    val childIdx = siblings.indexOfFirst { it.id == child.id }
    val actions = buildChildSheetActions(
        child = child,
        canMoveUp = childIdx > 0,
        canMoveDown = childIdx >= 0 && childIdx < siblings.lastIndex,
        onEdit = { onModalChange(CategoryModal.Editor(CategoryEditorState(parent, child))) },
        onMove = { dir -> scope.launch { vm.moveCategory(child.id, dir) } },
        onMerge = { onModalChange(CategoryModal.Merge(child)) },
        onArchive = { onModalChange(CategoryModal.Archive(child)) },
        onRestore = { scope.launch { vm.restoreCategory(child.id) } },
    )
    ManageActionSheetDialog(
        title = child.name,
        subtitle = "归属：${parent.name}",
        actions = actions,
        onDismiss = { onModalChange(null) },
    )
}

@Composable
private fun CategoryEditorSaveDialog(
    state: CategoryEditorState,
    type: String,
    vm: CatalogManageViewModel,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
    onExpand: (String) -> Unit,
    onError: (String?) -> Unit,
) {
    CategoryEditorDialog(
        state = state,
        entryType = type,
        onDismiss = onDismiss,
        onSave = { name, iconKey ->
            onDismiss()
            onError(null)
            scope.launch {
                val result = if (state.editing == null) {
                    vm.createCategory(state.parent?.id, type, name, iconKey).map { }
                } else {
                    vm.updateCategory(state.editing.id, name, iconKey)
                }
                if (result.isFailure) onError(result.exceptionOrNull()?.message)
                else state.parent?.let { onExpand(it.id) }
            }
        },
    )
}

@Composable
private fun CategoryMergePickerDialog(
    source: CategoryEntity,
    allCategories: List<CategoryEntity>,
    vm: CatalogManageViewModel,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
) {
    val tones = LocalTones.current
    val candidates = allCategories.filter {
        !it.archived && it.id != source.id && it.entryType == source.entryType && it.parentId == source.parentId
    }
    ManagePickerDialog(
        title = "合并「${source.name}」到…",
        subtitle = "历史流水会改至目标分类，源分类停用，流水与预算均保留。",
        items = candidates,
        emptyText = "没有可合并的同级分类",
        onSelect = { target ->
            scope.launch {
                vm.mergeCategory(source.id, target.id)
                onDismiss()
            }
        },
        onDismiss = onDismiss,
    ) { target ->
        val tone = categoryTone(target, tones)
        Box(Modifier.size(34.dp).clip(CircleShape).background(tone.bg), contentAlignment = Alignment.Center) {
            CategoryGlyph(target.iconKey, tone.fg, Modifier.size(16.dp), strokeWidthDp = 1.75f)
        }
        Spacer(Modifier.width(12.dp))
        Text(target.name, style = MochiType.body.copy(fontSize = 14.5.sp), color = tones.ink)
    }
}

private fun buildParentSheetActions(
    parent: CategoryEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onAddChild: () -> Unit,
    onEdit: () -> Unit,
    onMove: (Int) -> Unit,
    onMerge: () -> Unit,
    onArchive: () -> Unit,
    onRestore: () -> Unit,
): List<ManageSheetAction> = if (parent.archived) {
    listOf(ManageSheetAction("恢复使用", "replay", onClick = onRestore))
} else {
    listOf(
        ManageSheetAction("新增二级分类", "plus", onClick = onAddChild),
        ManageSheetAction("编辑名称与图标", "pen", onClick = onEdit),
        ManageSheetAction("上移一级", "arrow-up", enabled = canMoveUp) { onMove(-1) },
        ManageSheetAction("下移一级", "arrow-down", enabled = canMoveDown) { onMove(1) },
        ManageSheetAction("合并到其他分类", "swap", onClick = onMerge),
        ManageSheetAction("停用该分类", "trash", danger = true, onClick = onArchive),
    )
}

private fun buildChildSheetActions(
    child: CategoryEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onMove: (Int) -> Unit,
    onMerge: () -> Unit,
    onArchive: () -> Unit,
    onRestore: () -> Unit,
): List<ManageSheetAction> = if (child.archived) {
    listOf(ManageSheetAction("恢复使用", "replay", onClick = onRestore))
} else {
    listOf(
        ManageSheetAction("编辑名称与图标", "pen", onClick = onEdit),
        ManageSheetAction("向前移动", "arrow-up", enabled = canMoveUp) { onMove(-1) },
        ManageSheetAction("向后移动", "arrow-down", enabled = canMoveDown) { onMove(1) },
        ManageSheetAction("合并到同级分类", "swap", onClick = onMerge),
        ManageSheetAction("停用子分类", "trash", danger = true, onClick = onArchive),
    )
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
        entryType == "income" -> "新增收入一级分类"
        else -> "新增支出一级分类"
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(previewTone.bg),
                    contentAlignment = Alignment.Center,
                ) {
                    CategoryGlyph(key = iconKey, tint = previewTone.fg, modifier = Modifier.size(24.dp), strokeWidthDp = 1.85f)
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
            CategoryIconPickerGrid(selectedKey = iconKey, accentBg = previewTone.bg, accentFg = previewTone.fg, onSelect = { iconKey = it })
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

private const val SUBCATS_PER_ROW = 4
