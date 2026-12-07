package takagi.ru.rosettapass

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import takagi.ru.rosettapass.state.*
import takagi.ru.rosettapass.model.*

@RunWith(AndroidJUnit4::class)
class AppearanceSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val preferences get() = (compose.activity.application as RosettaPassApp).appearance

    @Before fun reset() { compose.runOnIdle { preferences.reset(); StagingRepository.clear() }; compose.waitUntil { preferences.state.value == AppearanceConfig() } }
    @After fun cleanup() { compose.runOnIdle { preferences.reset(); StagingRepository.clear() }; compose.waitUntil { preferences.state.value == AppearanceConfig() } }

    @Test fun realSettingsPersistAcrossRecreationWithoutChangingStagedData() {
        compose.runOnIdle {
            StagingRepository.replaceWith(VaultBundle("Synthetic", FormatId.CHROME_CSV,
                listOf(VaultItem(id = "appearance-fixture", type = ItemType.LOGIN, title = "Example", password = "synthetic only"))))
        }
        compose.onNodeWithText(compose.activity.getString(R.string.nav_settings)).performClick()
        compose.onNodeWithTag("open_theme").performClick()
        compose.onNodeWithTag("mode_DARK").performScrollTo().performClick()
        compose.waitUntil { preferences.state.value.mode == ThemeMode.DARK }
        compose.onNodeWithTag("pure_black").performScrollTo().performClick()
        compose.waitUntil { preferences.state.value.pureBlack }
        compose.onNodeWithTag("close_appearance_sheet").performScrollTo().performClick()
        compose.onNodeWithTag("open_palette").performClick()
        compose.onNodeWithTag("palette_OCEAN_BLUE").performScrollTo().performClick()
        compose.waitUntil { preferences.state.value.palette == AppPalette.OCEAN_BLUE }
        compose.runOnIdle {
            assertEquals(ThemeMode.DARK, preferences.state.value.mode)
            assertEquals(AppPalette.OCEAN_BLUE, preferences.state.value.palette)
            assertTrue(preferences.state.value.pureBlack)
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("palette_OCEAN_BLUE").performScrollTo().assertIsSelected()
        compose.runOnIdle {
            val disk = compose.activity.getSharedPreferences("appearance", 0)
            assertEquals("DARK", disk.getString("mode", ""))
            assertEquals("OCEAN_BLUE", disk.getString("palette", ""))
            assertEquals("synthetic only", StagingRepository.state.value.selectedItems.single().password)
            assertFalse(disk.contains("dynamic_color"))
        }
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.onNodeWithTag("open_theme").performClick()
        compose.onNodeWithTag("mode_DARK").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("pure_black").performScrollTo().assertIsOn()
        compose.onNodeWithTag("mode_LIGHT").performScrollTo().performClick()
        compose.waitUntil { preferences.state.value.mode == ThemeMode.LIGHT }
        compose.onNodeWithTag("mode_LIGHT").assertIsSelected()
        compose.onNodeWithTag("close_appearance_sheet").performScrollTo().performClick()
        compose.onNodeWithTag("reset_appearance").performScrollTo().performClick()
        compose.onNodeWithTag("confirm_reset_appearance").performClick()
        compose.waitUntil { preferences.state.value == AppearanceConfig() }
        compose.runOnIdle {
            assertEquals(AppearanceConfig(), preferences.state.value)
            assertEquals(1, StagingRepository.state.value.selectedItems.size)
        }
    }
    private fun selectPalette(name: AppPalette) {
        compose.onNodeWithTag("palette_list").performScrollToNode(hasTestTag("palette_${name.name}"))
        compose.onNodeWithTag("palette_${name.name}").performClick()
        compose.waitUntil { preferences.state.value.palette == name }
    }

    @Test fun monicaPaletteEditorCancelSaveSeedsAndDpiPersist() {
        compose.onNodeWithText(compose.activity.getString(R.string.nav_settings)).performClick()
        compose.onNodeWithTag("open_palette").performClick()
        selectPalette(AppPalette.OCEAN_BLUE)
        compose.onNodeWithTag("palette_OCEAN_BLUE").performClick()
        compose.onNodeWithTag("style_VIVID").performClick()
        compose.onNodeWithTag("palette_invert").performScrollTo().performClick()
        compose.onNodeWithTag("palette_contrast").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(65f) }
        compose.onNodeWithTag("palette_primary").performScrollTo().performClick()
        compose.onNodeWithTag("picker_hex").performTextReplacement("#123456")
        compose.onNodeWithTag("save_color").performClick()
        compose.onNodeWithTag("save_palette").performClick()
        val tuning = PaletteTuning(PaletteStyle.VIVID, 65, true, 0xff123456.toInt())
        compose.waitUntil { preferences.state.value.paletteAdjustments[AppPalette.OCEAN_BLUE] == tuning }
        compose.onNodeWithTag("palette_OCEAN_BLUE").performClick()
        compose.onNodeWithTag("reset_palette").performClick()
        compose.onNodeWithTag("cancel_palette").performClick()
        compose.runOnIdle { assertEquals(tuning, preferences.state.value.paletteAdjustments[AppPalette.OCEAN_BLUE]) }
        // Every Monica family is present, including formerly Plus-only themes.
        selectPalette(AppPalette.WATER_LILIES)
        selectPalette(AppPalette.CATPPUCCIN_MOCHA)
        selectPalette(AppPalette.CUSTOM)
        compose.onNodeWithTag("palette_CUSTOM").performClick()
        compose.onNodeWithTag("edit_seeds").performScrollTo().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.primary_color)).performScrollTo().performClick()
        compose.onNodeWithTag("picker_hex").performTextReplacement("#445566")
        compose.onNodeWithTag("save_color").performClick()
        compose.onNodeWithTag("apply_custom_colors").performScrollTo().performClick()
        compose.waitUntil { preferences.state.value.customPrimaryColor == 0xff445566L }
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.back)).performClick()
        compose.onNodeWithTag("open_scale").performScrollTo().performClick()
        compose.onNodeWithTag("scale_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(125f) }
        compose.waitUntil { preferences.state.value.interfaceScaleDisplayPercent == 125 }
        compose.onNodeWithTag("close_scale").performClick()
        assertEquals("Settings fills the window after DPI change", compose.activity.window.decorView.width.toFloat(),
            compose.onRoot().fetchSemanticsNode().boundsInRoot.width, 1f)
        compose.activityRule.scenario.recreate()
        compose.runOnIdle {
            assertEquals(tuning, preferences.state.value.paletteAdjustments[AppPalette.OCEAN_BLUE])
            assertEquals(0xff445566L, preferences.state.value.customPrimaryColor)
            assertEquals(AppPalette.CUSTOM, preferences.state.value.palette)
            assertEquals(125, preferences.state.value.interfaceScaleDisplayPercent)
        }
        compose.onNodeWithTag("open_scale").performScrollTo().performClick()
        compose.onNodeWithTag("reset_scale").performScrollTo().performClick()
        compose.waitUntil { preferences.state.value.interfaceScaleDisplayPercent == 100 }
        compose.onNodeWithTag("close_scale").performClick()
    }

}
