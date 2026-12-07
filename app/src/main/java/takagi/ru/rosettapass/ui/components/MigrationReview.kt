package takagi.ru.rosettapass.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import takagi.ru.rosettapass.codec.*
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*
import takagi.ru.rosettapass.ui.icons.rounded.ExpandLess
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff

@OptIn(ExperimentalMaterial3Api::class)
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
                            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 2.dp) {
                        Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            ) {
                                footer()
                            }
                        }
                    }
                }
            },
            content = content
        )
    }
}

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
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
            ) {
                item(key = "intro") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            WorkbenchIconBox(icon = target.icon(), sizeDp = 38)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(target.displayName(zh), style = MaterialTheme.typography.titleSmall)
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
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LinearProgressIndicator(
                                    progress = { if (items.isNotEmpty()) progress.toFloat() / items.size else 0f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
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
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricTile(
                                    value = "$clean",
                                    label = if (zh) "无变化" else "Exact",
                                    modifier = Modifier.weight(1f),
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    valueColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                MetricTile(
                                    value = "$affected",
                                    label = if (zh) "有变化" else "Affected",
                                    modifier = Modifier.weight(1f),
                                    containerColor = if (affected > 0) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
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
                                shape = RoundedCornerShape(12.dp)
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
                        val hasLoss = row.failed || row.outputCount == 0 || row.fields.any { it.outcome == FieldOutcome.LOST }
                        val statusTint = when {
                            hasLoss -> MaterialTheme.colorScheme.error
                            row.affected -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            onClick = { expanded = !expanded },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = if (hasLoss) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f)) else null
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .animateContentSize()
                                    .padding(14.dp),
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
                                        modifier = Modifier.size(19.dp),
                                        tint = statusTint
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = row.title.ifEmpty { if (zh) "无标题" else "Untitled" },
                                            style = MaterialTheme.typography.titleSmall,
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
                                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ArrowDropDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (expanded && row.fields.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

    ReviewPage(
        title = if (zh) "重复与冲突" else "Duplicates and conflicts",
        subtitle = plan.bundle.sourceLabel,
        onDismiss = onDismiss,
        footer = {
            Button(
                onClick = onConfirm,
                enabled = allResolved,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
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
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = plan.bundle.sourceLabel,
                                    style = MaterialTheme.typography.titleSmall,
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
                            LinearProgressIndicator(
                                progress = {
                                    if (plan.conflicts.isNotEmpty()) resolvedCount.toFloat() / plan.conflicts.size else 1f
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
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
                                    shape = RoundedCornerShape(12.dp)
                                )
                                FilledTonalButton(
                                    onClick = { onChooseAll(MergeChoice.SKIP) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(if (zh) "全部跳过" else "Skip all", style = MaterialTheme.typography.labelMedium)
                                }
                                FilledTonalButton(
                                    onClick = { onChooseAll(MergeChoice.KEEP_BOTH) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(if (zh) "全部保留两条" else "Keep all copies", style = MaterialTheme.typography.labelMedium)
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

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (chosen != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = conflict.incoming.title.ifBlank { if (zh) "无标题" else "Untitled" },
                                    style = MaterialTheme.typography.titleMedium,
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
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                                ) {
                                    Row(
                                        Modifier.padding(10.dp),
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

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MergeChoice.entries.forEach { choice ->
                                    FilterChip(
                                        selected = chosen == choice,
                                        onClick = { onChoose(conflict.incomingIndex, choice) },
                                        enabled = choice !in setOf(MergeChoice.REPLACE, MergeChoice.MERGE) || conflict.canReplace,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("merge_${conflict.incomingIndex}_${choice.name}"),
                                        label = {
                                            Text(
                                                when (choice) {
                                                    MergeChoice.SKIP -> if (zh) "跳过新记录" else "Skip incoming"
                                                    MergeChoice.KEEP_BOTH -> if (zh) "保留两条" else "Keep both"
                                                    MergeChoice.REPLACE -> if (zh) "用新记录替换" else "Replace existing"
                                                    MergeChoice.MERGE -> if (zh) "选择字段合并" else "Merge fields"
                                                }
                                            )
                                        }
                                    )
                                }
                            }

                            if (chosen == MergeChoice.MERGE) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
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
                                                    .clip(RoundedCornerShape(10.dp))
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
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    if (details) Icons.Rounded.ExpandLess else Icons.Rounded.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (zh) "查看新旧记录" else "Compare records")
                            }

                            if (details) {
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
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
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
