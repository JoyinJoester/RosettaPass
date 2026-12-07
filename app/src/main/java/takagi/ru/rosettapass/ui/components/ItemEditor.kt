package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.CustomField
import takagi.ru.rosettapass.model.VaultItem
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ItemEditor(item: VaultItem, save: (VaultItem) -> Unit, close: () -> Unit) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var draft by remember(item.id) { mutableStateOf(item) }
    var urls by remember(item.id) { mutableStateOf(item.urls.joinToString("\n")) }
    var tags by remember(item.id) { mutableStateOf(item.tags.joinToString("\n")) }
    var reveal by remember { mutableStateOf(false) }

    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (zh) "编辑记录" else "Edit record",
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(item.type.labelRes()),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = close) {
                            Icon(Icons.Rounded.Close, contentDescription = if (zh) "取消" else "Cancel")
                        }
                    },
                    actions = {
                        IconButton(onClick = { reveal = !reveal }) {
                            Icon(
                                if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (zh) "显示/隐藏敏感字段" else "Show/hide sensitive fields"
                            )
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    tonalElevation = 2.dp
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = close,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = 50.dp)
                        ) {
                            Text(if (zh) "取消" else "Cancel")
                        }
                        Button(
                            onClick = {
                                save(
                                    draft.copy(
                                        urls = urls.lines().filter { it.isNotEmpty() },
                                        tags = tags.lines().filter(String::isNotEmpty).distinct(),
                                        modifiedAt = System.currentTimeMillis()
                                    )
                                )
                                close()
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (zh) "保存修改" else "Save changes")
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    EditorSectionCard(title = if (zh) "基本信息与凭证" else "Credentials") {
                        OutlinedTextField(
                            value = draft.title,
                            onValueChange = { draft = draft.copy(title = it) },
                            label = { Text(if (zh) "标题" else "Title") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = draft.username,
                            onValueChange = { draft = draft.copy(username = it) },
                            label = { Text(if (zh) "账号" else "Username") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = draft.password,
                            onValueChange = { draft = draft.copy(password = it) },
                            label = { Text(if (zh) "密码（原样保留空格和换行）" else "Password (whitespace preserved)") },
                            textStyle = LocalTextStyle.current.copy(
                                fontFamily = if (reveal) FontFamily.Monospace else FontFamily.SansSerif
                            ),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false
                            ),
                            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { reveal = !reveal }) {
                                    Icon(
                                        if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = stringResource(if (reveal) R.string.hide_secret else R.string.reveal_secret)
                                    )
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    EditorSectionCard(title = if (zh) "分组、网址与标签" else "Organization & notes") {
                        OutlinedTextField(
                            value = draft.folder,
                            onValueChange = { draft = draft.copy(folder = it) },
                            label = { Text(if (zh) "分组" else "Folder") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = urls,
                            onValueChange = { urls = it },
                            label = { Text(if (zh) "网址，每行一个" else "URLs, one per line") },
                            minLines = 2,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tags,
                            onValueChange = { tags = it },
                            label = { Text(if (zh) "标签，每行一个" else "Tags, one per line") },
                            minLines = 2,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = draft.notes,
                            onValueChange = { draft = draft.copy(notes = it) },
                            label = { Text(if (zh) "备注" else "Notes") },
                            minLines = 3,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (draft.structuredFields.isNotEmpty()) {
                        EditorSectionCard(title = if (zh) "结构化原生字段" else "Structured fields") {
                            draft.structuredFields.forEach { (key, value) ->
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = {
                                        draft = draft.copy(structuredFields = draft.structuredFields + (key to it))
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        autoCorrectEnabled = false
                                    ),
                                    label = { Text(key) },
                                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    EditorSectionCard(title = if (zh) "自定义字段" else "Custom fields") {
                        if (draft.customFields.isEmpty()) {
                            Text(
                                text = if (zh) "暂无自定义字段。" else "No custom fields.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            draft.customFields.forEachIndexed { index, field ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Column(
                                        Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            MetaPill(text = "#${index + 1}", mono = true)
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = if (zh) "隐藏" else "Secret",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Switch(
                                                    checked = field.isHidden,
                                                    onCheckedChange = { hidden ->
                                                        draft = draft.copy(
                                                            customFields = draft.customFields.mapIndexed { n, cur ->
                                                                if (n == index) cur.copy(isHidden = hidden) else cur
                                                            }
                                                        )
                                                    }
                                                )
                                                IconButton(
                                                    onClick = {
                                                        draft = draft.copy(
                                                            customFields = draft.customFields.filterIndexed { n, _ -> n != index }
                                                        )
                                                    }
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Delete,
                                                        contentDescription = if (zh) "删除字段" else "Remove field",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                        OutlinedTextField(
                                            value = field.name,
                                            onValueChange = { name ->
                                                draft = draft.copy(
                                                    customFields = draft.customFields.mapIndexed { n, cur ->
                                                        if (n == index) cur.copy(name = name) else cur
                                                    }
                                                )
                                            },
                                            label = { Text(if (zh) "自定义字段名" else "Custom field name") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = field.value,
                                            onValueChange = { value ->
                                                draft = draft.copy(
                                                    customFields = draft.customFields.mapIndexed { n, cur ->
                                                        if (n == index) cur.copy(value = value) else cur
                                                    }
                                                )
                                            },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = if (field.isHidden) KeyboardType.Password else KeyboardType.Text,
                                                autoCorrectEnabled = false
                                            ),
                                            label = { Text(if (zh) "字段值" else "Value") },
                                            visualTransformation = if (!field.isHidden || reveal) VisualTransformation.None else PasswordVisualTransformation(),
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                draft = draft.copy(customFields = draft.customFields + CustomField("", "", true))
                            },
                            shapes = ButtonDefaults.shapes()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (zh) "添加自定义字段" else "Add custom field")
                        }
                    }

                    if (draft.attachments.isNotEmpty() || draft.history.isNotEmpty()) {
                        EditorSectionCard(title = if (zh) "保留的附件与历史（只读）" else "Preserved assets (read-only)") {
                            if (draft.attachments.isNotEmpty()) {
                                Text(
                                    text = if (zh) "附件：${draft.attachments.size} 个（转换前检查目标保留情况）"
                                    else "Attachments: ${draft.attachments.size}; review destination support",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    draft.attachments.forEach { att ->
                                        MetaPill(
                                            text = "${att.name} · ${formatBytes(att.content.size)}",
                                            mono = true
                                        )
                                    }
                                }
                            }
                            if (draft.history.isNotEmpty()) {
                                Text(
                                    text = if (zh) "历史版本：${draft.history.size}" else "History revisions: ${draft.history.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

private fun formatBytes(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024f)
    else -> "$bytes B"
}
