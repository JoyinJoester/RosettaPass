package takagi.ru.rosettapass

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import takagi.ru.rosettapass.state.*
import takagi.ru.rosettapass.ui.components.*
import takagi.ru.rosettapass.ui.screens.SettingsScreen
import takagi.ru.rosettapass.ui.theme.RosettaPassTheme
import java.io.File

class AppearancePreviewTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()

    @Test fun previewLightDarkAndNarrowLargeText() {
        var settings by mutableStateOf(AppearanceConfig(mode = ThemeMode.LIGHT, palette = AppPalette.OCEAN_BLUE))
        var large by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, if (large) 1.5f else 1f)) {
                RosettaPassTheme(appearance = settings) {
                    Scaffold(Modifier.fillMaxSize().testTag("appearance_preview"),
                        bottomBar = { RosettaNavigation(2, onSelectTab = {}) }) { padding ->
                        SettingsScreen(settings, { settings = settings.copy(mode = it) },
                            { settings = settings.copy(palette = it) },
                            { settings = settings.copy(pureBlack = it) }, { settings = AppearanceConfig() },
                            { p, v -> settings = settings.copy(paletteAdjustments = settings.paletteAdjustments + (p to v)) },
                            { a, b, c, d, e -> settings = settings.copy(palette = AppPalette.CUSTOM,
                                customPrimaryColor = a, customSecondaryColor = b, customTertiaryColor = c,
                                customNeutralColor = d, customNeutralVariantColor = e) },
                            { settings = settings.copy(interfaceScaleDisplayPercent = it) }, Modifier.padding(padding))
                    }
                }
            }
        }
        fun capture(name: String, tag: String = "appearance_preview") {
            compose.waitForIdle()
            if (tag == "appearance_preview") {
                val width = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.width
                org.junit.Assert.assertEquals("Preview must fill the real viewport", compose.activity.window.decorView.width.toFloat(), width, 1f)
            }
            val image = if (tag == "appearance_sheet") {
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            } else compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            val dir = File(compose.activity.getExternalFilesDir(null), "appearance-preview").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        capture("light-ocean")
        compose.onNodeWithTag("open_theme").performScrollTo().performClick()
        compose.onNodeWithTag("mode_DARK").performScrollTo().performClick()
        compose.onNodeWithTag("pure_black").performScrollTo().performClick()
        capture("dark-oled", "appearance_sheet")
        compose.onNodeWithTag("close_appearance_sheet").performScrollTo().performClick()
        compose.onNodeWithTag("open_palette").performScrollTo().performClick()
        compose.onNodeWithTag("palette_SUNSET_ORANGE").performScrollTo().performClick()
        capture("palette-gallery")
        compose.onNodeWithTag("palette_list").performScrollToNode(hasTestTag("palette_GREY_STYLE"))
        compose.onNodeWithTag("palette_GREY_STYLE").performClick().assertIsSelected()
        capture("large-palette")
        compose.onNodeWithTag("palette_GREY_STYLE").performClick()
        compose.onNodeWithTag("style_SOFT").performClick()
        capture("palette-tuning", "appearance_sheet")
        compose.onNodeWithTag("cancel_palette").performClick()
        compose.onNodeWithTag("palette_list").performScrollToNode(hasTestTag("palette_CATPPUCCIN_MOCHA"))
        capture("more-palettes")
        compose.runOnIdle { large = true }
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.onNodeWithTag("open_theme").performScrollTo().performClick()
        compose.onNodeWithTag("mode_LIGHT").performScrollTo().performClick().assertIsSelected()
        capture("large-text", "appearance_sheet")
        compose.onNodeWithTag("close_appearance_sheet").performScrollTo().performClick()
        capture("large-settings")
        compose.onNodeWithTag("open_scale").performScrollTo().performClick()
        capture("dpi-panel", "appearance_sheet")
        compose.onNodeWithTag("close_scale").performClick()
    }
}
