package takagi.ru.rosettapass.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.state.ImportQueueFile
import takagi.ru.rosettapass.state.QueueStatus
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.icons.rounded.*

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
fun ToolIcon(icon: ImageVector, modifier: Modifier = Modifier, prominent: Boolean = false) {
    WorkbenchIconBox(
        icon = icon,
        modifier = modifier,
        containerColor = if (prominent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (prominent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        shape = RoundedCornerShape(13.dp),
        sizeDp = 42
    )
}

/** One whole row is a touch target; subtitles wrap at large font sizes. */
@Composable
fun ToolRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    badge: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = if (prominent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .semantics { role = Role.Button }
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ToolIcon(icon, prominent = prominent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!badge.isNullOrBlank()) {
                        MetaPill(
                            text = badge,
                            mono = true,
                            containerColor = if (prominent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun ImportPanel(
    isBusy: Boolean,
    isZh: Boolean,
    selectedOverride: FormatId?,
    onSelectOverride: (FormatId?) -> Unit,
    onImportCxf: () -> Unit,
    onPickFile: () -> Unit,
    includeCxfRow: Boolean = false
) {
    var showFormats by rememberSaveable { mutableStateOf(false) }
    val rowCount = if (includeCxfRow) 3 else 2
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ToolRow(
            title = stringResource(R.string.action_pick_file),
            subtitle = stringResource(R.string.action_pick_file_sub),
            icon = Icons.Rounded.FolderOpen,
            onClick = onPickFile,
            enabled = !isBusy,
            prominent = true,
            shape = groupedItemShape(0, rowCount)
        )
        if (includeCxfRow) {
            ToolRow(
                title = stringResource(R.string.action_cxf_import),
                subtitle = stringResource(R.string.action_cxf_import_sub),
                icon = Icons.Rounded.SwapHoriz,
                onClick = onImportCxf,
                enabled = !isBusy,
                shape = groupedItemShape(1, rowCount)
            )
        }
        Surface(
            onClick = { showFormats = true },
            enabled = !isBusy,
            shape = groupedItemShape(rowCount - 1, rowCount),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.import_format),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                MetaPill(
                    text = selectedOverride?.shortBadge ?: stringResource(R.string.auto_detect_format),
                    mono = selectedOverride != null,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Icon(
                    Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (showFormats) {
        FormatPickerSheet(
            selected = selectedOverride,
            isZh = isZh,
            importing = true,
            onSelect = { onSelectOverride(it); showFormats = false },
            onDismiss = { showFormats = false }
        )
    }
}

@Composable
fun ImportQueueCard(
    queue: List<ImportQueueFile>,
    queuePaused: Boolean,
    isBusy: Boolean,
    isZh: Boolean,
    onRetryQueued: (String) -> Unit,
    onResumeQueue: () -> Unit
) {
    val doneCount = queue.count { it.status == QueueStatus.DONE }
    val failedCount = queue.count { it.status == QueueStatus.FAILED }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (failedCount > 0) MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Layers,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (isZh) "文件队列" else "File queue",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                MetaPill(
                    text = "$doneCount/${queue.size}",
                    mono = true,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                queue.forEach { file ->
                    val statusLabel = when (file.status) {
                        QueueStatus.WAITING -> if (isZh) "等待" else "Waiting"
                        QueueStatus.ACTIVE -> if (isZh) "处理中" else "Processing"
                        QueueStatus.DONE -> if (isZh) "完成" else "Done"
                        QueueStatus.FAILED -> if (isZh) "失败" else "Failed"
                        QueueStatus.SKIPPED -> if (isZh) "已跳过" else "Skipped"
                    }
                    val statusContainer = when (file.status) {
                        QueueStatus.DONE -> MaterialTheme.colorScheme.secondaryContainer
                        QueueStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
                        QueueStatus.ACTIVE -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                    val statusContent = when (file.status) {
                        QueueStatus.DONE -> MaterialTheme.colorScheme.onSecondaryContainer
                        QueueStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
                        QueueStatus.ACTIVE -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = file.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                MetaPill(
                                    text = statusLabel,
                                    containerColor = statusContainer,
                                    contentColor = statusContent
                                )
                                if (file.status == QueueStatus.FAILED) {
                                    TextButton(
                                        onClick = { onRetryQueued(file.id) },
                                        enabled = !isBusy,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text(if (isZh) "重试" else "Retry")
                                    }
                                }
                            }
                            if (!file.error.isNullOrBlank() && file.status == QueueStatus.FAILED) {
                                Text(
                                    text = file.error,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
            if (queuePaused) {
                FilledTonalButton(
                    onClick = onResumeQueue,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(if (isZh) "继续队列" else "Resume queue")
                }
            }
        }
    }
}

@Composable
fun LoadedSourceCard(
    sources: List<StagingRepository.SourceMeta>,
    isBusy: Boolean,
    isZh: Boolean,
    onAppendCxf: () -> Unit,
    onAppendFile: () -> Unit,
    onWipeAll: () -> Unit,
    onAppendQr: (() -> Unit)? = null,
    onAppendCsv: (() -> Unit)? = null
) {
    var showAdd by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            sources.forEachIndexed { index, src ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
                val count = src.accounting
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        WorkbenchIconBox(icon = src.format.icon(), sizeDp = 40)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = src.label,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = src.format.displayName(isZh),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${src.count}",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (count.complete) {
                            MetaPill(
                                text = if (isZh) "来源 ${count.total}" else "Source ${count.total}",
                                mono = true
                            )
                            MetaPill(
                                text = if (isZh) "导入 ${count.imported}" else "Imported ${count.imported}",
                                mono = true,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (count.skipped > 0) {
                                MetaPill(
                                    text = if (isZh) "跳过 ${count.skipped}" else "Skipped ${count.skipped}",
                                    mono = true,
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            if (count.downgraded > 0) {
                                MetaPill(
                                    text = if (isZh) "降级 ${count.downgraded}" else "Partial ${count.downgraded}",
                                    mono = true,
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        } else {
                            MetaPill(
                                text = if (isZh) "已导入 ${count.imported} · 核算不完整" else "Imported ${count.imported} · Incomplete count",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                icon = Icons.Rounded.Info
                            )
                        }
                        if (count.attachments > 0) {
                            MetaPill(
                                text = if (isZh) "附件 ${count.attachments}" else "Attachments ${count.attachments}",
                                mono = true
                            )
                        }
                        if (count.history > 0) {
                            MetaPill(
                                text = if (isZh) "历史 ${count.history}" else "History ${count.history}",
                                mono = true
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    FilledTonalButton(
                        onClick = { showAdd = true },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_append_source))
                    }
                    DropdownMenu(expanded = showAdd, onDismissRequest = { showAdd = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_pick_file)) },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(20.dp)) },
                            onClick = { showAdd = false; onAppendFile() }
                        )
                        if (onAppendQr != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.qr_import)) },
                                leadingIcon = { Icon(Icons.Rounded.QrCode2, null, Modifier.size(20.dp)) },
                                onClick = { showAdd = false; onAppendQr() }
                            )
                        }
                        if (onAppendCsv != null) {
                            DropdownMenuItem(
                                text = { Text(if (isZh) "自定义 CSV 映射导入" else "Import with CSV mapping") },
                                leadingIcon = { Icon(Icons.Rounded.TableChart, null, Modifier.size(20.dp)) },
                                onClick = { showAdd = false; onAppendCsv() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_cxf_import)) },
                            leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(20.dp)) },
                            onClick = { showAdd = false; onAppendCxf() }
                        )
                    }
                }

                TextButton(
                    onClick = onWipeAll,
                    enabled = !isBusy,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(
                        Icons.Rounded.DeleteSweep,
                        contentDescription = stringResource(R.string.action_clear_staging),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_clear_staging))
                }
            }
        }
    }
}

