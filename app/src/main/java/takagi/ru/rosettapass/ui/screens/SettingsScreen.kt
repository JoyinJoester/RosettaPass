// Appearance section adapted from Monica Android; GPL-3.0-or-later.
package takagi.ru.rosettapass.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.state.AppPalette
import takagi.ru.rosettapass.state.AppearanceConfig
import takagi.ru.rosettapass.state.PaletteTuning
import takagi.ru.rosettapass.state.ThemeMode
import takagi.ru.rosettapass.ui.icons.rounded.ColorLens
import takagi.ru.rosettapass.ui.icons.rounded.Palette

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    appearance: AppearanceConfig,
    onMode: (ThemeMode) -> Unit,
    onPalette: (AppPalette) -> Unit,
    onPureBlack: (Boolean) -> Unit,
    onReset: () -> Unit,
    onTuning: (AppPalette, PaletteTuning) -> Unit,
    onCustomColors: (Long, Long, Long, Long, Long) -> Unit,
    onScale: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val isZh = LocalConfiguration.current.locales[0].language.startsWith("zh")
    var page by rememberSaveable { mutableStateOf("settings") }
    var showScale by rememberSaveable { mutableStateOf(false) }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var resetDialog by rememberSaveable { mutableStateOf(false) }
    BackHandler(page != "settings") { page = if (page == "custom") "palette" else "settings" }

    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val scaleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val depth = { name: String -> when (name) { "palette" -> 1; "custom" -> 2; else -> 0 } }

    AnimatedContent(
        targetState = page,
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            val forward = depth(targetState) >= depth(initialState)
            val dir = if (forward) 1 else -1
            (slideInHorizontally(spatialSpec) { dir * (it / 6) } +
                scaleIn(scaleSpec, initialScale = 0.97f) +
                fadeIn(effectsSpec)) togetherWith
                (slideOutHorizontally(spatialSpec) { -dir * (it / 8) } +
                    scaleOut(scaleSpec, targetScale = 0.98f) +
                    fadeOut(effectsSpec))
        },
        label = "settingsSubpageTransition"
    ) { currentPage ->
        when (currentPage) {
            "custom" -> CustomColorEditor(appearance, { page = "palette" }, onCustomColors)
            "palette" -> PaletteGallery(appearance, onPalette, onTuning, { page = "settings" }, { page = "custom" })
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 14.dp, bottom = 28.dp)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.nav_settings),
                            style = MaterialTheme.typography.headlineLargeEmphasized
                        )
                        Text(
                            text = if (isZh) "迁移偏好、会话安全与个性化外观" else "Migration defaults, session security & appearance",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    WorkflowSettingsSection()

                    SettingsSection(title = stringResource(R.string.settings_title)) {
                        SettingsItem(
                            icon = Icons.Rounded.Palette,
                            title = stringResource(R.string.theme),
                            subtitle = stringResource(appearance.mode.labelRes()),
                            onClick = { showThemeDialog = true },
                            sectionShape = settingsSectionItemShape(0, 3),
                            polygon = MaterialShapes.Cookie9Sided,
                            modifier = Modifier.testTag("open_theme"),
                        )
                        SettingsItem(
                            icon = Icons.Rounded.ColorLens,
                            title = stringResource(R.string.color_scheme),
                            subtitle = stringResource(appearance.palette.titleResource),
                            onClick = { page = "palette" },
                            sectionShape = settingsSectionItemShape(1, 3),
                            polygon = MaterialShapes.Sunny,
                            modifier = Modifier.testTag("open_palette"),
                        )
                        InterfaceScaleSettingsItem(
                            scalePercent = appearance.interfaceScalePercent,
                            displayPercent = appearance.interfaceScaleDisplayPercent,
                            onClick = { showScale = true },
                            sectionShape = settingsSectionItemShape(2, 3),
                            modifier = Modifier.testTag("open_scale"),
                        )
                    }
                    SettingsSection(title = "") {
                        SettingsItem(
                            icon = Icons.Rounded.Refresh,
                            title = stringResource(R.string.restore_appearance),
                            subtitle = stringResource(R.string.restore_appearance_description),
                            onClick = { resetDialog = true },
                            sectionShape = settingsSectionItemShape(0, 1),
                            polygon = MaterialShapes.Clover4Leaf,
                            modifier = Modifier.testTag("reset_appearance")
                        )
                    }
                }
            }
        }
    }

    if (showScale) InterfaceScaleSelectionSheet(
        appearance.interfaceScalePercent,
        onScale,
        { showScale = false },
        appearance.interfaceScaleDisplayPercent
    )
    if (showThemeDialog) AppearanceSelectionSheet(
        appearance.mode,
        appearance.pureBlack,
        onMode,
        onPureBlack,
        { showThemeDialog = false }
    )
    if (resetDialog) AlertDialog(
        onDismissRequest = { resetDialog = false },
        shape = RoundedCornerShape(32.dp),
        title = { Text(stringResource(R.string.restore_appearance)) },
        text = { Text(stringResource(R.string.restore_appearance_description)) },
        confirmButton = {
            Button(
                onClick = { onReset(); resetDialog = false },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.testTag("confirm_reset_appearance")
            ) {
                Text(stringResource(R.string.restore_action))
            }
        },
        dismissButton = {
            TextButton(onClick = { resetDialog = false }) { Text(stringResource(R.string.cancel)) }
        }
    )
}
