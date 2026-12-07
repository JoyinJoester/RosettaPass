package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import takagi.ru.rosettapass.model.VaultItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemEditor(item: VaultItem, save: (VaultItem) -> Unit, close: () -> Unit) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var draft by remember(item.id) { mutableStateOf(item) }
    var urls by remember(item.id) { mutableStateOf(item.urls.joinToString("\n")) }
    var tags by remember(item.id) { mutableStateOf(item.tags.joinToString("\n")) }
    var reveal by remember { mutableStateOf(false) }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(Modifier.fillMaxSize(), topBar = { TopAppBar(title = { Text(if(zh) "编辑记录" else "Edit record") }) },
            bottomBar = { Row(Modifier.navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = close) { Text(if(zh) "取消" else "Cancel") }
                Button(onClick = { save(draft.copy(urls = urls.lines().filter { it.isNotEmpty() },
                    tags = tags.lines().filter(String::isNotEmpty).distinct(), modifiedAt = System.currentTimeMillis())); close() }) {
                    Text(if(zh) "保存修改" else "Save changes")
                }
            } }) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(draft.title, { draft = draft.copy(title = it) }, label = { Text(if(zh) "标题" else "Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(draft.username, { draft = draft.copy(username = it) }, label = { Text(if(zh) "账号" else "Username") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(draft.password, { draft = draft.copy(password = it) }, label = { Text(if(zh) "密码（原样保留空格和换行）" else "Password (whitespace preserved)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    visualTransformation = if(reveal) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { reveal = !reveal }) { Text(if(zh) "显示/隐藏敏感字段" else "Show/hide sensitive fields") }
                OutlinedTextField(urls, { urls = it }, label = { Text(if(zh) "网址，每行一个" else "URLs, one per line") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(draft.folder, { draft = draft.copy(folder = it) }, label = { Text(if(zh) "分组" else "Folder") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(draft.notes, { draft = draft.copy(notes = it) }, label = { Text(if(zh) "备注" else "Notes") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it },
                    label = { Text(if(zh) "标签，每行一个" else "Tags, one per line") }, modifier = Modifier.fillMaxWidth())
                draft.structuredFields.forEach { (key, value) ->
                    OutlinedTextField(value, { draft = draft.copy(structuredFields = draft.structuredFields + (key to it)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        label = { Text(key) }, visualTransformation = if(reveal) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
                if(draft.attachments.isNotEmpty()) Text(if(zh) "附件：${draft.attachments.size} 个（转换前检查目标保留情况）" else "Attachments: ${draft.attachments.size}; review destination support")
                if(draft.history.isNotEmpty()) Text(if(zh) "历史版本：${draft.history.size}" else "History revisions: ${draft.history.size}")
                draft.customFields.forEachIndexed { index, field ->
                    OutlinedTextField(field.name, { name -> draft = draft.copy(customFields = draft.customFields.mapIndexed { n, value -> if(n == index) value.copy(name = name) else value }) },
                        label = { Text(if(zh) "自定义字段名" else "Custom field name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(field.value, { value -> draft = draft.copy(customFields = draft.customFields.mapIndexed { n, current -> if(n == index) current.copy(value = value) else current }) },
                        keyboardOptions = KeyboardOptions(keyboardType = if(field.isHidden) KeyboardType.Password else KeyboardType.Text, autoCorrectEnabled = false),
                        label = { Text(if(zh) "字段值" else "Value") }, visualTransformation = if(!field.isHidden || reveal) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                }
                TextButton(onClick = { draft = draft.copy(customFields = draft.customFields + takagi.ru.rosettapass.model.CustomField("", "", true)) }) { Text(if(zh) "添加自定义字段" else "Add custom field") }
            }
        }
    }
}
