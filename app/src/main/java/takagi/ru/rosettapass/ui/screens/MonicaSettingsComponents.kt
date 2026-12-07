// Adapted from Monica Android; GPL-3.0-or-later. See third_party/monica-theme.
package takagi.ru.rosettapass.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.state.ThemeMode
import takagi.ru.rosettapass.ui.components.ExpressiveShapeIcon

private val LocalSettingsSectionContent = compositionLocalOf { false }

internal data class SettingsSectionCornerRadii(
    val top: Int,
    val bottom: Int
)

internal fun settingsSectionCornerRadii(
    index: Int,
    totalItems: Int
): SettingsSectionCornerRadii = when {
    totalItems <= 1 -> SettingsSectionCornerRadii(top = 26, bottom = 26)
    index == 0 -> SettingsSectionCornerRadii(top = 26, bottom = 6)
    index == totalItems - 1 -> SettingsSectionCornerRadii(top = 6, bottom = 26)
    else -> SettingsSectionCornerRadii(top = 6, bottom = 6)
}

internal fun settingsSectionItemShape(index: Int, totalItems: Int): RoundedCornerShape {
    val radii = settingsSectionCornerRadii(index, totalItems)
    return RoundedCornerShape(
        topStart = radii.top.dp,
        topEnd = radii.top.dp,
        bottomStart = radii.bottom.dp,
        bottomEnd = radii.bottom.dp
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column {
        if (title.isNotBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 18.dp, bottom = 8.dp)
            )
        }
        CompositionLocalProvider(LocalSettingsSectionContent provides true) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                content()
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    iconTint: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    trailingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    sectionShape: Shape? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    polygon: RoundedPolygon = MaterialShapes.Cookie4Sided,
    active: Boolean = false
) {
    val isInSection = LocalSettingsSectionContent.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedCorner by animateDpAsState(
        targetValue = if (pressed) 14.dp else 26.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "settingsItemCorner"
    )
    val baseBg = if (isInSection) MaterialTheme.colorScheme.surfaceContainerLow
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    val bg by animateColorAsState(
        targetValue = if (pressed) MaterialTheme.colorScheme.surfaceContainerHigh else baseBg,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "settingsItemBg"
    )
    val isDestructive = iconTint == MaterialTheme.colorScheme.error
    val badgeBg = when {
        isDestructive -> MaterialTheme.colorScheme.errorContainer
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeFg = when {
        isDestructive -> MaterialTheme.colorScheme.onErrorContainer
        active -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (isInSection) 0.dp else 16.dp, vertical = if (isInSection) 0.dp else 4.dp),
        shape = if (pressed) RoundedCornerShape(pressedCorner) else (sectionShape ?: RoundedCornerShape(22.dp)),
        color = bg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpressiveShapeIcon(
                icon = icon,
                restingShape = polygon,
                activeShape = MaterialShapes.SoftBurst,
                active = pressed || active,
                containerColor = badgeBg,
                contentColor = badgeFg,
                size = 42.dp
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (trailingContent != null) {
                trailingContent()
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppearanceSelectionSheet(
    currentTheme: ThemeMode,
    oledPureBlackEnabled: Boolean,
    onThemeSelected: (ThemeMode) -> Unit,
    onOledPureBlackChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val modes = ThemeMode.entries

    ModalBottomSheet(
        modifier = Modifier.testTag("appearance_sheet"),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.theme),
                    style = MaterialTheme.typography.headlineSmallEmphasized
                )
                Text(
                    text = stringResource(R.string.appearance_sheet_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                modes.forEachIndexed { idx, theme ->
                    val selected = theme == currentTheme
                    SegmentedListItem(
                        selected = selected,
                        onClick = { onThemeSelected(theme) },
                        shapes = ListItemDefaults.segmentedShapes(index = idx, count = modes.size),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedSupportingContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        ),
                        leadingContent = {
                            RadioButton(selected = selected, onClick = null)
                        },
                        supportingContent = if (theme == ThemeMode.DARK) {
                            { Text(text = stringResource(R.string.oled_pure_black_dark_mode_hint)) }
                        } else null,
                        content = {
                            Text(
                                text = stringResource(theme.labelRes()),
                                style = MaterialTheme.typography.titleMediumEmphasized
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mode_${theme.name}")
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                shape = RoundedCornerShape(26.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pure_black")
                        .toggleable(oledPureBlackEnabled, role = Role.Switch, onValueChange = onOledPureBlackChanged)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.oled_pure_black),
                            style = MaterialTheme.typography.titleMediumEmphasized
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.oled_pure_black_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = oledPureBlackEnabled,
                        onCheckedChange = null
                    )
                }
            }

            FilledTonalButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("close_appearance_sheet")
            ) {
                Text(stringResource(R.string.close))
            }
        }
    }
}

internal fun ThemeMode.labelRes() = when (this) {
    ThemeMode.SYSTEM -> R.string.mode_system
    ThemeMode.LIGHT -> R.string.mode_light
    ThemeMode.DARK -> R.string.mode_dark
}