@Composable
fun InspectSummaryCard(
    staging: StagingRepository.StagingState,
    onOpenInspector: () -> Unit
) {
    val total = staging.items.size
    val selected = staging.selectedIds.size
    val progress = if (total > 0) selected.toFloat() / total.toFloat() else 0f

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            onClick = onOpenInspector,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { role = Role.Button }
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ToolIcon(Icons.Rounded.Checklist)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = stringResource(R.string.action_inspect_items),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.selected_summary, selected, total),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ItemType.entries.forEach { type ->
                        val count = staging.items.count {
                            it.type == type ||
                                (type == ItemType.PASSKEY && it.passkey != null) ||
                                (type == ItemType.TOTP && it.totp != null)
                        }
                        if (count > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        type.icon(),
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(type.labelRes()),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (staging.importWarnings.isNotEmpty()) {
            NoticePanel(stringResource(R.string.import_notes), staging.importWarnings)
        }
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
fun TargetSelectorSection(
    selectedTarget: FormatId,
    isZh: Boolean,
    onSelectTarget: (FormatId) -> Unit,
    enabled: Boolean = true
) {
    var showFormats by rememberSaveable { mutableStateOf(false) }
    val badges = buildList {
        add(".${selectedTarget.defaultExtension}")
        if (selectedTarget.requiresPasswordOnExport) add(if (isZh) "加密" else "Encrypted")
    }.joinToString(" · ")
    ToolRow(
        title = selectedTarget.displayName(isZh),
        subtitle = stringResource(R.string.change_output_format),
        icon = selectedTarget.icon(),
        onClick = { showFormats = true },
        enabled = enabled,
        prominent = true,
        badge = badges,
        trailing = {
            Icon(
                Icons.Rounded.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    )
    if (showFormats) {
        FormatPickerSheet(
            selected = selectedTarget,
            isZh = isZh,
            importing = false,
            onSelect = { it?.let(onSelectTarget); showFormats = false },
            onDismiss = { showFormats = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatPickerSheet(
    selected: FormatId?,
    isZh: Boolean,
    importing: Boolean,
    onSelect: (FormatId?) -> Unit,
    onDismiss: () -> Unit,
    allowedFormats: Set<FormatId>? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    var activeGroup by rememberSaveable { mutableStateOf<FormatGroup?>(null) }

    val allEligible = remember(importing, allowedFormats) {
        FormatId.entries.filter {
            (allowedFormats == null || it in allowedFormats) &&
                (if (importing) it.canImport && it != FormatId.CXF_SYSTEM else it.canExport)
        }
    }
    val availableGroups = remember(allEligible) {
        FormatGroup.entries.filter { g -> allEligible.any { it.group() == g } }
    }
    val filtered = remember(allEligible, query, activeGroup) {
        allEligible.filter {
            it.matches(query) && (activeGroup == null || query.isNotBlank() || it.group() == activeGroup)
        }
    }
    val grouped = remember(filtered) {
        FormatGroup.entries.mapNotNull { group ->
            val list = filtered.filter { it.group() == group }
            if (list.isEmpty()) null else group to list
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets.safeDrawing }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = stringResource(if (importing) R.string.choose_import_format else R.string.choose_output_format),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            FormatSearchField(query, { query = it })
            if (availableGroups.size > 1 && query.isBlank()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = activeGroup == null,
                            onClick = { activeGroup = null },
                            label = { Text(stringResource(R.string.type_all)) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    items(availableGroups) { group ->
                        FilterChip(
                            selected = activeGroup == group,
                            onClick = { activeGroup = if (activeGroup == group) null else group },
                            leadingIcon = { Icon(group.icon(), null, Modifier.size(16.dp)) },
                            label = { Text(group.title(isZh)) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (importing && query.isBlank() && activeGroup == null && allowedFormats == null) {
                    item(key = "auto_detect") {
                        CompactFormatPickRow(
                            title = stringResource(R.string.auto_detect_format),
                            subtitle = stringResource(R.string.auto_detect_hint),
                            icon = Icons.Rounded.Search,
                            badge = null,
                            encrypted = false,
                            selected = selected == null,
                            shape = RoundedCornerShape(20.dp),
                            onClick = { onSelect(null) }
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.no_formats_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp, horizontal = 8.dp)
                        )
                    }
                } else {
                    grouped.forEach { (group, groupFormats) ->
                        if (availableGroups.size > 1) {
                            item(key = "header_${group.name}") {
                                Text(
                                    text = group.title(isZh),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 6.dp)
                                )
                            }
                        }
                        itemsIndexed(groupFormats, key = { _, format -> format.name }) { index, format ->
                            CompactFormatPickRow(
                                title = format.displayName(isZh),
                                subtitle = format.notes(isZh),
                                icon = format.icon(),
                                badge = ".${format.defaultExtension}",
                                encrypted = format.requiresPasswordOnExport,
                                selected = selected == format,
                                shape = groupedItemShape(index, groupFormats.size),
                                onClick = { onSelect(format) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactFormatPickRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String?,
    encrypted: Boolean,
    selected: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Button }
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WorkbenchIconBox(
                icon = icon,
                sizeDp = 38,
                containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (encrypted) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                        )
                    }
                    if (!badge.isNullOrBlank()) {
                        MetaPill(
                            text = badge,
                            mono = true,
                            containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

fun FormatId.matches(query: String): Boolean = query.trim().let {
    it.isEmpty() || listOf(displayNameEn, displayNameZh, shortBadge, defaultExtension, notesEn, notesZh).any { value ->
        value.contains(it, ignoreCase = true)
    }
}

@Composable
fun FormatSearchField(value: String, onValueChange: (String) -> Unit) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search_formats)) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear_search))
                }
            }
        },
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    )
}

@Composable
fun NoticePanel(title: String, messages: List<String>, initiallyExpanded: Boolean = false) {
    var expanded by rememberSaveable(messages) { mutableStateOf(initiallyExpanded) }
    Surface(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f))
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                MetaPill(
                    text = "${messages.size}",
                    mono = true,
                    containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.14f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    messages.forEach { msg ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}
