package takagi.ru.rosettapass.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.style.TextOverflow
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
    var activeGroup by rememberSaveable { mutableStateOf<FormatGroup?>(null) }

    val formats = remember(query, direction, activeGroup) {
        FormatId.entries.filter { format ->
            format.matches(query) &&
                when (direction) {
                    1 -> format.canImport
                    2 -> format.canExport
                    else -> true
                } &&
                (activeGroup == null || format.group() == activeGroup)
        }
    }
    val grouped = remember(formats) {
        FormatGroup.entries.mapNotNull { group ->
            val list = formats.filter { it.group() == group }
            if (list.isEmpty()) null else group to list
        }
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item(key = "header") {
                Column(
                    Modifier.padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.formats_title),
                            style = MaterialTheme.typography.headlineLarge,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        MetaPill(
                            text = "${formats.size}",
                            mono = true,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = stringResource(R.string.formats_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FormatSearchField(query, { query = it })

                Spacer(Modifier.height(10.dp))

                // Direction filter
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(R.string.type_all, R.string.supports_import, R.string.supports_export)
                        .forEachIndexed { index, label ->
                            FilterChip(
                                selected = direction == index,
                                onClick = { direction = index },
                                label = { Text(stringResource(label)) },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                }

                // Category filter strip
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = activeGroup == null,
                            onClick = { activeGroup = null },
                            label = { Text(if (isZh) "全部分类" else "All categories") },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    items(FormatGroup.entries) { group ->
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

            if (formats.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.no_formats_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else {
                grouped.forEach { (group, groupFormats) ->
                    item(key = "group_${group.name}") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, top = 14.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                group.icon(),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = group.title(isZh),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${groupFormats.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    itemsIndexed(groupFormats, key = { _, format -> format.name }) { index, format ->
                        FormatGuideRow(
                            format = format,
                            isZh = isZh,
                            shape = groupedItemShape(index, groupFormats.size)
                        )
                    }
                }
            }

            item(key = "cxf_guide") {
                Spacer(Modifier.height(16.dp))
                NoticePanel(
                    title = stringResource(R.string.cxf_guide_title),
                    messages = listOf(stringResource(R.string.cxf_guide_body))
                )
            }
        }
    }
}

@Composable
private fun FormatGuideRow(
    format: FormatId,
    isZh: Boolean,
    shape: RoundedCornerShape
) {
    var expanded by rememberSaveable(format.name) { mutableStateOf(false) }
    Surface(
        onClick = { expanded = !expanded },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WorkbenchIconBox(icon = format.icon(), sizeDp = 38)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = format.displayName(isZh),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (format.requiresPasswordOnExport) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MetaPill(
                            text = ".${format.defaultExtension}",
                            mono = true,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (format.canImport) {
                            MetaPill(
                                text = stringResource(R.string.supports_import),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (format.canExport) {
                            MetaPill(
                                text = stringResource(R.string.supports_export),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = format.notes(isZh),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    format.supportedTypes.forEach { type ->
                        MetaPill(
                            text = stringResource(type.labelRes()),
                            icon = type.icon(),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (format.supportsFolders) {
                        MetaPill(
                            text = stringResource(R.string.folders_label),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
