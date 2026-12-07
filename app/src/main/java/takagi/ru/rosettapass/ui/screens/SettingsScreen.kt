// Appearance section adapted from Monica Android; GPL-3.0-or-later.
package takagi.ru.rosettapass.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import takagi.ru.rosettapass.ui.icons.rounded.Palette
import takagi.ru.rosettapass.ui.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.state.*
import takagi.ru.rosettapass.ui.components.SettingsSubpageTopBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    appearance: AppearanceConfig, onMode: (ThemeMode) -> Unit, onPalette: (AppPalette) -> Unit,
    onPureBlack: (Boolean) -> Unit, onReset: () -> Unit,
    onTuning: (AppPalette, PaletteTuning) -> Unit,
    onCustomColors: (Long, Long, Long, Long, Long) -> Unit, onScale: (Int) -> Unit,
    modifier: Modifier = Modifier, onBack: () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf("settings") }
    var showScale by rememberSaveable { mutableStateOf(false) }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var resetDialog by rememberSaveable { mutableStateOf(false) }
    BackHandler(page != "settings") { page = if (page == "custom") "palette" else "settings" }
    if (page == "custom") {
        CustomColorEditor(appearance, { page = "palette" }, onCustomColors, modifier)
    } else if (page == "palette") {
        PaletteGallery(appearance, onPalette, onTuning, { page = "settings" }, { page = "custom" }, modifier)
    } else {
        Scaffold(modifier = modifier, contentWindowInsets = WindowInsets(0, 0, 0, 0), topBar = {
            SettingsSubpageTopBar(stringResource(R.string.nav_settings), onBack)
        }) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
            ) {
                WorkflowSettingsSection()
                SettingsSection(title = stringResource(R.string.settings_title)) {
                    SettingsItem(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(R.string.theme),
                        subtitle = stringResource(appearance.mode.labelRes()),
                        onClick = { showThemeDialog = true },
                        sectionShape = settingsSectionItemShape(0, 3),
                        modifier = Modifier.testTag("open_theme"),
                    )
                    SettingsItem(
                        icon = Icons.Rounded.ColorLens,
                        title = stringResource(R.string.color_scheme),
                        subtitle = stringResource(appearance.palette.titleResource),
                        onClick = { page = "palette" },
                        sectionShape = settingsSectionItemShape(1, 3),
                        modifier = Modifier.testTag("open_palette"),
                    )
                    InterfaceScaleSettingsItem(
                        scalePercent = appearance.interfaceScalePercent,
                        displayPercent = appearance.interfaceScaleDisplayPercent,
                        onClick = { showScale = true }, sectionShape = settingsSectionItemShape(2, 3),
                        modifier = Modifier.testTag("open_scale"),
                    )
                }
                SettingsSection(title = "") {
                    SettingsItem(icon = Icons.Rounded.Refresh,
                        title = stringResource(R.string.restore_appearance),
                        subtitle = stringResource(R.string.restore_appearance_description),
                        onClick = { resetDialog = true }, sectionShape = settingsSectionItemShape(0, 1),
                        modifier = Modifier.testTag("reset_appearance"))
                }
            }
        }
    }
    if (showScale) InterfaceScaleSelectionSheet(appearance.interfaceScalePercent, onScale,
        { showScale = false }, appearance.interfaceScaleDisplayPercent)
    if (showThemeDialog) AppearanceSelectionSheet(appearance.mode, appearance.pureBlack,
        onMode, onPureBlack, { showThemeDialog = false })
    if (resetDialog) AlertDialog(onDismissRequest = { resetDialog = false },
        title = { Text(stringResource(R.string.restore_appearance)) },
        text = { Text(stringResource(R.string.restore_appearance_description)) },
        confirmButton = { TextButton(onClick = { onReset(); resetDialog = false }, modifier = Modifier.testTag("confirm_reset_appearance")) {
            Text(stringResource(R.string.restore_action))
        } }, dismissButton = { TextButton(onClick = { resetDialog = false }) { Text(stringResource(R.string.cancel)) } })
}
