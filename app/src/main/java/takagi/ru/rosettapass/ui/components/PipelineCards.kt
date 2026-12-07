package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.icons.rounded.*

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 6.dp, top = 8.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun ToolIcon(icon: ImageVector, modifier: Modifier = Modifier, prominent: Boolean = false) {
    Surface(modifier.size(44.dp), shape = RoundedCornerShape(15.dp),
        color = if (prominent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (prominent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(23.dp)) }
    }
}

/** One whole row is a touch target; subtitles wrap at large font sizes. */
@Composable
fun ToolRow(
    title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, prominent: Boolean = false,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp), trailing: @Composable (() -> Unit)? = null
) {
    Surface(onClick = onClick, enabled = enabled, shape = shape,
        color = if (prominent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().semantics { role = Role.Button }) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ToolIcon(icon, prominent = prominent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (trailing != null) trailing() else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ImportPanel(isBusy: Boolean, isZh: Boolean, selectedOverride: FormatId?, onSelectOverride: (FormatId?) -> Unit,
    onImportCxf: () -> Unit, onPickFile: () -> Unit) {
    var showFormats by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ToolRow(stringResource(R.string.action_pick_file), stringResource(R.string.action_pick_file_sub),
            Icons.Rounded.FolderOpen, onPickFile, enabled = !isBusy, prominent = true,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 5.dp, bottomEnd = 5.dp))
        ToolRow(stringResource(R.string.action_cxf_import), stringResource(R.string.action_cxf_import_sub),
            Icons.Rounded.SwapHoriz, onImportCxf, enabled = !isBusy, shape = RoundedCornerShape(5.dp))
        Surface(onClick = { showFormats = true }, enabled = !isBusy,
            shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.import_format), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(selectedOverride?.shortBadge ?: stringResource(R.string.auto_detect_format),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Rounded.ArrowDropDown, null)
            }
        }
    }
    if (showFormats) FormatPickerSheet(selectedOverride, isZh, importing = true,
        onSelect = { onSelectOverride(it); showFormats = false }, onDismiss = { showFormats = false })
}

