package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import takagi.ru.rosettapass.codec.*
import takagi.ru.rosettapass.model.*
import takagi.ru.rosettapass.state.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewPage(title: String, onDismiss: () -> Unit, footer: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(Modifier.fillMaxSize(), topBar = {
            TopAppBar(title = { Text(title) }, navigationIcon = {
                TextButton(onClick = onDismiss) { Text(if (zh) "返回" else "Back") }
            })
        }, bottomBar = { Surface { Box(Modifier.navigationBarsPadding().padding(16.dp)) { footer() } } }, content = content)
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
    ReviewPage(if (zh) "逐项转换检查" else "Conversion review", onDismiss) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(target.displayName(zh), style = MaterialTheme.typography.titleLarge)
                Text(if (zh) "核对已导入字段，不显示密码或密钥。回读一致表示本工具读回的值一致；目标应用的恢复和登录能力仍需单独验证。Monica 记录关联需整库核对，来源附件等未导入内容请看导入提示。"
                    else "Review imported fields without displaying secrets. Matching values confirm this tool's round trip; restore and sign-in in the destination app need separate verification. Monica links need batch review; see import warnings for omitted source content such as attachments.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
            val rows = reports
            if (rows == null) item {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(if (zh) "正在检查 $progress / ${items.size}，返回可取消" else "Checking $progress / ${items.size}. Back cancels.")
            } else {
                item {
                    val skipped = rows.count { !it.failed && it.outputCount == 0 }
                    val failed = rows.count { it.failed }
                    Text(if (zh) "${rows.size} 条来源记录 · $skipped 条无法回读 · $failed 条无法预演"
                        else "${rows.size} source records · $skipped unreadable · $failed unverified",
                        modifier = Modifier.testTag("audit_summary"))
                    FormatSearchField(query, { query = it })
                    FilterChip(onlyAffected, { onlyAffected = !onlyAffected },
                        label = { Text(if (zh) "仅显示变化与待核对项" else "Changes and unverified only") })
                }
                val visible = rows.filter { (!onlyAffected || it.affected) && it.title.contains(query, ignoreCase = true) }
                if (visible.isEmpty()) item { Text(if (zh) "没有符合条件的记录" else "No matching records") }
                items(visible, key = { it.id }) { row ->
                    var expanded by rememberSaveable(row.id) { mutableStateOf(false) }
                    Surface(onClick = { expanded = !expanded }, shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(row.title.ifEmpty { if (zh) "无标题" else "Untitled" }, style = MaterialTheme.typography.titleMedium)
                            Text(when {
                                row.failed -> if (zh) "无法预演，请检查来源记录" else "Unable to preview this record"
                                row.outputCount == 0 -> if (zh) "目标格式无法回读此记录" else "This record cannot be read back"
                                else -> if (zh) "可回读 ${row.outputCount} 条 · 点击查看字段" else "${row.outputCount} readable record(s) · Tap for fields"
                            }, style = MaterialTheme.typography.bodySmall)
                            if (expanded) row.fields.forEach { field ->
                                val label = when (field.outcome) {
                                    FieldOutcome.PRESERVED -> if (zh) "回读一致" else "Matches"
                                    FieldOutcome.CHANGED -> if (zh) "发生变化" else "Changed"
                                    FieldOutcome.LOST -> if (zh) "未回读" else "Not read back"
                                    FieldOutcome.MAPPED -> if (zh) "转为其他字段" else "Mapped to another field"
                                    FieldOutcome.REVIEW -> if (zh) "需核对" else "Needs review"
                                }
                                Text("${ConversionAudit.fieldName(field.key, zh)} · $label",
                                    color = if (field.outcome == FieldOutcome.LOST) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImportMergeReview(plan: ImportMergePlan, choices: Map<Int, MergeChoice>, onChoose: (Int, MergeChoice) -> Unit,
    onConfirm: () -> Unit, onDismiss: () -> Unit,
    onChooseAll: (MergeChoice) -> Unit = { choice -> plan.conflicts.forEach { onChoose(it.incomingIndex, choice) } },
    fields: Map<Int, Set<String>> = emptyMap(), onField: (Int, String) -> Unit = { _, _ -> }) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var unresolved by rememberSaveable { mutableStateOf(false) }
    ReviewPage(if (zh) "重复与冲突" else "Duplicates and conflicts", onDismiss, footer = {
        Button(onClick = onConfirm, enabled = plan.conflicts.all { it.incomingIndex in choices },
            modifier = Modifier.fillMaxWidth().testTag("merge_confirm")) {
            Text(if (zh) "确认导入（${choices.size}/${plan.conflicts.size}）" else "Confirm import (${choices.size}/${plan.conflicts.size})")
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(plan.bundle.sourceLabel, style = MaterialTheme.typography.titleMedium)
                FilterChip(unresolved, { unresolved = !unresolved }, label = { Text(if(zh) "仅看未处理" else "Unresolved only") })
                Text(if (zh) "发现 ${plan.conflicts.size} 条重复或疑似相同账号。确认前暂存数据不会改变，返回取消本次导入。替换会采用新记录的全部字段。"
                    else "Found ${plan.conflicts.size} duplicate or matching records. Nothing changes until confirmation. Back cancels this import. Replace uses all fields from the incoming record.")
                Row {
                    TextButton(onClick = { onChooseAll(MergeChoice.SKIP) }) {
                        Text(if (zh) "全部跳过" else "Skip all")
                    }
                    TextButton(onClick = { onChooseAll(MergeChoice.KEEP_BOTH) }) {
                        Text(if (zh) "全部保留两条" else "Keep all copies")
                    }
                }
            }
            items(plan.conflicts.filter { !unresolved || it.incomingIndex !in choices }, key = { it.incomingIndex }) { conflict ->
                var details by rememberSaveable(conflict.incomingIndex) { mutableStateOf(false) }
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(conflict.incoming.title, style = MaterialTheme.typography.titleMedium)
                        Text(if (conflict.identical) { if (zh) "凭证内容相同" else "Same credential content" }
                            else (if (zh) "不同字段：" else "Changed fields: ") + conflict.changedFields.joinToString { ConversionAudit.fieldName(it, zh) },
                            style = MaterialTheme.typography.bodySmall)
                        if (!conflict.canReplace) Text(if (zh) "匹配到多条记录，请跳过或保留两条，避免覆盖错误账号。"
                            else "Multiple matches. Skip or keep both to avoid replacing the wrong record.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MergeChoice.entries.forEach { choice ->
                                FilterChip(selected = choices[conflict.incomingIndex] == choice,
                                    onClick = { onChoose(conflict.incomingIndex, choice) },
                                    enabled = choice !in setOf(MergeChoice.REPLACE, MergeChoice.MERGE) || conflict.canReplace,
                                    modifier = Modifier.testTag("merge_${conflict.incomingIndex}_${choice.name}"),
                                    label = { Text(when (choice) {
                                        MergeChoice.SKIP -> if (zh) "跳过新记录" else "Skip incoming"
                                        MergeChoice.KEEP_BOTH -> if (zh) "保留两条" else "Keep both"
                                        MergeChoice.REPLACE -> if (zh) "用新记录替换" else "Replace existing"
                                        MergeChoice.MERGE -> if (zh) "选择字段合并" else "Merge fields"
                                    }) })
                            }
                        }
                        if(choices[conflict.incomingIndex] == MergeChoice.MERGE) {
                            Text(if(zh) "勾选采用新值的字段；未勾选保持原值。" else "Select fields to take from incoming; unchecked fields keep the original value.")
                            conflict.changedFields.forEach { key -> Row(Modifier.fillMaxWidth().toggleable(
                                value = key in fields[conflict.incomingIndex].orEmpty(), role = Role.Checkbox,
                                onValueChange = { onField(conflict.incomingIndex, key) })) {
                                Checkbox(key in fields[conflict.incomingIndex].orEmpty(), null)
                                Text(ConversionAudit.fieldName(key, zh))
                            } }
                        }
                        TextButton(onClick = { details = !details }) { Text(if (zh) "查看新旧记录" else "Compare records") }
                        if (details) {
                            conflict.existing.forEach { CredentialDetails(it, if (zh) "已有记录" else "Existing", zh) }
                            CredentialDetails(conflict.incoming, if (zh) "新记录" else "Incoming", zh)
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
    HorizontalDivider()
    Text(label, style = MaterialTheme.typography.titleSmall)
    Text(item.title)
    Text((if (zh) "账号：" else "Username: ") + item.username)
    Text((if (zh) "网址：" else "URLs: ") + item.urls.joinToString("\n"))
    Text((if (zh) "密码：" else "Password: ") + if (reveal) item.password else "•••••••• (${item.password.length})")
    Text((if (zh) "文件夹：" else "Folder: ") + item.folder)
    Text((if (zh) "备注：" else "Notes: ") + if (reveal) item.notes else if (zh) "已隐藏" else "Hidden")
    item.totp?.let {
        Text("${it.otpType} · ${it.algorithm} · ${it.digits} · ${it.period}s · ${it.counter}")
        if (reveal) Text("OTP: ${it.secret}")
    }
    item.customFields.forEach { Text(it.name + ": " + if (reveal) it.value else "••••••••") }
    TextButton(onClick = { reveal = !reveal }) {
        Text(if (zh) { if (reveal) "隐藏敏感内容" else "显示敏感内容" } else { if (reveal) "Hide secrets" else "Reveal secrets" })
    }
}
