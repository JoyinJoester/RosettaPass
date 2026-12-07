package takagi.ru.rosettapass.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff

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
    val canUndo by StagingRepository.canUndo.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val existingFolders = remember(items) {
        items.mapNotNull { it.folder.trim().takeIf(String::isNotEmpty) }.distinct().sorted()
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        contentWindowInsets = { WindowInsets.safeDrawing }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .imePadding()
                .padding(horizontal = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.action_inspect_items),
                        style = MaterialTheme.typography.headlineSmallEmphasized
                    )
                    Text(
                        text = stringResource(R.string.selected_summary, selectedIds.size, items.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = { StagingRepository.undo() },
                    enabled = canUndo,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (zh) "撤销上次修改" else "Undo last change",
                        style = MaterialTheme.typography.labelMediumEmphasized
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            ExpressiveSearchBar(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = stringResource(R.string.search_items_hint)
            )

            Spacer(Modifier.height(10.dp))

            // Type filter strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = activeTypeFilter == null,
                        onClick = { onTypeFilterChange(null) },
                        label = { Text("${stringResource(R.string.type_all)} (${items.size})") },
                        shape = CircleShape
                    )
                }
                val filterChips = listOf(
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
                items(filterChips) { (type, labelRes) ->
                    val count = when (type) {
                        ItemType.PASSKEY -> items.count { it.type == ItemType.PASSKEY || it.passkey != null }
                        ItemType.TOTP -> items.count { it.type == ItemType.TOTP || it.totp != null }
                        else -> items.count { it.type == type }
                    }
                    if (count > 0) {
                        FilterChip(
                            selected = activeTypeFilter == type,
                            onClick = { onTypeFilterChange(if (activeTypeFilter == type) null else type) },
                            leadingIcon = { Icon(type.icon(), contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("${stringResource(labelRes)} ($count)") },
                            shape = CircleShape
                        )
                    }
                }
            }

            // Batch actions strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                item {
                    AssistChip(
                        onClick = {
                            if (filtered.size == items.size) onSelectAll()
                            else StagingRepository.setSelection(selectedIds + filtered.map { it.id })
                        },
                        label = { Text(if (zh) "选中筛选结果" else "Select visible") },
                        shape = CircleShape
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            if (filtered.size == items.size) onDeselectAll()
                            else StagingRepository.setSelection(selectedIds - filtered.map { it.id }.toSet())
                        },
                        label = { Text(if (zh) "取消筛选结果" else "Clear visible") },
                        shape = CircleShape
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            val visible = filtered.map { it.id }.toSet()
                            StagingRepository.setSelection((selectedIds - visible) + (visible - selectedIds))
                        },
                        label = { Text(if (zh) "反选筛选结果" else "Invert visible") },
                        shape = CircleShape
                    )
                }
                item {
                    AssistChip(
                        onClick = { tagging = true },
                        enabled = selectedIds.isNotEmpty(),
                        leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)) },
                        label = { Text(if (zh) "添加标签" else "Add tags") },
                        shape = CircleShape
                    )
                }
                item {
                    AssistChip(
                        onClick = { grouping = true },
                        enabled = selectedIds.isNotEmpty(),
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(16.dp)) },
                        label = { Text(if (zh) "批量分组" else "Move selected") },
                        shape = CircleShape
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Spacer(Modifier.height(10.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
            shape = RoundedCornerShape(32.dp),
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
            shape = RoundedCornerShape(32.dp),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun InspectableVaultRow(
    item: VaultItem,
    selected: Boolean,
    zh: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit
) {
    var revealed by remember(item.id) { mutableStateOf(false) }
    val hasSecret = item.password.isNotEmpty() || item.totp != null || (item.card != null && item.card.number.isNotBlank())

    // Expressive corner + color morph when item is selected/unselected
    val corner by animateDpAsState(
        targetValue = if (selected) 26.dp else 18.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "itemSelectCorner"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "itemSelectBg"
    )

    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(corner),
        color = bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggle() }
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExpressiveShapeIcon(
                            icon = item.type.icon(),
                            restingShape = item.type.restingPolygon(),
                            activeShape = MaterialShapes.Circle,
                            active = selected,
                            containerColor = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.primary,
                            size = 28.dp
                        )
                        Text(
                            text = item.title.ifBlank { if (zh) "无标题" else "Untitled" },
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.favorite) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }

                    val subline = buildString {
                        if (item.username.isNotBlank()) append(item.username)
                        val host = item.passkey?.rpId ?: item.urls.firstOrNull()
                        if (!host.isNullOrBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(host)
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

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (item.folder.isNotBlank()) {
                            MetaPill(
                                text = item.folder,
                                icon = Icons.Rounded.FolderOpen,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (item.password.isNotEmpty()) {
                            MiniTag(if (revealed) item.password else "••••••••", mono = true)
                        }
                        if (item.passkey != null) {
                            MiniTag("Passkey · ${algoLabel(item.passkey.algorithm)}", mono = true)
                        }
                        if (item.totp != null) {
                            MiniTag(
                                if (revealed) "OTP: ${item.totp.secret}" else "2FA · ${item.totp.otpType.name}",
                                mono = revealed
                            )
                        }
                        if (item.card != null && item.card.number.isNotBlank()) {
                            val last4 = item.card.number.takeLast(4)
                            MiniTag(if (revealed) item.card.number else "•••• $last4", mono = true)
                        }
                        item.tags.take(3).forEach { tag ->
                            MetaPill(
                                text = "#$tag",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (item.tags.size > 3) {
                            MetaPill(text = "+${item.tags.size - 3}", mono = true)
                        }
                        if (item.attachments.isNotEmpty()) {
                            MetaPill(
                                text = if (zh) "附件 ${item.attachments.size}" else "${item.attachments.size} file(s)",
                                mono = true,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        if (item.history.isNotEmpty()) {
                            MetaPill(
                                text = if (zh) "历史 ${item.history.size}" else "${item.history.size} rev",
                                mono = true
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 42.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasSecret) {
                    IconButton(
                        onClick = { revealed = !revealed },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(if (revealed) R.string.hide_secret else R.string.reveal_secret),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                FilledTonalButton(
                    onClick = onEdit,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 34.dp)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (zh) "编辑" else "Edit",
                        style = MaterialTheme.typography.labelMediumEmphasized
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniTag(text: String, mono: Boolean = false) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif
            ),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

private fun algoLabel(coseAlg: Int): String = when (coseAlg) {
    -7 -> "ES256"
    -257 -> "RS256"
    -37 -> "PS256"
    -8 -> "EdDSA"
    else -> "COSE($coseAlg)"
}
