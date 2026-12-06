package takagi.ru.rosettapass.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.ui.components.*
import takagi.ru.rosettapass.ui.icons.rounded.ExpandLess

@Composable
fun FormatsGuideScreen(modifier: Modifier = Modifier) {
    val isZh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var query by rememberSaveable { mutableStateOf("") }
    var direction by rememberSaveable { mutableIntStateOf(0) }
    val formats = remember(query, direction) { FormatId.entries.filter {
        it.matches(query) && when (direction) { 1 -> it.canImport; 2 -> it.canExport; else -> true }
    } }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.formats_title), style = MaterialTheme.typography.headlineLarge)
                    Text(stringResource(R.string.formats_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FormatSearchField(query, { query = it })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    listOf(R.string.type_all, R.string.supports_import, R.string.supports_export).forEachIndexed { index, label ->
                        FilterChip(selected = direction == index, onClick = { direction = index }, label = { Text(stringResource(label)) },
                            shape = RoundedCornerShape(14.dp))
                    }
                }
            }
            if (formats.isEmpty()) item { Text(stringResource(R.string.no_formats_found), Modifier.padding(24.dp)) }
            items(formats, key = { it.name }) { format -> FormatGuideRow(format, isZh) }
            item {
                Spacer(Modifier.height(16.dp))
                NoticePanel(stringResource(R.string.cxf_guide_title), listOf(stringResource(R.string.cxf_guide_body)))
            }
        }
    }
}

@Composable
private fun FormatGuideRow(format: FormatId, isZh: Boolean) {
    var expanded by rememberSaveable(format.name) { mutableStateOf(false) }
    Surface(onClick = { expanded = !expanded }, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolIcon(format.icon())
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(format.displayName(isZh), style = MaterialTheme.typography.titleSmall)
                    val directions = buildList {
                        if (format.canImport) add(stringResource(R.string.supports_import))
                        if (format.canExport) add(stringResource(R.string.supports_export))
                    }
                    Text(directions.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (expanded) {
                Text(format.notes(isZh), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    format.supportedTypes.forEach { type ->
                        // Plain Monica ZIP imports keys, but deliberately excludes them on export.
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(8.dp)) {
                            Text(stringResource(type.labelRes()), Modifier.padding(horizontal = 8.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (format.supportsFolders) Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(8.dp)) {
                        Text(stringResource(R.string.folders_label), Modifier.padding(horizontal = 8.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
