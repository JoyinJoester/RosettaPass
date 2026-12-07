package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import takagi.ru.rosettapass.ui.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.model.VaultItem

@OptIn(ExperimentalMaterial3Api::class)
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
    val zh = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language.startsWith("zh")
    var editing by remember { mutableStateOf<VaultItem?>(null) }
    var tagging by remember { mutableStateOf(false) }
    var tags by remember { mutableStateOf("") }
    var grouping by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf("") }
    val canUndo by takagi.ru.rosettapass.state.StagingRepository.canUndo.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                item.folder.lowercase().contains(q) || item.tags.any { it.lowercase().contains(q) } ||
                item.urls.any { it.lowercase().contains(q) } ||
                (item.passkey?.rpId?.lowercase()?.contains(q) == true)
            typeOk && queryOk
        }
    }

    if(tagging) AlertDialog(onDismissRequest = { tagging = false }, title = { Text(if(zh) "添加标签" else "Add tags") },
        text = { OutlinedTextField(tags, { tags = it }, label = { Text(if(zh) "每行一个，保留现有标签" else "One per line; existing tags retained") }) },
        confirmButton = { TextButton(onClick = { takagi.ru.rosettapass.state.StagingRepository.tag(selectedIds, tags.lines().filter(String::isNotEmpty)); tagging = false }) { Text(if(zh) "应用" else "Apply") } },
        dismissButton = { TextButton(onClick = { tagging = false }) { Text(if(zh) "取消" else "Cancel") } })
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.action_inspect_items),
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = stringResource(R.string.selected_summary, selectedIds.size, items.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { if(filtered.size == items.size) onSelectAll() else takagi.ru.rosettapass.state.StagingRepository.setSelection(selectedIds + filtered.map { it.id }) }) { Text(if(zh) "选中筛选结果" else "Select visible") }
                    TextButton(onClick = { if(filtered.size == items.size) onDeselectAll() else takagi.ru.rosettapass.state.StagingRepository.setSelection(selectedIds - filtered.map { it.id }.toSet()) }) { Text(if(zh) "取消筛选结果" else "Clear visible") }
                }
                Row {
                    TextButton(onClick = { val visible = filtered.map { it.id }.toSet(); takagi.ru.rosettapass.state.StagingRepository.setSelection((selectedIds - visible) + (visible - selectedIds)) }) { Text(if(zh) "反选筛选结果" else "Invert visible") }
                    TextButton(onClick = { tagging = true }, enabled = selectedIds.isNotEmpty()) { Text(if(zh) "添加标签" else "Add tags") }
                }
                Row {
                    TextButton(onClick = { grouping = true }, enabled = selectedIds.isNotEmpty()) { Text(if(zh) "批量分组" else "Move selected") }
                    TextButton(onClick = { takagi.ru.rosettapass.state.StagingRepository.undo() }, enabled = canUndo) { Text(if(zh) "撤销上次修改" else "Undo last change") }
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(stringResource(R.string.search_items_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = activeTypeFilter == null,
                        onClick = { onTypeFilterChange(null) },
                        label = { Text("${stringResource(R.string.type_all)} (${items.size})") }
                    )
                }
                val filterChips = listOf(
                    ItemType.LOGIN to R.string.type_login,
                    ItemType.PASSKEY to R.string.type_passkey,
                    ItemType.TOTP to R.string.type_totp,
                    ItemType.NOTE to R.string.type_note,
                    ItemType.CARD to R.string.type_card,
                    ItemType.IDENTITY to R.string.type_identity, ItemType.ADDRESS to R.string.type_address,
                    ItemType.SSH_KEY to R.string.type_ssh, ItemType.WIFI to R.string.type_wifi, ItemType.LICENSE to R.string.type_license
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
                            label = { Text("${stringResource(labelRes)} ($count)") }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (filtered.isEmpty()) item {
                    Text(stringResource(R.string.no_items_found), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(filtered, key = { it.id }) { item ->
                    InspectableVaultRow(
                        item = item,
                        selected = item.id in selectedIds,
                        onToggle = { onToggleItem(item.id) }
                    )
                    TextButton(onClick = { editing = item }) { Text(if(zh) "编辑" else "Edit") }
                }
            }
        }
    }
    editing?.let { ItemEditor(it, takagi.ru.rosettapass.state.StagingRepository::edit, { editing = null }) }
    if(grouping) AlertDialog(onDismissRequest = { grouping = false }, title = { Text(if(zh) "批量分组" else "Move selected") },
        text = { OutlinedTextField(folder, { folder = it }, label = { Text(if(zh) "分组" else "Folder") }) },
        confirmButton = { TextButton(onClick = { takagi.ru.rosettapass.state.StagingRepository.group(selectedIds, folder); grouping = false }) { Text(if(zh) "应用" else "Apply") } },
        dismissButton = { TextButton(onClick = { grouping = false }) { Text(if(zh) "取消" else "Cancel") } })
}

@Composable
private fun InspectableVaultRow(
    item: VaultItem,
    selected: Boolean,
    onToggle: () -> Unit
) {
    var revealed by remember(item.id) { mutableStateOf(false) }

    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
        },
        tonalElevation = if (selected) 2.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = selected, onCheckedChange = { onToggle() })
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        item.type.icon(),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.folder.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = item.folder,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (item.password.isNotEmpty()) {
                        MiniTag(if (revealed) item.password else "••••••••", mono = true)
                    }
                    if (item.passkey != null) {
                        MiniTag("Passkey · ${algoLabel(item.passkey.algorithm)}")
                    }
                    if (item.totp != null) {
                        MiniTag(if (revealed) "OTP: ${item.totp.secret}" else "2FA · ${item.totp.otpType.name}")
                    }
                    if (item.card != null && item.card.number.isNotBlank()) {
                        val last4 = item.card.number.takeLast(4)
                        MiniTag(if (revealed) item.card.number else "•••• $last4", mono = true)
                    }
                }
            }

            if (item.password.isNotEmpty() || item.totp != null || item.card != null) {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(if (revealed) R.string.hide_secret else R.string.reveal_secret),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniTag(text: String, mono: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif
            ),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
