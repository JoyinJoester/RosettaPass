package takagi.ru.rosettapass.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.state.VaultToolsEngine
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ItemInspectorSheet(
    items: List<VaultItem>,
    selectedIds: Set<String>,
    activeTypeFilter: ItemType?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onTypeFilterChange: (ItemType?) -> Unit,
    onToggleItem: (String) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var editing by remember { mutableStateOf<VaultItem?>(null) }
    var tagging by remember { mutableStateOf(false) }
    var tags by remember { mutableStateOf("") }
    var grouping by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf("") }
    var moreMenu by remember { mutableStateOf(false) }
    val canUndo by StagingRepository.canUndo.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val existingFolders = remember(items) {
        items.mapNotNull { it.folder.trim().takeIf(String::isNotEmpty) }.distinct().sorted()
    }

    val typeCounts = remember(items) {
        val candidates = listOf(
            ItemType.LOGIN to R.string.type_login,
            ItemType.PASSKEY to R.string.type_passkey,
            ItemType.TOTP to R.string.type_totp,
            ItemType.NOTE to R.string.type_note,
            ItemType.CARD to R.string.type_card,
            ItemType.IDENTITY to R.string.type_identity,
            ItemType.ADDRESS to R.string.type_address,
            ItemType.SSH_KEY to R.string.type_ssh,
            ItemType.WIFI to R.string.type_wifi,
            ItemType.LICENSE to R.string.type_license
        )
        candidates.mapNotNull { (type, labelRes) ->
            val count = when (type) {
                ItemType.PASSKEY -> items.count { it.type == ItemType.PASSKEY || it.passkey != null }
                ItemType.TOTP -> items.count { it.type == ItemType.TOTP || it.totp != null }
                else -> items.count { it.type == type }
            }
            if (count > 0) Triple(type, labelRes, count) else null
        }
    }

    val filtered = remember(items, activeTypeFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        items.filter { item ->
            val typeOk = when (activeTypeFilter) {
                null -> true
                ItemType.PASSKEY -> item.type == ItemType.PASSKEY || item.passkey != null
                ItemType.TOTP -> item.type == ItemType.TOTP || item.totp != null
                else -> item.type == activeTypeFilter
            }
            val queryOk = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.username.lowercase().contains(q) ||
                item.folder.lowercase().contains(q) ||
                item.tags.any { it.lowercase().contains(q) } ||
                item.urls.any { it.lowercase().contains(q) } ||
                (item.passkey?.rpId?.lowercase()?.contains(q) == true)
            typeOk && queryOk
        }
    }

    val visibleIds = remember(filtered) { filtered.map { it.id }.toSet() }
    val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        contentWindowInsets = { WindowInsets.safeDrawing }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            // Compact Header: title + count + optional Undo icon (only shown after edits)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = stringResource(R.string.action_inspect_items),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.selected_summary, selectedIds.size, items.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(visible = canUndo) {
                    IconButton(
                        onClick = { StagingRepository.undo() },
                        shapes = IconButtonDefaults.shapes()
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = if (zh) "撤销上次修改" else "Undo last change",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Clean single-line search bar
            ExpressiveSearchBar(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = if (zh) "搜索标题、账号或网址" else "Search title, account, or URL"
            )

            // Only show type filter chips when there are 2+ distinct types (no redundant filter wall!)
            if (typeCounts.size > 1 || activeTypeFilter != null) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = activeTypeFilter == null,
                            onClick = { onTypeFilterChange(null) },
                            label = { Text("${stringResource(R.string.type_all)} (${items.size})") },
                            shape = CircleShape
                        )
                    }
                    items(typeCounts, key = { it.first.name }) { (type, labelRes, count) ->
                        FilterChip(
                            selected = activeTypeFilter == type,
                            onClick = { onTypeFilterChange(if (activeTypeFilter == type) null else type) },
                            leadingIcon = { Icon(type.icon(), contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("${stringResource(labelRes)} ($count)") },
                            shape = CircleShape
                        )
                    }
                }
            }

            // Single ultra-clean action bar: Select/Clear visible + overflow menu for Invert / Tag / Folder
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TextButton(
                        onClick = {
                            if (allVisibleSelected) {
                                if (filtered.size == items.size) onDeselectAll()
                                else StagingRepository.setSelection(selectedIds - visibleIds)
                            } else {
                                if (filtered.size == items.size) onSelectAll()
                                else StagingRepository.setSelection(selectedIds + visibleIds)
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (allVisibleSelected) {
                                if (zh) "取消筛选结果" else "Clear visible"
                            } else {
                                if (zh) "选中筛选结果" else "Select visible"
                            },
                            style = MaterialTheme.typography.labelLargeEmphasized
                        )
                    }
                    if (!allVisibleSelected && selectedIds.any { it in visibleIds }) {
                        TextButton(
                            onClick = {
                                if (filtered.size == items.size) onDeselectAll()
                                else StagingRepository.setSelection(selectedIds - visibleIds)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (zh) "取消筛选结果" else "Clear visible",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { moreMenu = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = if (zh) "更多批量操作" else "More batch actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (zh) "反选筛选结果" else "Invert visible") },
                            onClick = {
                                moreMenu = false
                                StagingRepository.setSelection((selectedIds - visibleIds) + (visibleIds - selectedIds))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (zh) "添加标签" else "Add tags") },
                            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { moreMenu = false; tagging = true }
                        )
                        DropdownMenuItem(
                            text = { Text(if (zh) "批量分组" else "Move selected") },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp)) },
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { moreMenu = false; grouping = true }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(Modifier.height(6.dp))

            // High-clarity scannable list (6-7 items visible per screen!)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.no_items_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
                items(filtered, key = { it.id }) { item ->
                    InspectableVaultRow(
                        item = item,
                        selected = item.id in selectedIds,
                        zh = zh,
                        onToggle = { onToggleItem(item.id) },
                        onEdit = { editing = item }
                    )
                }
            }
        }
    }

    editing?.let {
        ItemEditor(it, StagingRepository::edit, { editing = null })
    }

    if (tagging) {
        AlertDialog(
            onDismissRequest = { tagging = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (zh) "添加标签" else "Add tags") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (zh) "将应用到已选的 ${selectedIds.size} 条记录，保留现有标签。"
                        else "Applies to ${selectedIds.size} selected records. Existing tags are kept.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        label = { Text(if (zh) "每行一个，保留现有标签" else "One per line; existing tags retained") },
                        minLines = 2,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        StagingRepository.tag(selectedIds, tags.lines().filter(String::isNotEmpty))
                        tags = ""
                        tagging = false
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(if (zh) "应用" else "Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { tagging = false }) { Text(if (zh) "取消" else "Cancel") }
            }
        )
    }

    if (grouping) {
        AlertDialog(
            onDismissRequest = { grouping = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text(if (zh) "批量分组" else "Move selected") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (zh) "移动已选的 ${selectedIds.size} 条记录到指定分组（留空表示移除分组）。"
                        else "Move ${selectedIds.size} selected records to a folder (leave empty to clear).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        label = { Text(if (zh) "分组" else "Folder") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (existingFolders.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            existingFolders.take(8).forEach { name ->
                                SuggestionChip(
                                    onClick = { folder = name },
                                    shape = CircleShape,
                                    label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        StagingRepository.group(selectedIds, folder)
                        grouping = false
                    },
                    shapes = ButtonDefaults.shapes()
                ) {
                    Text(if (zh) "应用" else "Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { grouping = false }) { Text(if (zh) "取消" else "Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InspectableVaultRow(
    item: VaultItem,
    selected: Boolean,
    zh: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit
) {
    val corner by animateDpAsState(
        targetValue = if (selected) 20.dp else 14.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "itemSelectCorner"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "itemSelectBg"
    )

    val host = remember(item.urls, item.passkey) {
        item.passkey?.rpId ?: item.urls.firstOrNull()?.let(VaultToolsEngine::normalizeHost).orEmpty()
    }
    val subline = remember(item.username, host, item.folder) {
        buildList {
            if (item.username.isNotBlank()) add(item.username)
            if (host.isNotBlank() && !host.equals(item.title.trim(), ignoreCase = true)) add(host)
            if (item.folder.isNotBlank()) add(item.folder)
        }.joinToString(" · ")
    }
    val extras = remember(item.passkey, item.totp, item.attachments) {
        buildList {
            if (item.passkey != null) add("Passkey")
            if (item.totp != null) add("2FA")
            if (item.attachments.isNotEmpty()) add(if (zh) "附件${item.attachments.size}" else "${item.attachments.size}F")
        }.joinToString(" · ")
    }

    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(corner),
        color = bg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() }
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = item.title.ifBlank { host.ifBlank { if (zh) "无标题" else "Untitled" } },
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.favorite) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (extras.isNotEmpty()) {
                        Text(
                            text = extras,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }
                if (subline.isNotBlank()) {
                    Text(
                        text = subline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onEdit,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = if (zh) "编辑" else "Edit",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
