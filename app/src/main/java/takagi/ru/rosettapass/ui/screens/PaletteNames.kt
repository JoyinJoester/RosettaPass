// Ported from Monica Android (GPL-3.0-or-later); see third_party/monica-theme.
package takagi.ru.rosettapass.ui.screens

import androidx.annotation.StringRes
import takagi.ru.rosettapass.R
import takagi.ru.rosettapass.state.AppPalette

@get:StringRes
internal val AppPalette.titleResource: Int
    get() = when (this) {
        AppPalette.DEFAULT -> R.string.default_color_scheme
        AppPalette.OCEAN_BLUE -> R.string.ocean_blue_scheme
        AppPalette.SUNSET_ORANGE -> R.string.sunset_orange_scheme
        AppPalette.FOREST_GREEN -> R.string.forest_green_scheme
        AppPalette.TECH_PURPLE -> R.string.tech_purple_scheme
        AppPalette.BLACK_MAMBA -> R.string.black_mamba_scheme
        AppPalette.GREY_STYLE -> R.string.grey_style_scheme
        AppPalette.WATER_LILIES -> R.string.water_lilies_scheme
        AppPalette.IMPRESSION_SUNRISE -> R.string.impression_sunrise_scheme
        AppPalette.JAPANESE_BRIDGE -> R.string.japanese_bridge_scheme
        AppPalette.HAYSTACKS -> R.string.haystacks_scheme
        AppPalette.ROUEN_CATHEDRAL -> R.string.rouen_cathedral_scheme
        AppPalette.PARLIAMENT_FOG -> R.string.parliament_fog_scheme
        AppPalette.CATPPUCCIN_LATTE -> R.string.catppuccin_latte_scheme
        AppPalette.CATPPUCCIN_FRAPPE -> R.string.catppuccin_frappe_scheme
        AppPalette.CATPPUCCIN_MACCHIATO -> R.string.catppuccin_macchiato_scheme
        AppPalette.CATPPUCCIN_MOCHA -> R.string.catppuccin_mocha_scheme
        AppPalette.CUSTOM -> R.string.custom_color_scheme
    }
