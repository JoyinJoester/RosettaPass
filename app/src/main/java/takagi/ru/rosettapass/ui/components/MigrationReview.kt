package takagi.ru.rosettapass.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.codec.ConversionAudit
import takagi.ru.rosettapass.codec.FieldOutcome
import takagi.ru.rosettapass.codec.ItemAudit
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.state.ImportMergePlan
import takagi.ru.rosettapass.state.MergeChoice
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReviewPage(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (zh) "返回" else "Back"
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (footer != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                        tonalElevation = 2.dp
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                        ) {
                            footer()
                        }
                    }
                }
            },
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConversionReview(items: List<VaultItem>, target: FormatId, onDismiss: () -> Unit) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var reports by remember(items, target) { mutableStateOf<List<ItemAudit>?>(null) }
    var progress by remember(items, target) { mutableIntStateOf(0) }
    var onlyAffected by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(items, target) {
        reports = withContext(Dispatchers.Default) {
            items.mapIndexed { index, item ->
                coroutineContext.ensureActive()
                val report = ConversionAudit.inspect(item, target)
                if (index % 25 == 0) withContext(Dispatchers.Main) { progress = index + 1 }
                report
            }
        }
    }

    ReviewPage(
        title = if (zh) "逐项转换检查" else "Conversion review",
        subtitle = target.displayName(zh),
        onDismiss = onDismiss
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
            ) {
                item(key = "intro") {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            ExpressiveShapeIcon(
                                icon = target.icon(),
                                restingShape = target.restingPolygon(),
                                activeShape = target.activePolygon(),
                                size = 44.dp
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(target.displayName(zh), style = MaterialTheme.typography.titleMediumEmphasized)
                                Text(
                                    text = if (zh) "核对已导入字段，不显示密码或密钥。回读一致表示本工具读回的值一致；目标应用恢复仍需单独验证。"
                                    else "Audits imported fields without exposing secrets. Matches verify this tool's round trip; confirm restoration in the destination app separately.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                val rows = reports
                if (rows == null) {
                    item(key = "loading") {
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                LinearWavyProgressIndicator(
                                    progress = { if (items.isNotEmpty()) progress.toFloat() / items.size else 0f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = if (zh) "正在检查 $progress / ${items.size}，返回可取消"
                                    else "Checking $progress / ${items.size}. Back cancels.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    val skipped = rows.count { !it.failed && it.outputCount == 0 }
                    val failed = rows.count { it.failed }
                    val affected = rows.count { it.affected }
                    val clean = rows.size - affected

                    item(key = "summary") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MetricTile(
                                    value = "$clean",
                                    label = if (zh) "无变化" else "Exact",
                                    modifier = Modifier.weight(1f),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    valueColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                MetricTile(
                                    value = "$affected",
                                    label = if (zh) "有变化" else "Affected",
                                    modifier = Modifier.weight(1f),
                                    containerColor = if (affected > 0) MaterialTheme.colorScheme.tertiaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    valueColor = if (affected > 0) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    labelColor = if (affected > 0) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                MetricTile(
                                    value = "${skipped + failed}",
                                    label = if (zh) "不可读" else "Unreadable",
                                    modifier = Modifier.weight(1f),
                                    containerColor = if (skipped + failed > 0) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    valueColor = if (skipped + failed > 0) MaterialTheme.colorScheme.onErrorContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    labelColor = if (skipped + failed > 0) MaterialTheme.colorScheme.onErrorContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Text(
                                text = if (zh) "${rows.size} 条来源记录 · $skipped 条无法回读 · $failed 条无法预演"
                                else "${rows.size} source records · $skipped unreadable · $failed unverified",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .testTag("audit_summary")
                            )

                            FormatSearchField(query, { query = it })

                            FilterChip(
                                selected = onlyAffected,
                                onClick = { onlyAffected = !onlyAffected },
                                label = { Text(if (zh) "仅显示变化与待核对项" else "Changes and unverified only") },
                                shape = CircleShape
                            )
                        }
                    }

                    val visible = rows.filter { (!onlyAffected || it.affected) && it.title.contains(query, ignoreCase = true) }
                    if (visible.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = if (zh) "没有符合条件的记录" else "No matching records",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }

                    items(visible, key = { it.id }) { row ->
                        var expanded by rememberSaveable(row.id) { mutableStateOf(false) }
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (expanded) 180f else 0f,
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                            label = "auditRowChevron"
                        )
                        val hasLoss = row.failed || row.outputCount == 0 || row.fields.any { it.outcome == FieldOutcome.LOST }
                        val statusTint = when {
                            hasLoss -> MaterialTheme.colorScheme.error
                            row.affected -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            onClick = { expanded = !expanded },
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = if (hasLoss) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f)) else null
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = when {
                                            hasLoss -> Icons.Rounded.Warning
                                            row.affected -> Icons.Rounded.Info
                                            else -> Icons.Rounded.CheckCircle
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = statusTint
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = row.title.ifEmpty { if (zh) "无标题" else "Untitled" },
                                            style = MaterialTheme.typography.titleSmallEmphasized,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = when {
                                                row.failed -> if (zh) "无法预演，请检查来源记录" else "Unable to preview this record"
                                                row.outputCount == 0 -> if (zh) "目标格式无法回读此记录" else "This record cannot be read back"
                                                else -> if (zh) "可回读 ${row.outputCount} 条 · 点击查看字段" else "${row.outputCount} readable record(s) · Tap for fields"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (hasLoss) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        Icons.Rounded.ArrowDropDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
                                    )
                                }

                                AnimatedVisibility(
                                    visible = expanded && row.fields.isNotEmpty(),
                                    enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                                    exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut()
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                        row.fields.forEach { field ->
                                            val label = when (field.outcome) {
                                                FieldOutcome.PRESERVED -> if (zh) "回读一致" else "Matches"
                                                FieldOutcome.CHANGED -> if (zh) "发生变化" else "Changed"
                                                FieldOutcome.LOST -> if (zh) "未回读" else "Not read back"
                                                FieldOutcome.MAPPED -> if (zh) "转为其他字段" else "Mapped to another field"
                                                FieldOutcome.REVIEW -> if (zh) "需核对" else "Needs review"
                                            }
                                            val pillBg = when (field.outcome) {
                                                FieldOutcome.LOST -> MaterialTheme.colorScheme.errorContainer
                                                FieldOutcome.CHANGED, FieldOutcome.REVIEW -> MaterialTheme.colorScheme.tertiaryContainer
                                                FieldOutcome.MAPPED -> MaterialTheme.colorScheme.secondaryContainer
                                                FieldOutcome.PRESERVED -> MaterialTheme.colorScheme.surfaceContainerHighest
                                            }
                                            val pillFg = when (field.outcome) {
                                                FieldOutcome.LOST -> MaterialTheme.colorScheme.onErrorContainer
                                                FieldOutcome.CHANGED, FieldOutcome.REVIEW -> MaterialTheme.colorScheme.onTertiaryContainer
                                                FieldOutcome.MAPPED -> MaterialTheme.colorScheme.onSecondaryContainer
                                                FieldOutcome.PRESERVED -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "${ConversionAudit.fieldName(field.key, zh)} · $label",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (field.outcome == FieldOutcome.LOST) MaterialTheme.colorScheme.error
                                                    else MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                MetaPill(
                                                    text = label,
                                                    containerColor = pillBg,
                                                    contentColor = pillFg
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ImportMergeReview(
    plan: ImportMergePlan,
    choices: Map<Int, MergeChoice>,
    onChoose: (Int, MergeChoice) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onChooseAll: (MergeChoice) -> Unit = { choice -> plan.conflicts.forEach { onChoose(it.incomingIndex, choice) } },
    fields: Map<Int, Set<String>> = emptyMap(),
    onField: (Int, String) -> Unit = { _, _ -> }
) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var unresolved by rememberSaveable { mutableStateOf(false) }
    val resolvedCount = plan.conflicts.count { it.incomingIndex in choices }
    val allResolved = resolvedCount == plan.conflicts.size
    val resolvedProgress by animateFloatAsState(
        targetValue = if (plan.conflicts.isNotEmpty()) resolvedCount.toFloat() / plan.conflicts.size else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "mergeProgress"
    )

    ReviewPage(
        title = if (zh) "重复与冲突" else "Duplicates and conflicts",
        subtitle = plan.bundle.sourceLabel,
        onDismiss = onDismiss,
        footer = {
            Button(
                onClick = onConfirm,
                enabled = allResolved,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("merge_confirm")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (zh) "确认导入（$resolvedCount/${plan.conflicts.size}）"
                    else "Confirm import ($resolvedCount/${plan.conflicts.size})"
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "header") {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = plan.bundle.sourceLabel,
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                MetaPill(
                                    text = "$resolvedCount/${plan.conflicts.size}",
                                    mono = true,
                                    containerColor = if (allResolved) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = if (allResolved) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            LinearWavyProgressIndicator(
                                progress = { resolvedProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = if (zh) "发现 ${plan.conflicts.size} 条重复或疑似相同账号。确认前暂存数据不会改变，返回取消本次导入。"
                                else "Found ${plan.conflicts.size} duplicate or matching records. Nothing changes until confirmation; back cancels this import.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = unresolved,
                                    onClick = { unresolved = !unresolved },
                                    label = { Text(if (zh) "仅看未处理" else "Unresolved only") },
                                    shape = CircleShape
                                )
                                FilledTonalButton(
                                    onClick = { onChooseAll(MergeChoice.SKIP) },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(if (zh) "全部跳过" else "Skip all", style = MaterialTheme.typography.labelMediumEmphasized)
                                }
                                FilledTonalButton(
                                    onClick = { onChooseAll(MergeChoice.KEEP_BOTH) },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(if (zh) "全部保留两条" else "Keep all copies", style = MaterialTheme.typography.labelMediumEmphasized)
                                }
                            }
                        }
                    }
                }

                items(
                    plan.conflicts.filter { !unresolved || it.incomingIndex !in choices },
                    key = { it.incomingIndex }
                ) { conflict ->
                    var details by rememberSaveable(conflict.incomingIndex) { mutableStateOf(false) }
                    val chosen = choices[conflict.incomingIndex]
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (details) 180f else 0f,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        label = "conflictChevron"
                    )

                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (chosen != null) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)) else null
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = conflict.incoming.title.ifBlank { if (zh) "无标题" else "Untitled" },
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                MetaPill(
                                    text = if (chosen != null) {
                                        if (zh) "已选择" else "Set"
                                    } else {
                                        if (zh) "待处理" else "Pending"
                                    },
                                    containerColor = if (chosen != null) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = if (chosen != null) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }

                            Text(
                                text = if (conflict.identical) {
                                    if (zh) "凭证内容相同" else "Same credential content"
                                } else {
                                    (if (zh) "不同字段：" else "Changed fields: ") +
                                        conflict.changedFields.joinToString { ConversionAudit.fieldName(it, zh) }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (!conflict.canReplace) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Row(
                                        Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.Info,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Text(
                                            text = if (zh) "匹配到多条记录，请跳过或保留两条，避免覆盖错误账号。"
                                            else "Multiple matches. Skip or keep both to avoid replacing the wrong record.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                            }

                            // Expressive morphing ToggleButtons for merge conflict choices
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MergeChoice.entries.forEach { choice ->
                                    ToggleButton(
                                        checked = chosen == choice,
                                        onCheckedChange = { onChoose(conflict.incomingIndex, choice) },
                                        enabled = choice !in setOf(MergeChoice.REPLACE, MergeChoice.MERGE) || conflict.canReplace,
                                        modifier = Modifier.testTag("merge_${conflict.incomingIndex}_${choice.name}")
                                    ) {
                                        Text(
                                            when (choice) {
                                                MergeChoice.SKIP -> if (zh) "跳过新记录" else "Skip incoming"
                                                MergeChoice.KEEP_BOTH -> if (zh) "保留两条" else "Keep both"
                                                MergeChoice.REPLACE -> if (zh) "用新记录替换" else "Replace existing"
                                                MergeChoice.MERGE -> if (zh) "选择字段合并" else "Merge fields"
                                            }
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(visible = chosen == MergeChoice.MERGE) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (zh) "勾选采用新值的字段；未勾选保持原值。"
                                            else "Select fields to take from incoming; unchecked fields keep the original value.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                        conflict.changedFields.forEach { key ->
                                            val checked = key in fields[conflict.incomingIndex].orEmpty()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .toggleable(
                                                        value = checked,
                                                        role = Role.Checkbox,
                                                        onValueChange = { onField(conflict.incomingIndex, key) }
                                                    )
                                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Checkbox(checked = checked, onCheckedChange = null)
                                                Text(
                                                    text = ConversionAudit.fieldName(key, zh),
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            TextButton(
                                onClick = { details = !details },
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = chevronRotation }
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (zh) "查看新旧记录" else "Compare records")
                            }

                            AnimatedVisibility(visible = details) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    conflict.existing.forEach {
                                        CredentialDetails(it, if (zh) "已有记录" else "Existing", zh)
                                    }
                                    CredentialDetails(conflict.incoming, if (zh) "新记录" else "Incoming", zh)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CredentialDetails(item: VaultItem, label: String, zh: Boolean) {
    var reveal by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetaPill(
                    text = label,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                TextButton(
                    onClick = { reveal = !reveal },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(
                        if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (zh) {
                            if (reveal) "隐藏敏感内容" else "显示敏感内容"
                        } else {
                            if (reveal) "Hide secrets" else "Reveal secrets"
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            DetailLine(if (zh) "标题" else "Title", item.title)
            if (item.username.isNotEmpty()) DetailLine(if (zh) "账号" else "Username", item.username)
            if (item.urls.isNotEmpty()) DetailLine(if (zh) "网址" else "URLs", item.urls.joinToString("\n"))
            if (item.password.isNotEmpty()) {
                DetailLine(
                    if (zh) "密码" else "Password",
                    if (reveal) item.password else "•••••••• (${item.password.length})",
                    mono = true
                )
            }
            if (item.folder.isNotEmpty()) DetailLine(if (zh) "文件夹" else "Folder", item.folder)
            if (item.notes.isNotEmpty()) {
                DetailLine(
                    if (zh) "备注" else "Notes",
                    if (reveal) item.notes else if (zh) "已隐藏" else "Hidden"
                )
            }
            item.totp?.let {
                DetailLine(
                    "OTP",
                    "${it.otpType} · ${it.algorithm} · ${it.digits} · ${it.period}s" +
                        if (reveal) "\n${it.secret}" else "",
                    mono = true
                )
            }
            item.customFields.forEach {
                DetailLine(it.name, if (reveal) it.value else "••••••••", mono = reveal)
            }
        }
    }
}

@Composable
private fun DetailLine(key: String, value: String, mono: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = key,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
