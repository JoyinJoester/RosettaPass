// Adapted from Monica Android; GPL-3.0-or-later. See third_party/monica-theme.
package takagi.ru.rosettapass.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.state.ThemeMode

private val LocalSettingsSectionContent = compositionLocalOf { false }

internal data class SettingsSectionCornerRadii(
    val top: Int,
    val bottom: Int
)

internal fun settingsSectionCornerRadii(
    index: Int,
    totalItems: Int
): SettingsSectionCornerRadii = when {
    totalItems <= 1 -> SettingsSectionCornerRadii(top = 24, bottom = 24)
    index == 0 -> SettingsSectionCornerRadii(top = 24, bottom = 4)
    index == totalItems - 1 -> SettingsSectionCornerRadii(top = 4, bottom = 24)
    else -> SettingsSectionCornerRadii(top = 4, bottom = 4)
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

@Composable
fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column {
        if (title.isNotBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp)
            )
        }
        CompositionLocalProvider(LocalSettingsSectionContent provides true) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                content()
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    iconTint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    trailingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    sectionShape: androidx.compose.ui.graphics.Shape? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val isInSection = LocalSettingsSectionContent.current
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (isInSection) 0.dp else 16.dp, vertical = if (isInSection) 0.dp else 4.dp),
        shape = sectionShape
            ?: if (isInSection) RoundedCornerShape(10.dp) else RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isInSection) {
                MaterialTheme.colorScheme.surfaceContainer
            } else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = subtitleColor
                )
            }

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSelectionSheet(
    currentTheme: ThemeMode,
    oledPureBlackEnabled: Boolean,
    onThemeSelected: (ThemeMode) -> Unit,
    onOledPureBlackChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        modifier = Modifier.testTag("appearance_sheet"),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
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
            Text(
                text = stringResource(R.string.theme),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.appearance_sheet_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(
                    modifier = Modifier.selectableGroup().padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    ThemeMode.values().forEach { theme ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .testTag("mode_${theme.name}")
                                .selectable(theme == currentTheme, role = Role.RadioButton) { onThemeSelected(theme) }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = theme == currentTheme,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(theme.labelRes()))
                                if (theme == ThemeMode.DARK) {
                                    Text(
                                        text = stringResource(R.string.oled_pure_black_dark_mode_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                shape = RoundedCornerShape(24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pure_black")
                        .toggleable(oledPureBlackEnabled, role = Role.Switch, onValueChange = onOledPureBlackChanged)
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.oled_pure_black),
                            style = MaterialTheme.typography.titleMedium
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
                modifier = Modifier.fillMaxWidth().testTag("close_appearance_sheet"),
                shape = RoundedCornerShape(18.dp)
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
