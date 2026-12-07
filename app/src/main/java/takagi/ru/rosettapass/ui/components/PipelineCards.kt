package takagi.ru.rosettapass.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.graphics.shapes.RoundedPolygon
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.ItemType
import takagi.ru.rosettapass.state.ImportQueueFile
import takagi.ru.rosettapass.state.QueueStatus
import takagi.ru.rosettapass.state.StagingRepository
import takagi.ru.rosettapass.ui.icons.rounded.Checklist
import takagi.ru.rosettapass.ui.icons.rounded.DeleteSweep
import takagi.ru.rosettapass.ui.icons.rounded.FolderOpen
import takagi.ru.rosettapass.ui.icons.rounded.Layers
import takagi.ru.rosettapass.ui.icons.rounded.QrCode2
import takagi.ru.rosettapass.ui.icons.rounded.SwapHoriz
import takagi.ru.rosettapass.ui.icons.rounded.TableChart

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary
    )
}

/**
 * Tactile Material 3 Expressive segmented row with polygon icon morphing on press/highlight.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ToolRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    polygon: RoundedPolygon = MaterialShapes.Cookie4Sided,
    activePolygon: RoundedPolygon = MaterialShapes.Circle,
    index: Int = 0,
    count: Int = 1,
    badge: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val containerColor = if (prominent) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerLow
    val contentColor = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurface

    SegmentedListItem(
        onClick = onClick,
        enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = containerColor,
            contentColor = contentColor,
            supportingContentColor = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            else MaterialTheme.colorScheme.onSurfaceVariant
        ),
        modifier = modifier.fillMaxWidth(),
        leadingContent = {
            ExpressiveShapeIcon(
                icon = icon,
                restingShape = polygon,
                activeShape = activePolygon,
                active = prominent,
                containerColor = if (prominent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (prominent) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSecondaryContainer,
                size = 44.dp
            )
        },
        supportingContent = if (subtitle.isNotEmpty()) {
            { Text(text = subtitle, style = MaterialTheme.typography.bodySmall) }
        } else null,
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!badge.isNullOrBlank()) {
                    MetaPill(
                        text = badge,
                        mono = true,
                        containerColor = if (prominent) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.primary
                    )
                }
                if (trailing != null) {
                    trailing()
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = if (prominent) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized
            )
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (failedCount > 0) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)) else null
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(18.dp)
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExpressiveShapeIcon(
                    icon = Icons.Rounded.Layers,
                    restingShape = MaterialShapes.Cookie6Sided,
                    active = isBusy,
                    size = 38.dp
                )
                Text(
                    text = if (isZh) "文件队列" else "File queue",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$doneCount / ${queue.size}",
                    style = MaterialTheme.typography.labelLargeEmphasized.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                queue.forEachIndexed { idx, file ->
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
                        shape = groupedItemShape(idx, queue.size),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = file.label,
                                    style = MaterialTheme.typography.bodyMedium,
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
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isZh) "继续队列" else "Resume queue")
                }
            }
        }
    }
}

/**
 * Sculptural Material 3 Expressive Source -> Target Translation Bridge Card.
 * Unifies loaded sources and target format into a single expressive flow with a live morphing
 * connector node in between.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun TranslationBridgeCard(
    sources: List<StagingRepository.SourceMeta>,
    selectedTarget: FormatId,
    isDirty: Boolean,
    isBusy: Boolean,
    isZh: Boolean,
    onAppendCxf: () -> Unit,
    onAppendFile: () -> Unit,
    onWipeAll: () -> Unit,
    onSelectTarget: (FormatId) -> Unit,
    onAppendQr: (() -> Unit)? = null,
    onAppendCsv: (() -> Unit)? = null
) {
    var showAdd by remember { mutableStateOf(false) }
    var showTargetPicker by rememberSaveable { mutableStateOf(false) }
    var targetChangeCount by remember { mutableStateOf(0) }
    val bridgeRotation by animateFloatAsState(
        targetValue = targetChangeCount * 180f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "bridgeConnectorRotation"
    )

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        // SOURCE SURFACE (top half of the translation bridge)
        Surface(
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 12.dp, bottomEnd = 12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.step_source),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (isDirty) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (isZh) "未保存" else "Unsaved",
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                sources.forEachIndexed { index, src ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                    val count = src.accounting
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ExpressiveShapeIcon(
                                icon = src.format.icon(),
                                restingShape = src.format.restingPolygon(),
                                activeShape = src.format.activePolygon(),
                                active = false,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                size = 44.dp
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = src.label,
                                    style = MaterialTheme.typography.titleMediumEmphasized,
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
                            Text(
                                text = "${src.count}",
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        // Calm, readable inline accounting summary (no pill soup!)
                        val summaryParts = buildList {
                            if (count.complete) {
                                add(if (isZh) "来源 ${count.total}" else "Source ${count.total}")
                                add(if (isZh) "导入 ${count.imported}" else "Imported ${count.imported}")
                                if (count.skipped > 0) add(if (isZh) "跳过 ${count.skipped}" else "Skipped ${count.skipped}")
                                if (count.downgraded > 0) add(if (isZh) "降级 ${count.downgraded}" else "Partial ${count.downgraded}")
                            } else {
                                add(if (isZh) "已导入 ${count.imported} · 核算不完整" else "Imported ${count.imported} · Incomplete count")
                            }
                            if (count.attachments > 0) add(if (isZh) "附件 ${count.attachments}" else "Files ${count.attachments}")
                            if (count.history > 0) add(if (isZh) "历史 ${count.history}" else "History ${count.history}")
                        }.joinToString("  ·  ")

                        Text(
                            text = summaryParts,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                count.skipped > 0 -> MaterialTheme.colorScheme.error
                                !count.complete -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(start = 2.dp)
                        )
                    }
                }

                // Wrap-safe action row: never breaks "清空内存" into vertical lines at 1.5x font scale
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box {
                        FilledTonalButton(
                            onClick = { showAdd = true },
                            enabled = !isBusy,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_append_source),
                                maxLines = 1,
                                softWrap = false
                            )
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
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = stringResource(R.string.action_clear_staging),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_clear_staging),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // EXPRESSIVE BRIDGE CONNECTOR NODE (overlapping halo between Source and Target halves)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .zIndex(2f),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .requiredSize(46.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                MorphingShapeContainer(
                    restingShape = MaterialShapes.Cookie9Sided,
                    activeShape = MaterialShapes.SoftBurst,
                    active = targetChangeCount % 2 == 1,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    size = 38.dp,
                    activeRotationDegrees = 45f,
                    modifier = Modifier.graphicsLayer { rotationZ = bridgeRotation }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // TARGET DESTINATION SURFACE (bottom half of the translation bridge — press-morphing!)
        ExpressiveSurface(
            onClick = { showTargetPicker = true },
            enabled = !isBusy,
            restingRadius = 28.dp,
            pressedRadius = 16.dp,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            pressedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) { pressed ->
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.step_target),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selectedTarget.requiresPasswordOnExport) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = ".${selectedTarget.defaultExtension}",
                            style = MaterialTheme.typography.labelMediumEmphasized.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }

                val targetSlideSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
                val targetFadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                AnimatedContent(
                    targetState = selectedTarget,
                    transitionSpec = {
                        (slideInVertically(targetSlideSpec) { it / 3 } +
                            fadeIn(targetFadeSpec)) togetherWith
                            (slideOutVertically(targetSlideSpec) { -it / 3 } +
                                fadeOut(targetFadeSpec))
                    },
                    label = "targetFormatSwitch"
                ) { target ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ExpressiveShapeIcon(
                            icon = target.icon(),
                            restingShape = target.restingPolygon(),
                            activeShape = target.activePolygon(),
                            active = pressed,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            size = 46.dp
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = target.displayName(isZh),
                                style = MaterialTheme.typography.titleMediumEmphasized
                            )
                            Text(
                                text = target.notes(isZh),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = stringResource(R.string.change_output_format),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }

    if (showTargetPicker) {
        FormatPickerSheet(
            selected = selectedTarget,
            isZh = isZh,
            importing = false,
            onSelect = { picked ->
                picked?.let {
                    if (it != selectedTarget) targetChangeCount++
                    onSelectTarget(it)
                }
                showTargetPicker = false
            },
            onDismiss = { showTargetPicker = false }
        )
    }
}

/**
 * Expressive Selection & Vault Breakdown Card with M3 Expressive LinearWavyProgressIndicator.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun InspectSummaryCard(
    staging: StagingRepository.StagingState,
    onOpenInspector: () -> Unit
) {
    val total = staging.items.size
    val selected = staging.selectedIds.size
    val targetProgress = if (total > 0) selected.toFloat() / total.toFloat() else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "selectionProgress"
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExpressiveSurface(
            onClick = onOpenInspector,
            restingRadius = 28.dp,
            pressedRadius = 16.dp,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            pressedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) { pressed ->
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ExpressiveShapeIcon(
                        icon = Icons.Rounded.Checklist,
                        restingShape = MaterialShapes.Cookie6Sided,
                        activeShape = MaterialShapes.SoftBurst,
                        active = pressed,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        size = 44.dp
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.action_inspect_items),
                            style = MaterialTheme.typography.titleMediumEmphasized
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

                // True Material 3 Expressive Wavy Progress Indicator
                LinearWavyProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ItemType.entries.forEach { type ->
                        val count = staging.items.count {
                            it.type == type ||
                                (type == ItemType.PASSKEY && it.passkey != null) ||
                                (type == ItemType.TOTP && it.totp != null)
                        }
                        if (count > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        type.icon(),
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(type.labelRes()),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.labelMediumEmphasized,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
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
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(bottom = 14.dp)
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
                            shape = CircleShape
                        )
                    }
                    items(availableGroups) { group ->
                        FilterChip(
                            selected = activeGroup == group,
                            onClick = { activeGroup = if (activeGroup == group) null else group },
                            leadingIcon = { Icon(group.icon(), null, Modifier.size(16.dp)) },
                            label = { Text(group.title(isZh)) },
                            shape = CircleShape
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (importing && query.isBlank() && activeGroup == null && allowedFormats == null) {
                    item(key = "auto_detect") {
                        ExpressiveFormatPickRow(
                            title = stringResource(R.string.auto_detect_format),
                            subtitle = stringResource(R.string.auto_detect_hint),
                            icon = Icons.Rounded.Search,
                            polygon = MaterialShapes.Sunny,
                            activePolygon = MaterialShapes.SoftBurst,
                            badge = null,
                            encrypted = false,
                            selected = selected == null,
                            index = 0,
                            count = 1,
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
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp)
                                )
                            }
                        }
                        itemsIndexed(groupFormats, key = { _, format -> format.name }) { index, format ->
                            ExpressiveFormatPickRow(
                                title = format.displayName(isZh),
                                subtitle = format.notes(isZh),
                                icon = format.icon(),
                                polygon = format.restingPolygon(),
                                activePolygon = format.activePolygon(),
                                badge = ".${format.defaultExtension}",
                                encrypted = format.requiresPasswordOnExport,
                                selected = selected == format,
                                index = index,
                                count = groupFormats.size,
                                onClick = { onSelect(format) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveFormatPickRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    polygon: RoundedPolygon,
    activePolygon: RoundedPolygon,
    badge: String?,
    encrypted: Boolean,
    selected: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedSupportingContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
        ),
        leadingContent = {
            ExpressiveShapeIcon(
                icon = icon,
                restingShape = polygon,
                activeShape = activePolygon,
                active = selected,
                containerColor = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSecondaryContainer,
                size = 42.dp
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (encrypted) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.primary
                    )
                }
                if (!badge.isNullOrBlank()) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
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
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

fun FormatId.matches(query: String): Boolean = query.trim().let {
    it.isEmpty() || listOf(displayNameEn, displayNameZh, shortBadge, defaultExtension, notesEn, notesZh).any { value ->
        value.contains(it, ignoreCase = true)
    }
}

@Composable
fun FormatSearchField(value: String, onValueChange: (String) -> Unit) {
    ExpressiveSearchBar(
        value = value,
        onValueChange = onValueChange,
        placeholder = stringResource(R.string.search_formats)
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NoticePanel(title: String, messages: List<String>, initiallyExpanded: Boolean = false) {
    var expanded by rememberSaveable(messages) { mutableStateOf(initiallyExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "noticeChevron"
    )
    ExpressiveSurface(
        onClick = { expanded = !expanded },
        restingRadius = 24.dp,
        pressedRadius = 16.dp,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
        pressedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) { _ ->
        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MorphingShapeContainer(
                    restingShape = MaterialShapes.Cookie4Sided,
                    activeShape = MaterialShapes.Sunny,
                    active = expanded,
                    containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    size = 34.dp
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmallEmphasized
                )
                Text(
                    text = "${messages.size}",
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.14f))
                    messages.forEach { msg ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(text = "•", style = MaterialTheme.typography.bodySmall)
                            Text(text = msg, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
