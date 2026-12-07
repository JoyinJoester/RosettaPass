package takagi.ru.rosettapass.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.json.*
import takagi.ru.rosettapass.codec.csv.*
import takagi.ru.rosettapass.state.PendingCsv

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CsvMappingEditor(file: PendingCsv, busy: Boolean, confirm: (CsvMapping) -> Unit, close: () -> Unit) {
    val zh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    val preferences = LocalContext.current.getSharedPreferences("csv_mapping_templates", 0)
    var mapping by remember(file) { mutableStateOf(CsvMapping()) }
    var preview by remember(file) { mutableStateOf<CsvPreview?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    var reveal by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    var templates by remember { mutableStateOf(preferences.all.keys.sorted()) }
    LaunchedEffect(mapping.encoding, mapping.delimiter, mapping.header, file) {
        preview = null; error = null
        try { preview = withContext(Dispatchers.Default) { val job = currentCoroutineContext(); takagi.ru.rosettapass.codec.ConversionWork.run({ job.ensureActive() }) { CustomCsv.preview(file.bytes, mapping) } } }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { error = if(zh) "无法解析，请检查编码、分隔符及引号。" else "Cannot parse: check encoding, delimiter and quoting." }
    }
    Dialog({ if(!busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(Modifier.fillMaxSize(), topBar = { TopAppBar(title = { Text(if(zh) "CSV 字段映射" else "CSV column mapping") }) },
            bottomBar = { Row(Modifier.navigationBarsPadding().padding(16.dp)) {
                TextButton(onClick = close, enabled = !busy) { Text(if(zh) "取消" else "Cancel") }
                Button(onClick = { confirm(mapping) }, enabled = !busy && preview != null && mapping.columns.values.any { it != CsvColumn.IGNORE }) { Text(if(zh) "导入映射结果" else "Import mapped records") }
            } }) { padding ->
            Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(file.name)
                ChoiceMenu(if(zh) "编码" else "Encoding", mapping.encoding, CustomCsv.encodings) { mapping = mapping.copy(encoding = it) }
                ChoiceMenu(if(zh) "分隔符" else "Delimiter", when(mapping.delimiter) { ';' -> ";"; '\t' -> "TAB"; else -> "," }, listOf(",", ";", "TAB")) { mapping = mapping.copy(delimiter = if(it == "TAB") '\t' else it[0]) }
                Row { Checkbox(mapping.header, { mapping = mapping.copy(header = it, columns = emptyMap()) }); Text(if(zh) "第一行是表头" else "First row is header") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                preview?.let { data ->
                    Text(if(zh) "预览最多 5 行；未映射列会被忽略。密码不会自动去空格。" else "Preview up to 5 rows. Unmapped columns are ignored. Password whitespace is preserved.")
                    TextButton(onClick = { reveal = !reveal }) { Text(if(zh) "显示/隐藏样本内容" else "Show/hide sample values") }
                    data.headings.forEachIndexed { index, heading ->
                        val current = mapping.columns[index] ?: CsvColumn.IGNORE
                        ChoiceMenu("${index + 1} · $heading", columnLabel(current, zh), CsvColumn.entries.map { columnLabel(it, zh) }) { label ->
                            mapping = mapping.copy(columns = mapping.columns + (index to CsvColumn.entries.first { columnLabel(it, zh) == label }))
                        }
                        Text(data.rows.joinToString("\n") { row -> if(reveal) row[index] else "••••••••" }, style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
                OutlinedTextField(templateName, { templateName = it.take(60) }, label = { Text(if(zh) "模板名称（不含凭证）" else "Template name (no credentials)") })
                TextButton(enabled = templateName.isNotBlank(), onClick = {
                    val encoded = buildJsonObject {
                        put("encoding", mapping.encoding); put("delimiter", mapping.delimiter.toString()); put("header", mapping.header)
                        putJsonObject("columns") { mapping.columns.forEach { (i, c) -> put(i.toString(), c.name) } }
                    }
                    preferences.edit().putString(templateName, encoded.toString()).apply(); templates = preferences.all.keys.sorted()
                }) { Text(if(zh) "保存映射模板" else "Save mapping template") }
                templates.forEach { name -> Row {
                    TextButton(onClick = {
                        runCatching {
                            val data = Json.parseToJsonElement(preferences.getString(name, "")!!).jsonObject
                            mapping = CsvMapping(data.getValue("encoding").jsonPrimitive.content, data.getValue("delimiter").jsonPrimitive.content.single(), data.getValue("header").jsonPrimitive.boolean,
                                data.getValue("columns").jsonObject.map { (k, v) -> k.toInt() to CsvColumn.valueOf(v.jsonPrimitive.content) }.toMap())
                        }.onFailure { error = if(zh) "模板不可用" else "Invalid template" }
                    }) { Text(name) }
                    TextButton(onClick = { preferences.edit().remove(name).apply(); templates = templates - name }) { Text(if(zh) "删除" else "Delete") }
                } }
            }
        }
    }
}

@Composable
fun ChoiceMenu(label: String, selected: String, options: List<String>, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box { OutlinedButton(onClick = { open = true }) { Text("$label: $selected") }
        DropdownMenu(open, { open = false }) { options.forEach { value -> DropdownMenuItem(text = { Text(value) }, onClick = { choose(value); open = false }) } }
    }
}
private fun columnLabel(column: CsvColumn, zh: Boolean): String = if(!zh) column.name else when(column) {
    CsvColumn.IGNORE -> "忽略"; CsvColumn.TITLE -> "标题"; CsvColumn.USERNAME -> "账号"; CsvColumn.PASSWORD -> "密码"
    CsvColumn.URL -> "网址"; CsvColumn.NOTES -> "备注"; CsvColumn.FOLDER -> "分组"; CsvColumn.OTP -> "OTP 链接"; CsvColumn.CUSTOM -> "自定义字段"
}