@Composable
fun LoadedSourceCard(sources: List<StagingRepository.SourceMeta>, isBusy: Boolean, isZh: Boolean,
    onAppendCxf: () -> Unit, onAppendFile: () -> Unit, onWipeAll: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            sources.forEach { src ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToolIcon(src.format.icon())
                    Column(Modifier.weight(1f)) {
                        Text(src.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(src.format.displayName(isZh), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val count = src.accounting
                        Text(if (count.complete) {
                            if (isZh) "来源 ${count.total} · 导入 ${count.imported} · 跳过 ${count.skipped} · 降级 ${count.downgraded}"
                            else "Source ${count.total} · Imported ${count.imported} · Skipped ${count.skipped} · Partial ${count.downgraded}"
                        } else if (isZh) "已导入 ${count.imported}；无法完整核算来源，请查看导入提示"
                            else "Imported ${count.imported}; source accounting is incomplete. Review import warnings.",
                            style = MaterialTheme.typography.bodySmall)
                        if (count.attachments > 0 || count.history > 0) Text(
                            if (isZh) "来源附件 ${count.attachments} · 历史 ${count.history}；保留情况见转换报告"
                            else "Source attachments ${count.attachments} · History ${count.history}; see migration report for retention",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Text("${src.count}", style = MaterialTheme.typography.titleMedium)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Box {
                    TextButton(onClick = { showAdd = true }, enabled = !isBusy) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_append_source))
                    }
                    DropdownMenu(expanded = showAdd, onDismissRequest = { showAdd = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_pick_file)) }, onClick = { showAdd = false; onAppendFile() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_cxf_import)) }, onClick = { showAdd = false; onAppendCxf() })
                    }
                }
                IconButton(onClick = onWipeAll, enabled = !isBusy) {
                    Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.action_clear_staging), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun InspectSummaryCard(staging: StagingRepository.StagingState, onOpenInspector: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ItemType.entries.forEach { type ->
                val count = staging.items.count { it.type == type || (type == ItemType.PASSKEY && it.passkey != null) || (type == ItemType.TOTP && it.totp != null) }
                if (count > 0) Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(type.icon(), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("${stringResource(type.labelRes())} $count", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        ToolRow(stringResource(R.string.action_inspect_items), stringResource(R.string.selected_summary, staging.selectedIds.size, staging.items.size),
            Icons.Rounded.Checklist, onOpenInspector)
        if (staging.importWarnings.isNotEmpty()) NoticePanel(stringResource(R.string.import_notes), staging.importWarnings)
    }
}

fun ItemType.labelRes(): Int = when (this) {
    ItemType.LOGIN -> R.string.type_login
    ItemType.PASSKEY -> R.string.type_passkey
    ItemType.TOTP -> R.string.type_totp
    ItemType.NOTE -> R.string.type_note
    ItemType.CARD -> R.string.type_card
    ItemType.IDENTITY -> R.string.type_identity
    ItemType.ADDRESS -> R.string.type_address
    ItemType.SSH_KEY -> R.string.type_ssh
    ItemType.WIFI -> R.string.type_wifi
    ItemType.LICENSE -> R.string.type_license
}

@Composable
fun TargetSelectorSection(selectedTarget: FormatId, isZh: Boolean, onSelectTarget: (FormatId) -> Unit, enabled: Boolean = true) {
    var showFormats by rememberSaveable { mutableStateOf(false) }
    ToolRow(selectedTarget.displayName(isZh), stringResource(R.string.change_output_format), selectedTarget.icon(),
        { showFormats = true }, enabled = enabled, prominent = true, trailing = { Icon(Icons.Rounded.ArrowDropDown, null) })
    if (showFormats) FormatPickerSheet(selectedTarget, isZh, importing = false,
        onSelect = { it?.let(onSelectTarget); showFormats = false }, onDismiss = { showFormats = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatPickerSheet(selected: FormatId?, isZh: Boolean, importing: Boolean, onSelect: (FormatId?) -> Unit, onDismiss: () -> Unit,
    allowedFormats: Set<FormatId>? = null) {
    var query by rememberSaveable { mutableStateOf("") }
    val formats = remember(query, importing, allowedFormats) {
        FormatId.entries.filter { (allowedFormats == null || it in allowedFormats) &&
            (if (importing) it.canImport && it != FormatId.CXF_SYSTEM else it.canExport) && it.matches(query) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface, contentWindowInsets = { WindowInsets.safeDrawing }) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f).padding(horizontal = 20.dp)) {
            Text(stringResource(if (importing) R.string.choose_import_format else R.string.choose_output_format),
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 16.dp))
            FormatSearchField(query, { query = it })
            Spacer(Modifier.height(16.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (importing && query.isEmpty()) item {
                    ToolRow(stringResource(R.string.auto_detect_format), stringResource(R.string.auto_detect_hint), Icons.Rounded.Search,
                        { onSelect(null) }, prominent = selected == null,
                        trailing = { if (selected == null) Icon(Icons.Rounded.Check, null) })
                }
                if (formats.isEmpty()) item { Text(stringResource(R.string.no_formats_found), Modifier.padding(20.dp)) }
                items(formats, key = { it.name }) { format ->
                    ToolRow(format.displayName(isZh), format.notes(isZh), format.icon(), { onSelect(format) },
                        prominent = selected == format, shape = RoundedCornerShape(16.dp),
                        trailing = { if (selected == format) Icon(Icons.Rounded.Check, null) })
                }
            }
        }
    }
}

fun FormatId.matches(query: String): Boolean = query.trim().let {
    it.isEmpty() || listOf(displayNameEn, displayNameZh, shortBadge, defaultExtension, notesEn, notesZh).any { value -> value.contains(it, ignoreCase = true) }
}

@Composable
fun FormatSearchField(value: String, onValueChange: (String) -> Unit) {
    TextField(value, onValueChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(stringResource(R.string.search_formats)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onValueChange("") }) {
            Icon(Icons.Rounded.Close, stringResource(R.string.clear_search))
        } }, shape = RoundedCornerShape(18.dp),
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh))
}

@Composable
fun NoticePanel(title: String, messages: List<String>) {
    var expanded by rememberSaveable(messages) { mutableStateOf(false) }
    Surface(onClick = { expanded = !expanded }, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Text("$title · ${messages.size}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ArrowDropDown, null)
            }
            if (expanded) messages.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer) }
        }
    }
}
