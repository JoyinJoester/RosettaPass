package takagi.ru.rosettapass.ui.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import takagi.ru.rosettapass.codec.ConversionWork
import takagi.ru.rosettapass.codec.csv.CsvColumn
import takagi.ru.rosettapass.codec.csv.CsvMapping
import takagi.ru.rosettapass.codec.csv.CsvPreview
import takagi.ru.rosettapass.codec.csv.CustomCsv
import takagi.ru.rosettapass.state.PendingCsv
import takagi.ru.rosettapass.ui.icons.rounded.Visibility
import takagi.ru.rosettapass.ui.icons.rounded.VisibilityOff

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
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
        preview = null
        error = null
        try {
            preview = withContext(Dispatchers.Default) {
                val job = currentCoroutineContext()
                ConversionWork.run({ job.ensureActive() }) { CustomCsv.preview(file.bytes, mapping) }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = if (zh) "无法解析，请检查编码、分隔符及引号。" else "Cannot parse: check encoding, delimiter and quoting."
        }
    }

    val mappedCount = mapping.columns.values.count { it != CsvColumn.IGNORE }

    Dialog({ if (!busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (zh) "CSV 字段映射" else "CSV column mapping",
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = close, enabled = !busy) {
                            Icon(Icons.Rounded.Close, contentDescription = if (zh) "取消" else "Cancel")
                        }
                    },
                    actions = {
                        IconButton(onClick = { reveal = !reveal }) {
                            Icon(
                                if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (zh) "显示/隐藏样本内容" else "Show/hide sample values"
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
                            enabled = !busy,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = 50.dp)
                        ) {
                            Text(if (zh) "取消" else "Cancel")
                        }
                        Button(
                            onClick = { confirm(mapping) },
                            enabled = !busy && preview != null && mappedCount > 0,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (zh) "导入映射结果" else "Import mapped records")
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
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = if (zh) "解析设置" else "Parse settings",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ChoiceMenu(
                                    label = if (zh) "编码" else "Encoding",
                                    selected = mapping.encoding,
                                    options = CustomCsv.encodings
                                ) { mapping = mapping.copy(encoding = it) }

                                ChoiceMenu(
                                    label = if (zh) "分隔符" else "Delimiter",
                                    selected = when (mapping.delimiter) {
                                        ';' -> ";"
                                        '\t' -> "TAB"
                                        else -> ","
                                    },
                                    options = listOf(",", ";", "TAB")
                                ) { mapping = mapping.copy(delimiter = if (it == "TAB") '\t' else it[0]) }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .toggleable(
                                        value = mapping.header,
                                        role = Role.Switch,
                                        onValueChange = { mapping = mapping.copy(header = it, columns = emptyMap()) }
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (zh) "第一行是表头" else "First row is header",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Switch(checked = mapping.header, onCheckedChange = null)
                            }
                        }
                    }

                    error?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Warning,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    preview?.let { data ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (zh) "列映射（已指定 $mappedCount / ${data.headings.size} 列）"
                                    else "Column mapping ($mappedCount / ${data.headings.size} mapped)",
                                    style = MaterialTheme.typography.titleSmallEmphasized
                                )
                                Text(
                                    text = if (zh) "预览最多 5 行；未映射列会被忽略，密码保留空格。"
                                    else "Preview up to 5 rows. Unmapped columns ignored; password whitespace preserved.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { reveal = !reveal }) {
                                Text(if (zh) "显示/隐藏样本内容" else "Show/hide sample values")
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            data.headings.forEachIndexed { index, heading ->
                                val current = mapping.columns[index] ?: CsvColumn.IGNORE
                                val mapped = current != CsvColumn.IGNORE
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = if (mapped) MaterialTheme.colorScheme.surfaceContainerHigh
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = if (mapped) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) else null
                                ) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ChoiceMenu(
                                            label = "${index + 1} · $heading",
                                            selected = columnLabel(current, zh),
                                            options = CsvColumn.entries.map { columnLabel(it, zh) },
                                            prominent = mapped
                                        ) { label ->
                                            mapping = mapping.copy(
                                                columns = mapping.columns + (index to CsvColumn.entries.first { columnLabel(it, zh) == label })
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer
                                        ) {
                                            Column(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                data.rows.forEach { row ->
                                                    val cell = row.getOrNull(index).orEmpty()
                                                    Text(
                                                        text = if (reveal) cell.ifEmpty { "—" } else "••••••••",
                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (zh) "映射模板" else "Mapping templates",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (zh) "模板仅保存编码、分隔符与列序号映射，不保存样本或凭证内容。"
                                else "Templates save encoding, delimiter, and column indices only — never sample values or credentials.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = templateName,
                                onValueChange = { templateName = it.take(60) },
                                label = { Text(if (zh) "模板名称（不含凭证）" else "Template name (no credentials)") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            FilledTonalButton(
                                enabled = templateName.isNotBlank(),
                                shapes = ButtonDefaults.shapes(),
                                onClick = {
                                    val encoded = buildJsonObject {
                                        put("encoding", mapping.encoding)
                                        put("delimiter", mapping.delimiter.toString())
                                        put("header", mapping.header)
                                        putJsonObject("columns") { mapping.columns.forEach { (i, c) -> put(i.toString(), c.name) } }
                                    }
                                    preferences.edit().putString(templateName, encoded.toString()).apply()
                                    templates = preferences.all.keys.sorted()
                                }
                            ) {
                                Text(if (zh) "保存映射模板" else "Save mapping template")
                            }

                            if (templates.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    templates.forEach { name ->
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer
                                        ) {
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        runCatching {
                                                            val data = Json.parseToJsonElement(preferences.getString(name, "")!!).jsonObject
                                                            mapping = CsvMapping(
                                                                data.getValue("encoding").jsonPrimitive.content,
                                                                data.getValue("delimiter").jsonPrimitive.content.single(),
                                                                data.getValue("header").jsonPrimitive.boolean,
                                                                data.getValue("columns").jsonObject.map { (k, v) ->
                                                                    k.toInt() to CsvColumn.valueOf(v.jsonPrimitive.content)
                                                                }.toMap()
                                                            )
                                                        }.onFailure { error = if (zh) "模板不可用" else "Invalid template" }
                                                    },
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(
                                                        text = name,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                TextButton(
                                                    onClick = {
                                                        preferences.edit().remove(name).apply()
                                                        templates = templates - name
                                                    },
                                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                                ) {
                                                    Text(if (zh) "删除" else "Delete")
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChoiceMenu(
    label: String,
    selected: String,
    options: List<String>,
    prominent: Boolean = false,
    choose: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        if (prominent) {
            FilledTonalButton(
                onClick = { open = true },
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("$label: $selected", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        } else {
            OutlinedButton(
                onClick = { open = true },
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("$label: $selected", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { value ->
                DropdownMenuItem(
                    text = { Text(value) },
                    onClick = { choose(value); open = false }
                )
            }
        }
    }
}

private fun columnLabel(column: CsvColumn, zh: Boolean): String = if (!zh) column.name else when (column) {
    CsvColumn.IGNORE -> "忽略"
    CsvColumn.TITLE -> "标题"
    CsvColumn.USERNAME -> "账号"
    CsvColumn.PASSWORD -> "密码"
    CsvColumn.URL -> "网址"
    CsvColumn.NOTES -> "备注"
    CsvColumn.FOLDER -> "分组"
    CsvColumn.OTP -> "OTP 链接"
    CsvColumn.CUSTOM -> "自定义字段"
}
