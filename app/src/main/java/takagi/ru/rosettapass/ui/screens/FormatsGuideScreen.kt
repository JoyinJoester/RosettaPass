package takagi.ru.rosettapass.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.model.FormatId
import takagi.ru.rosettapass.ui.components.ExpressiveShapeIcon
import takagi.ru.rosettapass.ui.components.FormatGroup
import takagi.ru.rosettapass.ui.components.FormatSearchField
import takagi.ru.rosettapass.ui.components.MetaPill
import takagi.ru.rosettapass.ui.components.MorphingShapeContainer
import takagi.ru.rosettapass.ui.components.NoticePanel
import takagi.ru.rosettapass.ui.components.activePolygon
import takagi.ru.rosettapass.ui.components.group
import takagi.ru.rosettapass.ui.components.groupedItemShape
import takagi.ru.rosettapass.ui.components.icon
import takagi.ru.rosettapass.ui.components.labelRes
import takagi.ru.rosettapass.ui.components.matches
import takagi.ru.rosettapass.ui.components.restingPolygon

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            item(key = "header") {
                Column(
                    Modifier.padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.formats_title),
                                style = MaterialTheme.typography.headlineLargeEmphasized
                            )
                            Text(
                                text = stringResource(R.string.formats_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.size(12.dp))
                        MorphingShapeContainer(
                            restingShape = MaterialShapes.Cookie9Sided,
                            activeShape = MaterialShapes.SoftBurst,
                            active = direction != 0 || activeGroup != null || query.isNotBlank(),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            size = 48.dp,
                            activeRotationDegrees = 28f
                        ) {
                            AnimatedContent(
                                targetState = formats.size,
                                transitionSpec = {
                                    (slideInVertically { -it } + fadeIn()) togetherWith
                                        (slideOutVertically { it } + fadeOut())
                                },
                                label = "formatCountAnim"
                            ) { count ->
                                Text(
                                    text = "$count",
                                    style = MaterialTheme.typography.titleMediumEmphasized
                                )
                            }
                        }
                    }

                    FormatSearchField(query, { query = it })

                    // Signature Material 3 Expressive Connected Button Group for Direction Filter
                    val directionLabels = listOf(R.string.type_all, R.string.supports_import, R.string.supports_export)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        directionLabels.forEachIndexed { index, labelRes ->
                            ToggleButton(
                                checked = direction == index,
                                onCheckedChange = { direction = index },
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { role = Role.RadioButton },
                                shapes = when (index) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    directionLabels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                }
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Category filter strip
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = activeGroup == null,
                                onClick = { activeGroup = null },
                                label = { Text(if (isZh) "全部分类" else "All categories") },
                                shape = CircleShape
                            )
                        }
                        items(FormatGroup.entries) { group ->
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
                                .padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                group.icon(),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = group.title(isZh),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${groupFormats.size}",
                                style = MaterialTheme.typography.labelMediumEmphasized,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun FormatGuideRow(
    format: FormatId,
    isZh: Boolean,
    shape: RoundedCornerShape
) {
    var expanded by rememberSaveable(format.name) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "formatRowChevron"
    )
    Surface(
        onClick = { expanded = !expanded },
        shape = shape,
        color = if (expanded) MaterialTheme.colorScheme.surfaceContainerHigh
        else MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ExpressiveShapeIcon(
                    icon = format.icon(),
                    restingShape = format.restingPolygon(),
                    activeShape = format.activePolygon(),
                    active = expanded,
                    containerColor = if (expanded) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (expanded) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                    size = 42.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = format.displayName(isZh),
                            style = MaterialTheme.typography.titleSmallEmphasized,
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
                    val meta = buildList {
                        add(".${format.defaultExtension}")
                        if (format.canImport) add(stringResource(R.string.supports_import))
                        if (format.canExport) add(stringResource(R.string.supports_export))
                    }.joinToString("  ·  ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (format.supportsFolders) {
                            MetaPill(
                                text = stringResource(R.string.folders_label),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
