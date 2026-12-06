# Monica appearance, palette studio and interface scale

Source: Monica Android local snapshot inspected 2026-12-06,
from the upstream repository's `Monica for Android` directory.
Monica code is GPL-3.0-or-later; see LICENSE.txt.
Exact source-file SHA-256 values are recorded in upstream-sha256.json.

## Directly ported sources

- SettingsScreen.kt: appearance section, SettingsSection / SettingsItem, section
  corners, AppearanceSelectionSheet (extracted into MonicaSettingsComponents.kt).
- SettingsSubpageComponents.kt: settings top bar and row components.
- ColorSchemeSelectionScreen.kt, PaletteNames.kt, PaletteTile and PaletteGlyph:
  original grouped gallery and animated selection, including all 18 presets.
- PaletteEditor.kt, CustomColorSettingsScreen.kt, ColorPickerDialog.kt: styles,
  contrast, hue inversion, primary override, all five custom seeds, hex/HSV picker,
  swatches, live preview and save/cancel/reset behavior.
- Color.kt and Theme.kt: all original Monica values and basePalette resolution.
  Theme.kt's palette section is extracted into MonicaPalettes.kt. Rosetta's own
  palette and earlier color corrections have been removed.
- MonetPalette.kt, CustomColorSchemeGenerator.kt, PaletteAdjustment.kt,
  PaletteMotion.kt, PalettePreviewTheme.kt, PaletteTuning.kt: unchanged color
  calculations and transitions, apart from package/model names.
- InterfaceScale.kt, InterfaceScaleProvider.kt, InterfaceScaleSettingsContent.kt:
  Monica density calculation, drag preview, rolling slider and save-on-release.
- MonicaSlider.kt / SliderWheelShape.kt: Monica's ImageToolbox-derived slider.
  These retain their Apache-2.0 notices. See ImageToolbox.txt and
  ImageToolbox-Apache-2.0.txt.
- Consumed English and simplified Chinese strings.

## Integration adaptations

Monica SettingsViewModel/AppSettings are bound to RosettaPass AppearanceSettings;
no unrelated vault/autofill/Plus infrastructure is imported. All palette groups
are available without a Plus gate. DEFAULT is Monica's wallpaper-based palette
on Android 12+, with its original Material purple fallback on older systems.
Old ROSETTA and dynamic-color preferences migrate to DEFAULT.

The original layouts are retained. Integration adds navigation/inset ownership,
accessibility/test tags, scroll support in long sheets, and RosettaPass wording
in the DPI description. Platform Compose switches/text fields and platform
slider haptics replace app-wide preference wrappers. The scale provider uses
Monica's 300ms FastOutSlowIn easing; the unrelated high-refresh scheduler is not
imported. The bottom navigation uses onSurface for its selected label so the
original Grey Style palette remains legible without changing palette values.

Appearance commits are serialized on IO; published selections are already on
disk. DPI applies in both RosettaPass activities and never writes system settings.
Only the seven needed extended filled icons are vendored, with Apache headers.

## Material color utilities

Monica depends on Material Components 1.11.0. To retain its identical color
algorithm without adding Material Views/resources, 16 Java classes forming the
required dependency closure were copied from the 1.11.0 sources JAR under
`com/google/android/material/color/utilities`. Apache-2.0 headers are preserved;
see material-color-utilities-LICENSE.txt and material-color-utilities-sha256.json.
Only optional Error Prone annotations/imports were removed; algorithms are unchanged.
