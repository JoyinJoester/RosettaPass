// Ported from Monica Android (GPL-3.0-or-later); see third_party/monica-theme.
package takagi.ru.rosettapass.ui.screens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import takagi.ru.rosettapass.ui.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.state.AppearanceConfig
import takagi.ru.rosettapass.state.AppPalette as Preset
import takagi.ru.rosettapass.state.PaletteTuning
import takagi.ru.rosettapass.state.ThemeMode
import takagi.ru.rosettapass.ui.theme.MonetPalette
import takagi.ru.rosettapass.ui.theme.basePalette
import takagi.ru.rosettapass.ui.theme.tunePalette
import takagi.ru.rosettapass.ui.theme.PalettePreviewTheme

private val classic = listOf(Preset.DEFAULT, Preset.OCEAN_BLUE, Preset.SUNSET_ORANGE, Preset.FOREST_GREEN,
    Preset.TECH_PURPLE, Preset.BLACK_MAMBA, Preset.GREY_STYLE)
private val catppuccin = listOf(Preset.CATPPUCCIN_LATTE, Preset.CATPPUCCIN_FRAPPE, Preset.CATPPUCCIN_MACCHIATO,
    Preset.CATPPUCCIN_MOCHA)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaletteGallery(
    settings: AppearanceConfig, select: (Preset) -> Unit, save: (Preset, PaletteTuning) -> Unit,
    back: () -> Unit, editSeeds: () -> Unit, modifier: Modifier = Modifier,
) {
    val dark = when (settings.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val groups = remember { buildList {
        add(R.string.palette_classic to classic)
        run {
            add(R.string.palette_monet to MonetPalette.entries.map { it.preset })
            add(R.string.palette_catppuccin to catppuccin)
        }
        add(R.string.color_scheme_custom to listOf(Preset.CUSTOM))
    } }
    val active = settings.palette.takeIf { key -> groups.any { key in it.second } } ?: Preset.DEFAULT
    var edit by rememberSaveable { mutableStateOf<Preset?>(null) }
    var draft by rememberSaveable(active, stateSaver = paletteTuningSaver) {
        mutableStateOf(settings.paletteAdjustments[active] ?: PaletteTuning.Default)
    }
    var pendingSave by remember(active) { mutableStateOf<PaletteTuning?>(null) }
    val saved = settings.paletteAdjustments[active] ?: PaletteTuning.Default
    // Keep the accepted draft visible while the preference write reaches the settings flow.
    LaunchedEffect(saved, pendingSave) { if (pendingSave == saved) pendingSave = null }
    val displayedTuning = if (edit == active) draft else pendingSave ?: saved
    val activeBase = rememberBase(settings, active, dark)
    val displayedColors = remember(activeBase, displayedTuning) { tunePalette(activeBase, displayedTuning) }
    PalettePreviewTheme(displayedColors, true) {
        Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), modifier = modifier.testTag("palette_gallery"), topBar = {
            TopAppBar(windowInsets = WindowInsets(0, 0, 0, 0), title = { Text(stringResource(R.string.color_scheme)) },
                navigationIcon = { IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                LazyColumn(Modifier.testTag("palette_list").widthIn(max = 600.dp).fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item {
                        Text(stringResource(R.string.palette_hint), Modifier.padding(bottom = 4.dp),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    groups.forEach { (heading, presets) ->
                        item(key = heading) {
                            Text(stringResource(heading), Modifier.padding(start = 8.dp, top = 18.dp, bottom = 8.dp),
                                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        itemsIndexed(presets, key = { _, key -> key.name }) { index, key ->
                            val base = rememberBase(settings, key, dark)
                            val tuning = if (key == active) displayedTuning else settings.paletteAdjustments[key] ?: PaletteTuning.Default
                            val colors = remember(base, tuning) { tunePalette(base, tuning) }
                            PaletteTile(stringResource(key.titleResource), colors, key == active,
                                first = index == 0, last = index == presets.lastIndex, motion = true, modifier = Modifier.testTag("palette_${key.name}")) {
                                if (key == active) { draft = pendingSave ?: saved; edit = key } else select(key)
                            }
                        }
                    }
                }
            }
        }
        edit?.takeIf { it == active }?.let { key ->
            val base = rememberBase(settings, key, dark)
            PaletteEditor(key, base, saved, draft, onDraftChange = { draft = it },
                onSave = { pendingSave = it; save(key, it); edit = null }, onClose = { edit = null },
                editSeeds = if (key == Preset.CUSTOM) ({ edit = null; editSeeds() }) else null)
        }
    }
}

@Composable
private fun rememberBase(settings: AppearanceConfig, preset: Preset, dark: Boolean): ColorScheme {
    val context = LocalContext.current
    return remember(context, LocalConfiguration.current, preset, dark, settings.pureBlack,
        settings.customPrimaryColor, settings.customSecondaryColor, settings.customTertiaryColor,
        settings.customNeutralColor, settings.customNeutralVariantColor) {
        basePalette(context, dark, settings.pureBlack, preset, settings.customPrimaryColor,
            settings.customSecondaryColor, settings.customTertiaryColor, settings.customNeutralColor, settings.customNeutralVariantColor)
    }
}

@Composable
internal fun PaletteTile(name: String, colors: ColorScheme, selected: Boolean, first: Boolean = false,
    last: Boolean = false, motion: Boolean = true, modifier: Modifier = Modifier, click: () -> Unit) {
    val theme = MaterialTheme.colorScheme
    val top = if (first) 24.dp else 5.dp
    val bottom = if (last) 24.dp else 5.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val fill by animateColorAsState(if (selected) theme.secondaryContainer else theme.surfaceContainer,
        animationSpec = if (motion) tween(180) else snap(), label = "paletteRow")
    Surface(modifier = modifier.fillMaxWidth().clip(shape).selectable(selected, role = Role.RadioButton, onClick = click),
        shape = shape, color = fill, contentColor = if (selected) theme.onSecondaryContainer else theme.onSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PaletteGlyph(colors, selected, Modifier.size(44.dp), motion)
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
            if (selected) {
                Surface(shape = androidx.compose.foundation.shape.CircleShape, color = theme.secondary,
                    contentColor = theme.onSecondary) {
                    Icon(Icons.Filled.Tune, stringResource(R.string.palette_adjust), Modifier.padding(8.dp).size(18.dp))
                }
            }
        }
    }
}
